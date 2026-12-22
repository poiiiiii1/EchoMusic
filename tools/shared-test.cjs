'use strict';
const assert=require('node:assert/strict');
const {setTimeout:wait}=require('node:timers/promises');
const {createBot}=require('mineflayer');
const opt={host:'127.0.0.1',port:25565,version:'1.21.1',auth:'offline'};
const clients=[];
let request=0;
async function listener(username){
 const bot=createBot({...opt,username});clients.push(bot);
 const pending=new Map();let chunks=[];
 bot.on('resourcePack',()=>bot.acceptResourcePack());
 let ready=false;
 bot._client.on('custom_payload',({channel,data})=>{
   if(channel!=='echo:music')return;
   chunks.push(data.subarray(1));
   if(data[0]!==1)return;
   const reply=JSON.parse(Buffer.concat(chunks));chunks=[];
   if(reply.op==='ready')ready=true;
   if(pending.has(reply.seq)){pending.get(reply.seq)(reply);pending.delete(reply.seq)}
 });
 function emit(data){bot._client.write('custom_payload',{channel:'echo:music',data:Buffer.from(JSON.stringify(data))})}
 await new Promise(resolve=>bot.once('spawn',resolve));await wait(1600);
 bot._client.write('custom_payload',{channel:'minecraft:register',data:Buffer.from('echo:music')});
 await wait(100);emit({op:'hello',protocol:2});await wait(500);assert.ok(ready,'No mod handshake');
 return (op,data={})=>new Promise((resolve,reject)=>{
   const seq=++request;
   const timeout=setTimeout(()=>reject(Error(op+' timeout')),16000);
   pending.set(seq,res=>{clearTimeout(timeout);if(res.error)reject(Error(res.error));else resolve(res)});
   emit({op,seq,rev:-1,...data});
 });
}
async function run(){
 const a=await listener('EchoTester');
 const first=await a('state');
 if(first.track||first.queue.length||Object.keys(clients[0].players).length>1)throw Error('Room busy, skipping test');
 const {songs}=await a('search',{q:'所念皆星河'});
 assert.ok(songs.length);
 const id='1384026889';
 await a('add',{id});
 try{
  const b=await listener('EchoGuest');
  const [one,two]=await Promise.all([a('state'),b('state')]);
  assert.equal(one.track.id,id);assert.equal(two.track.id,id);
  assert.equal(one.serial,two.serial);assert.ok(two.position>=1200);
  console.log('Late join ms',two.position,'clock difference ms',Math.abs(one.position-two.position));
  const streams=await Promise.all([a('stream',{serial:one.serial}),b('stream',{serial:two.serial})]);
  assert.ok(streams.every(media=>media.url?.startsWith('https:')));
  console.log('Both listeners received provider streams');
  await a('pause',{id});const frozen=await b('state');await wait(900);
  const after=await a('state');assert.ok(after.paused&&frozen.paused);assert.equal(after.position,frozen.position);
  await a('pause',{id});await wait(1000);const active=await b('state');
  assert.ok(!active.paused&&active.position-frozen.position>=900);
  console.log('Shared pause and resume passed');
 }finally{await a('skip',{id});await wait(400)}
}
const safety=setTimeout(()=>process.exit(2),55000);
run().catch(e=>{console.error('QA:',e.message);process.exitCode=1}).finally(()=>{clients.forEach(b=>b.quit());clearTimeout(safety)});
