'use strict';
const minecraft=require('mineflayer'),{setTimeout:wait}=require('node:timers/promises');
const bot=minecraft.createBot({host:'127.0.0.1',port:25565,version:'1.21.1',username:'EchoTester',auth:'offline'});
let pack=false,online=false;
bot.on('resourcePack',()=>{pack=true;bot.acceptResourcePack()});
bot.on('message',m=>{
 const str=m.toString();
 if(str.includes('已连接')||str.includes('Connected'))online=true;
});
bot.on('kicked',()=>console.log('Disconnected'));
const deadline=setTimeout(()=>process.exit(2),30000);
bot.once('spawn',async()=>{
 try{
  await wait(3500);bot.chat('/music status');await wait(650);
  bot.chat('/music');await wait(1200);
  const w=bot.currentWindow,buttons=w?.slots.slice(0,54).filter(Boolean).length;
  const nativeMenu=w?.slots[4]?.name==='compass'&&w?.slots[10]?.name==='jukebox';
  console.log(JSON.stringify({pack,online,buttons,nativeMenu}));
  if(pack||!online||buttons!==10||!nativeMenu)process.exitCode=1;
 } finally {bot.quit();clearTimeout(deadline)}
});
