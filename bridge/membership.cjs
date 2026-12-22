'use strict';
const {call}=require('./music.cjs');
function describe(profile,data,now=Date.now()) {
  const active=p=>p && ((Number(p.expireTime)>0)?Number(p.expireTime)>now:p.isValid===true||p.isActive===true);
  const named=String(data?.vipName || data?.vipTypeName || data?.associator?.vipName || '');
  const vipType=Number(profile?.vipType||0);
  let tier='会员状态待确认';
  if(active(data?.superVip)||active(data?.svipPackage)||active(data?.superVipPackage)||data?.isSVip===true||
      data?.isSVIP===true||data?.isSvip===true||((active(data?.associator)||vipType>0)&&/svip|超级黑胶/i.test(named))) tier='SVIP';
  else if(active(data?.associator)||data?.isVip===true||vipType>0) tier='VIP';
  else if(active(data?.musicPackage))tier='音乐包';
  else if(profile?.vipType===0 || data?.isVip===false || data?.associator?.expireTime!=null)tier='普通用户';
  return {nick:String(profile?.nickname||'网易云用户').replace(/[\u0000-\u001f§]/g,'').slice(0,36),tier};
}
async function membership(api,s) {
  if(!s.cookie)return {};
  const epoch=s.epoch,options={cookie:s.cookie,timestamp:Date.now()};
  const [user,vip]=await Promise.allSettled([call(api,'user_account',options),call(api,'vip_info_v2',options)]);
  if(s.epoch!==epoch||!s.cookie)return {};
  const account=user.value?.body;
  const info=vip.value?.body;
  const profile=account?.profile || account?.data?.profile;
  s.member=describe(profile,info?.data,Number(info?.data?.now)||Date.now());
  return s.member;
}
module.exports={describe,membership};
