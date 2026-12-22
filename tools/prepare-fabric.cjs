'use strict';
const fs=require('node:fs'),path=require('node:path'),crypto=require('node:crypto'),{spawn}=require('node:child_process');
const root=path.resolve(__dirname,'../build/matrix');fs.mkdirSync(root,{recursive:true});
const remap=path.resolve(__dirname,'../build/fabric/remapper.jar'),maven='https://maven.fabricmc.net/net/fabricmc/';
const log=(...s)=>{console.log(...s);fs.appendFileSync(root+'/prepare.log',s.join(' ')+'\n')};
function run(cwd,cmd,args){
 return new Promise((res,rej)=>{
  const p=spawn(cmd,args,{cwd,windowsHide:true});let output='';
  p.stdout.on('data',b=>output+=b);p.stderr.on('data',b=>output+=b);
  p.on('error',rej);p.on('exit',code=>code?rej(Error(cmd+' '+args.slice(-2).join(' ')+' '+output.slice(0,400))):res(output));
 });
}
async function get(dir,file,url,hash){
 const target=dir+'/'+file;
 if(fs.existsSync(target))return;
 await run(dir,'curl.exe',['-fsSL','--retry','2','--connect-timeout','15','--max-time','150',url,'-o',file+'.part']);
 if(hash&&crypto.createHash('sha1').update(fs.readFileSync(target+'.part')).digest('hex')!==hash)throw Error('Wrong artifact checksum: '+file);
 fs.renameSync(target+'.part',target);
}
async function prepare() {
 await get(root,'annotations.jar','https://repo.maven.apache.org/maven2/org/jetbrains/annotations/26.0.2/annotations-26.0.2.jar');
 await Promise.all([get(root,'manifest.json','https://piston-meta.mojang.com/mc/game/version_manifest_v2.json'),get(root,'yarn.xml',maven+'yarn/maven-metadata.xml'),get(root,'fapi.xml',maven+'fabric-api/fabric-api/maven-metadata.xml')]);
 const versions=require(root+'/manifest.json').versions.filter(v=>v.type==='release');
 const xml=name=>[...fs.readFileSync(root+'/'+name+'.xml','utf8').matchAll(/<version>([^<]+)<.version>/g)].map(m=>m[1]);
 const api=xml('fapi'),yarn=xml('yarn');
 const ids=versions.slice(versions.findIndex(v=>v.id==='26.4.1'),versions.findIndex(v=>v.id==='1.16.5')+1).map(v=>v.id);
 const priority=['1.16.5','1.20.1','26.4.1','1.21.11','26.1.2','1.21.8','1.21.4','1.19.2','26.3','1.18.2','1.20.4','1.17.1','1.21.5','1.21.1','26.2'];
 const jobs=(process.argv.length>2?process.argv.slice(2):[...new Set([...priority,...ids])]);
 await run(root,'javac',['-d','.',path.resolve(__dirname,'FabricDeps.java')]);
 async function job(id){
  const dir=root+'/'+id;fs.mkdirSync(dir,{recursive:true});
  const release=versions.find(v=>v.id===id);
  const suffix=({'1.16.5':'1.16','1.17.1':'1.17','1.18.1':'1.18'})[id]||id;
  const a=api.filter(v=>v.endsWith('+'+suffix)).at(-1),y=yarn.filter(v=>v.startsWith(id+'+build.')).at(-1);
  if(!a)throw Error('No Fabric API for '+id);
  await get(dir,'version.json',release.url,release.sha1);
  const mc=require(dir+'/version.json');
  const jar=mc.downloads.client;
  fs.writeFileSync(dir+'/target.json',JSON.stringify({id,api:a,yarn:y,java:mc.javaVersion.majorVersion}));
  await Promise.all([get(dir,'fapi.jar',maven+'fabric-api/fabric-api/'+a+'/fabric-api-'+a+'.jar'),get(dir,'client.jar',jar.url,jar.sha1),
    y?get(dir,'yarn.jar',maven+'yarn/'+y+'/yarn-'+y+'-mergedv2.jar'):Promise.resolve()]);
  if(!fs.existsSync(dir+'/modules.jar')||fs.statSync(dir+'/modules.jar').size<2000){
   const extras=[];
   if(fs.statSync(dir+'/fapi.jar').size<90000){
    await get(dir,'api.pom',maven+'fabric-api/fabric-api/'+a+'/fabric-api-'+a+'.pom');
    for(const [,name,ver] of fs.readFileSync(dir+'/api.pom','utf8').matchAll(/<artifactId>(fabric-(?:api-base|key-binding-api-v1|lifecycle-events-v1|networking-api-v1|rendering-v1))<\/artifactId>\s*<version>([^<]+)<\/version>/g)){
     await get(dir,name+'.jar',maven+'fabric-api/'+name+'/'+ver+'/'+name+'-'+ver+'.jar');extras.push(name+'.jar');
    }
   }
   await run(dir,'java',['-cp',root,'FabricDeps',...extras]);
  }
  if(y){
   for(const [file,out,from,cp] of [['client.jar','named.jar','official',[]],['modules.jar','api.jar','intermediary',[]]]){
    if(!fs.existsSync(dir+'/'+out)){
     await run(dir,'java',['-XX:ActiveProcessorCount=4','-Xmx640M','-cp',remap,'net.fabricmc.tinyremapper.Main',file,'new-'+out,'map.tiny',from,'named',...cp,'--ignoreConflicts']);
     fs.renameSync(dir+'/new-'+out,dir+'/'+out);
    }
   }
  }
  log(id,'OK',a);
 }
 async function work(){while(jobs.length){const v=jobs.shift();try{await job(v)}catch(e){log(v,'FAIL',e.message.slice(0,340))}}}
 await Promise.all([work(),work(),work()]);
}
prepare().catch(e=>{console.error(e);process.exitCode=1});
