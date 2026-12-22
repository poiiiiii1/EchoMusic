'use strict';
const minecraft=require('mineflayer'),{setTimeout:wait}=require('node:timers/promises');
const bot=minecraft.createBot({host:'127.0.0.1',port:25565,version:'1.21.1',username:'EchoTester',auth:'offline'});
let login=false,pack=false,online=false;
bot.on('resourcePack',()=>{pack=true;bot.acceptResourcePack()});
bot.on('message',m=>{
 const str=m.toString();
 if(str.includes('服务在线'))online=true;
 if(JSON.stringify(m.json).includes('127.0.0.1:17863/#login/'))login=true;
});
bot.on('kicked',()=>console.log('Disconnected'));
const deadline=setTimeout(()=>process.exit(2),30000);
bot.once('spawn',async()=>{
 try{
  await wait(3500);bot.chat('/music status');await wait(650);
  bot.chat('/music');await wait(1200);
  const w=bot.currentWindow,buttons=w?.slots.slice(0,54).filter(Boolean).length;
  if(w&&buttons===54){await bot.clickWindow(37,0,0);await wait(1100)}
  console.log(JSON.stringify({pack,online,buttons,login,loaded:!!w?.title?.text?.includes('\ue01b')}));
  if(!(pack&&online&&buttons===54&&login))process.exitCode=1;
 } finally {bot.quit();clearTimeout(deadline)}
});
