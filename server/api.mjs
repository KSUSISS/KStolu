import {createServer} from 'node:http'
import {randomBytes,createHash,timingSafeEqual,scrypt,randomUUID} from 'node:crypto'
import {promisify} from 'node:util'
import {readFileSync} from 'node:fs'
import pg from 'pg'
import jpeg from 'jpeg-js'
import {seed} from './menu.mjs'

const pool=new pg.Pool({connectionString:process.env.DATABASE_URL,options:'-c search_path=kstolu,public'})
const sha=s=>createHash('sha256').update(s).digest('hex')
const derive=promisify(scrypt)
function check(ok,message='Проверьте введённые данные',status=400){
 if(!ok) throw Object.assign(new Error(message),{status})
}
function field(s,min=1,max=120){
 check(typeof s==='string' && s.trim().length>=min && s.trim().length<=max)
 return s.trim()
}
function phone(s){
 const digits=field(s,10,25).replace(/[\s()+-]/g,'').replace(/^[78](?=\d{10}$)/,'')
 check(/^\d{10}$/.test(digits),'Укажите российский номер телефона')
 return '+7'+digits
}
async function transaction(fn){
 const db=await pool.connect()
 try{
  await db.query('BEGIN')
  const result=await fn(db)
  await db.query('COMMIT')
  return result
 }catch(e){await db.query('ROLLBACK');throw e}
 finally{db.release()}
}
await transaction(async db=>{
 await db.query(readFileSync(new URL('./schema.sql',import.meta.url),'utf8'))
 await seed(db)
})
const profile='id,name,phone,address,bonus,role'
async function state(db,id){
 const user=id?(await db.query('SELECT '+profile+' FROM users WHERE id=$1',[id])).rows[0]:null
 const admin=user?.role==='ADMIN'
 const categories=(await db.query('SELECT * FROM categories ORDER BY id')).rows
 const enabled=categories.filter(c=>c.active && (!c.parent_id||categories.some(p=>p.id===c.parent_id&&p.active)))
 const dishes=(await db.query('SELECT d.*,p.photo_key FROM dishes d LEFT JOIN dish_photos p ON p.dish_id=d.id ORDER BY d.id')).rows
 const orders=id?(await db.query(
  'SELECT o.id,recipient,phone,address,total_minor,spent,earned,payment,status,created_at,'+
  '(SELECT json_agg(i ORDER BY item_id) FROM order_items i WHERE i.order_id=o.id) items,'+
  '(SELECT json_agg(h ORDER BY id) FROM order_status_history h WHERE h.order_id=o.id) history '+
  'FROM orders o WHERE user_id=$1 OR $2 ORDER BY o.id DESC',[id,admin])).rows:[]
 return {user,categories:admin?categories:enabled,dishes:admin?dishes:dishes.filter(d=>d.available&&enabled.some(c=>c.id===d.category_id)),orders}
}

async function order(db,u,b){
 check(Array.isArray(b.items)&&b.items.length>0&&b.items.length<=100,'Проверьте корзину')
 check(/^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/.test(b.key))
 const fingerprint=sha(JSON.stringify(b))
 const old=(await db.query('SELECT id,fingerprint FROM orders WHERE user_id=$1 AND request_key=$2',[u.id,b.key])).rows[0]
 if(old){check(old.fingerprint===fingerprint,'Заказ уже изменился',409);return old.id}
 const address=field(b.address,5,500)
 const lines=[],seen=new Set()
 let sum=0
 for(const item of b.items){
  check(Number.isInteger(item.id)&&!seen.has(item.id)&&Number.isInteger(item.qty)&&item.qty>=1&&item.qty<=99)
  seen.add(item.id)
  const d=(await db.query('SELECT d.* FROM dishes d JOIN categories c ON c.id=d.category_id WHERE d.id=$1 AND available AND active AND (parent_id IS NULL OR EXISTS (SELECT 1 FROM categories p WHERE p.id=c.parent_id AND p.active)) FOR SHARE OF d,c',[item.id])).rows[0]
  check(d&&item.price===d.price_minor,'Меню изменилось. Проверьте корзину и подтвердите цены заново.',409)
  sum+=d.price_minor*item.qty
  lines.push({...d,qty:item.qty})
 }
 check(sum<=2000000000,'Слишком большой заказ')
 check(Number.isInteger(b.spend)&&b.spend>=0&&b.spend<=Math.min(u.bonus,Math.floor(sum*3/1000)),'Проверьте баланс бонусов',409)
 const total=sum-b.spend*100
 const id=(await db.query('INSERT INTO orders(user_id,request_key,fingerprint,recipient,phone,address,total_minor,spent,earned) VALUES($1,$2,$3,$4,$5,$6,$7,$8,$9) RETURNING id',[u.id,b.key,fingerprint,u.name,u.phone,address,total,b.spend,Math.floor(total/2000)])).rows[0].id
 for(const d of lines) await db.query('INSERT INTO order_items(order_id,dish_id,name,portion,price_minor,quantity,extras) VALUES($1,$2,$3,$4,$5,$6,$7)',[id,d.id,d.name,d.portion,d.price_minor,d.qty,d.extras])
 await db.query("INSERT INTO order_status_history(order_id,changed_by,status) VALUES($1,$2,'ACCEPTED')",[id,u.id])
 await db.query('UPDATE users SET bonus=bonus-$2,address=$3 WHERE id=$1',[u.id,b.spend,address])
 return id
}

function decodePhoto(encoded){
 const message='Выберите корректное изображение до 512 КБ'
 check(typeof encoded==='string' && encoded.length<=699052,message)
 const bytes=Buffer.from(encoded,'base64')
 check(bytes.length<=524288 && bytes.toString('base64')===encoded &&
       bytes[0]===0xff && bytes[1]===0xd8 && bytes.at(-2)===0xff && bytes.at(-1)===0xd9,message)
 try{
  const image=jpeg.decode(bytes,{maxResolutionInMP:1,maxMemoryUsageInMB:48,tolerantDecoding:false})
  if(image.width<=960 && image.height<=960) return bytes
 }catch{
  check(false,message)
 }
 check(false,'Максимальный размер фотографии 960 × 960 пикселей')
}

async function manage(db,u,path,b){
 check(u.role==='ADMIN','Требуются права администратора',403)
 if(path==='/dish/delete'||path==='/category/delete'){
  check(Number.isSafeInteger(b.id)&&b.id>0,'Неверный номер записи')
  if(path==='/dish/delete'){
   await db.query('DELETE FROM dishes WHERE id=$1',[b.id])
  }else{
   try{
    await db.query('DELETE FROM categories WHERE id=$1',[b.id])
   }catch(error){
    if(error.code==='23503') check(false,'В категории есть блюда или подкатегории. Сначала освободите её.',409)
    throw error
   }
  }
  return
 }
 if(path==='/status'){
  const o=(await db.query('SELECT * FROM orders WHERE id=$1 FOR UPDATE',[b.id])).rows[0]
  const steps={ACCEPTED:['PREPARING','CANCELLED'],PREPARING:['ON_THE_WAY','CANCELLED'],ON_THE_WAY:['DELIVERED']}
  check(o&&steps[o.status]?.includes(b.status),'Переход недоступен. Обновите заказы.',409)
  await db.query("UPDATE orders SET status=$2,payment=CASE WHEN $2='CANCELLED' THEN 'DEMO_REFUNDED' ELSE payment END WHERE id=$1",[o.id,b.status])
  await db.query('INSERT INTO order_status_history(order_id,changed_by,status) VALUES($1,$2,$3)',[o.id,u.id,b.status])
  const delta=b.status==='DELIVERED'?o.earned:b.status==='CANCELLED'?o.spent:0
  if(delta) await db.query('UPDATE users SET bonus=bonus+$1 WHERE id=$2',[delta,o.user_id])
 }else if(path==='/category'){
  const name=field(b.name,1,40)
  check(typeof b.active==='boolean')
  if(b.id){
   const saved=await db.query('UPDATE categories SET name=$1,active=$2 WHERE id=$3',[name,b.active,b.id])
   check(saved.rowCount,'Категория уже удалена. Обновите меню.',404)
  }
  else{
   if(b.parent) check((await db.query('SELECT 1 FROM categories WHERE id=$1 AND parent_id IS NULL FOR KEY SHARE',[b.parent])).rowCount,'Родительская категория удалена. Обновите меню.',409)
   await db.query('INSERT INTO categories(name,active,code,parent_id) VALUES($1,$2,$3,$4)',[name,b.active,randomUUID(),b.parent||null])
  }
 }else if(path==='/dish'){
  check(Number.isInteger(b.price)&&b.price>0&&b.price<=10000000&&typeof b.available==='boolean')
  check(Number.isInteger(b.photo)&&b.photo>=0&&b.photo<=16)
  check(Array.isArray(b.extras)&&b.extras.length<=12)
  const extras=[...new Set(['Салфетки',...b.extras.map(x=>field(x,1,40))])]
  const values=[field(b.name,1,60),field(b.description,1,500),field(b.portion,1,50),b.price,b.category,b.available,b.photo,extras]
  const photo=b.image==null?null:decodePhoto(b.image)
  check((await db.query('SELECT 1 FROM categories WHERE id=$1 FOR KEY SHARE',[b.category])).rowCount,'Категория удалена. Обновите меню.',409)
  const saved=b.id
   ? await db.query('UPDATE dishes SET name=$1,description=$2,portion=$3,price_minor=$4,category_id=$5,available=$6,photo=$7,extras=$8 WHERE id=$9 RETURNING id',[...values,b.id])
   : await db.query('INSERT INTO dishes(name,description,portion,price_minor,category_id,available,photo,extras) VALUES($1,$2,$3,$4,$5,$6,$7,$8) RETURNING id',values)
  check(saved.rowCount,'Блюдо не найдено',404)
  const id=saved.rows[0].id
  // Missing image keeps the current upload. Explicit null selects a built-in photo.
  if(photo){
   await db.query(`INSERT INTO dish_photos(dish_id,photo_key,jpeg) VALUES($1,$2,$3)
    ON CONFLICT(dish_id) DO UPDATE SET photo_key=excluded.photo_key,jpeg=excluded.jpeg`,[id,randomUUID(),photo])
  }else if(b.image===null){
   await db.query('DELETE FROM dish_photos WHERE dish_id=$1',[id])
  }
 }else check(false,'Не найдено',404)
}

async function handle(db,path,token,b){
 if(path==='/register'||path==='/login'){
  const number=phone(b.phone)
  check(typeof b.password==='string'&&b.password.length>=6&&b.password.length<=128,'Пароль должен содержать от 6 до 128 символов')
  let id
  if(path==='/register'){
   const salt=randomBytes(16).toString('hex')
   const hash=salt+':'+(await derive(b.password,salt,64)).toString('hex')
   id=(await db.query('INSERT INTO users(phone,password_hash,name) VALUES($1,$2,$3) RETURNING id',[number,hash,field(b.name,1,60)])).rows[0].id
  }else{
   const account=(await db.query('SELECT * FROM users WHERE phone=$1',[number])).rows[0]
   const [salt,hash]=account?.password_hash.split(':')||['dummy','00'.repeat(64)]
   check(timingSafeEqual(await derive(b.password,salt,64),Buffer.from(hash,'hex'))&&account,'Неверный номер или пароль',401)
   id=account.id
  }
  const key=randomBytes(32).toString('hex')
  await db.query('INSERT INTO sessions(token_hash,user_id) VALUES($1,$2)',[sha(key),id])
  return {...await state(db,id),token:key}
 }
 const u=token?(await db.query('SELECT u.* FROM users u JOIN sessions s ON s.user_id=u.id WHERE token_hash=$1 AND expires>now() FOR UPDATE OF u',[sha(token)])).rows[0]:null
 if(path==='/state') return state(db,u?.id)
 check(u,'Войдите снова',401)
 if(path==='/logout'){
  await db.query('DELETE FROM sessions WHERE token_hash=$1',[sha(token)])
  return state(db,null)
 }
 let orderId
 if(path==='/profile') await db.query('UPDATE users SET name=$2,phone=$3,address=$4 WHERE id=$1',[u.id,field(b.name,1,60),phone(b.phone),field(b.address,0,500)])
 else if(path==='/order') orderId=await order(db,u,b)
 else await manage(db,u,path,b)
 return {...await state(db,u.id),orderId}
}
createServer(async(req,res)=>{
 res.setHeader('Content-Type','application/json; charset=utf-8')
 res.setHeader('Cache-Control','no-store')
 try{
  if(req.method==='GET'){
   const key=req.url.match(/^\/photos\/([0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12})$/)?.[1]
   check(key,'Фотография не найдена',404)
   const result=await pool.query('SELECT jpeg FROM dish_photos WHERE photo_key=$1',[key])
   check(result.rowCount,'Фотография не найдена',404)
   res.setHeader('Content-Type','image/jpeg')
   res.setHeader('X-Content-Type-Options','nosniff')
   res.setHeader('Cache-Control','private, max-age=86400, immutable')
   return res.end(result.rows[0].jpeg)
  }
  check(req.method==='POST'&&req.headers['content-type']?.startsWith('application/json'))
  let raw=''
  const limit=req.url==='/dish'?800000:65536
  req.setEncoding('utf8')
  for await(const part of req){raw+=part;check(raw.length<=limit,'Слишком большой объём данных',413)}
  const body=JSON.parse(raw)
  check(body&&typeof body==='object')
  const data=await transaction(db=>handle(db,req.url,req.headers.authorization?.match(/^Bearer ([0-9a-f]{64})$/)?.[1],body))
  res.end(JSON.stringify(data))
 }catch(e){
  const duplicate=e.code==='23505'
  res.statusCode=e.status||(duplicate?409:e instanceof SyntaxError||e.code?.startsWith('22')||e.code?.startsWith('23')?400:500)
  if(res.statusCode===500) console.error(e)
  res.end(JSON.stringify({error:e.status?e.message:duplicate?'Такой номер или название уже используется':'Ошибка обработки запроса'}))
 }
}).listen(Number(process.env.PORT||8787),'127.0.0.1',()=>console.log('КСтолу · http://127.0.0.1:'+(process.env.PORT||8787)))
