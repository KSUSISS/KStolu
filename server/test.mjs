import test from 'node:test'
import assert from 'node:assert/strict'
import {randomUUID,randomInt,randomBytes} from 'node:crypto'
import pg from 'pg'
import jpeg from 'jpeg-js'
import {dockerDbPort} from './db-port.mjs'
if (!process.env.DATABASE_URL) process.loadEnvFile('.env')
const connection = process.env.DATABASE_URL
 ? {connectionString:process.env.DATABASE_URL}
 : {host:'127.0.0.1',port:dockerDbPort(),user:'kstolu',password:process.env.DB_PASSWORD,database:'cafe'}
const db = new pg.Client({...connection,options:'-c search_path=kstolu'})
async function api(path,token='',body={},expected=200){
 const r=await fetch('http://127.0.0.1:8787/'+path,{method:'POST',headers:{'Content-Type':'application/json',Authorization:'Bearer '+token},body:JSON.stringify(body)})
 const data=await r.json()
 assert.equal(r.status,expected,path+' '+(data.error||''))
 return data
}
test('Покупка, изоляция заказов, защита от дублей, доставка и возврат',async t=>{
 await db.connect()
 const ids=[]
 let groupId,dishId,childId
 t.after(async()=>{
  await db.query('DELETE FROM order_status_history WHERE order_id IN (SELECT id FROM orders WHERE user_id=ANY($1))',[ids])
  await db.query('DELETE FROM order_items WHERE order_id IN (SELECT id FROM orders WHERE user_id=ANY($1))',[ids])
  await db.query('DELETE FROM orders WHERE user_id=ANY($1)',[ids])
  await db.query('DELETE FROM sessions WHERE user_id=ANY($1)',[ids])
  await db.query('DELETE FROM users WHERE id=ANY($1)',[ids])
  if(dishId) await db.query('DELETE FROM dishes WHERE id=$1',[dishId])
  if(childId) await db.query('DELETE FROM categories WHERE id=$1',[childId])
  if(groupId) await db.query('DELETE FROM categories WHERE id=$1',[groupId])
  await db.end()
 })
 const reg=async()=>{
  const body={name:'API Test',phone:'+7000'+randomInt(1000000,10000000),password:randomUUID()}
  const data=await api('register','',body)
  ids.push(data.user.id)
  return (await api('login','',body)).token
 }
 const customer=await reg(),admin=await reg()
 const menu=await api('state')
 assert.equal(menu.user,null)
 const dishFromMenu=menu.dishes[0]
 assert.ok(dishFromMenu,'Требуется хотя бы одно доступное блюдо')
 const payload={items:[{id:dishFromMenu.id,price:dishFromMenu.price_minor,qty:2}],key:randomUUID(),address:'Тестовая 10',spend:0}
 await api('order','',payload,401)
 await api('order',customer,{...payload,items:[{...payload.items[0],price:dishFromMenu.price_minor+1}]},409)
 await api('order',customer,{...payload,spend:5},409)
 const [a,b]=await Promise.all([api('order',customer,payload),api('order',customer,payload)])
 assert.equal(a.orderId,b.orderId)
 assert.equal(b.orders.length,1)
 assert.equal(b.orders[0].total_minor,dishFromMenu.price_minor*2)
 assert.deepEqual(b.orders[0].items[0].extras,dishFromMenu.extras)
 assert.equal((await api('state',admin)).orders.length,0)
 const change=(id,status,expected)=>api('status',admin,{id,status},expected)
 await change(a.orderId,'DELIVERED',403)
 await db.query("UPDATE users SET role='ADMIN' WHERE id=$1",[ids[1]])
 await change(a.orderId,'DELIVERED',409)
 for(const s of ['PREPARING','ON_THE_WAY','DELIVERED'])await change(a.orderId,s)
 const delivered=await api('state',customer)
 assert.equal(delivered.orders[0].history.length,4)
 const bonus=Math.floor(dishFromMenu.price_minor*2/2000)
 assert.equal(delivered.user.bonus,bonus)
 assert.equal(delivered.orders[0].status,'DELIVERED')
 assert.equal((await api('state',admin)).orders.find(o=>o.id===a.orderId).status,'DELIVERED')
 await change(a.orderId,'DELIVERED',409)
 assert.equal((await api('state',customer)).user.bonus,bonus)
 const second=await api('order',customer,{...payload,key:randomUUID(),spend:bonus})
 assert.equal(second.user.bonus,0)
 await change(second.orderId,'CANCELLED')
 const cancelled=await api('state',customer)
 assert.equal(cancelled.user.bonus,bonus)
 assert.equal(cancelled.orders.find(o=>o.id===second.orderId).status,'CANCELLED')
 await change(second.orderId,'CANCELLED',409)
 const group={name:randomUUID(),active:true}
 await api('category',customer,group,403)
 groupId=(await api('category',admin,group)).categories.find(c=>c.name===group.name).id
 const dish={category:groupId,name:'Тестовое блюдо',description:'Состав',portion:'100 г',photo:5,
   extras:['Вилка'],available:true,price:20000}
 const image=jpeg.encode({width:8,height:8,data:Buffer.alloc(8*8*4,160)}).data
 const upload={...dish,image:image.toString('base64')}
 await api('dish',customer,upload,403)
 await api('dish',admin,{...dish,image:'/9j/2Q=='},400)
 const created=(await api('dish',admin,upload)).dishes.find(d=>d.category_id===groupId)
 dishId=created.id
 const visibleDish=async()=> (await api('state')).dishes.find(d=>d.id===dishId)
 const getPhoto=key=>fetch('http://127.0.0.1:8787/photos/'+key)
 assert.ok(created.photo_key)
 assert.equal((await visibleDish()).photo_key,created.photo_key)
 const response=await getPhoto(created.photo_key)
 assert.equal(response.headers.get('content-type'),'image/jpeg')
 assert.deepEqual(Buffer.from(await response.arrayBuffer()),image)
 await api('dish',admin,{...dish,id:dishId,description:'Новый состав'})
 assert.equal((await visibleDish()).photo_key,created.photo_key)
 const other=jpeg.encode({width:320,height:320,data:randomBytes(320*320*4)},90).data
 assert.ok(other.length>65536)
 await api('dish',admin,{...dish,id:dishId,image:other.toString('base64')})
 const updated=await visibleDish()
 assert.notEqual(updated.photo_key,created.photo_key)
 assert.equal((await getPhoto(created.photo_key)).status,404)
 assert.deepEqual(Buffer.from(await (await getPhoto(updated.photo_key)).arrayBuffer()),other)
 await api('dish',admin,{...dish,id:dishId,photo:8,image:null})
 assert.equal((await visibleDish()).photo_key,null)
 assert.equal((await visibleDish()).photo,8)
 assert.equal((await getPhoto(updated.photo_key)).status,404)
 const ticket={...payload,key:randomUUID(),items:[{id:dishId,price:dish.price,qty:1}]}
 const placed=await api('order',customer,ticket)
 assert.deepEqual(placed.orders[0].items[0].extras,['Салфетки','Вилка'])
 await api('dish',admin,{...dish,id:dishId,price:30000})
 await api('order',customer,{...ticket,key:randomUUID()},409)
 await api('category',admin,{...group,id:groupId,active:false})
 const state=await api('state',customer)
 assert.equal(state.dishes.some(d=>d.id===dishId),false)
 assert.equal(state.orders[0].items[0].price_minor,20000)

 await t.test('Удаление блюда сохраняет чек, фото и позиция исчезают из меню',async()=>{
  await api('dish/delete','',{id:dishId},401)
  await api('dish/delete',customer,{id:dishId},403)
  await api('category/delete',customer,{id:groupId},403)
  await api('dish/delete',admin,{id:0},400)
  await api('category/delete',admin,{id:groupId},409)
  await api('category',admin,{...group,id:groupId,active:true})
  const uploaded=await api('dish',admin,{...upload,id:dishId})
  const key=uploaded.dishes.find(d=>d.id===dishId).photo_key
  const deleted=await api('dish/delete',admin,{id:dishId})
  assert.equal(deleted.dishes.some(d=>d.id===dishId),false)
  assert.equal(await visibleDish(),undefined)
  assert.equal((await getPhoto(key)).status,404)
  await api('dish/delete',admin,{id:dishId})
  await api('dish',admin,{...dish,id:dishId},404)
  await api('order',customer,{...ticket,key:randomUUID()},409)
  const history=await api('state',customer)
  const receipt=history.orders.find(o=>o.id===placed.orderId)
  assert.equal(receipt.items[0].dish_id,null)
  assert.equal(receipt.items[0].name,dish.name)
  assert.equal(receipt.items[0].price_minor,dish.price)
  assert.equal(receipt.items[0].quantity,1)
  assert.equal(receipt.total_minor,dish.price)
  await change(placed.orderId,'PREPARING')
 })
 await t.test('Удаление подкатегории и пустого раздела',async()=>{
  const child={name:randomUUID(),parent:groupId,active:false}
  childId=(await api('category',admin,child)).categories.find(c=>c.parent_id===groupId).id
  await api('category/delete',admin,{id:groupId},409)
  await api('category/delete',admin,{id:childId})
  const deleted=await api('category/delete',admin,{id:groupId})
  assert.equal(deleted.categories.some(c=>c.id===groupId||c.id===childId),false)
  assert.equal((await api('state')).categories.some(c=>c.id===groupId),false)
  await api('category/delete',admin,{id:groupId})
  await api('dish',admin,dish,409)
 })
})
