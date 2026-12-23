'use strict';
// Only for an isolated local Paper test world. No personal game or music account is used.
const mineflayer=require('mineflayer'),assert=require('node:assert/strict');
const {setTimeout:wait}=require('node:timers/promises');
const bot=mineflayer.createBot({host:'127.0.0.1',port:25576,version:'1.21.1',username:'EchoTester',auth:'offline'});
let actionBars=0,progressBars=0;
bot.on('kicked',reason=>console.log('kicked',String(reason).slice(0,120)));
bot.on('error',e=>console.error(e.message));
bot._client.on('action_bar',packet=>{if(packet.text)actionBars++});
bot.on('actionBar',()=>actionBars++);
bot.on('bossBarCreated',()=>progressBars++);
bot.on('message',m=>{
 const txt=m.toString();if(txt.includes('回声')&&!txt.includes('http'))console.log(txt.slice(0,100));
});
async function until(check,label,ticks=140) {
 for(let n=0;n<ticks;n++){if(check())return;await wait(100)}
 throw Error('Timed out: '+label);
}
const limit=setTimeout(()=>process.exit(2),100000);
async function run(){
 await wait(2800);
 bot.chat('/music status');await wait(450);
 bot.chat('/music');await until(()=>bot.currentWindow?.slots?.[4],'main menu');
 let w=bot.currentWindow;
 console.log('Menu:',JSON.stringify(w.title).slice(0,190),'buttons:',w.slots.slice(0,54).filter(Boolean).length);
 assert.equal(w.slots[4].name,'compass','native search icon');
 await bot.clickWindow(4,0,0);
 await until(()=>!bot.currentWindow,'prompt');
 await wait(500);bot.chat('所念皆星河');
 await until(()=>bot.currentWindow?.slots?.[10],'search results');
 console.log('Results:',bot.currentWindow.slots.slice(0,54).filter(Boolean).length);
 await bot.clickWindow(10,0,0);await wait(700);
 bot.chat('/music lyrics full');await wait(1200);
 assert.ok(actionBars>0 && progressBars>0,'HUD');
}
bot.once('spawn',()=>run().catch(e=>{console.error(e.message);process.exitCode=1}).finally(async()=>{
 bot.quit();clearTimeout(limit);
}));
