'use strict';
const {performance} = require('node:perf_hooks');
const clean = (v, n) => String(v ?? '').replace(/[\u0000-\u001f§\u202a-\u202e\u2066-\u2069]/g,' ').trim().slice(0,n);
const fail = message => {throw new UserError(message)};
class UserError extends Error {
  constructor(message,code) {super(message);this.code=code;}
}
function cdn(value) {
  if (!value) return '';
  try {
    const u = new URL(value);
    if (['http:','https:'].includes(u.protocol) && !u.port && !u.username && !u.password &&
        /\.(?:music\.126\.net|music\.163\.com)$/.test(u.hostname)) {
      u.protocol='https:';
      return u.href;
    }
  } catch {}
  return '';
}
function song(s) {
  return {
    id:String(s.id), name:clean(s.name,80),
    artist:clean((s.ar || s.artists || []).map(a=>a.name).join(' / '),100) || '未知歌手',
    cover:cdn(s.al?.picUrl || s.album?.picUrl || s.coverUrl || s.picUrl), ms:Number(s.dt || s.duration),
    fee:Number(s.fee) || 0
  };
}
function lrc(raw) {
  const lines=[], offset=Number(/\[offset:\s*([+-]?\d+)\]/i.exec(raw)?.[1]) || 0;
  for (const row of String(raw || '').split(/\r?\n/)) {
    const stamps = /\[(\d{1,3}):([0-5]\d)(?:[.:](\d{1,3}))?\]/g;
    const text=clean(row.replace(stamps,''),140);
    if (!text) continue;
    for(const m of row.matchAll(stamps)) {
      const at=Math.max(0,Number(m[1])*60000+Number(m[2])*1000+Number((m[3]||'').padEnd(3,'0'))-offset);
      lines.push({at,text});
      if(lines.length>=1000) break;
    }
    if(lines.length>=1000) break;
  }
  return lines.sort((a,b)=>a.at-b.at).filter((s,i,a)=>!i||a[i-1].at!==s.at);
}
async function call(api,method,opts,timeout=10500) {
  let timer;
  try {
    const read=async()=>{
      try{return await api[method](opts);}
      catch(e){
        const status=Number(e?.body?.code??e?.status);
        const transient=[502,503,504].includes(status)||(!status&&['ECONNRESET','ETIMEDOUT','EAI_AGAIN'].includes(e?.code));
        if(!transient||!['song_detail','song_url','song_url_v1'].includes(method))throw e;
        await new Promise(resolve=>setTimeout(resolve,350));
        if(!timer)throw e;
        return api[method](opts);
      }
    };
    const res=await Promise.race([read(),new Promise((_,reject)=>{
      timer=setTimeout(()=>reject(new UserError('网易云响应超时，请稍后再试')),timeout);
    })]);
    if(!res || !res.body) fail('网易云没有返回数据');
    return res;
  } catch(e) {
    if(e instanceof UserError) throw e;
    if([301,401].includes(Number(e?.body?.code??e?.status)))throw new UserError('网易云登录已过期，请重新扫码','AUTH_REQUIRED');
    if(e?.body?.code===-460) fail('网易云暂时限制了本次请求（-460），请稍后再试');
    fail('网易云连接失败，请稍后再试');
  } finally {clearTimeout(timer);timer=null}
}
class Radio {
  constructor(api,config,emit,clock=()=>performance.now()) {
    this.api=api; this.cfg=config; this.emit=emit; this.clock=clock;
    this.songs=new Map(); this.queue=[]; this.current=null; this.lines=[]; this.translated=[];
    this.players=new Map(); this.votes=new Set(); this.serial=0; this.rev=0;
    this.ledger=require('./ranks.cjs').ledger(config.usageFile,undefined,config.groups);
    this.rotation=null;this.fetching=false;this.retryAt=0;
    this.started=0; this.paused=null;
  }
  player(id) {return this.players.get(id) || fail('请先进入游戏并重新打开听歌页')}
  join(id,name,admin) {this.players.set(id,{id,name:clean(name,32),admin,limits:new Map()})}
  leave(id) {this.players.delete(id); this.votes.delete(id)}
  limit(p,type,ms) {
    const now=this.clock(), left=(p.limits.get(type)||0)-now;
    if(left>0) fail('请等 '+Math.ceil(left/1000)+' 秒再试');
    p.limits.set(type,now+ms);
  }
  cache(s) {
    if(!/^[1-9]\d{0,14}$/.test(s.id)||!s.name||!(s.ms>0)) return false;
    this.songs.set(s.id,s);
    if(this.songs.size>600) this.songs.delete(this.songs.keys().next().value);
    return true;
  }
  async search(p,q) {
    this.limit(p,'search',1500);
    const keywords=clean(q,60);
    if (!keywords) fail('请输入歌名或歌手');
    const {body}=await call(this.api,'cloudsearch',{keywords,type:1,limit:21});
    const songs=(body.result?.songs||[]).map(song).filter(s=>this.cache(s));
    if(!songs.length) fail('没找到歌曲，换个关键词试试');
    return songs;
  }
  elapsed(){return !this.current ? 0 : Math.max(0,(this.paused??this.clock())-this.started)}
  snapshot() {
    return {rev:this.rev,serial:this.serial,track:this.current,queue:this.queue,lines:this.lines,translated:this.translated,
      paused:this.paused!==null,position:Math.round(this.elapsed()),votes:this.votes.size,needed:this.needed()};
  }
  needed(){return Math.floor(this.players.size/2)+1}
  update(){this.rev++;this.emit(this.snapshot())}
  async resolve(id,personal=false) {
    id=String(id);
    if(!/^[1-9]\d{0,14}$/.test(id)) fail('请输入正确的歌曲 ID');
    let s=this.songs.get(id);
    if(!s) {
      const {body}=await call(this.api,'song_detail',{ids:id});
      if(!body.songs?.length) fail('找不到这首歌');
      s=song(body.songs[0]);
      if(s.id!==id||!this.cache(s)) fail('歌曲信息不完整');
    }
    if(s.ms>(personal?Math.max(180,this.cfg.maxMinutes):this.cfg.maxMinutes)*60000) fail('歌曲超过 '+(personal?Math.max(180,this.cfg.maxMinutes):this.cfg.maxMinutes)+' 分钟');
    return s;
  }
  async artwork(id) {
    const track=this.songs.get(id);
    if(!track)fail('这首歌曲已不在列表中');
    const {body}=await call(this.api,'song_detail',{ids:id},6000);
    const row=(body.songs||[]).find(item=>String(item.id)===id);
    const cover=row?song(row).cover:'';
    if(cover)this.cache({...track,cover});
    return {id,cover};
  }
  async add(p,id,priority=false) {
    if(!p.admin)this.limit(p,'request',this.cfg.cooldown*1000);
    const s=await this.resolve(id);
    id=s.id;
    if(this.player(p.id)!==p) fail('连接已更新，请重试');
    if(this.current?.id===id || this.queue.some(t=>t.id===id)) fail('这首歌已经在播放或排队了');
    if(this.queue.length>=this.cfg.maxQueue) fail('队列已满，稍后再试');
    const {capacity}=require('./ranks.cjs').rights(p,this.cfg.perPlayer,this.cfg.groups);
    const count=this.queue.filter(t=>t.owner===p.id).length+Number(this.current?.owner===p.id);
    if(!p.admin&&count>=capacity)fail('你点播的歌曲已达上限');
    if(priority&&this.queue.length)this.ledger.spend(p);
    this.queue.splice(priority?0:this.queue.length,0,{...s,owner:p.id,by:p.name});
    if(!this.current) this.next(); else this.update();
    return '已点播「'+s.name+'」'+(this.current.id===id?'':' · 排在第 '+(priority?1:this.queue.length)+' 首');
  }
  can(p,op){return p.permissions&&typeof p.permissions[op]==='boolean'?p.permissions[op]:!!p.admin}
  rotate(p,ids,kind,name) {
    if(!this.can(p,'rotation')||!['off','sequence','shuffle'].includes(kind))fail('需要管理员权限或有效的播放顺序');
    this.rotation=kind==='off'?null:{ids,kind,name,index:0,last:-1};
    this.retryAt=0;
    this.update();
    this.fill();
  }
  async fill(){
    const list=this.rotation;
    if(!list||this.current||this.queue.length||this.fetching||!this.players.size||this.clock()<this.retryAt)return;
    this.fetching=true;
    const n=list.ids.length;
    const i=list.kind==='shuffle'?(list.last+1+Math.floor(Math.random()*(list.last<0?n:Math.max(1,n-1))))%n:list.index++%n;
    list.last=i;
    try{
      const track=await this.resolve(list.ids[i]);
      if(list===this.rotation&&!this.current&&!this.queue.length&&this.players.size){
        this.queue.push({...track,owner:'',by:list.name,automatic:true});
        this.next();
      }
    }catch{this.retryAt=this.clock()+5000}
    finally{this.fetching=false}
  }
  next() {
    this.current=this.queue.shift()||null;
    this.started=this.clock(); this.paused=null; this.lines=[]; this.translated=[]; this.votes.clear();
    const serial=++this.serial;
    this.update();
    if(!this.current){this.fill();return;}
    lyricsFor(this.api,this.current.id).then(({body})=>{
      if(this.serial!==serial) return;
      const lyrics=readLyrics(body);
      this.lines=lyrics.lines; this.translated=lyrics.translated; this.update();
    }).catch(()=>{}); // Lyrics are optional. Never interrupt playback on a missing LRC.
  }
  tick(){if(!this.current)this.fill();else if(this.current && this.paused===null && this.elapsed()>=this.current.ms) this.next()}
  action(p,op,id,position) {
    if(op==='move'){
      if(!this.can(p,'move'))fail('仅管理员或获授权的权限组可排序');
      const at=this.queue.findIndex(t=>t.id===String(id));
      if(at<0||!Number.isInteger(position)||position<1||position>this.queue.length)fail('队列位置无效');
      this.queue.splice(position-1,0,this.queue.splice(at,1)[0]);this.update();return '已调整顺序';
    }
    if(p.rank==='guest'&&!p.admin&&!this.cfg.groups?.[p.rank])fail('当前等级仅可点歌');
    if(op==='clear' && this.can(p,'clear')) {this.rotation=null;this.queue=[];this.next();return '已停止播放并清空队列'}
    if(op==='remove') {
      const i=this.queue.findIndex(t=>t.id===String(id));
      if(i===-1) fail('这首歌已离开队列');
      if(!p.admin && this.queue[i].owner!==p.id) fail('只能撤回自己点的歌曲');
      this.queue.splice(i,1);this.update();return '已从队列中移除';
    }
    if(!this.current) fail('还没有人在播放音乐');
    if(String(id)!==String(this.current.id)) fail('歌曲已切换，请重试');
    const owner=p.admin || this.current.owner===p.id;
    if(op==='skip') {
      this.votes.add(p.id);
      if(owner || this.votes.size>=this.needed()) {this.next();return '已切歌'}
      this.update();return '已投票 · '+this.votes.size+' / '+this.needed();
    }
    if(op==='pause' && owner) {
      if(this.paused===null) this.paused=this.clock();
      else {this.started+=this.clock()-this.paused;this.paused=null}
      this.update(); return this.paused===null?'已继续播放':'已暂停';
    }
    fail('只有点歌人和管理员能控制当前歌曲');
  }
}
function lyricsFor(api,id) {
  if(!api.lyric_new)return call(api,'lyric',{id});
  return call(api,'lyric_new',{id},5500).then(r=>{
    if(!r.body.yrc?.lyric&&!r.body.lrc?.lyric)return call(api,'lyric',{id});
    return r;
  },()=>call(api,'lyric',{id}));
}
function readLyrics(body) {
  const base=lrc(body.lrc?.lyric),timed=[];
  let budget=8000;
  for(const line of String(body.yrc?.lyric||'').split(/\r?\n/)){
    const h=/^\[(\d{1,8}),(\d{1,6})\]/.exec(line);
    if(!h)continue;
    const at=Number(h[1]),words=[];
    let text='';
    for(const m of line.matchAll(/\((\d{1,8}),(\d{1,6}),\d+\)([^()]*)/g)){
      const part=m[3].replace(/[\u0000-\u001f§\u202a-\u202e\u2066-\u2069]/g,' ');
      if(!part)continue;
      if(text.length+part.length>140||--budget<0)break;
      text+=part;
      words.push(Number(m[1]),Number(m[2]),text.length);
    }
    if(words.length&&text.trim())timed.push({at,text,words});
    if(timed.length>=700||budget<=0)break;
  }
  const use=budget>0&&timed.length>0&&timed.length>=base.length*.6;
  return {lines:use?timed.sort((a,b)=>a.at-b.at):base,
    translated:lrc((use&&body.ytlrc?.lyric)||body.tlyric?.lyric)};

}
module.exports={lyricsFor,Radio,UserError,call,cdn,lrc,readLyrics,fail,clean,song};
