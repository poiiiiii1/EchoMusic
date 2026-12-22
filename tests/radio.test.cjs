'use strict';
const test=require('node:test'),assert=require('node:assert/strict');
const {Radio,lrc,cdn}=require('../bridge/music.cjs');
const {service}=require('../bridge/server.cjs');
const {describe}=require('../bridge/membership.cjs');
test('Member badge is derived from the user profile and active package, with an unknown state',()=>{
  assert.equal(describe({nickname:'测试',vipType:11},null).tier,'VIP');
  assert.equal(describe({}, {superVipPackage:{expireTime:200}},100).tier,'SVIP');
  assert.equal(describe({vipType:0},{associator:{expireTime:200}},400).tier,'普通用户');
  assert.equal(describe(null,null).tier,'会员状态待确认');
});
const cfg={maxQueue:21,cooldown:1,perPlayer:1,maxMinutes:10,url:'http://127.0.0.1:17863'};
const api={
 song_detail:async({ids})=>({body:{songs:[{id:ids,name:'曲 '+ids,dt:10000,ar:[{name:'测试'}]}]}}),
 lyric:async()=>({body:{lrc:{lyric:'[00:02.00]测试'}}}),
 song_url:async({id})=>({body:{data:[{id,code:200,url:'http://m1.music.126.net/test',freeTrialInfo:id==='3'?{}:null}]}})
};
test('Fabric listeners share a clock, with independent playback responses and no web dependency',async t=>{
 const app=service(api,cfg,()=>{});
 t.after(()=>app.close());
 const request=(user,op,opts={})=>app.game({user,op:'native',payload:{op,...opts}});
 for(const user of ['ava','bob'])await app.game({op:'join',user,name:user});
 await request('ava','add',{id:'1'});
 const a=await request('ava','state'),b=await request('bob','state');
 assert.equal(a.track.id,b.track.id);assert.ok(Math.abs(a.position-b.position)<300);
 assert.equal(a.logged,false);assert.equal(b.logged,false);
 assert.ok((await request('bob','stream',{serial:b.serial})).url);
 await request('ava','pause',{id:'1'});
 assert.equal((await request('bob','state')).paused,true);
 await request('ava','pause',{id:'1'});
 assert.equal((await request('bob','state')).paused,false);
 await app.game({op:'quit',user:'bob'});
 await assert.rejects(request('bob','state'),/进入游戏/);
});
test('Personal playback leaves the shared queue and clock alone and returns actual bitrate',async t=>{
 const calls=[];
 const app=service({...api,song_url:async({id,br})=>{
   calls.push({id,br});
   const reply=await api.song_url({id});
   reply.body.data[0].br=Math.min(br,192000);
   reply.body.data[0].type='mp3';
   return reply;
 }},cfg,()=>{});
 t.after(()=>app.close());
 const request=(user,op,payload={})=>app.game({user,op:'native',payload:{op,...payload}});
 for(const user of ['a','b'])await app.game({op:'join',user,name:user});
 await request('a','add',{id:'1'});
 await request('a','pause',{id:'1'});
 const before=await request('b','state');
 const personal=await request('a','solo',{id:'2',br:320000});
 assert.equal(personal.track.id,'2');
 assert.equal(personal.br,192000);
 assert.equal(personal.lines[0].text,'测试');
 assert.deepEqual(await request('a','solo',{id:'2',br:320000}),personal);
 assert.deepEqual(await request('b','state'),before);
 assert.ok(!JSON.stringify(before).includes('music.126.net'));
 assert.equal((await request('a','stream',{serial:before.serial,br:128000})).br,128000);
 await assert.rejects(request('b','solo',{id:'3',br:192000}),/会员/);
 await assert.rejects(request('b','solo',{id:'2',br:1}),/无效/);
 assert.deepEqual(calls,[{id:'2',br:320000},{id:'1',br:128000},{id:'3',br:192000}]);
});
test('LRC • seconds, offsets, repeated and unordered lines',()=>{
 assert.deepEqual(lrc('[offset:100]\n[00:04.02][00:01.4]A\n[00:03:123]B\n[00:03:123]B'),[{at:1300,text:'A'},{at:3023,text:'B'},{at:3920,text:'A'}]);
 assert.equal(lrc('no lyric').length,0);
});
test('Queue • permissions, clock, pause, votes, limits, auto advance',async()=>{
 let clock=0;
 const r=new Radio(api,cfg,()=>{},()=>clock);
 for(const id of ['a','b','c'])r.join(id,id,false);
 const [a,b,c]=Array.from(r.players.values());
 await r.add(a,1);
 assert.throws(()=>r.action(b,'pause',1),/管理员/);
 await assert.rejects(r.add(b,1),/已经/);
 clock=2200;r.action(a,'pause',1);
 await r.add(b,2);await assert.rejects(r.add(b,3),/请等/);
 clock=20800;r.tick();assert.equal(r.elapsed(),2200);
 await assert.rejects(r.add(b,3),/上限/);
 assert.throws(()=>r.action(a,'remove',2),/只能/);
 r.action(a,'pause',1);
 clock+=1500;r.tick();assert.equal(r.elapsed(),3700);
 r.action(c,'skip',1);r.action(c,'skip',1);assert.equal(r.current.id,'1');
 r.action(b,'skip',1);assert.equal(r.current.id,'2');
 await r.add(a,3);clock+=10100;r.tick();assert.equal(r.current.id,'3');
 clock+=10100;r.tick();assert.equal(r.current,null);
});
test('A late lyric cannot replace a newer track',async()=>{
 let release;
 const radio=new Radio({...api,lyric:({id})=>id==='1'?new Promise(resolve=>release=resolve):api.lyric()},cfg,()=>{});
 radio.join('a','a',false);radio.join('b','b',false);
 await radio.add(radio.player('a'),1);await radio.add(radio.player('b'),2);radio.next();
 release({body:{lrc:{lyric:'[00:09]wrong'}}});
 await new Promise(r=>setImmediate(r));
 assert.equal(radio.lines[0].text,'测试');
});
test('Public media only uses the provider CDN',()=>{
 assert.equal(cdn('http://m1.music.126.net/x'),'https://m1.music.126.net/x');
 assert.equal(cdn('https://example.com/x'),'');assert.equal(cdn('ftp://a.music.126.net/a'),'');
});
test('Browser • tickets are single-use, no preview, no audio in state, quits invalidate access',async t=>{
 const s=service(api,cfg,()=>{});
 await new Promise(resolve=>s.server.listen(0,'127.0.0.1',resolve));t.after(()=>s.close());
 async function post(op,data={},key=''){
  const res=await fetch('http://127.0.0.1:'+s.server.address().port+'/api',{method:'POST',body:JSON.stringify({op,...data}),headers:{Origin:cfg.url,'Content-Type':'application/json',Authorization:'Bearer '+key}});
  return res.json();
 }
 await s.game({op:'join',user:'a',name:'test'});
 const ticket=(await s.game({op:'ticket',user:'a'})).link.split('#')[1];
 const {key}=await post('open',{ticket});
 assert.ok(key);assert.match((await post('open',{ticket})).error,/过期/);
 await post('add',{id:3},key);
 const state=await post('state',{},key);assert.equal(state.track.id,'3');assert.ok(!JSON.stringify(state).includes('126.net'));
 assert.match((await post('stream',{serial:state.serial},key)).error,/会员/);
 await s.game({op:'quit',user:'a'});
 assert.match((await post('state',{},key)).error,/结束/);
});
