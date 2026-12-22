'use strict';
const $=id=>document.getElementById(id),audio=$('audio');
let key=sessionStorage.getItem('echo'), model={serial:-1,rev:-1,lines:[],queue:[]};
let anchor=0, wanted=false, generation=0, loaded=-1, qrCycle=0, currentLine=-2, toastTimer;
const text=(id,v)=>$(id).textContent=v;
const element=(tag,str,cls)=>{const e=document.createElement(tag);e.textContent=str;if(cls)e.className=cls;return e};
const time=ms=>Math.floor(ms/60000)+':'+String(Math.floor(ms/1000)%60).padStart(2,'0');
const position=()=>Math.min(model.track?.ms||0,Math.max(0,model.position+(model.paused?0:performance.now()-anchor)))||0;
async function api(op,p={}) {
  const response=await fetch('/api',{method:'POST',headers:{'Content-Type':'application/json',Authorization:'Bearer '+key},
    body:JSON.stringify({op,...p}),signal:AbortSignal.timeout(15000)});
  if(!response.ok) throw Error('请从游戏内重新打开听歌页');
  const data=await response.json();
  if(data.error) throw Error(data.error);
  return data;
}
function toast(msg) {
  const box=$('toast');
  (document.querySelector('dialog[open]')||document.body).append(box);
  box.textContent=msg;box.hidden=false;clearTimeout(toastTimer);toastTimer=setTimeout(()=>box.hidden=true,3500);
}
function hint(msg){text('hint',msg)}
function local(on) {
  wanted=on;
  $('heroIcon').setAttribute('href',on?'#pause':'#play');
  $('listen').setAttribute('aria-label',on?'暂停本机收听':'开始收听');
}
function unload() {
  generation++;loaded=-1;audio.pause();audio.removeAttribute('src');audio.load();
}
function sync(force) {
  if(!wanted||loaded!==model.serial||audio.readyState<1) return;
  const target=position()/1000;
  if((force||Math.abs(audio.currentTime-target)>1.5) && target<audio.duration) audio.currentTime=target;
}
async function listen() {
  if(!model.track){openSearch();return}
  local(true);
  const g=++generation;
  const serial=model.serial;
  if(model.paused){audio.pause();hint('全服已暂停，继续播放后自动同步');return}
  try {
    if(loaded!==serial) {
      hint('正在连接网易云音乐…');
      const media=await api('stream',{serial});
      if(g!==generation)return;
      audio.src=media.url;loaded=serial;
    }
    sync(true);await audio.play();
    if(g===generation) hint('正在同步收听 · 暂停仅对本机生效');
  } catch(e) {
    if(g!==generation)return;
    local(false);
    hint(e.name==='NotAllowedError'?'请点播放键开始收听':e.name==='NotSupportedError'?'音频暂不可用，请重新同步':e.message);
  }
}
audio.onloadedmetadata=()=>sync(true);
audio.onerror=()=>{if(audio.hasAttribute('src')){loaded=-1;local(false);hint('无法加载音频，点重新同步再试')}};
audio.volume=.65;$('volume').oninput=e=>audio.volume=Number(e.target.value)/100;
$('listen').onclick=()=>{if(!wanted)return listen();generation++;local(false);audio.pause();hint('本机已暂停 · 再次播放将跟上全服进度')};
$('syncNow').onclick=()=>{if(loaded!==model.serial||audio.error)unload();listen()};
async function act(op,id) {
  try {
    const result=await api(op,{id});toast(result.message);
    if(op==='add' && $('finder').open) {$('finder').close();toast(result.message)}
  }catch(e){toast(e.message)}
}
$('next').onclick=()=>act('skip',model.track?.id);
$('roomPause').onclick=()=>act('pause',model.track?.id);
function renderList(id,items,search) {
  const list=$(id);list.replaceChildren();
  if(!items.length)list.append(element('p',search?'没有搜索结果':'队列还是空的，点一首喜欢的歌吧','empty'));
  for(const t of items) {
    const row=element('div','','row'),image=new Image(),meta=element('div','','meta');
    image.alt='';image.loading='lazy';image.src=t.cover?t.cover+'?param=100y100':'/echo.svg';
    image.onerror=()=>{image.onerror=null;image.src='/echo.svg'};
    const note=t.fee===1?'会员 · ':t.fee===4?'付费 · ':'';
    meta.append(element('strong',t.name),element('p',note+t.artist+' · '+time(t.ms)+(search?'':' · '+t.by)));
    row.append(image,meta);
    if(search||t.owner===model.me||model.admin) {
      const btn=element('button',search?'＋':'×');
      btn.setAttribute('aria-label',(search?'点播 ':'撤回 ')+t.name);
      btn.onclick=()=>act(search?'add':'remove',t.id);row.append(btn);
    }
    list.append(row);
  }
}
function drawWords() {
  const list=$('lines');
  list.replaceChildren();currentLine=-2;
  const lines=model.lines.length?model.lines:[{text:model.track?model.track.name:'这里会显示滚动歌词'}];
  for(const l of lines) list.append(element('p',l.text));
  animate();
}
function animate() {
  const ms=position();
  text('elapsed',time(ms));$('progress').style.width=(ms/(model.track?.ms||1)*100)+'%';
  let i=model.lines.length?-1:0;
  while(i+1<model.lines.length && model.lines[i+1].at<=ms+90)i++;
  if(currentLine===i)return;
  currentLine=i;
  const list=$('lines'),target=list.children[Math.max(0,i)];
  list.querySelector('.now')?.classList.remove('now');
  if(!target)return;
  if(i!==-1) target.classList.add('now');
  list.style.transform='translateY(-'+(target.offsetTop+target.offsetHeight/2)+'px)';
}
function render() {
  const t=model.track;
  text('name',t?.name||'一起听歌');text('artist',t?.artist||'从一首喜欢的歌开始');
  text('by',t?'由 '+t.by+' 点播':'网易云音乐');text('duration',time(t?.ms||0));text('num',model.queue.length);
  $('next').disabled=!t;$('roomPause').hidden=!t||!(model.admin||t.owner===model.me);
  text('roomPause',model.paused?'全服继续':'全服暂停');
  const src=t?.cover?t.cover+'?param=800y800':'/echo.svg';
  $('cover').onerror=()=>{$('cover').onerror=null;$('cover').src='/echo.svg'};
  if($('cover').getAttribute('src')!==src)$('cover').src=src;
  $('cover').parentElement.style.setProperty('--cover','url("'+src+'")');
  renderList('queue',model.queue,false);drawWords();
}
async function poll() {
  try {
    const t0=performance.now(),data=await api('state',{rev:model.rev});
    const changed=model.rev!==data.rev, resume=model.paused&&!data.paused;
    const track=data.serial!==model.serial,login=data.logged!==model.logged;
    anchor=(t0+performance.now())/2;
    Object.assign(model,data);
    if($('auth').open)rememberControl();
    text('room','全服同步');$('live').firstElementChild.classList.add('on');
    text('loginText',model.logged?(model.member?.tier||'正在查询会员'):'扫码登录');
    if(changed) render();
    if(track||login) {
      unload();
      if(!model.track) {local(false);hint('点击播放键开始点歌')}
      else if(!wanted)hint('点击播放键，与服务器一起听');
    }
    if(wanted && model.paused) {generation++;audio.pause();hint('全服已暂停')}
    else if(wanted && (track||resume||login))listen();
    else if(wanted && !audio.paused)sync(false);
  } catch(e) {
    $('live').firstElementChild.classList.remove('on');text('room','连接中断');
    hint(e.message);unload();local(false);
    if(/连接已结束|进入游戏|已过期/.test(e.message)){sessionStorage.removeItem('echo');key=null;return}
  }
  setTimeout(poll,1200);
}
function openSearch() {
  if(!key){hint('请从游戏输入 /music listen 后打开链接');return}
  $('finder').showModal();
}
$('newSong').onclick=$('find').onclick=openSearch;
$('query').onsubmit=async e=>{
  e.preventDefault();$('results').replaceChildren(element('p','正在搜索…','empty'));
  try {renderList('results',(await api('search',{q:$('kw').value})).songs,true)}
  catch(err){$('results').replaceChildren(element('p',err.message,'empty'))}
};
for(const b of document.querySelectorAll('.tab')) b.onclick=()=>{
  for(const tab of document.querySelectorAll('.tab')){
    tab.classList.toggle('selected',b===tab);$(tab.dataset.tab).hidden=b!==tab;
  }
  currentLine=-2;animate();
};
for(const b of document.querySelectorAll('.close'))b.onclick=()=>b.closest('dialog').close();
function rememberControl(){
  $('rememberRow').hidden=!model.rememberLogin;
  if(!$('remember').disabled)$('remember').checked=!!model.rememberEnabled;
}
$('remember').onchange=async e=>{
  const input=e.target;
  input.disabled=true;
  try{
    Object.assign(model,await api('remember',{enabled:input.checked}));
    toast(model.rememberEnabled?'已开启记住登录':'仅本次连接有效');
  }catch(err){toast(err.message)}
  finally{input.disabled=false;rememberControl()}
};
async function showAuth() {
  rememberControl();
  if(!key){hint('请在游戏中输入 /music login');return}
  const cycle=++qrCycle;
  if(!$('auth').open)$('auth').showModal();
  $('code').replaceChildren();
  if(model.logged) {
    text('note',(model.member?.nick||'网易云用户')+' · '+(model.member?.tier||'正在查询会员'));text('renew','退出登录');return;
  }
  text('note','正在生成二维码…');text('renew','刷新二维码');
  try {
    const {img}=await api('qr');
    if(cycle!==qrCycle)return;
    const qr=new Image();qr.src=img;qr.alt='网易云音乐登录二维码';
    $('code').append(qr);text('note','请用网易云音乐 App 扫一扫');
    async function check() {
      if(cycle!==qrCycle)return;
      try {
        const {code}=await api('check');
        if(cycle!==qrCycle)return;
        if(code===803){$('auth').close();toast('登录成功，点击播放即可收听');return}
        if(code===800){$('code').replaceChildren();text('note','二维码已过期，请刷新');return}
        if(code===802)text('note','已扫码，请在手机上确认');
        if(![801,802].includes(code)){text('note','登录未完成，请刷新二维码');return}
        setTimeout(check,2600);
      } catch(e){if(cycle===qrCycle)text('note',e.message)}
    }
    setTimeout(check,2600);
  }catch(e){if(cycle===qrCycle)text('note',e.message)}
}
$('account').onclick=showAuth;
$('renew').onclick=async()=>{
  if(!model.logged){showAuth();return}
  try {await api('logout');unload();local(false);$('auth').close();toast('已清除登录状态')}
  catch(e){toast(e.message)}
};
$('auth').onclose=()=>{qrCycle++;$('code').replaceChildren();api('cancel').catch(()=>{})};
window.addEventListener('resize',()=>{currentLine=-2;animate()});
async function boot() {
  const hash=location.hash.slice(1),login=hash.startsWith('login/');
  history.replaceState(null,'','/');
  if(hash) {
    try {key=(await api('open',{ticket:hash.replace(/^login\//,'')})).key;sessionStorage.setItem('echo',key)}
    catch(e){if(!key){hint(e.message);text('room','未连接');return}}
  }
  if(!key){text('room','未连接');hint('请在游戏中输入 /music listen，打开专属链接');return}
  await poll();if(login&&key)showAuth();
}
setInterval(animate,180);boot();
