'use strict';
const http=require('node:http');
const fs=require('node:fs');
const path=require('node:path');
const {randomBytes}=require('node:crypto');
const {createInterface}=require('node:readline');
const {Radio,UserError,call,cdn,readLyrics,lyricsFor,clean,fail}=require('./music.cjs');
const {membership}=require('./membership.cjs');
const {playlists}=require('./playlists.cjs');
const {artwork}=require('./artwork.cjs');
const {accountStore,validCookie}=require('./accounts.cjs');
const token=()=>randomBytes(32).toString('base64url');
const message=e=>e instanceof UserError?e.message:'暂时无法完成操作，请稍后再试';
const file=(name)=>fs.readFileSync(path.join(__dirname,'web',name));
const qualities=new Set([128000,192000,320000]);
const levels=new Set(['standard','higher','exhigh','lossless','hires','jyeffect','sky','vivid','dolby','jymaster']);
const formats=new Set(['mp3','flac','wav','aac','m4a','mp4','ogg','opus','ec3','eac3','mha','mhm']);
const mp3Rates=new Map([['standard',128000],['higher',192000],['exhigh',320000]]);
function service(api,cfg,send) {
  const origin=new URL(cfg.url).origin;
  const radio=new Radio(api,cfg,state=>send({event:'state',state}));
  const browse=playlists(api,radio);
  const images=artwork();
  const accounts=accountStore(cfg.accountsDirectory,reason=>send({event:'warning',reason}));
  const tickets=new Map(), sessions=new Map(), playerSessions=new Map(), native=new Set();
  const timer=setInterval(()=>{
    radio.tick();
    const now=Date.now();
    for(const [key,t] of tickets) if(t.expires<now) tickets.delete(key);
    for(const [key,s] of sessions) if(now-s.active>30*60000||now-s.created>12*3600000) sessions.delete(key);
  },250);
  function forget(s) {
    s.epoch++;s.cookie=null;s.qr=null;s.media=null;s.personal=null;s.member=null;s.saved=false;
    browse.clear(s);
  }
  function revoke(id) {
    const s=playerSessions.get(id);
    if(s){forget(s);playerSessions.delete(id)}
    native.delete(id);
    for(const map of [sessions,tickets]) for(const [key,s] of map) if(s.id===id) map.delete(key);
  }
  async function confirmRemembered(s,p,cookie) {
    let body,expired=false;
    try{
      ({body}=await call(api,'user_account',{cookie,timestamp:Date.now()},5000));
      const data=body.data??body;
      const anonymous=Number(body.code)===200&&data.profile===null&&data.account===null;
      expired=[301,401].includes(Number(body.code))||anonymous;
    }catch(e){expired=e?.code==='AUTH_REQUIRED';}
    if(playerSessions.get(p.id)!==s||s.cookie!==cookie)return;
    if(expired){
      forget(s);s.rememberEnabled=false;
      accounts.remove(p.id);
      return;
    }
    if(body&&(body.profile||body.account||body.data?.profile||body.data?.account)){
      await membership(api,s,body);
    }
  }
  function connectedSession(p) {
    if(playerSessions.has(p.id))return playerSessions.get(p.id);
    const remember=Boolean(accounts&&p.remember);
    const cookie=remember?accounts.read(p.id):null;
    const s={id:p.id,epoch:0,cookie,remember,rememberEnabled:Boolean(cookie),saved:Boolean(cookie)};
    playerSessions.set(p.id,s);
    if(cookie)confirmRemembered(s,p,cookie).catch(()=>{});
    return s;
  }
  function state(s,rev) {
    const {rev:r,position,paused,serial}=radio.snapshot();
    const status={logged:!!s.cookie,member:s.member||null,rememberLogin:s.remember,rememberEnabled:s.rememberEnabled,savedLogin:s.saved,
      admin:radio.player(s.id).admin,me:s.id,position,paused,serial,rev:r,playback:1,library:1,qualityLevels:1,discover:2,artwork:1};
    return rev===r?status:{...radio.snapshot(),...status};
  }
  async function source(s,track,br,level,stillCurrent) {
    const epoch=s.epoch;
    const auth=s.cookie?{cookie:s.cookie}:{};
    const {body}=level&&!mp3Rates.has(level)?
      await call(api,'song_url_v1',{id:track.id,level,crypto:'eapi',...(level==='sky'?{immerseType:'ste2'}:{}),...auth}):
      await call(api,'song_url',{id:track.id,br:mp3Rates.get(level)||br,...auth});
    const item=body.data?.find(x=>String(x.id)===track.id);
    if(epoch!==s.epoch || !stillCurrent()) fail('播放状态已更新');
    if(!item || Number(item.code)!==200 || !cdn(item.url) || item.freeTrialInfo ||
       (item.time>0 && item.time<track.ms-10000)) {
      if(item?.freeTrialInfo)fail('网易云仅提供试听，请确认会员或购买权限');
      if(item&&Number(item.code)!==200&&Number.isInteger(Number(item.code)))fail('网易云未提供完整音源 · '+Number(item.code));
      fail(s.cookie?'当前账号没有完整播放权限，或歌曲暂不可用':'该曲需会员、购买或暂不可用，请扫码后重试');
    }
    const ext=/\.(flac|mp3|wav|m4a|mp4|aac|eac3)$/i.exec(new URL(item.url).pathname)?.[1];
    const mime=String(item.type||ext||item.encodeType||'').toLowerCase().replace(/^audio\//,'');
    const format=({mpeg:'mp3','x-flac':'flac','x-wav':'wav','x-m4a':'m4a','mp4a-latm':'aac','e-ac-3':'eac3'}[mime]||mime||'mp3');
    if(!formats.has(format)||(!level&&format!=='mp3')) fail('该音源的格式暂不支持，请选择其他音质');
    const actual=String(item.level||(format==='mp3'&&item.br>=320000?'exhigh':format==='mp3'&&item.br>=192000?'higher':format==='mp3'&&item.br>0?'standard':''));
    return {url:cdn(item.url),br:Number(item.br)||0,requested:br,requestedLevel:level,format,
      level:levels.has(actual)?actual:'',
      expires:Date.now()+Math.min(600000,Math.max(10000,(Number(item.expi)||120)*800))};
  }
  function bitrate(quality) {
    if(quality==null)return 320000;
    if(!qualities.has(quality)) fail('无效的音质');
    return quality;
  }
  function qualityLevel(level) {
    if(level==null||level==='')return '';
    if(!levels.has(level))fail('无效的音质档位');
    return level;
  }
  async function stream(s,serial,quality,requestedLevel) {
    const track=radio.current;
    if(!track || serial!==radio.serial) fail('歌曲已切换');
    const br=bitrate(quality);
    const level=qualityLevel(requestedLevel);
    if(s.media?.serial===serial && s.media.requested===br && s.media.requestedLevel===level && s.media.expires>Date.now()) return s.media;
    radio.limit(radio.player(s.id),'stream',500);
    const media=await source(s,track,br,level,()=>serial===radio.serial);
    return s.media={...media,serial};
  }
  async function personal(s,p,id,quality,requestedLevel) {
    const br=bitrate(quality);
    const level=qualityLevel(requestedLevel);
    const old=s.personal;
    if(old?.track.id===id && old.requested===br && old.requestedLevel===level && old.expires>Date.now())return old;
    radio.limit(p,'personal',700);
    const epoch=s.epoch;
    const track=await radio.resolve(id,true);
    if(epoch!==s.epoch || radio.player(p.id)!==p)fail('播放状态已更新');
    const same=old?.track.id===id;
    const lyrics=same?Promise.resolve({lines:old.lines,translated:old.translated}):
      lyricsFor(api,id).then(({body})=>readLyrics(body)).catch(()=>({lines:[],translated:[]}));
    const [media,words]=await Promise.all([source(s,track,br,level,()=>true),lyrics]);
    if(epoch!==s.epoch || radio.player(p.id)!==p)fail('播放状态已更新');
    return s.personal={...media,track,...words};
  }
  function setRemember(s,p,enabled) {
    if(!s.remember)fail('此服务器或角色不支持保存登录');
    if(typeof enabled!=='boolean')fail('请选择是否记住登录');
    if(enabled&&s.cookie&&!s.saved){
      if(!accounts.save(p.id,s.cookie))fail('保存未成功，本次登录仍然有效');
      s.saved=true;
    }
    if(!enabled&&s.saved){
      if(!accounts.remove(p.id))fail('保存的授权未能删除，请联系服主');
      s.saved=false;
    }
    s.rememberEnabled=enabled;
    return {rememberEnabled:enabled,savedLogin:s.saved};
  }
  async function auth(s,p,op) {
    if(op==='logout') {
      if(s.remember&&!accounts.remove(p.id))fail('保存的授权未能删除，请联系服主后重试');
      forget(s);s.rememberEnabled=false;
      p.limits.delete('stream');p.limits.delete('personal');
      return {logged:false};
    }
    if(op==='qr') {
      if(s.cookie)fail('请先退出已登录的账号');
      radio.limit(p,'qr',5000);
      const epoch=++s.epoch;
      s.qr=null;
      const key=(await call(api,'login_qr_key',{timestamp:Date.now()})).body.data?.unikey;
      if(!key) fail('二维码暂不可用');
      const {body}=await call(api,'login_qr_create',{key,qrimg:true});
      const img=body.data?.qrimg;
      if(!img?.startsWith('data:image/png;base64,')||epoch!==s.epoch) fail('二维码已失效');
      s.qr={key,until:Date.now()+150000};
      return {img};
    }
    if(op==='check') {
      radio.limit(p,'check',1600);
      const q=s.qr;
      if(!q||q.until<Date.now()) return {code:800};
      const {body,cookie}=await call(api,'login_qr_check',{key:q.key,timestamp:Date.now()});
      if(q!==s.qr) return {code:800};
      if(body.code===803) {
        const granted=Array.isArray(cookie)?cookie.map(c=>c.split(';')[0]).join('; '):'';
        if(!validCookie(granted))fail('登录未完成，请刷新二维码');
        forget(s);
        s.cookie=granted;
        if(s.remember&&s.rememberEnabled){
          s.saved=accounts.save(p.id,granted);
          if(!s.saved)s.rememberEnabled=false;
        }
        p.limits.delete('stream');p.limits.delete('personal');
        membership(api,s).catch(()=>{});
      }
      if(body.code===800) s.qr=null;
      return {code:body.code,savedLogin:s.saved};
    }
    if(op==='cancel') {s.epoch++;s.qr=null;return {}}
    fail('未知操作');
  }
  async function client(s,p,d) {
    switch(d.op) {
      case 'state':return state(s,d.rev);
      case 'stream':return stream(s,d.serial,d.br,d.level);
      case 'remember':return setRemember(s,p,d.enabled);
      case 'member':
        radio.limit(p,'member',8000);
        return {member:await membership(api,s)};
      case 'qr':case 'check':case 'logout':case 'cancel':return auth(s,p,d.op);
      default:return command(p,d);
    }
  }
  async function suggest(p,q) {
    radio.limit(p,'suggest',650);
    const keywords=clean(q,60);
    if(!keywords)return {keywords:[]};
    const {body}=await call(api,'search_suggest',{keywords,type:'mobile'});
    const rows=body.result?.allMatch;
    const hints=Array.isArray(rows)?rows.map(item=>clean(item.keyword,38)).filter(Boolean):[];
    return {keywords:[...new Set(hints)].slice(0,6)};
  }
  async function comments(p,id,offset=0,sort) {
    if(!/^[1-9]\d{0,14}$/.test(String(id)))fail('无效的歌曲 ID');
    if(!Number.isInteger(offset)||offset<0||offset>2000||offset%10!==0)fail('无效的评论页码');
    radio.limit(p,'comments',600);
    const {body}=await call(api,'comment_music',{id,offset,limit:10});
    if(radio.players.get(p.id)!==p)fail('连接已更新，请重试');
    const hot=sort==='hot';
    const rows=hot?body.hotComments:body.comments;
    if(!Array.isArray(rows)&&body.code!==200)fail('暂时无法读取这首歌的评论');
    return {offset,more:!hot&&body.more===true,total:Math.max(0,Number(body.total)||0),
      comments:(Array.isArray(rows)?rows:[]).slice(0,10).map(c=>({
        author:clean(c.user?.nickname,32)||'网易云用户',text:clean(c.content,850),
        likes:Math.max(0,Number(c.likedCount)||0),time:Number(c.time)||0
      })).filter(comment=>comment.text)};
  }
  async function coverImage(s,p,id,kind) {
    if(!/^[1-9]\d{0,14}$/.test(String(id)))fail('无效的封面请求');
    if((s.coverRequests||0)>=4)fail('封面请求繁忙，请稍后重试');
    s.coverRequests=(s.coverRequests||0)+1;
    const epoch=s.epoch;
    try{
      const address=kind==='playlist'?browse.cover(s,id):radio.songs.get(id)?.cover||(await radio.artwork(id)).cover;
      const image=await images.load(address,kind==='playlist'?160:480);
      if(s.epoch!==epoch||radio.players.get(p.id)!==p)fail('连接已更新，请重试');
      return {id,image};
    }finally{s.coverRequests--}
  }
  async function command(p,d) {
    switch(d.op) {
      case 'search':return {songs:await radio.search(p,d.q)};
      case 'add':return {message:await radio.add(p,d.id)};
      case 'skip':case 'pause':case 'remove':case 'clear':return {message:radio.action(p,d.op,d.id)};
      default:fail('没有这个操作');
    }
  }
  async function game(d) {
    switch(d.op) {
      case 'join':
        revoke(d.user);radio.join(d.user,d.name,d.admin);
        radio.player(d.user).remember=d.remember===true;radio.update();return {};
      case 'quit':revoke(d.user);radio.leave(d.user);radio.update();return {};
      case 'status':return {message:'Fabric 已连接 '+native.size+' 人 · '+radio.queue.length+' 首待播'};
      case 'native': {
        const p=radio.player(d.user);
        p.admin=!!d.admin;
        native.add(p.id);
        const s=connectedSession(p);
        if(d.payload.op==='solo')return personal(s,p,d.payload.id,d.payload.br,d.payload.level);
        if(d.payload.op==='suggest')return suggest(p,d.payload.q);
        if(d.payload.op==='comments')return comments(p,d.payload.id,d.payload.offset,d.payload.sort);
        if(d.payload.op==='coverImage')return coverImage(s,p,d.payload.id,d.payload.kind);
        if(d.payload.op==='cover'){
          radio.limit(p,'cover',900);
          return radio.artwork(d.payload.id);
        }
        if(browse.handles(d.payload.op))return browse.request(s,p,d.payload);
        return client(s,p,d.payload);
      }
      case 'ticket': {
        const p=radio.player(d.user);
        radio.limit(p,'ticket',1500);
        for(const [t,k] of tickets) if(k.id===d.user) tickets.delete(t);
        const t=token();tickets.set(t,{id:p.id,expires:Date.now()+120000});
        return {link:origin+'/#'+(d.login?'login/':'')+t};
      }
    }
    const p=radio.player(d.user);p.admin=!!d.admin;
    return command(p,d);
  }
  async function web(req,d) {
    if(d.op==='open') {
      const t=tickets.get(d.ticket);
      if(!t||t.expires<Date.now()) fail('链接已过期。回到游戏输入 /music listen');
      const p=radio.player(t.id);
      tickets.delete(d.ticket);
      for(const [key,session] of sessions)if(session.id===p.id)sessions.delete(key);
      const key=token(),now=Date.now();
      sessions.set(key,{id:p.id,created:now,active:now});
      return {key,player:p.name};
    }
    const key=req.headers.authorization?.match(/^Bearer ([\w-]{43})$/)?.[1];
    const s=sessions.get(key);
    if(!s) fail('听歌连接已结束，请在游戏中输入 /music listen');
    const p=radio.player(s.id);
    s.active=Date.now();
    return client(connectedSession(p),p,d);
  }
  const pages={'/':['text/html',file('index.html')],'/app.js':['text/javascript',file('app.js')],'/style.css':['text/css',file('style.css')],'/echo.svg':['image/svg+xml',file('echo.svg')]};
  const server=http.createServer(async(req,res)=>{
    res.setHeader('Cache-Control','no-store');
    res.setHeader('Referrer-Policy','no-referrer');
    res.setHeader('X-Content-Type-Options','nosniff');
    res.setHeader('Content-Security-Policy',"default-src 'none'; base-uri 'none'; frame-ancestors 'none'; form-action 'none'; connect-src 'self'; style-src 'self' 'unsafe-inline'; script-src 'self'; img-src 'self' data: https://*.music.126.net https://*.music.163.com; media-src https://*.music.126.net https://*.music.163.com");
    if(req.method==='GET' && Object.hasOwn(pages,req.url)) {
      const [type,content]=pages[req.url];
      res.writeHead(200,{'Content-Type':type+'; charset=utf-8'});return res.end(content);
    }
    if(req.method!=='POST'||req.url!=='/api'||req.headers.origin!==origin||
       req.headers['content-type']!=='application/json') {res.writeHead(403);return res.end()}
    res.setHeader('Content-Type','application/json; charset=utf-8');
    try {
      const chunks=[];let len=0;
      for await(const chunk of req) {
        if((len+=chunk.length)>2048) {res.writeHead(413);return res.end()}
        chunks.push(chunk);
      }
      const data=JSON.parse(Buffer.concat(chunks).toString());
      const reply=await web(req,data);
      res.end(JSON.stringify(reply));
    } catch(e) {res.end(JSON.stringify({error:message(e)}))}
  });
  server.requestTimeout=15000;
  server.maxConnections=256;
  return {server,game,radio,close(){
    clearInterval(timer);
    for(const id of playerSessions.keys())revoke(id);
    sessions.clear();tickets.clear();server.close();server.closeAllConnections();
  }};
}
module.exports={service};
if(require.main===module) {
  // Only protocol messages are written to stdout. Library diagnostics may contain personal data.
  for(const k of ['debug','log','info','warn','error','trace','dir']) console[k]=()=>{};
  const send=data=>process.stdout.write(JSON.stringify(data)+'\n');
  const cfg=JSON.parse(process.env.ECHOMUSIC_CONFIG);
  const external=new URL(cfg.url);
  if(external.pathname!=='/'||(!['127.0.0.1','localhost','[::1]'].includes(external.hostname)&&external.protocol!=='https:')) {
    send({event:'fault',reason:'请配置独立域名的 HTTPS 地址或本地回环地址'});process.exit(1);
  }
  const api=require('NeteaseCloudMusicApi');
  const app=service(api,cfg,send);
  app.server.on('error',e=>{send({event:'fault',reason:e.code});process.exitCode=1;app.close();process.stdin.destroy()});
  if(cfg.web)app.server.listen(cfg.port,cfg.bind,()=>send({event:'ready'}));
  else send({event:'ready'});
  const lines=createInterface({input:process.stdin});
  lines.on('line',async line=>{
    let d;
    try { d=JSON.parse(line); const result=await app.game(d); if(d.req) send({req:d.req,...result}) }
    catch(e) {if(d?.req) send({req:d.req,error:message(e)})}
  });
  lines.on('close',()=>{app.close();process.exit(0)});
}
