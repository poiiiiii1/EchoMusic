'use strict';
const fs=require('node:fs'),path=require('node:path');
const {Resvg}=require('@resvg/resvg-js');
const root=path.join(__dirname,'..','itemsadder','echomusic');
const textures=path.join(root,'resourcepack','assets','echomusic','textures');
for(const d of [path.join(root,'configs'),path.join(textures,'gui'),path.join(textures,'icons')])fs.mkdirSync(d,{recursive:true});
const cover=fs.readFileSync(path.join(__dirname,'..','bridge/web/echo.svg'),'utf8').replace('<svg ','<svg x="8" y="18" width="52" height="52" ');
function rect(x,y,w,h,r,fill,extra=''){return '<rect x="'+x+'" y="'+y+'" rx="'+r+'" width="'+w+'" height="'+h+'" fill="'+fill+'" '+extra+'/>'}
function label(x,y,v,size=8,col='#3a3354',weight=600,anchor='middle'){
 return '<text x="'+x+'" y="'+y+'" text-anchor="'+anchor+'" font-family="Microsoft YaHei" font-weight="'+weight+'" font-size="'+size+'" fill="'+col+'">'+v+'</text>';
}
const glyph={
 search:'<circle cx="7" cy="7" r="4.8"/><path d="m11 11 3.4 3.4"/>',
 queue:'<path d="M3 4h.1M3 8h.1M3 12h.1M6 4h8M6 8h8M6 12h8"/>',
 login:'<path d="M2 2h4v4H2zM10 2h4v4h-4zM2 10h4v4H2zM10 10h1v1h-1M14 10v2M12 14h2M10 14h.3"/>',
 lyrics:'<rect x="1.5" y="2" width="13" height="10" rx="3"/><path d="M5 6h6M5 9h4M6 12l-2 2"/>',
 skip:'<path d="m3 3 7 5-7 5zM13 3v10" fill="#ed6486"/>'
};
function card(x,y,k,v,col){
 return rect(x,y,52,34,6,'#ffffff','fill-opacity=".89"')+'<g transform="translate('+(x+18)+' '+(y+3)+')" stroke="'+col+'" fill="none" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round">'+glyph[k]+'</g>'+label(x+26,y+28,v,8);
}
function footer(labels){
 return labels.map((t,i)=>rect(8+i*54,108,52,16,5,'#fff','opacity=".64"')+label(34+54*i,119,t,8,'#645389')).join('');
}
const defs='<defs><linearGradient id="bg" x2=".6" y2="1"><stop stop-color="#fce8eb"/><stop offset=".5" stop-color="#e8e4ff"/><stop offset="1" stop-color="#c8cefa"/></linearGradient><linearGradient id="btn"><stop stop-color="#8b60ef"/><stop offset="1" stop-color="#6843cd"/></linearGradient><clipPath id="mask">'+rect(8,18,52,52,7,'white')+'</clipPath></defs>';
let base=defs+rect(0,0,176,222,0,'#c6c6c6')+rect(0,0,176,222,6,'#fff')+rect(1,1,174,220,5,'url(#bg)')+
  '<path d="M8 8v3m2-5v7m2-9v11m2-9v7m2-5v3" stroke="#8254d8" stroke-width="1.5" stroke-linecap="round"/>'+
  label(20,12,'回声',9,'#392559',700,'start')+label(168,12,'E C H O',7,'#876fbc',700,'end');
for(let j=0;j<4;j++)for(let i=0;i<9;i++)base+=rect(8+i*18,140+j*18+(j===3?4:0),16,16,3,j===3?'#f2eeff':'#e9eaff','fill-opacity=".78"');
base+=rect(66,129,44,3,1.5,'#ae9bd2');
const home=base+'<g clip-path="url(#mask)">'+cover+'</g>'+card(62,18,'search','搜索点歌','#527ef9')+card(116,18,'queue','待播队列','#8e5fe2')+
 rect(62,54,106,16,6,'url(#btn)')+'<path d="M94 58v8l6-4z" fill="#fff"/>'+label(119,65,'一起听',8,'white')+
 card(8,72,'login','扫码登录','#7358d8')+card(62,72,'lyrics','滚动歌词','#238a98')+card(116,72,'skip','下一首','#ed6486')+
 footer(['暂停 / 继续','命令帮助','关闭']);
function list(queue){
 let s=base+label(88,28,queue?'待播队列':'搜索结果',10,'#3e325b')+rect(19,33,138,57,7,'white','opacity=".6"');
 for(let i=0;i<21;i++)s+=rect(26+(i%7)*18,36+Math.floor(i/7)*18,16,16,4,'#dbd9f2');
 return s+label(88,102,queue?'移至曲目上方查看 · 点击撤回':'移至曲目上方查看 · 点击点歌',8,'#5f5485',500)+footer(['返回','重新搜索','一起听']);
}
function png(name,content,w=176,h=222,scale=1) {
 const svg='<svg xmlns="http://www.w3.org/2000/svg" width="'+w+'" height="'+h+'" viewBox="0 0 '+w+' '+h+'">'+content+'</svg>';
 const pic=new Resvg(svg,{fitTo:{mode:'zoom',value:scale},font:{fontFiles:['C:/Windows/Fonts/msyh.ttc','C:/Windows/Fonts/msyhbd.ttc'].filter(f=>fs.existsSync(f))}});
 fs.writeFileSync(name,pic.render().asPng());
}
let cfg='info:\n  namespace: echomusic\nfont_images:\n';
for(const [id,svg] of Object.entries({home,results:list(false),queue:list(true)})){
 png(path.join(textures,'gui',id+'.png'),svg);
 cfg+='  '+id+':\n    path: gui/'+id+'\n    suggest_in_command: false\n    scale_ratio: 222\n    y_position: 13\n';
}
cfg+='items:\n';
function item(id,svg){
 png(path.join(textures,'icons',id+'.png'),svg,32,32);
 cfg+='  '+id+':\n    display_name: 回声\n    enabled: true\n    resource:\n      material: PAPER\n      generate: true\n      textures:\n        - icons/'+id+'\n';
}
item('touch',rect(15,15,1,1,0,'#fff','opacity=".05"'));
item('empty',label(16,24,'+',24,'#826dd4'));
const colors=['#8456da','#bf618c','#506acd','#289792','#a75db4','#d7736d','#6570ac'];
for(let i=0;i<21;i++)item('track_'+(i+1),rect(0,0,32,32,8,colors[i%7])+label(16,23,String(i+1),19,'white',700));
fs.writeFileSync(path.join(root,'configs','echo.yml'),cfg);
png(path.join(__dirname,'../build/menu-preview.png'),home,176,222,3);
