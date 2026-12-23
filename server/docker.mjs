import {execFileSync} from 'node:child_process'
import {randomBytes} from 'node:crypto'
import {existsSync,writeFileSync} from 'node:fs'
import {fileURLToPath} from 'node:url'
import {dockerDbPort} from './db-port.mjs'
process.chdir(fileURLToPath(new URL('.',import.meta.url)))
if(!existsSync('.env')) writeFileSync('.env','DB_PASSWORD='+randomBytes(24).toString('hex')+'\n',{flag:'wx'})
process.loadEnvFile('.env')
const port=dockerDbPort()
execFileSync('docker',['compose','up','-d','--wait'],{stdio:'inherit'})
process.env.DATABASE_URL='postgresql://kstolu:'+encodeURIComponent(process.env.DB_PASSWORD)+'@127.0.0.1:'+port+'/cafe'
const online=await fetch('http://127.0.0.1:8787/state',{
 method:'POST',headers:{'Content-Type':'application/json'},body:'{}',signal:AbortSignal.timeout(2000)
}).then(r=>r.json()).catch(()=>null)
if(online?.dishes && online?.categories) console.log('КСтолу уже работает на 127.0.0.1:8787')
else await import('./api.mjs')
