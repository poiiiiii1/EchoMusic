'use strict';
// Only for an isolated local Paper test world. No personal game or music account is used.
const mineflayer=require('mineflayer'),{chromium}=require('playwright-core'),assert=require('node:assert/strict');
const {setTimeout:wait}=require('node:timers/promises');
const bot=mineflayer.createBot({host:'127.0.0.1',port:25576,version:'1.21.1',username:'EchoTester',auth:'offline'});
let browser,link,actionBars=0,progressBars=0;
bot.on('resourcePack',()=>{bot.acceptResourcePack();console.log('ItemsAdder resource pack request received')});
bot.on('kicked',reason=>console.log('kicked',String(reason).slice(0,120)));
bot.on('error',e=>console.error(e.message));
bot._client.on('action_bar',packet=>{if(packet.text)actionBars++});
bot.on('actionBar',()=>actionBars++);
bot.on('bossBarCreated',()=>progressBars++);
bot.on('message',m=>{
 const url=JSON.stringify(m.json).match(/http:\/\/127\.0\.0\.1:17863\/#(?:login\/)?[\w-]{43}/);
 if(url)link=url[0];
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
 assert.equal(w.slots[4].name,'paper','ItemsAdder menu expected');
 await bot.clickWindow(4,0,0);
 await until(()=>!bot.currentWindow,'prompt');
 await wait(500);bot.chat('所念皆星河');
 await until(()=>bot.currentWindow?.slots?.[10],'search results');
 console.log('Results:',bot.currentWindow.slots.slice(0,54).filter(Boolean).length);
 await bot.clickWindow(10,0,0);await wait(700);
 bot.chat('/music lyrics full');await wait(1200);
 bot.chat('/music listen');await until(()=>!!link,'web ticket');
 console.log('Private link delivered');
 browser=await chromium.launch({channel:'msedge',headless:true,args:['--mute-audio']});
 const page=await browser.newPage({viewport:{width:1376,height:900}});
 page.on('pageerror',e=>console.log('browser:',e.message.slice(0,100)));
 await page.goto(link);
 await page.getByText('全服同步').waitFor({timeout:8000});
 await page.locator('#listen').click();
 await wait(4300);
 const check=()=>page.locator('audio').evaluate(a=>({seconds:a.currentTime,ready:a.readyState,paused:a.paused,code:a.error?.code}));
 const sound=await check();
 console.log('audio:',sound,await page.locator('#hint').innerText(),'actionBars:',actionBars,'bossBars:',progressBars);
 await page.screenshot({path:'build/listen.png',fullPage:true});
 await page.locator('#find').click();await page.locator('#kw').fill('夏夜晚风');
 await page.locator('#query button').click();
 await page.locator('#results .row').first().waitFor({timeout:15000});
 await page.locator('#results .row button').first().click();
 await wait(1800);console.log('Queue after browser request:',await page.locator('#num').innerText());
 await page.locator('#account').click();await page.locator('#code img').waitFor({timeout:14000});
 await wait(3300);console.log('QR state:',await page.locator('#note').innerText());
 await page.locator('#auth .close').click();
 bot.chat('/music pause');await wait(2200);console.log('pause received:',(await check()).paused);
 bot.chat('/music pause');await wait(2200);console.log('resumed:',!(await check()).paused);
 await page.setViewportSize({width:390,height:844});await wait(800);await page.screenshot({path:'build/mobile.png',fullPage:true});
 bot.chat('/music skip');await wait(2500);console.log('Next track:',await page.locator('#name').innerText());
 await page.screenshot({path:'build/next.png',fullPage:true});
 bot.chat('/music skip');await wait(500);
 assert.ok(sound.seconds>0&&!sound.paused&&!sound.code,'audio playback');
 assert.ok(actionBars>0 && progressBars>0,'HUD');
}
bot.once('spawn',()=>run().catch(e=>{console.error(e.message);process.exitCode=1}).finally(async()=>{
 await browser?.close();bot.quit();clearTimeout(limit);
}));
