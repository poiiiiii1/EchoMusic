'use strict';
const test=require('node:test'),assert=require('node:assert/strict');
const {Radio,lrc,cdn}=require('../bridge/music.cjs');
const {service}=require('../bridge/server.cjs');
const {describe,membership}=require('../bridge/membership.cjs');
const {artwork}=require('../bridge/artwork.cjs');
const {accountStore}=require('../bridge/accounts.cjs');
const fs=require('node:fs'),os=require('node:os'),path=require('node:path');
test('Member badge is derived from the user profile and active package, with an unknown state',()=>{
  assert.equal(describe({nickname:'测试',vipType:11},null).tier,'VIP');
  assert.equal(describe({}, {superVipPackage:{expireTime:200}},100).tier,'SVIP');
  assert.equal(describe({vipType:0},{associator:{expireTime:200}},400).tier,'普通用户');
  assert.equal(describe(null,null).tier,'会员状态待确认');
 assert.equal(describe({vipType:11},{redplus:{rights:true}}).tier,'SVIP');
 assert.equal(describe({vipType:11},{redplus:{expireTime:500,rights:true}},600).tier,'VIP');
});
test('Membership uses the signed-in account identifier when the first reply omits SVIP rights',async()=>{
 const s={cookie:'test-session',epoch:3};
 const result=await membership({
    user_account:async()=>({body:{profile:{userId:321,nickname:'测试',vipType:11}}}),
    vip_info_v2:async({uid})=>({body:{data:uid==='321'?{redplus:{rights:true}}:{associator:{rights:true}}}}),
    vip_info:async()=>({body:{data:{associator:{rights:true}}}})
 },s);
 assert.equal(result.tier,'SVIP');
 assert.equal(result.nick,'测试');
});
const cfg={maxQueue:21,cooldown:1,perPlayer:1,maxMinutes:10};
const api={
 song_detail:async({ids})=>({body:{songs:[{id:ids,name:'曲 '+ids,dt:10000,ar:[{name:'测试'}]}]}}),
 lyric:async()=>({body:{lrc:{lyric:'[00:02.00]测试'}}}),
 song_url:async({id})=>({body:{data:[{id,code:200,url:'http://m1.music.126.net/test',freeTrialInfo:id==='3'?{}:null}]}})
};
function accountsDirectory(t) {
 const parent=fs.realpathSync(os.tmpdir());
 const directory=fs.mkdtempSync(path.join(parent,'echomusic-accounts-'));
 t.after(()=>{if(path.dirname(directory)===parent)fs.rmSync(directory,{recursive:true,force:true});});
 return directory;
}
test('Saved QR authorization survives a new service, respects the trusted UUID and is removed on logout',async t=>{
 const directory=accountsDirectory(t);
 const provider={...api,
   login_qr_key:async()=>({body:{data:{unikey:'fake-test-key'}}}),
   login_qr_create:async()=>({body:{data:{qrimg:'data:image/png;base64,AA=='}}}),
   login_qr_check:async()=>({body:{code:803},cookie:['MUSIC_U=fake-test-credential; Path=/']}),
   user_account:async()=>({body:{code:200,profile:{userId:321,nickname:'测试',vipType:0}}}),
   vip_info_v2:async()=>({body:{data:{redplus:null}}})
 };
 const a='7dad38a1-c310-478a-a2ee-4cbe8f34dfac',b='47cdaf5d-45e4-4c33-b642-deabe5f481d7';
 const configuration={...cfg,accountsDirectory:directory};
 const authenticated=(app,user,remember=true)=>app.game({op:'join',user,name:'测试',remember});
 const request=(app,user,op)=>app.game({op:'native',user,payload:{op}});
 const first=service(provider,configuration,()=>{});t.after(()=>first.close());
 await authenticated(first,a);
 await request(first,a,'qr');
 await first.game({op:'native',user:a,payload:{op:'remember',enabled:true}});
 const accepted=await request(first,a,'check');
 assert.equal(accepted.savedLogin,true);
 const record=fs.readFileSync(path.join(directory,a+'.session'),'utf8');
 assert.ok(!record.includes('fake-test-credential'));
 first.close();
 const second=service(provider,configuration,()=>{});t.after(()=>second.close());
 await authenticated(second,b);
 assert.equal((await request(second,b,'state')).logged,false);
 await authenticated(second,a,false);
 const unverified=await request(second,a,'state');
 assert.equal(unverified.logged,false);assert.equal(unverified.rememberLogin,false);
 await authenticated(second,a);
 const restored=await request(second,a,'state');
 assert.equal(restored.logged,true);assert.equal(restored.savedLogin,true);
 assert.ok(!JSON.stringify(restored).includes('fake-test-credential'));
 await request(second,a,'logout');
 await second.game({op:'quit',user:a});
 await authenticated(second,a);
 assert.equal((await request(second,a,'state')).logged,false);
 assert.equal(fs.existsSync(path.join(directory,a+'.session')),false);
});
test('Remembering is opt-in, can change during scan and after login without logging out',async t=>{
 const directory=accountsDirectory(t),user='7dad38a1-c310-478a-a2ee-4cbe8f34dfac';
 let confirm;
 const app=service({...api,
   login_qr_key:async()=>({body:{data:{unikey:'test'}}}),
   login_qr_create:async()=>({body:{data:{qrimg:'data:image/png;base64,AA=='}}}),
   login_qr_check:()=>new Promise(resolve=>{confirm=()=>resolve({body:{code:803},cookie:['MUSIC_U=fake-test; Path=/']})}),
   user_account:async()=>({body:{code:200,profile:{userId:10}}})
 },{...cfg,accountsDirectory:directory},()=>{});
 t.after(()=>app.close());
 const join=remember=>app.game({op:'join',user,name:'本地测试',remember});
 const req=(op,enabled)=>app.game({op:'native',user,payload:{op,enabled}});
 const stored=()=>fs.existsSync(path.join(directory,user+'.session'));
 await join(true);
 assert.equal((await req('state')).rememberEnabled,false);
 await req('qr');
 await req('remember',true);
 const check=req('check');
 await req('remember',false);
 confirm();
 assert.equal((await check).savedLogin,false);
 assert.equal(stored(),false);
 assert.equal((await req('state')).logged,true);
 await assert.rejects(req('remember','false'));
 assert.equal((await req('remember',true)).savedLogin,true);
 assert.equal(stored(),true);
 await join(true);
 assert.equal((await req('state')).rememberEnabled,true);
 assert.equal((await req('remember',false)).savedLogin,false);
 assert.equal(stored(),false);
 assert.equal((await req('state')).logged,true);
 await join(true);
 assert.equal((await req('state')).logged,false);
 await join(false);
 await assert.rejects(req('remember',true));
 assert.equal(stored(),false);
});
test('An expired provider login is discarded after restoration and ciphertext is tied to its UUID',async t=>{
 const directory=accountsDirectory(t);
 const id='7dad38a1-c310-478a-a2ee-4cbe8f34dfac',other='47cdaf5d-45e4-4c33-b642-deabe5f481d7';
 const store=accountStore(directory,()=>{}),record=path.join(directory,id+'.session');
 assert.equal(store.save(id,'MUSIC_U=mock-expired'),true);
 fs.copyFileSync(record,path.join(directory,other+'.session'));
 assert.equal(store.read(other),null);
 const app=service({...api,user_account:async()=>({body:{code:301}})},{...cfg,accountsDirectory:directory},()=>{});
 t.after(()=>app.close());
 await app.game({op:'join',user:id,name:'测试',remember:true});
 const req=()=>app.game({op:'native',user:id,payload:{op:'state'}});
 await req();
 await new Promise(resolve=>setImmediate(resolve));
 assert.equal((await req()).logged,false);
 assert.equal(fs.existsSync(record),false);
});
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
test('Recommended playlists can be opened and comments come from the current public track',async t=>{
 const app=service({...api,
   personalized:async()=>({body:{result:[{id:52,name:'推荐',trackCount:12}]}}),
   playlist_track_all:async({id,cookie})=>{
     assert.equal(id,'52');assert.equal(cookie,undefined);
     return {body:{songs:[{id:81,name:'标题',dt:20000}]}};
   },
   comment_music:async({id,offset,cookie})=>{
     assert.equal(id,'81');assert.equal(offset,0);assert.equal(cookie,undefined);
     return {body:{code:200,total:1,hotComments:[{content:'测试评论',user:{nickname:'评论者'},likedCount:3}]}};
   }
 },cfg,()=>{});
 t.after(()=>app.close());
 const user='a';
 const req=(op,payload={})=>app.game({user,op:'native',payload:{op,...payload}});
 await app.game({op:'join',user,name:'听众'});
 assert.equal((await req('recommend')).playlists[0].id,'52');
 assert.equal((await req('playlistTracks',{id:'52'})).songs[0].id,'81');
 const reply=await req('comments',{id:'81',sort:'hot'});
 assert.equal(reply.comments[0].text,'测试评论');assert.equal(reply.comments[0].likes,3);
});
test('Artwork relay accepts the provider CDN, caches images and rejects an unrelated address',async()=>{
 let calls=0;
 const bytes=Buffer.from([255,216,255,217]);
 const relay=artwork(async url=>{
   calls++;
   assert.equal(url.protocol,'https:');
   assert.equal(url.hostname,'p3.music.126.net');
   assert.equal(url.searchParams.get('param'),'160y160');
   return new Response(bytes,{headers:{'content-type':'image/jpeg'}});
 });
 const path='https://p3.music.126.net/sample.jpg';
 assert.deepEqual(Buffer.from(await relay.load(path,160),'base64'),bytes);
 await relay.load(path,160);
 assert.equal(calls,1);
 await assert.rejects(relay.load('https://example.com/sample.jpg',160),/封面/);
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
test('Playlist search, suggestions and account playlists stay within the requesting session',async t=>{
 const songPayload={id:41,name:'测试',dt:180000,ar:[{name:'歌手'}]};
 const playlist={id:601,name:'公开歌单',trackCount:22};
 const privateList={id:833,name:'私人歌单',trackCount:1,privacy:10};
 const app=service({...api,
   cloudsearch:async({type})=>{
     assert.equal(type,1000);
     return {body:{result:{playlists:[playlist,privateList],playlistCount:22}}};
   },
   search_suggest:async()=>({body:{result:{allMatch:[{keyword:'古典'},{keyword:'古典'},{keyword:'古典钢琴'}]}}}),
   playlist_track_all:async options=>{
     assert.equal(options.id==='833',Boolean(options.cookie));
     return {body:{songs:[songPayload]}};
   },
   login_qr_key:async()=>({body:{data:{unikey:'test'}}}),
   login_qr_create:async()=>({body:{data:{qrimg:'data:image/png;base64,AA=='}}}),
   login_qr_check:async()=>({body:{code:803},cookie:['MUSIC_U=test-session; Path=/']}),
   user_account:async()=>({body:{profile:{userId:101,nickname:'测试',vipType:11}}}),
   vip_info_v2:async()=>({body:{data:{isSVip:true}}}),
   user_playlist:async({uid,cookie})=>{
     assert.equal(uid,'101');assert.match(cookie,/test-session/);
     return {body:{playlist:[privateList],more:false}};
   }
 },cfg,()=>{});
 t.after(()=>app.close());
 const req=(user,op,payload={})=>app.game({user,op:'native',payload:{op,...payload}});
 for(const user of ['a','b'])await app.game({op:'join',user,name:user});
 const result=await req('a','playlistSearch',{q:'古典',offset:0});
 assert.deepEqual(result.playlists.map(p=>p.id),['601']);assert.equal(result.more,true);
 assert.deepEqual((await req('a','suggest',{q:'古'})).keywords,['古典','古典钢琴']);
 assert.equal((await req('a','playlistTracks',{id:'601',offset:20})).more,false);
 await assert.rejects(req('b','playlistTracks',{id:'601'}),/请先/);
 await assert.rejects(req('a','library'),/扫码/);
 await req('b','qr');await req('b','check');
 assert.equal((await req('b','library')).playlists[0].id,'833');
 assert.equal((await req('b','playlistTracks',{id:'833'})).songs[0].id,'41');
 assert.ok(!JSON.stringify(await req('a','state')).includes('私人歌单'));
 await req('b','logout');
 await assert.rejects(req('b','library'),/扫码/);
});
test('Lossless requests carry the chosen level and translations remain an independent timeline',async t=>{
 const app=service({...api,
   lyric:async()=>({body:{lrc:{lyric:'[00:02.00]Original'},tlyric:{lyric:'[00:02.20]译文'}}}),
   song_url_v1:async({id,level})=>{
     assert.equal(level,'lossless');
     return {body:{data:[{id,code:200,url:'https://m1.music.126.net/test',type:'flac',level,br:880000}]}};
   }
 },cfg,()=>{});
 t.after(()=>app.close());
 const req=(op,payload={})=>app.game({user:'a',op:'native',payload:{op,...payload}});
 await app.game({op:'join',user:'a',name:'点歌人'});
 await req('add',{id:'1'});
 const state=await req('state');
 assert.equal(state.track.by,'点歌人');
 assert.equal(state.lines[0].at,2000);
 assert.equal(state.translated[0].at,2200);
 const source=await req('stream',{serial:state.serial,level:'lossless'});
 assert.equal(source.level,'lossless');assert.equal(source.format,'flac');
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
test('Only connected game players may request a full stream',async t=>{
  const s=service(api,cfg,()=>{});t.after(()=>s.close());
  assert.equal(s.server,undefined);
  const req=(op,args={})=>s.game({op:'native',user:'a',payload:{op,...args}});
  await s.game({op:'join',user:'a',name:'test'});
  await req('add',{id:3});
  const state=await req('state');assert.equal(state.track.id,'3');assert.ok(!JSON.stringify(state).includes('126.net'));
  await assert.rejects(req('stream',{serial:state.serial}),/会员/);
  await s.game({op:'quit',user:'a'});await assert.rejects(req('state'),/进入游戏/);
});

test('Master uses the exact level, accepts large FLAC and reports the returned level separately',async t=>{
 const app=service({...api,song_url_v1:async({id,level,crypto})=>{
   assert.equal(level,'jymaster');assert.equal(crypto,'weapi');
   return {body:{data:[{id,code:'200',url:'https://m1.music.126.net/music.flac',level:'hires',size:207000000}]}};
 }},cfg,()=>{});
 t.after(()=>app.close());
 await app.game({op:'join',user:'p',name:'tester'});
 const r=await app.game({user:'p',op:'native',payload:{op:'solo',level:'jymaster',id:'1'}});
 assert.equal(r.requestedLevel,'jymaster');assert.equal(r.level,'hires');assert.equal(r.format,'flac');
});
test('Discover separates account data, radio listings and licensed track ids',async t=>{
 const app=service({...api,toplist:async()=>({body:{list:[{id:1,name:'榜单'}]}}),
   dj_hot:async()=>({body:{djRadios:[{id:12,name:'Radio',programCount:1}]}}),
   dj_program:async()=>({body:{programs:[{name:'节目',mainSong:{id:102},duration:5000000}]}})
 },cfg,()=>{});
 t.after(()=>app.close());
 await app.game({op:'join',user:'p',name:'tester'});
 const req=(op,payload={})=>app.game({user:'p',op:'native',payload:{op,...payload}});
 await assert.rejects(req('explore',{kind:'daily'}),/扫码/);
 await assert.rejects(req('likeSong',{id:'1'}),/扫码/);
 assert.equal((await req('explore',{kind:'ranks'})).playlists[0].name,'榜单');
 await assert.rejects(req('radioTracks',{id:'12'}),/电台/);
 assert.equal((await req('explore',{kind:'radio'})).playlists[0].count,1);
 assert.equal((await req('radioTracks',{id:'12'})).songs[0].id,'102');
 await assert.rejects(req('add',{id:'102'}),/分钟/);
 assert.equal((await req('solo',{id:'102'})).track.name,'节目');
});
test('YRC keeps token positions and falls back to original lines',()=>{
 const {readLyrics}=require('../bridge/music.cjs');
 const body={yrc:{lyric:'[510,800](510,300,0)你(810,500,0)好'},lrc:{lyric:'[00:01]Hello'}};
 assert.deepEqual(readLyrics(body).lines,[{at:510,text:'你好',words:[510,300,1,810,500,2]}]);
 delete body.yrc;assert.equal(readLyrics(body).lines[0].text,'Hello');
});

test('Account feeds, likes, subscriptions and master streams use only the active session',async t=>{
 const cookie='MUSIC_U=fake-test-credential';
 const track={id:827,name:'test',dt:90000,ar:[{name:'tester'}]};
 const granted=fn=>async opts=>{assert.equal(opts.cookie,cookie);return {body:{code:200,...fn(opts)}}};
 const provider={...api,
   login_qr_key:async()=>({body:{data:{unikey:'fake-test-key'}}}),
   login_qr_create:async()=>({body:{data:{qrimg:'data:image/png;base64,AA=='}}}),
   login_qr_check:async()=>({body:{code:803},cookie:[cookie+'; Path=/']}),
   user_account:granted(()=>({profile:{userId:321,nickname:'测试'}})),
   recommend_songs:granted(()=>({data:{dailySongs:[track]}})),
   personal_fm:granted(()=>({data:[track]})),
   likelist:granted(()=>({ids:[827]})),
   record_recent_song:granted(()=>({data:{list:[{data:track}]}})),
   dj_sublist:granted(()=>({djRadios:[{id:777,name:'播客'}]})),
   like:granted(o=>{assert.equal(o.like,'true');assert.equal(o.id,'827');return {}}),
   dj_sub:granted(o=>{assert.equal(o.rid,'777');assert.equal(o.t,2);return {}}),
   song_url_v1:granted(({level,id})=>{
     assert.equal(level,'jymaster');
     return {data:[{id,code:200,level,url:'https://m1.music.126.net/music.flac',type:'flac',br:5400000}]};
   })
 };
 const app=service(provider,cfg,()=>{});t.after(()=>app.close());
 await app.game({op:'join',user:'p',name:'tester'});
 const req=(op,payload={})=>app.game({user:'p',op:'native',payload:{op,...payload}});
 await req('qr');await req('check');
 for(const kind of ['daily','fm','recent','liked'])assert.equal((await req('explore',{kind})).songs[0].id,'827');
 assert.equal((await req('explore',{kind:'subscriptions'})).playlists[0].station,true);
 await req('uncollect',{kind:'radio',id:'777'});await req('likeSong',{id:'827'});
 const media=await req('solo',{level:'jymaster',id:'827'});
 assert.equal(media.level,'jymaster');assert.equal(media.br,5400000);
 await req('logout');await assert.rejects(req('likeSong',{id:'827'}),/扫码/);
});
test('Rank quotas count the current song, persist over reconnects and reset by local date',async t=>{
  const usageFile=path.join(accountsDirectory(t),'usage.json');
  let day=new Date(2026,0,1);
  const {ledger}=require('../bridge/ranks.cjs');
  const r=new Radio(api,{...cfg,perPlayer:3,cooldown:0},()=>{});
  r.ledger=ledger(usageFile,()=>day);
  for(const id of ['a','b','c','d'])r.join(id,id,id==='d');
  const [a,b,c,d]=r.players.values();b.rank='plus';c.rank='guest';
  for(const id of ['1','2','3'])await r.add(a,id);
  await assert.rejects(r.add(a,'4'),/上限/);
  await r.add(b,'4',true);assert.equal(r.queue[0].id,'4');
  assert.equal(ledger(usageFile,()=>day).remaining({...b}),0);
  await assert.rejects(r.add(b,'5',true),/次数/);
  await r.add(c,'6');assert.throws(()=>r.action(c,'skip','1'),/仅可/);
  assert.throws(()=>r.action(b,'move','2',1),/管理员/);
  r.action(d,'move','6',1);assert.equal(r.queue[0].id,'6');
  r.action(d,'remove','6');assert.equal(r.queue[0].id,'4');
  day=new Date(2026,0,2);assert.equal(r.ledger.remaining(b),1);
});
test('Only shared active playback appears in listeners',async t=>{
  const app=service(api,cfg,()=>{});t.after(()=>app.close());
  await app.game({op:'join',user:'a',name:'tester'});
  const req=(op,args={})=>app.game({op:'native',user:'a',payload:{op,...args}});
  await req('add',{id:'1'});
  assert.equal((await req('state',{playing:true})).listeners[0].name,'tester');
  assert.equal((await req('state',{playing:false})).listeners.length,0);
  await assert.rejects(req('move',{admin:true,id:'1',position:1}),/管理员/);
  assert.equal(describe({avatarUrl:'https://p1.music.126.net/img.jpg'}).avatar,'https://p1.music.126.net/img.jpg');
});
test('Playlist play-all spans more than one page and rotation yields to live requests',async t=>{
 const ids=Array.from({length:45},(_,i)=>({id:i+1}));
 const app=service({...api,toplist:async()=>({body:{list:[{id:601,name:'test'}]}}),
   playlist_detail:async()=>({body:{playlist:{trackIds:ids}}})},{...cfg,cooldown:0},()=>{});
 t.after(()=>app.close());
 await app.game({op:'join',user:'a',name:'test'});
 const req=(op,payload={},admin=false)=>app.game({user:'a',op:'native',admin,payload:{op,...payload}});
 await req('explore',{kind:'ranks'});
 assert.equal((await req('playlistIds',{id:'601'})).ids[44],'45');
 await assert.rejects(req('rotation',{id:'601',kind:'sequence'}),/管理员/);
 await req('rotation',{id:'601',kind:'sequence'},true);
 await new Promise(resolve=>setImmediate(resolve));
 assert.equal(app.radio.current.id,'1');
 await req('add',{id:'40'});
 app.radio.next();assert.equal(app.radio.current.id,'40');
 app.radio.next();await new Promise(resolve=>setImmediate(resolve));
 assert.equal(app.radio.current.id,'2');
 await req('clear',{},true);app.radio.tick();assert.equal(app.radio.current,null);
});
test('An asynchronous rotation lookup cannot preempt or replace a request',async()=>{
 let release;
 const radio=new Radio({...api,song_detail:({ids})=>ids==='8'?new Promise(r=>release=()=>r(api.song_detail({ids}))):api.song_detail({ids})},cfg,()=>{});
 radio.join('a','a',true);
 const p=radio.player('a');
 radio.rotate(p,['8'],'shuffle','test');await radio.add(p,'3');release();
 await new Promise(r=>setImmediate(r));
 assert.equal(radio.current.id,'3');assert.equal(radio.queue.length,0);
});

test('All named qualities use the level-aware player and report the returned source',async t=>{
 const app=service({...api,song_url_v1:async({id,level,crypto,immerseType})=>{
   assert.equal(crypto,'weapi');
   if(level==='sky')assert.equal(immerseType,'ste2');
   const type=level==='vivid'?'av3a':/^(standard|higher|exhigh)$/.test(level)?'mp3':'flac';
   return {body:{data:[{id,code:200,url:'https://m1.music.126.net/test',type,level:level==='dolby'?'jyeffect':level}]}};
 }},cfg,()=>{});
 t.after(()=>app.close());
 for(const level of 'standard higher exhigh lossless hires jyeffect sky vivid dolby jymaster'.split(' ')){
   await app.game({op:'join',user:level,name:level});
   const media=await app.game({user:level,op:'native',payload:{op:'solo',id:'1',level}});
   assert.equal(media.level,level==='dolby'?'jyeffect':level);
   if(level==='vivid')assert.equal(media.format,'av3a');
 }
});

test('Retry only transient track lookups, never account actions or provider restrictions',async()=>{
 const {call}=require('../bridge/music.cjs');
 let n=0;
 const once=async()=>{if(!n++)throw {status:502};return {body:{code:200}}};
 assert.equal((await call({song_url_v1:once},'song_url_v1',{})).body.code,200);
 assert.equal(n,2);
 n=0;await assert.rejects(call({login_logout:once},'login_logout',{}));assert.equal(n,1);
 n=0;await assert.rejects(call({song_url_v1:async()=>{n++;throw {body:{code:-460}}}},'song_url_v1',{}));assert.equal(n,1);
});

test('Configured groups enforce quotas and only Paper can supply operation permissions',async t=>{
 const {rights,ledger}=require('../bridge/ranks.cjs');
 const groups={builder:{capacity:2,daily:1},unlimited:{capacity:5,daily:-1}};
 assert.deepEqual(rights({rank:'builder'},3,groups),{rank:'builder',capacity:2,daily:1});
 const usage=ledger(undefined,undefined,groups),player={id:'builder',rank:'builder'};
 assert.equal(usage.remaining(player),1);usage.spend(player);assert.equal(usage.remaining(player),0);
 assert.throws(()=>usage.spend(player),/次数/);
 const free={id:'free',rank:'unlimited'};
 usage.spend(free);assert.equal(usage.remaining(free),-1);
 const app=service(api,{...cfg,cooldown:0,groups},()=>{});t.after(()=>app.close());
 await app.game({user:'a',op:'join',name:'A',rank:'builder'});
 await assert.rejects(app.game({user:'a',op:'native',rank:'builder',permissions:{add:false},
   payload:{op:'add',id:'1',permissions:{add:true},admin:true}}),/权限组/);
 await app.game({user:'a',op:'add',rank:'builder',permissions:{add:true},id:'1'});
 await app.game({user:'a',op:'add',rank:'builder',permissions:{add:true},id:'2'});
 await assert.rejects(app.game({user:'a',op:'add',rank:'builder',permissions:{add:true},id:'4'}),/上限/);
 await assert.rejects(app.game({user:'a',op:'search',rank:'builder',permissions:{search:false},q:'test'}),/权限组/);
 const r=app.radio,p=r.player('a');
 p.permissions={clear:true,move:true};
 assert.equal(r.action(p,'move','2',1),'已调整顺序');
 assert.match(r.action(p,'clear','1'),/清空/);
});
