package cn.echo.fabric;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;
import static cn.echo.fabric.PlayerModel.*;

final class Art {
    static final int W=960,H=594;
    static final int WHITE=0xffffff;
    int INK,MUTE,ACCENT,BG,FIELD,CARD,TINT;
    void palette(){int[] c=m.prefs.colors();INK=c[0];MUTE=c[1];ACCENT=c[2];BG=c[3];FIELD=c[4];CARD=c[5];TINT=m.prefs.dark()?c[9]:ACCENT;}
    private static final String FACE=face();
    private static String face(){
        for(String f:new String[]{"Microsoft YaHei UI","PingFang SC","Noto Sans CJK SC","WenQuanYi Micro Hei","Dialog"})
            if(new Font(f,Font.PLAIN,16).canDisplay('声'))return f;
        return "Dialog";
    }
    final PlayerModel m;
    final List<Hit> hits=new ArrayList<>();
    static class Hit { final Rectangle bounds; final Runnable task; Hit(Rectangle r,Runnable t){bounds=r;task=t;} }
    Graphics2D g;
    int mx,my;
    Art(PlayerModel model){m=model;palette();}
    static String time(long v){
        long seconds=(v/1000)%60;
        return (v/60000)+":"+(seconds<10?"0":"")+seconds;
    }
    static Color color(int rgb){return new Color(rgb);}
    private void start(BufferedImage im,int w,int h){
        g=im.createGraphics();
        g.setComposite(AlphaComposite.Clear);g.fillRect(0,0,im.getWidth(),im.getHeight());
        g.setComposite(AlphaComposite.SrcOver);
        g.scale(im.getWidth()/(double)w,im.getHeight()/(double)h);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
    }
    private void rect(int x,int y,int w,int h,int r,Color c){
        g.setColor(c);g.fillRoundRect(x,y,w,h,r*2,r*2);
    }
    private void fill(int x,int y,int w,int h,int r,int c){rect(x,y,w,h,r,color(c));}
    private String fit(String s,int max){
        if(s==null)return "";
        FontMetrics fm=g.getFontMetrics();
        if(fm.stringWidth(s)<=max)return s;
        int lo=0,hi=s.length();
        while(lo<hi){int n=(lo+hi+1)>>>1;if(fm.stringWidth(s.substring(0,n)+"…")<=max)lo=n;else hi=n-1;}
        if(lo>0&&Character.isHighSurrogate(s.charAt(lo-1)))lo--;
        return s.substring(0,lo)+"…";
    }
    private void text(String s,int x,int y,int max,int size,int rgb,boolean bold,boolean center){
        g.setFont(new Font(FACE,bold?Font.BOLD:Font.PLAIN,size));
        g.setColor(color(rgb));
        String t=fit(s,max);
        g.drawString(t,x+(center?(max-g.getFontMetrics().stringWidth(t))/2:0),y);
    }
    private void label(String s,int x,int y,int max,int size,int c){text(s,x,y,max,size,c,false,false);}
    private void center(String s,int x,int y,int w,int size,int c){text(s,x,y,w,size,c,true,true);}
    private boolean hot(int x,int y,int w,int h){return mx>=x&&mx<x+w&&my>=y&&my<y+h;}
    private void hit(int x,int y,int w,int h,Runnable task){hits.add(new Hit(new Rectangle(x,y,w,h),task));}
    boolean click(int x,int y){
        for(Hit h:hits)if(h.bounds.contains(x,y)){h.task.run();m.dirty++;return true;}
        return false;
    }
    int hoverAt(int x,int y){
        for(int i=0;i<hits.size();i++)if(hits.get(i).bounds.contains(x,y))return i;
        return -1;
    }
    private void button(int x,int y,int w,int h,String title,boolean primary,Runnable task){
        boolean hover=hot(x,y,w,h);
        fill(x,y,w,h,h/2,primary?(hover?color(ACCENT).darker().getRGB():ACCENT):(hover?FIELD:BG));
        center(title,x+4,y+h/2+5,w-8,15,primary?WHITE:TINT);hit(x,y,w,h,task);
    }
    private void wave(int x,int y,int c){
        int[] bars={10,21,28,16,10};for(int i=0;i<5;i++)fill(x+6*i,y-bars[i]/2,4,bars[i],2,c);
    }
    private static GradientPaint grad(int x,int y,int w,int h,int a,int b){
        return new GradientPaint(x,y,color(a),x+w,y+h,color(b));
    }
    private void glass(int x,int y,int w,int h,int radius,int rgb){
        boolean dark=m.prefs.dark();
        RoundRectangle2D pane=new RoundRectangle2D.Double(x+.5,y+.5,w-1,h-1,radius*2,radius*2);
        g.setPaint(new GradientPaint(x,y,new Color(rgb|((dark?195:165)<<24),true),
            x+w/3f,y+h,new Color(rgb|((dark?146:110)<<24),true)));
        g.fill(pane);
        g.setStroke(new BasicStroke(1.15f));
        g.setPaint(new GradientPaint(x,y,new Color(255,255,255,dark?85:225),
            x+w/2f,y+h,new Color(255,255,255,dark?17:65)));
        g.draw(pane);
    }
    private void glow(int cx,int cy,int radius,int rgb){
        g.setPaint(new RadialGradientPaint(cx,cy,radius,new float[]{0,.48f,1},
            new Color[]{new Color(rgb|0x55000000,true),new Color(rgb|0x22000000,true),new Color(rgb,true)}));
        g.fillRect(cx-radius,cy-radius,2*radius,2*radius);
    }
    void menu(BufferedImage im,int x,int y){
        palette();int[] colors=m.prefs.colors();
        mx=x;my=y;hits.clear();start(im,W,H);
        Shape clip=g.getClip();
        g.clip(new RoundRectangle2D.Float(0,0,W,H,62,62));
        g.setPaint(new LinearGradientPaint(0,0,W,H,new float[]{0,.46f,1},
            new Color[]{new Color(colors[6]|0xef000000,true),new Color(colors[7]|0xe1000000,true),new Color(colors[8]|0xee000000,true)}));
        g.fillRect(0,0,W,H);
        glow(120,132,385,colors[9]);
        glow(825,472,390,ACCENT);
        g.setClip(clip);
        g.setColor(new Color(255,255,255,m.prefs.dark()?72:200));
        g.draw(new RoundRectangle2D.Float(.5f,.5f,W-1,H-1,62,62));
        g.setPaint(grad(31,23,38,38,colors[9],ACCENT));g.fillRoundRect(30,22,42,42,25,25);
        wave(37,43,WHITE);
        text("回声",84,51,76,24,INK,true,false);
        fill(154,39,8,8,4,m.connected?0x25ba89:0xb1a7be);
        label(m.connected?(m.solo?"耳机模式":"全服同步"):"连接中",171,49,100,15,MUTE);
        button(286,24,129,38,"播放设置",m.screen.equals("playback"),()->m.page(m.screen.equals("playback")?"home":"playback"));
        button(425,24,139,38,"外观与位置",m.screen.equals("settings"),()->m.page(m.screen.equals("settings")?"home":"settings"));
        button(574,24,114,38,m.lyrics==0?"开启歌词":Settings.STYLES[m.prefs.style]+"歌词",false,()->m.lyrics(""));
        String account=m.logged?((m.nick.isEmpty()?"已登录":m.nick)+" · "+(m.tier.isEmpty()?"查询中":m.tier)):"扫码登录";
        button(699,24,176,38,account,m.logged,()->m.page("login"));
        hit(890,24,42,38,()->m.page("close"));fill(893,24,38,38,19,hot(890,24,42,38)?FIELD:BG);
        g.setStroke(new BasicStroke(2.1f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));g.setColor(color(MUTE));
        g.drawLine(906,37,918,49);g.drawLine(906,49,918,37);
        deck();
        glass(410,86,522,482,27,CARD);
        if(m.screen.equals("settings"))settings();
        else if(m.screen.equals("playback"))playback();
        else if(m.screen.equals("login"))account();
        else{
            fill(432,105,478,43,22,FIELD);
            String[] keys=m.solo?new String[]{"home","search"}:new String[]{"home","queue","search"};
            String[] labels=m.solo?new String[]{"歌词","搜索歌曲"}:new String[]{"歌词","待播  "+m.queue.size(),"搜索点歌"};
            int cell=472/keys.length;
            for(int i=0;i<keys.length;i++){
                String key=keys[i];int left=436+i*cell;
                boolean on=m.screen.equals(key);
                if(on||hot(left,108,cell-1,37))fill(left,108,cell-1,37,19,on?BG:CARD);
                center(labels[i],left,133,cell-1,16,on?INK:MUTE);hit(left,108,cell-1,37,()->m.page(key));
            }
            if(m.screen.equals("home"))words();
            else list();
        }
        if(now()<m.noticeUntil&&!m.screen.equals("settings")){
            rect(433,517,475,36,16,new Color(33,29,54,240));
            center(m.note,443,541,455,15,WHITE);
        }
        g.dispose();
    }
    private void deck(){
        for(int i=15;i>0;i--)rect(63-i/2,96+i,294+i,294,28,new Color(78,52,141,4));
        Shape clip=g.getClip();g.setClip(new RoundRectangle2D.Double(62,86,296,296,52,52));
        if(m.cover!=null)g.drawImage(m.cover,62,86,296,296,null);
        else{
            g.setPaint(new LinearGradientPaint(0,86,65,373,new float[]{0,.43f,.74f,1},new Color[]{color(0x443798),color(0xaf9eee),color(0xffb4b6),color(0x7355c0)}));
            g.fillRect(62,86,296,296);
            for(int i=0;i<40;i++)fill(64+((i*83)%289),93+((i*67)%122),i%5==0?3:1,2,1,0xfff4f0);
            for(int k=0;k<3;k++){g.setColor(new Color(255,255,255,73));g.drawOval(136-k*7,155-k*7,148+k*14,148+k*14);}
            fill(151,168,118,118,59,0xfff7d6);
            for(int i=0;i<4;i++){
                g.setColor(color(new int[]{0xc78aba,0x936dbc,0x5d4ba1,0x31286a}[i]));
                int a=216+i*24;
                g.fillPolygon(new int[]{60,130,182,228,311,360,360,60},new int[]{a,a+20,a+47,a+43,a+20,a-10,384,384},8);
            }
            g.setPaint(grad(0,280,0,102,0xffb9bc,0x4c3f99));
            g.fillPolygon(new int[]{61,360,268,282,183,194},new int[]{281,281,303,327,384,324},6);
            for(int i=0;i<7;i++)rect(157+i*6,281+i*5,104-i*11,2,1,new Color(255,255,244,140));
        }
        g.setClip(clip);
        Song t=m.track;
        text(t==null?(m.solo?"我的耳机":"一起听音乐"):t.name(),40,418,340,25,INK,true,false);
        label(t==null?"从一首喜欢的歌开始":t.artist(),40,443,245,16,MUTE);
        if(m.actualBitrate>0)center(Math.round(m.actualBitrate/1000f)+" kbps",296,443,85,13,TINT);
        fill(40,460,340,5,3,m.prefs.dark()?0x585569:0xd2cbe9);
        if(t!=null)fill(40,460,(int)(340*m.position()/Math.max(1,t.ms())),5,3,ACCENT);
        label(time(m.position()),40,483,55,12,MUTE);label(time(t==null?0:t.ms()),342,483,54,12,MUTE);
        boolean play=t==null||m.audio.paused||m.muted||!m.audio.playing;
        fill(181,480,58,58,29,hot(181,480,58,58)||m.prefs.dark()?ACCENT:INK);
        g.setColor(Color.WHITE);
        if(play)g.fillPolygon(new int[]{203,203,224},new int[]{496,522,509},3);
        else{fill(201,498,6,22,3,WHITE);fill(213,498,6,22,3,WHITE);}
        hit(181,480,58,58,m::playPause);
        if(m.solo){
            button(41,491,108,36,"回到全服",false,()->m.mode(false));
            button(271,491,108,36,"选歌",false,()->m.page("search"));
        }else{
            button(41,491,108,36,m.muted?"恢复收听":"本机静音",false,m::toggleSound);
            button(271,491,108,36,m.owner()?"下一首":"投票切歌",false,()->{if(t!=null)m.action("skip",t.id());});
        }
        label("音量",40,560,43,14,MUTE);
        fill(81,551,202,6,3,m.prefs.dark()?0x585569:0xd4cfea);int n=(int)(m.audio.volume*202);
        fill(81,551,n,6,3,ACCENT);fill(74+n,547,14,14,7,ACCENT);
        hit(75,540,216,28,()->volume(mx));
        button(301,539,81,30,m.solo?"重连":"重同步",false,m::requestAudio);
    }
    void volume(int x){m.audio.volume=Math.max(0f,Math.min(1f,(x-81)/202f));m.dirty++;}
    private void account(){
        center(m.logged?"我的网易云音乐":"网易云音乐",430,138,480,24,INK);
        if(m.logged){
            fill(619,190,104,104,52,FIELD);wave(657,242,ACCENT);
            center(m.nick.isEmpty()?"账号已连接":m.nick,435,340,470,25,INK);
            center(m.tier.isEmpty()?"正在查询会员权益":m.tier,435,377,470,21,TINT);
            button(492,417,166,44,"刷新会员状态",true,m::member);
            button(679,417,166,44,"退出登录",false,m::logout);
        }else{
            fill(555,157,232,232,22,WHITE);
            if(m.code!=null){
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
                g.drawImage(m.code,563,165,216,216,null);
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            }else wave(657,274,ACCENT);
            center(m.loginStatus,431,415,480,17,INK);
            button(580,431,182,40,"刷新二维码",true,m::qr);
        }
        center("登录由本服临时托管，仅在信任服主时扫码。离服即清除。",423,503,495,14,MUTE);
        button(602,516,138,36,"返回播放器",false,()->m.page("home"));
    }
    double shift(int idx){
        if(idx<0)return 0;
        double f=Settings.unit((m.position()+60-m.lines.get(idx).at())/470d);
        return Math.pow(1-f,3);
    }
    private void words(){
        int idx=m.index();
        Shape clip=g.getClip();g.clipRect(427,166,488,310);
        if(m.lines.isEmpty()){
            wave(657,287,ACCENT);
            center(m.track==null?"等待第一首歌":"暂无滚动歌词",440,343,463,24,INK);
        }else for(int j=Math.max(0,idx-3);j<=Math.min(idx+3,m.lines.size()-1);j++){
            double k=j-idx+shift(idx);
            int y=(int)(330+k*56),sz=j==idx?25:19;
            int rgb=j==idx?INK:Math.abs(k)>2.15?(m.prefs.dark()?0x73778d:0xbab3c7):MUTE;
            text(m.lines.get(j).text(),445,y,448,sz,rgb,j==idx,false);
        }
        g.setClip(clip);
        fill(435,487,470,1,0,FIELD);
        label(m.hint(),439,531,324,15,MUTE);
        button(769,502,139,42,m.solo?"选歌":"＋  点歌",true,()->m.page("search"));
    }
    private void list(){
        boolean search=m.screen.equals("search");
        List<Song> rows=search?m.results:m.queue;
        int top=search?226:162,limit=search?5:6;
        if(search){
            fill(435,164,355,44,13,FIELD);
            label(m.query.isEmpty()?"输入歌名或歌手，支持粘贴":m.query+((now()/500)%2==0?"│":""),451,192,323,16,m.query.isEmpty()?MUTE:INK);
            button(801,164,107,44,"搜索",true,m::search);
        }
        if(rows.isEmpty())center(m.pending&&search?"正在搜索…":search?"输入关键词后按回车":"队列还是空的",431,360,478,18,MUTE);
        m.scroll=Math.min(Math.max(0,m.scroll),Math.max(0,rows.size()-limit));
        for(int i=m.scroll;i<Math.min(m.scroll+limit,rows.size());i++){
            Song t=rows.get(i);int y=top+(i-m.scroll)*63;
            if(hot(432,y,475,60))fill(432,y,475,60,12,BG);
            fill(440,y+9,41,41,12,FIELD);center(String.valueOf(i+1),440,y+35,41,16,TINT);
            text(t.name(),497,y+24,298,17,INK,true,false);
            String fee=t.fee()==1?"VIP  ·  ":t.fee()==4?"付费  ·  ":"";
            label(fee+t.artist()+"  ·  "+time(t.ms())+(search?"":"  ·  "+t.by()),497,y+46,306,13,MUTE);
            if(search||m.admin||m.me.equals(t.owner()))button(815,y+12,86,36,search?(m.solo?"播放":"点歌"):"撤回",search,
                ()->{if(search)m.pick(t);else m.action("remove",t.id());});
        }
        if(rows.size()>limit)fill(914,top+(limit*63-36)*m.scroll/(rows.size()-limit),4,36,2,MUTE);
    }

    private void playback(){
        text("播放设置",435,134,340,24,INK,true,false);
        button(801,102,106,36,"完成",true,()->m.page("home"));
        if(!m.playback){
            label("当前服务端需更新后才能使用耳机和音质设置。",435,190,470,17,MUTE);
            return;
        }
        glass(433,159,474,131,18,BG);
        text("收听模式",452,190,210,17,INK,true,false);
        button(452,207,204,38,"全服同步",!m.solo,()->m.mode(false));
        button(669,207,219,38,"耳机模式",m.solo,()->m.mode(true));
        label(m.solo?"自己选歌和暂停，其他玩家继续收听全服队列。":"跟随服务器的歌曲、暂停状态和进度。",452,270,436,15,MUTE);
        glass(433,303,474,193,18,BG);
        text("音质",452,334,220,17,INK,true,false);
        for(int i=0;i<Settings.BITRATES.length;i++){
            final int level=i;
            button(452+i*146,352,136,40,(Settings.BITRATES[i]/1000)+" kbps",m.prefs.quality==i,()->m.quality(level));
        }
        String current=m.actualBitrate>0?"当前音源 "+Math.round(m.actualBitrate/1000f)+" kbps":"开始播放后显示实际码率";
        if(m.qualityDue!=0||m.streamSeq!=0||m.soloSeq!=0)current="正在请求音源…";
        label(current,452,440,434,17,INK);
        label("可用音质取决于歌曲和你的账号权益。",452,469,436,14,MUTE);
    }

    private BufferedImage sample;
    private void settings(){
        Settings p=m.prefs;
        text("外观与位置",435,129,213,22,INK,true,false);
        button(694,101,99,36,"恢复默认",false,()->{m.prefs=new Settings();m.prefs.quality=p.quality;m.saveSettings();});
        button(803,101,102,36,"完成",true,()->{m.saveSettings();m.page("home");});
        // Use the same renderer as the HUD, so the preview follows live lyrics and colours.
        g.setPaint(grad(435,143,466,94,0x6d7893,0x393856));
        g.fillRoundRect(435,145,472,95,32,32);
        int pw=(int)Math.round(Math.min(452,365*p.scale/100.0)), ph=pw*p.height()/620;
        if(sample==null||sample.getHeight()!=p.height()*2)sample=new BufferedImage(1240,p.height()*2,BufferedImage.TYPE_INT_ARGB);
        Graphics2D old=g;hud(sample);g=old;
        g.drawImage(sample,671-pw/2,193-ph/2,pw,ph,null);
        for(int i=0;i<Settings.THEMES.length;i++){
            final int index=i;int left=435+i*95;
            if(p.theme==i)fill(left,252,90,36,14,TINT);
            fill(left+2,254,86,32,12,hot(left,252,90,36)?FIELD:BG);
            fill(left+10,263,14,14,7,Settings.COLORS[i][2]);
            center(Settings.THEMES[i],left+23,276,61,15,INK);
            hit(left,252,90,36,()->{p.theme=index;m.saveSettings();});
        }
        for(int i=0;i<4;i++){
            final int ix=i;
            button(435+i*119,301,114,36,Settings.STYLES[i],p.style==i,()->{p.style=ix;p.visible=true;m.saveSettings();});
        }
        slider(361,"歌词大小",p.scale,60);
        slider(401,"背景浓度",p.opacity,0);
        label("菜单动画",436,451,99,16,INK);
        for(int i=0;i<3;i++){
            final int ix=i;
            button(534+i*126,428,120,34,Settings.MOTION[i],p.motion==i,()->{p.motion=ix;m.saveSettings();});
        }
        button(435,477,151,41,p.visible?"隐藏歌词":"显示歌词",false,()->m.lyrics(""));
        button(597,477,151,41,"底部居中",false,()->{p.x=.5;p.y=1;m.saveSettings();});
        button(759,477,148,41,"拖动定位",true,()->m.page("position"));
        center("按角色自动保存  ·  仅对你生效",429,546,480,13,MUTE);
    }
    void slider(int cy,String name,int value,int low){
        label(name,436,cy+6,100,16,INK);
        int n=(value-low)*3;
        fill(538,cy-3,300,6,3,m.prefs.dark()?0x535672:0xd5d3e7);
        fill(538,cy-3,n,6,3,ACCENT);
        fill(529+n,cy-9,18,18,9,TINT);
        center(value+"%",845,cy+6,63,15,INK);
    }
    void sliderValue(int row,int x){
        int v=Math.min(100,Math.max(0,(int)Math.round((x-538)/3d)));
        if(row==1)m.prefs.scale=60+v;else m.prefs.opacity=v;
        m.changed();
    }
    void positionHelp(BufferedImage im){
        start(im,620,56);
        rect(0,0,620,56,23,new Color(23,20,44,220));
        center("拖动歌词定位  ·  方向键微调  ·  回车保存  ·  Esc 取消",5,36,610,20,WHITE);
        g.dispose();
    }
    private void caption(String s,int x,int y,int w,int sz,int rgb,boolean centered){
        text(s,x+1,y+2,w,sz,0x121222,true,centered);
        text(s,x,y,w,sz,rgb,true,centered);
    }
    void hud(BufferedImage im){
        Settings p=m.prefs;
        int h=p.height(),idx=m.index(),mid=h/2+8;
        start(im,620,h);
        int accent=p.colors()[9];
        rect(1,1,618,h-2,22,new Color((p.colors()[10]&0xffffff)|((p.opacity*255/100)<<24),true));
        boolean empty=idx<0||m.lines.isEmpty();
        String line=empty?(m.track==null?"风吹过山野，星光洒满归途":m.track.name()+"  ·  "+m.track.artist()):m.lines.get(idx).text();
        double progress=m.track==null?.4:m.position()/(double)Math.max(1,m.track.ms());
        if(p.style==3){
            if(m.cover!=null){
                Shape clip=g.getClip();g.setClip(new Ellipse2D.Float(16,13,80,80));
                g.drawImage(m.cover,16,13,80,80,null);g.setClip(clip);
            }else{
                fill(16,13,80,80,40,p.colors()[2]);wave(42,54,WHITE);
            }
            fill(50,47,12,12,6,0x201a32);
            caption(m.track==null?"回声  ·  音乐分享":m.track.name()+"  ·  "+m.track.artist(),114,38,481,16,WHITE,false);
            caption(line,114,75,484,23,accent,false);
        }else if(p.style==2){
            double t=.55;
            if(!empty){
                long begin=m.lines.get(idx).at();
                long end=idx+1<m.lines.size()?m.lines.get(idx+1).at():m.track.ms();
                t=Settings.unit((m.position()-begin)/(double)Math.max(1,end-begin));
            }
            caption(line,15,mid,590,25,WHITE,true);
            int len=g.getFontMetrics().stringWidth(fit(line,590));
            g.clipRect((620-len)/2,0,(int)Math.round(len*t),h);
            center(line,15,mid,590,25,accent);
            g.setClip(null);
        }else if(p.style==1)caption(line,14,mid,592,23,accent,true);
        else{
            double f=shift(idx);
            if(empty){
                caption(line,16,mid,588,23,accent,true);
                if(m.track==null){
                    g.setComposite(AlphaComposite.SrcOver.derive(.58f));
                    center("沿着云朵经过的小路",16,mid-36,588,17,WHITE);
                    center("月亮也跟着轻轻哼唱",16,mid+36,588,17,WHITE);
                }
            }else for(int i=Math.max(0,idx-2);i<=Math.min(m.lines.size()-1,idx+1);i++){
                double d=i-idx+f;
                if(Math.abs(d)>1.6)continue;
                int y=(int)(mid+36*d),size=(int)(24-7*Math.min(1,Math.abs(d)));
                g.setComposite(AlphaComposite.SrcOver.derive((float)Math.max(0,1-.52*Math.abs(d))));
                caption(m.lines.get(i).text(),16,y,588,size,i==idx?accent:WHITE,true);
            }
            g.setComposite(AlphaComposite.SrcOver);
        }
        if(p.opacity>0)fill(24,h-5,(int)(572*progress),3,2,accent);
        g.dispose();
    }
}
