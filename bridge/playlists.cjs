'use strict';
const {call,clean,fail,song,cdn}=require('./music.cjs');

const pageSize=20;
const playlistOps=new Set(['playlistSearch','library','playlistTracks','recommend']);
const validId=value=>/^[1-9]\d{0,14}$/.test(String(value??''));

function summary(row) {
  if(!validId(row?.id))return null;
  return {
    id:String(row.id),
    name:clean(row.name,80)||'歌单',
    owner:clean(row.creator?.nickname??row.copywriter,42),
    cover:cdn(row.coverImgUrl||row.picUrl),
    count:Math.min(100000,Math.max(0,Number(row.trackCount)||0)),
    private:Number(row.privacy)===10
  };
}

function playlists(api,radio) {
  function clear(session) {
    delete session.libraryUser;
    delete session.playlistAccess;
    delete session.recommendations;
  }

  async function request(session,player,{op,q,id,offset=0}) {
    if(!Number.isInteger(offset)||offset<0||offset>20000||offset%pageSize!==0)fail('无效的歌单页码');
    const epoch=session.epoch;
    const ensureSession=()=>{
      if(session.epoch!==epoch||radio.players.get(player.id)!==player)fail('登录状态已变化，请重试');
    };
    const account=session.cookie?{cookie:session.cookie}:{};
    const fallback={offset,more:false,playlists:[]};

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
    return session.playlistAccess?.get(id)?.list.cover;
  }
  return {clear,handles:op=>playlistOps.has(op),request,cover};
}
module.exports={playlists};
