'use strict';
const fs=require('node:fs');
const {fail}=require('./music.cjs');

// Only the Paper envelope sets ranks. Never use values from a request body.
function rights(p,base,groups={}){
  const custom=groups[p.admin?'admin':p.rank];
  if(custom){
    return {rank:p.admin?'admin':p.rank,capacity:integer(custom.capacity,1,21,base),daily:integer(custom.daily,-1,10000,0)};
  }
  const levels={guest:[1,0],regular:[Math.min(3,base),0],plus:[4,1],pro:[6,2],dj:[8,3],admin:[21,-1]};
  const rank=p.admin?'admin':['guest','plus','pro','dj'].includes(p.rank)?p.rank:'regular';
  const [capacity,daily]=levels[rank];
  return {rank,capacity,daily};
}
function integer(value,min,max,fallback){return Number.isInteger(value)?Math.max(min,Math.min(max,value)):fallback;}
function ledger(file,clock=()=>new Date(),groups={}){
  let data={};
  if(file&&fs.existsSync(file))data=JSON.parse(fs.readFileSync(file,'utf8'));
  function today(){return clock().toDateString()}
  function remaining(p){
    const {daily}=rights(p,3,groups);
    if(daily<=0)return daily;
    return Math.max(0,daily-(data.day===today()?data.used[p.id]||0:0));
  }
  function spend(p){
    if(remaining(p)===-1)return;
    if(!remaining(p))fail('今天没有剩余插队次数');
    const day=today(),used=day===data.day?{...data.used}:{};
    used[p.id]=(used[p.id]||0)+1;
    const next={day,used};
    if(file){
      fs.writeFileSync(file+'.tmp',JSON.stringify(next));
      fs.renameSync(file+'.tmp',file);
    }
    data=next;
  }
  return {remaining,spend};
}
module.exports={rights,ledger};
