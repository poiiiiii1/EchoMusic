'use strict';
const {call,clean,cdn}=require('./music.cjs');

const active=(packageInfo,now)=>{
  if(!packageInfo||typeof packageInfo!=='object')return false;
  const expiry=Number(packageInfo.expireTime);
  if(expiry>0)return expiry>now;
  return packageInfo.rights===true||packageInfo.isValid===true||packageInfo.isActive===true;
};

function describe(profile,data,now=Date.now()) {
  const receipts=[data,data?.vipRights,profile?.vipRights].filter(Boolean);
  const hasPackage=(...keys)=>receipts.some(group=>keys.some(key=>active(group[key],now)));
  const indicated=(...keys)=>receipts.some(group=>keys.some(key=>group[key]===true));
  const named=receipts.some(group=>/svip|超级黑胶/i.test(String(group.vipName||group.vipTypeName||group.associator?.vipName||'')));
  const vipType=Number(profile?.vipType);
  let tier='会员状态待确认';
  if(hasPackage('redplus','superVip','svipPackage','superVipPackage')||
     indicated('isSVip','isSVIP','isSvip')||(named&&(hasPackage('associator')||vipType>0)))tier='SVIP';
  else if(hasPackage('associator')||indicated('isVip')||vipType>0)tier='VIP';
  else if(hasPackage('musicPackage'))tier='音乐包';
  else if(vipType===0||data?.isVip===false||data?.associator?.expireTime!=null)tier='普通用户';
  return {avatar:cdn(profile?.avatarUrl),nick:clean(profile?.nickname,36)||'网易云用户',tier};
}

async function membership(api,s,verifiedAccount) {
  if(!s.cookie)return {};
  const epoch=s.epoch;
  const options={cookie:s.cookie,timestamp:Date.now()};
  const [user,initial]=await Promise.allSettled([
    verifiedAccount?Promise.resolve({body:verifiedAccount}):call(api,'user_account',options,4900),
    call(api,'vip_info_v2',options,4900)
  ]);
  const current=()=>epoch===s.epoch&&Boolean(s.cookie);
  if(!current())return {};
  const account=user.value?.body;
  const profile=account?.profile??account?.data?.profile;
  let data=initial.value?.body?.data;
  const uid=profile?.userId??account?.account?.id??account?.data?.account?.id;
  const validUid=/^[1-9]\d{0,14}$/.test(String(uid??''));
  // Some responses omit the entitlement fields when userId is absent.
  if(validUid && (!data||!Object.hasOwn(data,'redplus'))){
    const [qualified,front]=await Promise.allSettled([
      call(api,'vip_info_v2',{...options,uid:String(uid)},4100),
      call(api,'vip_info',{...options,uid:String(uid)},4100)
    ]);
    const verified=qualified.value?.body?.data;
    const alternate=front.value?.body?.data;
    data=verified?{...alternate,...data,...verified}:{...alternate,...data};
  }
  if(!current())return {};
  const result=describe(profile,data,Number(data?.now)||Date.now());
  if(result.tier==='会员状态待确认'&&s.member&&s.memberAt+180000>Date.now())return s.member;
  s.member=result;s.memberAt=Date.now();
  return result;
}
module.exports={describe,membership};
