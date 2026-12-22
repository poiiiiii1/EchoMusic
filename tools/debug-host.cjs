'use strict';
// Local test launch with a graceful stop switch. No remote console or extra network ports.
const fs=require('node:fs'),path=require('node:path'),{spawn}=require('node:child_process');
const root=path.resolve(__dirname,'../..');
const signal=path.join(__dirname,'stop-local.flag');
const java=path.join(process.env.USERPROFILE,'.jdks/ms-21.0.12.1/bin/java.exe');
const run=fs.readFileSync(path.join(root,'run.bat'),'utf8').split(/\r?\n/).find(s=>s.startsWith('"%JAVA%" -Xms'));
if(!run)throw Error('Missing local Java startup line');
const args=run.trim().split(/\s+/).slice(1).filter(v=>v!=='-XX:+AlwaysPreTouch').map(v=>v.startsWith('-Xms')?'-Xms512M':v);
args.push('--host','127.0.0.1');
if(fs.existsSync(signal))fs.unlinkSync(signal);
const fd=fs.openSync(path.join(__dirname,'debug-host.log'),'w');
const server=spawn(java,args,{cwd:root,windowsHide:true,stdio:['pipe',fd,fd]});
let timer=setInterval(()=>{
  if(fs.existsSync(signal)){
    fs.unlinkSync(signal);clearInterval(timer);server.stdin.write('stop\n');
  }
},700);
server.on('close',code=>{clearInterval(timer);fs.closeSync(fd);process.exitCode=code});
