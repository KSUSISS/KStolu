import pg from 'pg'
import {dockerDbPort} from './db-port.mjs'
const phone=process.argv[2]
if(!/^\+7\d{10}$/.test(phone||'')) throw Error('Укажите телефон зарегистрированного аккаунта в формате +7XXXXXXXXXX')
if(!process.env.DATABASE_URL) process.loadEnvFile('.env')
const db=new pg.Client(process.env.DATABASE_URL?{connectionString:process.env.DATABASE_URL}:
 {host:'127.0.0.1',port:dockerDbPort(),database:'cafe',user:'kstolu',password:process.env.DB_PASSWORD})
await db.connect()
try{
 const r=await db.query("UPDATE kstolu.users SET role='ADMIN' WHERE phone=$1",[phone])
 console.log(r.rowCount?'Права выданы. Заново откройте профиль.':'Аккаунт не найден')
}finally{await db.end()}
