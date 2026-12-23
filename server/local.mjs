import {execFileSync} from 'node:child_process'
import {existsSync, readFileSync, writeFileSync, mkdirSync} from 'node:fs'
import {randomBytes} from 'node:crypto'
import {join} from 'node:path'
import {fileURLToPath} from 'node:url'

process.chdir(fileURLToPath(new URL('.',import.meta.url)))
const bin=process.env.PG_BIN || 'C:/Program Files/PostgreSQL/18/bin'
const run=(exe,...args)=>execFileSync(join(bin,exe+'.exe'),args,{stdio:'inherit',windowsHide:true})
const data='.local/data'
if(process.argv.includes('--stop')){
  run('pg_ctl','-D',data,'-m','fast','stop')
  process.exit()
}
if(!process.env.DATABASE_URL){
  mkdirSync('.local',{recursive:true})
  const key='.local/password'
  if(!existsSync(key)) writeFileSync(key,randomBytes(24).toString('hex'),{flag:'wx'})
  if(!existsSync(data+'/PG_VERSION')) run('initdb','-D',data,'-U','kstolu','--pwfile='+key,'-A','scram-sha-256','-E','UTF8','--locale=C')
  if(!existsSync(data+'/postmaster.pid')) run('pg_ctl','-D',data,'-l','.local/postgres.log','-o','-p 15439 -h 127.0.0.1','-w','start')
  process.env.DATABASE_URL='postgresql://kstolu:'+readFileSync(key,'utf8').trim()+'@127.0.0.1:15439/postgres'
}
if(!process.argv.includes('--db-only')) await import('./api.mjs')
