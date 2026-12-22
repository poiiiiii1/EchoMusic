'use strict';
const fs=require('node:fs'),path=require('node:path');
const dir=path.resolve(__dirname,'../build/lab');
const control=path.join(dir,'console.txt');
fs.writeFileSync(control,'');
const java=path.join(process.env.USERPROFILE,'.jdks/ms-21.0.12.1/bin/java.exe');
const log=fs.openSync(path.join(dir,'lab.log'),'w');
const p=require('node:child_process').spawn(java,['-Xms512M','-Xmx2G','-Dfile.encoding=UTF-8','-jar','server.jar','--nogui'],{cwd:dir,windowsHide:true,stdio:['pipe',log,log]});
let n=0;
const interval=setInterval(()=>{
 const commands=fs.readFileSync(control,'utf8');
 if(commands.length>n){p.stdin.write(commands.slice(n));n=commands.length}
},400);
const safety=setTimeout(()=>p.stdin.write('stop\n'),25*60*1000);
p.on('close',code=>{clearInterval(interval);clearTimeout(safety);fs.closeSync(log);process.exitCode=code});
