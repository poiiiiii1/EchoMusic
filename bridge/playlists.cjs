'use strict';
const {call,clean,fail,song,cdn}=require('./music.cjs');

const pageSize=20;
const playlistOps=new Set(['explore','radioTracks','collect','uncollect','likeSong','unlikeSong','trending','playlistSearch','library','playlistTracks','recommend']);
const validId=value=>/^[1-9]\d{0,14}$/.test(String(value??''));

function summary(row) {
  if(!validId(row?.id))return null;
  return {
    id:String(row.id),
    name:clean(row.name,80)||'歌单',
    owner:clean(row.creator?.nickname??row.copywriter,42),
    cover:cdn(row.coverImgUrl||row.picUrl),
    count:Math.min(100000,Math.max(0,Number(row.trackCount)||0)),
    subscribed:row.subscribed===true,
    private:Number(row.privacy)===10
  };
}

function playlists(api,radio) {
  function clear(session) {
    delete session.stations;
    delete session.libraryUser;
    delete session.playlistAccess;
    delete session.recommendations;
  }

  async function request(session,player,{op,q,id,kind,offset=0}) {
    if(!Number.isInteger(offset)||offset<0||offset>20000||offset%pageSize!==0)fail('无效的歌单页码');
    const epoch=session.epoch;
    const ensureSession=()=>{
      if(session.epoch!==epoch||radio.players.get(player.id)!==player)fail('登录状态已变化，请重试');
    };
    const account=session.cookie?{cookie:session.cookie}:{};
    const fallback={offset,more:false,playlists:[]};

    const limit=pageSize;
    const signed=()=>{if(!session.cookie)fail('此功能需要扫码登录网易云音乐');};
    const invoke=async(method,options)=>{
      const {body}=await call(api,method,options);
      ensureSession();
      if(body.code!=null&&Number(body.code)!==200)fail('网易云暂时无法完成此操作 · '+Number(body.code));
      return body;
    };
    function tracks(rows,more){
      const songs=(Array.isArray(rows)?rows:[]).slice(0,limit).filter(Boolean).map(song).filter(track=>radio.cache(track));
      return {songs,offset,more:Boolean(more)};
    }
    if(op==='trending'){
      radio.limit(player,op,3000);
      const body=await invoke('search_hot_detail',{});
      return {keywords:(body.data||[]).slice(0,10).map(row=>clean(row.searchWord,30)).filter(Boolean)};
    }
    if(op==='likeSong'||op==='unlikeSong'){
      signed();
      if(!validId(id)||!radio.songs.has(id))fail('请先播放一首歌');
      radio.limit(player,'likeSong',1000);
      const add=op==='likeSong';
      await invoke('like',{...account,id,like:String(add)});
      return {message:add?'已添加到我喜欢的音乐':'已移出我喜欢的音乐'};
    }
    if(op==='collect'||op==='uncollect'){
      signed();
      const station=kind==='radio',add=op==='collect',t=add?1:2;
      if(!validId(id)||!(station?session.stations:session.playlistAccess)?.has(id))fail('请重新打开列表');
      radio.limit(player,'collect',1000);
      if(station)await invoke('dj_sub',{rid:id,t,...account});
      else await invoke('playlist_subscribe',{id,t,...account});
      return {message:station?(add?'已订阅播客':'已取消订阅'):(add?'已收藏歌单':'已取消收藏')};
    }
    if(op==='radioTracks'){
      if(!session.stations?.has(id))fail('请重新打开电台');
      radio.limit(player,op,600);
      const b=await invoke('dj_program',{rid:id,offset,limit,...account});
      return tracks((b.programs||[]).filter(p=>p.mainSong).map(p=>({
        ...p.mainSong,name:p.name||p.mainSong.name,coverUrl:p.coverUrl,dt:p.duration||p.mainSong.duration,
        ar:[{name:p.dj?.nickname||p.radio?.name||'播客'}]
      })),b.more||offset+limit<Number(b.count));
    }
    if(op==='explore'){
      radio.limit(player,'explore:'+clean(kind,18),850);
      if(!['ranks','radio','picks'].includes(kind))signed();
      switch(kind){
        case 'daily': {
          const b=await invoke('recommend_songs',account);
          const rows=b.data?.dailySongs||b.recommend||[];
          return tracks(rows.slice(offset),rows.length>offset+limit);
        }
        case 'fm': {
          const b=await invoke('personal_fm',account);
          return tracks(b.data,false);
        }
        case 'recent': {
          const b=await invoke('record_recent_song',{limit:100,...account});
          const rows=b.data?.list||[];
          return tracks(rows.slice(offset).map(row=>row.data),rows.length>offset+limit);
        }
        case 'liked': {
          const profile=await invoke('user_account',account);
          const uid=profile.profile?.userId??profile.account?.id??profile.data?.profile?.userId;
          if(!validId(uid))fail('读取账户失败，请重新扫码');
          const b=await invoke('likelist',{uid,...account});
          const ids=(b.ids||[]).slice(offset,offset+limit).filter(validId);
          if(!ids.length)return tracks([],false);
          const details=await invoke('song_detail',{ids:ids.join(','),...account});
          return tracks(details.songs,offset+limit<b.ids.length);
        }
        case 'radio':case 'subscriptions':{
          const sub=kind==='subscriptions';
          const b=await invoke(sub?'dj_sublist':'dj_hot',{offset,limit,...account});
          const stations=session.stations??=new Map();
          const playlists=(b.djRadios||[]).slice(0,limit).map(r=>({
            ...summary(r),owner:clean(r.dj?.nickname??r.category,40),count:Number(r.programCount)||0,
            station:true,subscribed:sub||!!r.subed
          })).filter(item=>item.id);
          for(const list of playlists){
            stations.set(list.id,list);
            if(stations.size>200)stations.delete(stations.keys().next().value);
          }
          return {offset,more:b.hasMore??b.more??(playlists.length===limit),playlists};
        }
        case 'ranks':case 'picks':{
          const chart=kind==='ranks';
          const b=await invoke(chart?'toplist':session.cookie?'recommend_resource':'personalized',{limit:30,...account});
          const rows=b.list||b.recommend||b.result||[];
          const playlists=rows.slice(offset,offset+limit).map(summary).filter(x=>x&&!x.private);
          const access=session.playlistAccess??=new Map();
          for(const list of playlists){
            access.set(list.id,{list,mine:!!access.get(list.id)?.mine});
            if(access.size>200)access.delete(access.keys().next().value);
          }
          return {playlists,offset,more:rows.length>offset+limit};
        }
        default:fail('未知的发现栏目');
      }
    }
    if(op==='playlistIds'||op==='rotation'){
      if(op==='rotation'&&!radio.can(player,'rotation'))fail('仅管理员可设置自动播放');
      if(op==='rotation'&&kind==='off'){radio.rotate(player,[],kind,'');return {message:'自动播放已关闭'}}
      const entry=session.playlistAccess?.get(String(id));
      if(!entry||op==='rotation'&&entry.list.private)fail('请先打开可用的歌单');
      radio.limit(player,op,800);
      const b=await invoke('playlist_detail',{id,...(op==='playlistIds'&&entry.mine?account:{})});
      const ids=(b.playlist?.trackIds||[]).map(x=>String(x.id)).filter(validId);
      if(!ids.length||ids.length>40000)fail('歌单为空或超出限制');
      if(op==='playlistIds')return {ids};
      if(Number(b.playlist.privacy)===10)fail('不能共享私密歌单');
      radio.rotate(player,ids,kind,entry.list.name);
      return {message:'已设置空队列歌单'};
    }
    if(op==='playlistTracks'){
      const entry=session.playlistAccess?.get(String(id));
      if(!entry)fail('请先打开搜索结果或我的歌单');
      radio.limit(player,op,600);
      const {body}=await call(api,'playlist_track_all',{
        id:entry.list.id,offset,limit:pageSize,...(entry.mine?account:{})
      });
      ensureSession();
      const songs=(body.songs||[]).map(song).filter(track=>radio.cache(track));
      return {songs,offset,more:offset+pageSize<entry.list.count};
    }

    let rows,more;
    if(op==='recommend'){
      const previous=session.recommendations;
      if(previous&&previous.expires>Date.now())return previous.response;
      radio.limit(player,op,1500);
      const {body}=await call(api,'personalized',{limit:6});
      ensureSession();
      rows=body.result;
    }else if(op==='library'){
      if(!session.cookie)fail('扫码登录后即可读取你的歌单');
      radio.limit(player,op,600);
      if(!session.libraryUser){
        const {body}=await call(api,'user_account',account);
        ensureSession();
        const uid=body.profile?.userId??body.account?.id??body.data?.profile?.userId;
        if(!validId(uid))fail('读取账户失败，请重新扫码');
        session.libraryUser=String(uid);
      }
      const {body}=await call(api,'user_playlist',{uid:session.libraryUser,offset,limit:pageSize,...account});
      ensureSession();
      rows=body.playlist;
      more=Boolean(body.more);
    }else{
      const keywords=clean(q,60);
      if(!keywords)fail('请输入歌单名称');
      radio.limit(player,op,600);
      const {body}=await call(api,'cloudsearch',{keywords,type:1000,offset,limit:pageSize});
      ensureSession();
      rows=body.result?.playlists;
      more=offset+pageSize<Number(body.result?.playlistCount)||body.result?.hasMore===true;
    }
    if(!Array.isArray(rows))return fallback;
    const result=rows.slice(0,pageSize).map(summary).filter(list=>list&&(op==='library'||!list.private));
    const access=session.playlistAccess??=new Map();
    for(const list of result){
      const mine=op==='library'||access.get(list.id)?.mine===true;
      access.set(list.id,{list,mine});
      if(access.size>200)access.delete(access.keys().next().value);
    }
    const response={offset,more:Boolean(more),playlists:result};
    if(op==='recommend')session.recommendations={response,expires:Date.now()+5*60000};
    return response;
  }

  function cover(session,id) {
    return session.playlistAccess?.get(id)?.list.cover||session.stations?.get(id)?.cover;
  }
  return {clear,handles:op=>op==='playlistIds'||op==='rotation'||playlistOps.has(op),request,cover};
}
module.exports={playlists};
