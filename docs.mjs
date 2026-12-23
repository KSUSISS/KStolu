import {mkdirSync,existsSync,renameSync} from 'node:fs'
import {execFileSync} from 'node:child_process'
import {delimiter} from 'node:path'
const files=['org/jetbrains/dokka/dokka-cli/2.1.0','org/jetbrains/dokka/dokka-base/2.1.0',
 'org/jetbrains/dokka/analysis-kotlin-descriptors/2.1.0','org/jetbrains/dokka/analysis-markdown/2.1.0',
 'org/jetbrains/kotlinx/kotlinx-html-jvm/0.9.1','org/freemarker/freemarker/2.3.32','org/jsoup/jsoup/1.16.1']
mkdirSync('build/dokka-libs',{recursive:true})
mkdirSync('build/docs',{recursive:true})
const [cli,...plugins]=files.map(mod=>{
 const name=mod.split('/').slice(-2).join('-')+'.jar'
 const file='build/dokka-libs/'+name
 if(!existsSync(file)){
  execFileSync('curl.exe',['-fsSL','https://repo.maven.apache.org/maven2/'+mod+'/'+name,'-o',file+'.tmp'])
  renameSync(file+'.tmp',file)
 }
 return file
})
const jdk=process.env.JAVA_HOME||'C:/Program Files/Android/Android Studio/jbr'
execFileSync(jdk+'/bin/java.exe',['-jar',cli,'-moduleName','KStolu','-outputDir','build/docs','-offlineMode','-pluginsClasspath',plugins.join(delimiter),'-sourceSet','-src app/src/main/java -noJdkLink -noStdlibLink'],{stdio:'inherit'})
