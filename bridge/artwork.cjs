'use strict';
const {cdn,fail}=require('./music.cjs');

const maximum=180000;
function artwork(request=fetch) {
  const cache=new Map(),pending=new Map();
  async function download(address,side) {
    let url=new URL(address);
    if(!url.search)url.searchParams.set('param',side+'y'+side);
    const deadline=AbortSignal.timeout(6300);
    for(let redirects=0;redirects<=3;redirects++){
      const response=await request(url,{redirect:'manual',signal:deadline,headers:{Accept:'image/jpeg, image/png'}});
      const location=response.headers.get('location');
      if(response.status>=300&&response.status<400&&location){
        await response.body?.cancel();
        const next=cdn(new URL(location,url).href);
        if(!next)fail('不支持该封面地址');
        url=new URL(next);continue;
      }
      const type=response.headers.get('content-type')||'';
      if(!response.ok||!/^image\/(?:jpeg|jpg|png)(?:;|$)/i.test(type)||
         Number(response.headers.get('content-length'))>maximum||!response.body){
        await response.body?.cancel();
        fail('封面暂不可用');
      }
      const chunks=[];
      let size=0;
      for await(const part of response.body){
        size+=part.length;
        if(size>maximum)fail('封面大小超过限制');
        chunks.push(Buffer.from(part));
      }
      if(!size)fail('封面暂不可用');
      return Buffer.concat(chunks,size).toString('base64');
    }
    fail('封面地址重定向次数过多');
  }
  async function load(address,side) {
    const vetted=cdn(address);
    if(!vetted)fail('封面暂不可用');
    const key=side+':'+vetted;
    const previous=cache.get(key);
    if(previous&&previous.expires>Date.now())return previous.image;
    if(pending.has(key))return pending.get(key);
    if(pending.size>=12)fail('封面请求繁忙，请稍后重试');
    const task=download(vetted,side).then(image=>{
      cache.delete(key);cache.set(key,{image,expires:Date.now()+20*60000});
      if(cache.size>36)cache.delete(cache.keys().next().value);
      return image;
    }).finally(()=>pending.delete(key));
    pending.set(key,task);
    return task;
  }
  return {load};
}
module.exports={artwork};
