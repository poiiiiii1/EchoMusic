'use strict';
const fs=require('node:fs');
const path=require('node:path');
const {randomBytes,createCipheriv,createDecipheriv}=require('node:crypto');

const uuid=/^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/;
const maxRecord=16384;
function validCookie(value) {
  return typeof value==='string'&&value.length<=8192&&!/[\x00-\x1f\x7f]/.test(value)&&/(?:^|;\s*)MUSIC_U=[^;\s]+/.test(value);
}
function accountStore(directory,warn) {
  if(!directory)return null;
  let key;
  try{
    fs.mkdirSync(directory,{recursive:true,mode:0o700});
    if(!fs.lstatSync(directory).isDirectory())throw new Error('Invalid account directory');
    const file=path.join(directory,'key');
    try{
      const fd=fs.openSync(file,'wx',0o600);
      try{fs.writeFileSync(fd,randomBytes(32));fs.fsyncSync(fd);}
      finally{fs.closeSync(fd);}
    }catch(e){if(e.code!=='EEXIST')throw e;}
    const stat=fs.lstatSync(file);
    if(!stat.isFile()||stat.size!==32)throw new Error('Invalid account key');
    key=fs.readFileSync(file);
  }catch{
    warn('无法打开加密登录存储，暂以本次连接保留授权');
    return null;
  }

  const target=id=>path.join(directory,id+'.session');
  const aad=id=>Buffer.from('EchoMusic account v1:'+id,'utf8');
  function read(id) {
    if(!uuid.test(id))return null;
    try{
      const file=target(id),stat=fs.lstatSync(file);
      if(!stat.isFile()||stat.size>maxRecord)throw new Error('Invalid encrypted session');
      const record=JSON.parse(fs.readFileSync(file,'utf8'));
      const nonce=Buffer.from(record.nonce,'base64url');
      const tag=Buffer.from(record.tag,'base64url');
      if(record.version!==1||nonce.length!==12||tag.length!==16)throw new Error('Invalid encrypted session');
      const decoder=createDecipheriv('aes-256-gcm',key,nonce,{authTagLength:16});
      decoder.setAAD(aad(id));decoder.setAuthTag(tag);
      const value=Buffer.concat([decoder.update(Buffer.from(record.payload,'base64url')),decoder.final()]).toString('utf8');
      return validCookie(value)?value:null;
    }catch(e){
      if(e.code!=='ENOENT')warn('一条已保存的登录无法读取，需要重新扫码');
      return null;
    }
  }
  function save(id,value) {
    if(!uuid.test(id)||!validCookie(value))return false;
    const file=target(id),temp=file+'.'+randomBytes(12).toString('hex')+'.tmp';
    try{
      const nonce=randomBytes(12);
      const encoder=createCipheriv('aes-256-gcm',key,nonce,{authTagLength:16});
      encoder.setAAD(aad(id));
      const payload=Buffer.concat([encoder.update(value,'utf8'),encoder.final()]);
      const record={version:1,nonce:nonce.toString('base64url'),tag:encoder.getAuthTag().toString('base64url'),payload:payload.toString('base64url')};
      const fd=fs.openSync(temp,'wx',0o600);
      try{fs.writeFileSync(fd,JSON.stringify(record));fs.fsyncSync(fd);}
      finally{fs.closeSync(fd);}
      fs.renameSync(temp,file);
      return true;
    }catch{
      warn('加密登录写入失败，本次连接仍可使用账号');
      return false;
    }finally{
      try{fs.unlinkSync(temp);}catch{}
    }
  }
  function remove(id) {
    if(!uuid.test(id))return false;
    try{fs.unlinkSync(target(id));return true;}
    catch(e){
      if(e.code==='ENOENT')return true;
      warn('无法删除一条加密登录，请检查插件数据目录的权限');
      return false;
    }
  }
  return {read,save,remove};
}
module.exports={accountStore,validCookie};
