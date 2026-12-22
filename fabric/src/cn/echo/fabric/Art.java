package cn.echo.fabric;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.awt.image.ConvolveOp;
import java.awt.image.Kernel;
import java.util.*;
import java.util.List;
import static cn.echo.fabric.PlayerModel.*;

final class Art {
    static final int W=1008,H=620;
    static final int VOLUME_X=838,VOLUME_W=114,VOLUME_Y=569;
    static final int PROGRESS_X=318,PROGRESS_W=371,PROGRESS_Y=585;
    private static final int WHITE=0xffffff;
    private static final String FACE=face();
    private final Map<Integer,Font> fonts=new HashMap<>();
    private final PlayerModel m;
    private Graphics2D g;
    private int ink,muted,accent,surface,field,tint;
    private int mouseX;
    static final int LEFT=210,TOP=10,PAGE_W=786,PAGE_H=510;
    private boolean split;
    private final Map<String,Segment> navigation=new HashMap<>();
    private int radius(int size){return m.prefs.blocks()?0:size;}
    private BufferedImage backdropSource,backdropImage;
    private final List<Hit> hits=new ArrayList<>();
    private final List<Rectangle> hoverAreas=new ArrayList<>();
    final List<Segment> segments=new ArrayList<>();
    private static final class Hit {
        final Rectangle box; final Runnable onClick;
        Hit(Rectangle box,Runnable onClick){this.box=box;this.onClick=onClick;}
    }
    static final class Segment {
        final String key;
        final int x,y,w,h,color;
        Segment(String key,int x,int y,int w,int h,int color){this.key=key;this.x=x;this.y=y;this.w=w;this.h=h;this.color=color;}
    }
    Art(PlayerModel m){this.m=m;palette();}
    private static String face(){
        for(String f:new String[]{"Microsoft YaHei UI","PingFang SC","Noto Sans CJK SC","WenQuanYi Micro Hei","Dialog"})
            if(new Font(f,Font.PLAIN,16).canDisplay('声'))return f;
        return "Dialog";
    }
    private void palette(){
        int[] c=m.prefs.colors();
        ink=c[0];muted=c[1];accent=c[2];surface=c[3];field=c[4];tint=m.prefs.dark()?c[9]:accent;
    }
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
    private static Color color(int rgb){return new Color(rgb);}
    private static Color alpha(int rgb,int opacity){return new Color(rgb|(opacity<<24),true);}
    private static int mix(int first,int second,double weight){
        int result=0;
        for(int shift=0;shift<=16;shift+=8){
            int a=(first>>shift)&255,b=(second>>shift)&255;
            result|=(int)Math.round(a+(b-a)*weight)<<shift;
        }
        return result;
    }
    private void round(int x,int y,int w,int h,int radius,Color color){
        g.setColor(color);g.fillRoundRect(x,y,w,h,2*radius(radius),2*radius(radius));
    }
    private void fill(int x,int y,int w,int h,int radius,int rgb){round(x,y,w,h,radius,color(rgb));}
    private void glass(int x,int y,int w,int h,int radius,int rgb,int opacity){
        if(m.prefs.blocks()){
            round(x,y,w,h,0,alpha(0x071815,246));
            round(x+2,y+2,w-4,h-5,0,alpha(rgb,Math.max(210,opacity)));
            round(x+2,y+2,w-4,2,0,alpha(0xd8ffe6,56));
            round(x+2,y+4,2,h-7,0,alpha(0xd8ffe6,28));
            round(x+4,y+h-6,w-6,3,0,alpha(0x031918,83));
            return;
        }
        Shape shape=new RoundRectangle2D.Double(x+.5,y+.5,w-1,h-1,2*radius,2*radius);
        int light=mix(rgb,WHITE,m.prefs.dark()?.065:.27);
        g.setPaint(new GradientPaint(x,y,alpha(light,opacity),x+w/3f,y+h,alpha(rgb,Math.max(0,opacity-19))));
        g.fill(shape);
        g.setPaint(new GradientPaint(x,y,alpha(WHITE,m.prefs.dark()?46:146),x+w,y+h,alpha(m.prefs.dark()?WHITE:ink,14)));
        g.setStroke(new BasicStroke(1));
        g.draw(shape);
    }
    private void haze(int x,int y,int radius,int rgb){
        g.setPaint(new RadialGradientPaint(x,y,radius,new float[]{0,.52f,1},
            new Color[]{alpha(rgb,65),alpha(rgb,25),alpha(rgb,0)}));
        g.fillRect(x-radius,y-radius,radius*2,radius*2);
    }
    private String fit(String value,int max){
        if(value==null)return "";
        FontMetrics fm=g.getFontMetrics();
        if(fm.stringWidth(value)<=max)return value;
        int end=value.length();
        while(end>0&&fm.stringWidth(value.substring(0,end)+"…")>max)end=value.offsetByCodePoints(end,-1);
        return value.substring(0,end)+"…";
    }
    private void text(String value,int x,int y,int width,int size,int rgb,boolean bold,boolean center){
        int fontKey=size*2+(bold?1:0);
        g.setFont(fonts.computeIfAbsent(fontKey,key->new Font(FACE,bold?Font.BOLD:Font.PLAIN,size)));
        g.setColor(color(rgb));String s=fit(value,width);
        g.drawString(s,center?x+(width-g.getFontMetrics().stringWidth(s))/2:x,y);
    }
    private void label(String s,int x,int y,int width,int size,int color){text(s,x,y,width,size,color,false,false);}
    private void strong(String s,int x,int y,int width,int size,int color){text(s,x,y,width,size,color,true,false);}
    private void center(String s,int x,int y,int width,int size,int color){text(s,x,y,width,size,color,true,true);}
    private void hit(int x,int y,int w,int h,Runnable action){
        Rectangle area=new Rectangle(x,y,w,h);hits.add(new Hit(area,action));hoverAreas.add(area);
    }
    Rectangle hoverAt(int x,int y){
        for(int i=hoverAreas.size()-1;i>=0;i--)if(hoverAreas.get(i).contains(x,y))return hoverAreas.get(i);
        return null;
    }
    private int clickTarget(int x,int y){
        for(int i=0;i<hits.size();i++)if(hits.get(i).box.contains(x,y))return i;
        return -1;
    }
    boolean click(int x,int y){
        int i=clickTarget(x,y);
        if(i<0)return false;
        hits.get(i).onClick.run();m.dirty++;
        return true;
    }
    private void button(int x,int y,int w,int h,String title,boolean primary,Runnable action){
        if(m.prefs.blocks()){
            glass(x,y,w,h,0,primary?accent:0x34554b,255);
            if(primary)round(x+2,y+2,w-4,3,0,alpha(tint,140));
        }else if(primary){
            round(x,y+3,w,h,11,alpha(accent,m.prefs.dark()?48:41));
            Shape face=new RoundRectangle2D.Float(x,y,w,h,22,22);
            g.setPaint(new GradientPaint(x,y,color(mix(accent,WHITE,.14)),x+w,y+h,color(accent)));
            g.fill(face);
            g.setColor(alpha(WHITE,46));g.draw(face);
        }else glass(x,y,w,h,10,surface,m.prefs.dark()?135:205);
        text(title,x+6,y+(h+9)/2,w-12,14,primary?WHITE:ink,primary,true);
        hit(x,y,w,h,action);
    }
    private void switcher(String key,int x,int y,int w,int h,String[] options,int active,java.util.function.IntConsumer change){
        round(x,y,w,h,12,alpha(field,208));
        if(m.prefs.blocks())round(x,y,w,2,0,alpha(0x020f0c,169));
        int inner=w-8;
        for(int i=0;i<options.length;i++){
            final int option=i;
            int left=x+4+i*inner/options.length, width=(i+1)*inner/options.length-i*inner/options.length;
            center(options[i],left+3,y+(h+9)/2,width-6,14,i==active?tint:muted);
            hit(left,y+3,width,h-6,()->change.accept(option));
            if(i==active){
                int rgb=accent|(m.prefs.dark()?0x52000000:0x34000000);
                segments.add(new Segment(key,left,y+3,width,h-6,rgb));
            }
        }
    }
    private void prepare(BufferedImage image,int w,int h,int x){
        palette();mouseX=x;hits.clear();hoverAreas.clear();segments.clear();start(image,w,h);
    }
    // The game draws the stationary frame and moving page independently.
    void frame(BufferedImage image){
        prepare(image,W,H,0);split=true;navigation.clear();chrome();g.dispose();
    }
    void page(BufferedImage image,int x){
        prepare(image,PAGE_W,PAGE_H,x);split=true;g.translate(-LEFT,-TOP);body();g.dispose();
    }
    void menu(BufferedImage image,int x,int y){
        prepare(image,W,H,x);split=false;chrome();body();g.dispose();
    }
    private void chrome(){
        int[] c=m.prefs.colors();
        Shape clip=g.getClip();
        int arc=radius(50);
        g.clip(new RoundRectangle2D.Float(0,0,W,H,arc,arc));
        int base=m.prefs.dark()?0x0d1019:0xf9f7fb;
        g.setPaint(new LinearGradientPaint(0,0,W,H,new float[]{0,.53f,1},
            new Color[]{alpha(mix(c[6],base,.65),253),alpha(mix(c[7],base,.76),249),alpha(mix(c[8],base,.6),250)}));
        g.fillRect(0,0,W,H);
        if(m.prefs.blocks()){
            for(int i=0;i<W;i+=16)for(int j=0;j<H;j+=16)
                if(((i*7+j*13)/16)%5==0)round(i,j,16,16,0,alpha(0x8bbcb1,7));
            round(0,0,W,4,0,color(0x83c271));round(0,H-5,W,5,0,color(0x081816));
        }else{
            haze(921,78,390,m.prefs.hue(2));haze(91,610,330,m.prefs.hue(1));
            haze(318,4,280,m.prefs.hue(0));
        }
        g.setClip(clip);
        g.setPaint(new GradientPaint(0,0,alpha(WHITE,m.prefs.dark()?81:245),W,H,alpha(WHITE,26)));
        g.draw(new RoundRectangle2D.Double(.65,.65,W-1.3,H-1.3,arc,arc));
        sidebar();footer();
        glass(945,20,38,34,11,surface,m.prefs.dark()?142:208);
        g.setColor(color(muted));g.setStroke(new BasicStroke(1.7f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        g.drawLine(960,33,968,41);g.drawLine(968,33,960,41);
        hoverAreas.add(new Rectangle(945,20,38,34));
    }
    private void body(){
        if(m.screen.equals("playlist"))button(222,21,72,29,"返回",false,m::back);
        int titleX=m.screen.equals("playlist")?309:224;
        strong(heading(),titleX,47,907-titleX,25,ink);
        if(m.screen.equals("home")){
            button(805,20,125,34,m.solo?"耳机模式":"全服同步",false,()->m.page("playback"));
        }
        switch(m.screen){
            case "login": account();break;
            case "settings": settings();break;
            case "playback": playback();break;
            case "lyrics": lyricsPage();break;
            case "comments": commentsPage();break;
            case "queue": songPage(m.queue,false,false);break;
            case "history": songPage(m.history,false,true);break;
            case "library": library();break;
            case "playlist": playlist();break;
            case "search": search();break;
            default: home();
        }
        if(!split&&now()<m.noticeUntil)toast(553,477);
    }
    private void toast(int x,int y){
        round(x,y,421,32,12,alpha(m.prefs.dark()?0x0b1826:0x202843,242));
        center(m.note,x+9,y+21,403,13,WHITE);
    }
    void notice(BufferedImage image){
        start(image,421,32);toast(0,0);g.dispose();
    }
    void sparkle(BufferedImage image){
        start(image,16,16);
        if(m.prefs.blocks()){
            fill(6,1,4,14,0,0xffde87);fill(1,6,14,4,0,0xffde87);
            fill(6,6,4,4,0,WHITE);
        }else{
            Path2D path=new Path2D.Float();path.moveTo(8,0);
            path.quadTo(9,7,16,8);path.quadTo(9,9,8,16);
            path.quadTo(7,9,0,8);path.quadTo(7,7,8,0);
            g.setColor(color(WHITE));g.fill(path);
        }
        g.dispose();
    }
    private String heading(){
        switch(m.screen){
            case "search":return "搜索";
            case "queue":return "全服队列";
            case "library":return "我的歌单";
            case "playlist":return m.library.selected==null?"歌单":m.library.selected.name;
            case "history":return "最近播放";
            case "settings":return "外观与歌词";
            case "playback":return "播放设置";
            case "lyrics":return "歌词";
            case "comments":return m.expandedComment==null?"歌曲评论":"评论详情";
            case "login":return "网易云音乐账号";
            default:return m.track==null?"发现音乐":"正在播放";
        }
    }
    private void sidebar(){
        glass(19,19,180,496,20,surface,m.prefs.dark()?81:170);
        if(m.prefs.blocks()){
            Landscape.cube(g,52,52,19,0xb2e971,0x56a658);
        }else{
            g.setPaint(new GradientPaint(35,37,color(m.prefs.hue(1)),67,69,color(accent)));
            g.fillRoundRect(35,37,32,32,19,19);
            g.setColor(alpha(WHITE,72));g.drawRoundRect(35,37,32,32,19,19);
            wave(42,53,WHITE,2);
        }
        strong("回声",78,62,85,24,ink);
        fill(37,90,7,7,4,m.connected?0x25b686:0x9e8e9e);
        label(m.connected?(m.solo?"耳机模式":"全服同步"):"连接中",51,98,129,13,muted);
        nav("home","音乐首页",118);
        nav("search","搜索",160);
        nav("library","我的歌单",202);
        nav("queue","全服队列",244);
        nav("lyrics","歌词",286);
        nav("history","最近播放",328);
        round(35,374,145,1,0,alpha(muted,m.prefs.dark()?41:31));
        nav("playback","播放设置",386);
        nav("settings","外观与歌词",424);
        String title=m.logged?(m.nick.isEmpty()?"已登录":m.nick):"扫码登录";
        nav("login",title,464);
        if(m.logged&&!m.tier.isEmpty())strong(m.tier,130,487,49,11,memberColor());
    }
    private void nav(String key,String title,int y){
        boolean active=!split&&key.equals(navTarget());
        navigation.put(key,new Segment("nav",29,y,158,36,m.prefs.hue(0)|(m.prefs.dark()?0x39000000:0x32000000)));
        if(active)round(29,y,158,36,11,alpha(accent,45));
        if(m.prefs.blocks())pixelIcon(key,40,y+9);
        else icon(key,41,y+10,active?tint:muted);
        int room=key.equals("login")&&m.logged?69:116;
        text(title,68,y+23,room,14,active?tint:ink,active,false);
        hit(29,y,158,36,()->m.page(key));
    }
    private String navTarget(){
        if(m.screen.equals("playlist"))return m.library.from;
        if(m.screen.equals("comments"))return "lyrics";
        return m.screen;
    }
    void selectNav(){
        segments.clear();
        Segment active=navigation.get(navTarget());
        if(active!=null)segments.add(active);
    }
    private void pixelIcon(String key,int x,int y){
        // Each pair of digits is a row of an 8 by 8 icon.
        String mask;
        int rgb;
        switch(key){
            case "home":mask="0E0A080808387830";rgb=0xadf882;break;
            case "search":mask="38448282423C0603";rgb=0x70eacf;break;
            case "library":mask="004ACA6A6A6A6AFE";rgb=0xffba72;break;
            case "queue":mask="00BE0000BE0000BE";rgb=0x9ad8ff;break;
            case "lyrics":mask="7E8181BD81817E20";rgb=0xffdc85;break;
            case "history":mask="3C42899181423C00";rgb=0xb7a6ff;break;
            case "playback":mask="3C428181C3C3C300";rgb=0x71efe3;break;
            case "settings":mask="20FF200004FF0400";rgb=0xffad7c;break;
            default:mask="3C42423C007EFFFF";rgb=0xf3f4af;
        }
        for(int i=0;i<8;i++){
            int row=Integer.parseInt(mask.substring(i*2,i*2+2),16);
            for(int j=0;j<8;j++)if((row&(128>>j))!=0)
                fill(x+2*j,y+2*i,2,2,0,i>5?mix(rgb,0x17392a,.12):rgb);
        }
    }
    private void icon(String key,int x,int y,int rgb){
        g.setColor(color(rgb));
        g.setStroke(new BasicStroke(1.55f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        switch(key){
            case "home":
                g.drawOval(x,y,15,15);g.drawOval(x+6,y+6,3,3);break;
            case "search":
                g.drawOval(x+1,y+1,10,10);g.drawLine(x+10,y+10,x+15,y+15);break;
            case "library":
                g.drawRoundRect(x+1,y+3,14,11,3,3);g.drawLine(x+4,y,x+12,y);g.drawLine(x+5,y+7,x+11,y+7);
                g.drawLine(x+5,y+10,x+10,y+10);break;
            case "queue":
            case "lyrics":
                for(int row=0;row<3;row++){
                    int left=key.equals("queue")?4:1,top=y+2+row*5;
                    g.drawLine(x+left,top,x+14-row,top);
                    if(left==4)g.fillOval(x,top-1,2,2);
                }
                break;
            case "history":
                g.drawOval(x,y,15,15);g.drawLine(x+7,y+4,x+7,y+8);g.drawLine(x+7,y+8,x+11,y+9);break;
            case "playback":
                g.drawArc(x+1,y+1,13,14,0,180);g.fillRoundRect(x,y+7,4,8,3,3);g.fillRoundRect(x+11,y+7,4,8,3,3);break;
            case "settings":
                for(int row=0;row<3;row++){
                    int top=y+2+row*5,handle=x+(row==1?10:5);
                    g.drawLine(x,top,x+15,top);g.fillOval(handle-2,top-2,5,5);
                }
                break;
            default:
                g.drawOval(x+5,y,6,6);g.drawArc(x+1,y+7,14,11,0,180);
        }
    }
    private int memberColor(){
        if("SVIP".equals(m.tier))return m.prefs.dark()?0xffd384:0x854712;
        if("VIP".equals(m.tier))return m.prefs.dark()?0xe3beff:0x6239a5;
        return muted;
    }
    private void wave(int x,int mid,int rgb,int spacing){
        int[] bars={5,11,15,9,5};
        for(int i=0;i<bars.length;i++)fill(x+i*(2+spacing),mid-bars[i]/2,2,bars[i],1,rgb);
    }
    private void cover(int x,int y,int size,int radius){
        tile(m.cover,x,y,size,radius,accent);
    }
    private void tile(BufferedImage image,int x,int y,int size,int radius,int hue){
        radius=radius(radius);
        Shape shape=new RoundRectangle2D.Float(x,y,size,size,radius*2,radius*2);
        if(image!=null){
            g.setPaint(new TexturePaint(image,new Rectangle(x,y,size,size)));g.fill(shape);
        }else{
            Landscape.paint(g,m.prefs,x,y,size,size,Math.abs(hue%3)+1);
            if(size>72)wave(x+size/2-9,y+size*3/4,WHITE,2);
        }
        g.setColor(alpha(WHITE,image==null?62:72));g.setStroke(new BasicStroke(1));
        g.draw(shape);
    }
    private BufferedImage softCover(){
        if(m.cover==backdropSource)return backdropImage;
        backdropSource=m.cover;
        if(backdropSource==null){backdropImage=null;return null;}
        BufferedImage small=new BufferedImage(24,24,BufferedImage.TYPE_INT_RGB);
        Graphics2D paint=small.createGraphics();
        paint.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        paint.drawImage(backdropSource,0,0,24,24,null);paint.dispose();
        float[] weights={.08f,.14f,.18f,.24f,.18f,.14f,.04f};
        BufferedImage horizontal=new ConvolveOp(new Kernel(7,1,weights),ConvolveOp.EDGE_NO_OP,null).filter(small,null);
        backdropImage=new ConvolveOp(new Kernel(1,7,weights),ConvolveOp.EDGE_NO_OP,null).filter(horizontal,null);
        return backdropImage;
    }
    private void home(){
        boolean playing=m.track!=null,blocks=m.prefs.blocks();
        Landscape.paint(g,m.prefs,220,68,765,218,0);
        if(playing){
            for(int d=5;d>0;d--)round(788-d,94+d*2,164+2*d,164,18,alpha(0x081021,24));
            if(!blocks){
                g.setColor(alpha(0x151528,243));g.fillOval(742,100,148,148);
                g.setStroke(new BasicStroke(1));
                for(int i=0;i<13;i++){
                    int r=68-i*3;g.setColor(alpha(WHITE,i%4==1?57:18));g.drawOval(816-r,174-r,r*2,r*2);
                }
            }
            cover(788,95,164,16);
            hit(788,95,164,164,()->m.page("lyrics"));
        }
        round(246,89,116,26,13,alpha(0xffffff,32));
        if(!split)wave(257,102,WHITE,2);
        strong(playing?m.audio.paused?"暂停中":"正在收听":blocks?"方块电台":"回声电台",286,107,73,13,WHITE);
        strong(playing?m.track.name():blocks?"在方块间听歌":"今天想听什么？",245,158,480,33,WHITE);
        label(playing?m.track.artist():"搜索喜欢的音乐，或从推荐歌单开始",247,187,482,16,0xe7eefa);
        if(playing)label(credit(),248,209,480,13,0xe2f9ff);
        button(246,229,115,36,"搜索音乐",true,()->m.page("search"));
        button(372,229,112,36,"我的歌单",false,()->m.page("library"));
        if(playing)button(495,229,112,36,"歌曲评论",false,()->m.page("comments"));
        glass(220,297,765,74,17,surface,m.prefs.dark()?165:206);
        wave(241,334,tint,2);
        if(!split)lyricBlock(272,307,581,53,0);
        button(864,317,101,34,"完整歌词",false,()->m.page("lyrics"));
        recommendPanel();
    }
    private void recommendPanel(){
        strong("推荐歌单",224,400,190,18,ink);
        Library.Page<Library.Playlist> page=m.library.recommended;
        if(page.rows.isEmpty()){
            String status=page.request!=0?"正在加载推荐歌单…":page.error.isEmpty()?"暂时没有推荐歌单":page.error;
            label(status,225,459,605,15,muted);
            if(!page.error.isEmpty())button(859,436,115,32,"重试",false,m::recommend);
            return;
        }
        for(int i=0;i<Math.min(3,page.rows.size());i++){
            Library.Playlist list=page.rows.get(i);
            int x=220+i*259,hue=m.prefs.hue(i);
            glass(x,414,247,98,15,surface,m.prefs.dark()?153:210);
            round(x+2,416,243,93,14,alpha(hue,m.prefs.dark()?26:29));
            BufferedImage image=m.playlistCover(list);
            if(image==null)Landscape.paint(g,m.prefs,x+11,425,76,76,i+1);
            else tile(image,x+11,425,76,11,hue);
            wrap(list.name,x+99,444,137,14,ink,2);
            label(list.count>0?list.count+" 首歌曲":"打开歌单",x+99,490,139,12,muted);
            hit(x,414,247,98,()->m.openPlaylist(list));
        }
    }
    private String credit(){
        return m.solo?"私人播放":m.track.by()!=null&&!m.track.by().isEmpty()?"点歌人  "+m.track.by():"全服队列";
    }
    private void footer(){
        glass(19,527,970,73,19,surface,m.prefs.dark()?220:237);
        cover(34,540,46,10);
        String title=m.track==null?"回声播放器":m.track.name();
        strong(title,92,558,209,17,ink);
        label(m.track==null?m.hint():m.track.artist()+"  ·  "+credit(),92,580,209,12,muted);
        if(m.track!=null)hit(29,534,275,56,()->m.page("lyrics"));
        button(325,537,85,33,m.solo?"最近播放":m.muted?"恢复收听":"本机静音",false,
            m.solo?()->m.page("history"):m::toggleSound);
        boolean paused=m.track==null||m.audio.paused||m.muted||!m.audio.playing;
        round(477,530,49,48,24,alpha(accent,m.prefs.dark()?76:49));
        if(m.prefs.blocks())glass(480,532,43,43,0,accent,255);
        else{
        g.setPaint(new GradientPaint(480,532,color(m.prefs.hue(0)),523,575,color(accent)));
        g.fillOval(480,532,43,43);
        g.setColor(alpha(WHITE,82));g.setStroke(new BasicStroke(1));g.drawOval(480,532,43,43);
        }
        g.setColor(Color.WHITE);
        if(paused)g.fillPolygon(new int[]{495,495,511},new int[]{543,562,552},3);
        else{fill(494,544,5,16,2,WHITE);fill(504,544,5,16,2,WHITE);}
        hit(480,531,43,43,m::playPause);
        button(590,537,96,33,m.solo?"搜索选歌":m.owner()?"下一首":"投票切歌",false,
            m.solo?()->m.page("search"):m::skip);
        round(PROGRESS_X,PROGRESS_Y,PROGRESS_W,3,1,alpha(tint,m.prefs.dark()?49:38));
        if(!split)label(clockText(),705,591,106,11,muted);
        String quality=m.qualityLabel();
        if(!quality.isEmpty())label(quality,717,557,105,12,tint);
        label("音量 "+m.prefs.volume+"%",838,555,121,12,muted);
        fill(VOLUME_X,VOLUME_Y,VOLUME_W,4,2,field);
        int n=Math.round(m.prefs.volume*VOLUME_W/100f);
        fill(VOLUME_X,VOLUME_Y,n,4,2,accent);
        fill(VOLUME_X+n-5,VOLUME_Y-3,10,10,5,tint);
        hit(VOLUME_X-6,VOLUME_Y-9,VOLUME_W+12,23,()->volume(mouseX));
    }
    String clockText(){return time(m.position())+" / "+time(m.track==null?0:m.track.ms());}
    void clock(BufferedImage image){
        palette();start(image,116,24);label(clockText(),0,16,115,12,muted);g.dispose();
    }
    private static String time(long value){
        long seconds=value/1000;
        return seconds/60+":"+(seconds%60<10?"0":"")+seconds%60;
    }
    void volume(int x){
        m.prefs.volume=(int)Math.round(100*Settings.unit((x-VOLUME_X)/(double)VOLUME_W));
        m.audio.volume=m.prefs.volume/100f;m.dirty++;
    }
    private void search(){
        switcher("search",223,71,271,35,new String[]{"歌曲","公开歌单"},m.library.searchPlaylists?1:0,i->m.searchType(i==1));
        fill(223,120,640,40,11,surface);
        String hint=m.library.searchPlaylists?"输入公开歌单名称":"输入歌名或歌手";
        label(m.query.isEmpty()?hint:m.query,240,146,606,16,m.query.isEmpty()?muted:ink);
        button(877,120,103,40,"搜索",true,m::search);
        List<String> hints=m.suggestions;
        int chipX=224;
        for(String keyword:hints){
            int width=Math.min(164,38+keyword.codePointCount(0,keyword.length())*13);
            if(chipX+width>983)break;
            button(chipX,171,width,29,keyword,false,()->m.useSuggestion(keyword));
            chipX+=width+8;
        }
        if(m.library.searchPlaylists){
            playlistRows(m.library.search,216);
            pageBar(m.library.search);
        }else songs(m.results,212,6,"输入关键词搜索歌曲",m.pending,false,false);
    }
    private void library(){
        if(!m.library.available){empty("服务器需更新后才能读取歌单",250);return;}
        if(!m.logged){
            empty("登录后查看你创建和收藏的网易云歌单",242);
            button(527,275,147,38,"扫码登录",true,()->m.page("login"));
            return;
        }
        label("你创建和收藏的歌单",225,85,415,15,muted);
        button(865,66,112,30,"刷新",false,()->m.browsePage(m.library.mine.offset));
        playlistRows(m.library.mine,110);
        pageBar(m.library.mine);
    }
    private void playlist(){
        Library.Playlist list=m.library.selected;
        if(list==null){empty("返回搜索或我的歌单打开一份歌单",260);return;}
        label(list.count+" 首歌曲"+(list.owner==null||list.owner.isEmpty()?"":"  ·  "+list.owner),225,85,700,15,muted);
        Library.Page<Song> page=m.library.tracks;
        if(!page.error.isEmpty())empty(page.error,250);
        else songs(page.rows,113,7,"歌单没有可显示的歌曲",page.request!=0,false,false);
        pageBar(page);
    }
    private void playlistRows(Library.Page<Library.Playlist> page,int top){
        List<Library.Playlist> rows=page.rows;
        if(!page.error.isEmpty()){empty(page.error,top+110);return;}
        if(rows.isEmpty()){empty(page.request!=0?"正在读取歌单…":page.loaded?"没有找到歌单":"搜索公开歌单名称",top+109);return;}
        int count=top>150?5:7;
        int start=scroll(rows.size(),count);
        for(int i=start;i<Math.min(start+count,rows.size());i++){
            Library.Playlist list=rows.get(i);int y=top+(i-start)*49;
            row(y);
            tile(m.playlistCover(list),230,y+5,36,7,accent);
            strong(list.name,276,y+20,532,16,ink);
            label(list.count+" 首"+(list.owner==null||list.owner.isEmpty()?"":"  ·  "+list.owner),277,y+38,518,12,muted);
            button(866,y+7,103,31,"打开",false,()->m.openPlaylist(list));
        }
    }
    private void pageBar(Library.Page<?> page){
        int offset=page.offset;
        if(offset>0)button(229,475,93,31,"上一页",false,()->m.browsePage(Math.max(0,offset-Library.PAGE_SIZE)));
        if(page.loaded)center("第 "+(offset/Library.PAGE_SIZE+1)+" 页",537,497,128,13,muted);
        if(page.more)button(876,475,93,31,"下一页",false,()->m.browsePage(offset+Library.PAGE_SIZE));
        if(!page.error.isEmpty())button(681,475,92,31,"重试",false,()->m.browsePage(offset));
    }
    private void songPage(List<Song> rows,boolean queued,boolean recent){
        boolean isQueue=queued||m.screen.equals("queue");
        label(isQueue?"全服正在等待 "+rows.size()+" 首":"仅保存在本次连接",224,84,600,15,muted);
        if(recent&&!rows.isEmpty())button(860,66,119,31,"清除记录",false,()->{m.history.clear();m.scroll=0;});
        songs(rows,111,8,isQueue?"全服队列为空":"还没有播放记录",false,isQueue,recent);
    }
    private void songs(List<Song> rows,int top,int count,String empty,boolean loading,boolean queued,boolean recent){
        if(rows.isEmpty()){empty(loading?"正在读取歌曲…":empty,Math.min(337,top+110));return;}
        int start=scroll(rows.size(),count);
        for(int i=start;i<Math.min(start+count,rows.size());i++){
            Song song=rows.get(i);int y=top+(i-start)*46;
            row(y);
            label(String.valueOf(i+1),236,y+29,33,14,muted);
            strong(song.name(),272,y+19,526,15,ink);
            String detail=song.artist()+"  ·  "+time(song.ms());
            if(queued&&song.by()!=null)detail+="  ·  点歌人 "+song.by();
            label(detail,273,y+37,540,12,muted);
            if(!queued)button(870,y+5,101,32,m.solo?"播放":"点歌",false,()->m.pick(song));
            else if(m.admin||m.me.equals(song.owner()))button(870,y+5,101,32,"撤回",false,()->m.action("remove",song.id()));
        }
        if(rows.size()>count){
            int track=count*46-28,t=track*start/(rows.size()-count);
            fill(981,top+t,3,28,2,muted);
        }
    }
    private int scroll(int size,int capacity){
        m.scroll=Math.max(0,Math.min(m.scroll,Math.max(0,size-capacity)));
        return m.scroll;
    }
    private void row(int y){
        hoverAreas.add(new Rectangle(221,y,755,44));
        round(224,y+43,749,1,0,alpha(muted,m.prefs.dark()?28:32));
    }
    private void empty(String caption,int y){
        center(caption,228,y,742,17,muted);
    }
    private void lyricsPage(){
        switcher("lyrics",222,69,480,35,Settings.MIX,m.prefs.lyricMix,this::mix);
        button(718,69,134,35,m.prefs.visible?"隐藏屏幕歌词":"显示屏幕歌词",false,()->m.lyrics(""));
        if(m.track!=null)button(863,69,116,35,"歌曲评论",false,()->m.page("comments"));
        glass(220,118,766,396,17,surface,m.prefs.dark()?143:167);
        Shape clip=g.getClip();
        g.clip(new RoundRectangle2D.Float(222,120,762,391,radius(30),radius(30)));
        BufferedImage blurred=softCover();
        if(blurred!=null){
            g.setComposite(AlphaComposite.SrcOver.derive(.18f));g.drawImage(blurred,220,118,986,514,3,3,21,21,null);
            g.setComposite(AlphaComposite.SrcOver);
        }
        haze(248,157,289,m.prefs.hue(2));haze(904,471,309,m.prefs.hue(1));g.setClip(clip);
        if(!split)lyricBlock(243,144,718,341,3);
    }
    void words(BufferedImage image){
        boolean home=m.screen.equals("home");
        int width=home?581:718,height=home?53:341;
        palette();start(image,width,height);lyricBlock(0,0,width,height,home?0:3);g.dispose();
    }
    private static final java.time.format.DateTimeFormatter DATE=java.time.format.DateTimeFormatter.ofPattern("yyyy.MM.dd");
    private static String commentDate(long time){
        if(time<=0)return "";
        return DATE.format(java.time.Instant.ofEpochMilli(time).atZone(java.time.ZoneId.systemDefault()));
    }
    private static String compact(long value){
        if(value<10000)return Long.toString(value);
        long unit=value>=100000000?100000000:10000;
        long tenth=value/(unit/10)%10;
        return value/unit+(tenth==0?"":"."+tenth)+(unit==10000?"万":"亿");
    }
    private void commentsPage(){
        if(m.track==null){empty("播放一首歌曲后可查看评论",265);return;}
        if(!m.discovery){empty("服务器需要更新才能查看评论",265);return;}
        if(m.expandedComment==null){
            if(m.commentTotal>0)label(compact(m.commentTotal)+" 条",344,45,276,15,muted);
            switcher("commentSort",711,19,217,36,new String[]{"热门","最新"},m.hotComments?0:1,i->m.commentSort(i==0));
        }else button(813,19,115,36,"返回评论",false,m::back);
        glass(220,67,765,65,16,surface,m.prefs.dark()?152:205);
        Shape old=g.getClip();
        g.clip(new RoundRectangle2D.Float(222,69,761,60,radius(29),radius(29)));
        BufferedImage blur=softCover();
        if(blur!=null){
            g.setComposite(AlphaComposite.SrcOver.derive(m.prefs.dark()?.22f:.14f));
            g.drawImage(blur,220,67,985,132,3,6,21,18,null);
            g.setComposite(AlphaComposite.SrcOver);
        }
        g.setPaint(new GradientPaint(221,69,alpha(m.prefs.hue(0),39),947,132,alpha(m.prefs.hue(2),23)));
        g.fillRect(220,67,765,65);g.setClip(old);
        cover(232,76,46,9);
        strong(m.track.name(),291,94,521,17,ink);
        label(m.track.artist(),292,115,521,13,muted);
        hit(231,75,590,48,()->m.page("lyrics"));
        button(841,82,127,34,"查看歌词",false,()->m.page("lyrics"));

        glass(220,142,765,326,17,surface,m.prefs.dark()?121:177);
        if(m.expandedComment!=null){commentDetail(m.expandedComment);return;}
        List<Comment> rows=m.comments.rows;
        if(!m.comments.error.isEmpty()){
            empty(m.comments.error,279);
            button(537,306,132,34,"重新读取",false,()->m.readComments(m.requestedOffset));
            return;
        }
        if(rows.isEmpty()){
            empty(m.loadingComments()?"正在读取评论…":m.hotComments?"还没有热评，看看最新留言吧":"还没有人留言",304);
            if(!m.loadingComments()&&!m.hotComments&&m.comments.offset>0)button(540,334,126,34,"上一页",false,()->m.turnComments(-1));
            return;
        }
        int start=scroll(rows.size(),COMMENT_ROWS);
        int end=Math.min(start+COMMENT_ROWS,rows.size());
        for(int i=start;i<end;i++){
            Comment c=rows.get(i);int y=143+(i-start)*81;
            if(i>start)round(287,y,672,1,0,alpha(muted,45));
            author(c,238,y+13,34);
            strong(c.author,287,y+26,348,14,ink);
            label(commentDate(c.time),669,y+25,130,12,muted);
            hearts(c.likes,863,y+19);
            wrap(c.text,287,y+49,658,15,ink,2);
            if(!m.loadingComments())hit(227,y+2,741,78,()->m.openComment(c));
        }
        scrollMark(start,rows.size(),COMMENT_ROWS,151,307);
        String range=(m.hotComments?"热评  ":"最新  ")+(m.comments.offset+start+1)+" – "+(m.comments.offset+end);
        if(m.hotComments)range+="  /  "+rows.size();
        else if(m.commentTotal>0)range+="  /  "+m.commentTotal;
        commentFooter(m.loadingComments()?"正在读取评论…":range);
    }
    private void author(Comment c,int x,int y,int size){
        String name=c.author==null||c.author.isEmpty()?"乐":c.author;
        int hue=m.prefs.hue(Math.floorMod(name.hashCode(),3));
        int base=mix(surface,hue,m.prefs.dark()?.36:.32);
        round(x,y,size,size,size/2,color(base));
        if(m.prefs.blocks()){
            fill(x+2,y+2,size-4,2,0,hue);
            round(x+2,y+size-4,size-4,2,0,alpha(0x051e1d,87));
        }
        center(name.substring(0,name.offsetByCodePoints(0,1)),x,y+size/2+5,size,15,ink);
    }
    private void hearts(long likes,int x,int y){
        int pink=m.prefs.dark()?0xffa7ae:0xc44c68;
        Path2D heart=new Path2D.Float();
        heart.moveTo(x+7,y+7);
        heart.curveTo(x-10,y-4,x+3,y-11,x+7,y-4);
        heart.curveTo(x+11,y-11,x+24,y-4,x+7,y+7);
        g.setColor(color(pink));g.fill(heart);
        label(m.expandedComment!=null?Long.toString(likes):compact(likes),x+22,y+5,77,13,muted);
    }
    private void scrollMark(int first,int all,int visible,int top,int height){
        if(all<=visible)return;
        int length=Math.max(24,height*visible/all);
        int y=top+(height-length)*first/(all-visible);
        round(974,top,3,height,2,alpha(muted,37));
        round(974,y,3,length,2,alpha(tint,155));
    }
    private void commentFooter(String status){
        label(status,228,498,455,14,muted);
        if(m.turnAvailable(-1))button(746,476,108,34,"上一页",false,()->m.turnComments(-1));
        if(m.turnAvailable(1))button(867,476,108,34,"下一页",false,()->m.turnComments(1));
    }
    private Comment measuredComment;
    private java.awt.font.FontRenderContext measuredContext;
    private List<String> measuredLines;
    private boolean quote;
    private void commentDetail(Comment c){
        author(c,242,159,40);
        strong(c.author,296,176,515,17,ink);
        label(commentDate(c.time),297,196,377,13,muted);
        hearts(c.likes,863,178);
        round(242,213,716,1,0,alpha(muted,50));
        if(c!=measuredComment||!g.getFontRenderContext().equals(measuredContext)){
            measuredContext=g.getFontRenderContext();measuredComment=c;
            g.setFont(fonts.computeIfAbsent(42,k->new Font(FACE,Font.PLAIN,21)));
            measuredLines=commentLines(c.text,586);
            quote=measuredLines.size()<=4;
            if(!quote){
                g.setFont(fonts.computeIfAbsent(34,k->new Font(FACE,Font.PLAIN,17)));
                measuredLines=commentLines(c.text,699);
            }
        }
        List<String> lines=measuredLines;
        int visible=8;
        m.detailMax=Math.max(0,lines.size()-visible);
        m.detailScroll=Math.min(m.detailScroll,m.detailMax);
        int end=Math.min(lines.size(),m.detailScroll+visible);
        if(quote){
            Shape clip=g.getClip();g.clip(new RoundRectangle2D.Float(224,216,757,247,radius(25),radius(25)));
            haze(290,411,234,m.prefs.hue(2));haze(920,281,221,m.prefs.hue(1));g.setClip(clip);
            int quoteColor=mix(surface,tint,.63);
            center("“",254,300,60,54,quoteColor);
            center("”",893,432,60,54,quoteColor);
            int y=346-17*(lines.size()-1);
            for(int i=0;i<lines.size();i++)labelCentered(lines.get(i),305,y+i*34,596,21,ink);
        }else{
            for(int i=m.detailScroll;i<end;i++)
                label(lines.get(i),251,247+(i-m.detailScroll)*28,705,17,ink);
            scrollMark(m.detailScroll,lines.size(),visible,225,220);
        }
        int index=m.comments.rows.indexOf(c);
        int count=m.comments.rows.size();
        if(lines.size()>visible)commentFooter("第 "+(m.detailScroll+1)+" – "+end+" 行  /  "+lines.size()+" 行");
        else{
            String status=m.hotComments?"热评  "+(index+1)+"  /  "+count:"最新  第 "+(m.comments.offset+index+1)+" 条";
            label(status,228,498,445,14,muted);
            if(index>0)button(746,476,108,34,"上一条",false,()->m.adjacentComment(-1));
            if(index<count-1)button(867,476,108,34,"下一条",false,()->m.adjacentComment(1));
        }
    }
    private List<String> commentLines(String value,int width){
        List<String> result=new ArrayList<>();
        FontMetrics metrics=g.getFontMetrics();
        for(String paragraph:value.split("\n",-1)){
            if(paragraph.isEmpty()){result.add("");continue;}
            int start=0;
            while(start<paragraph.length()){
                int end=start;
                while(end<paragraph.length()){
                    int next=paragraph.offsetByCodePoints(end,1);
                    if(end>start&&metrics.stringWidth(paragraph.substring(start,next))>width)break;
                    end=next;
                }
                if(end<paragraph.length()&&"，。？！、：；）”》".indexOf(paragraph.charAt(end))>=0){
                    int before=paragraph.offsetByCodePoints(end,-1);
                    if(before>start)end=before;
                }
                result.add(paragraph.substring(start,end));start=end;
            }
        }
        return result;
    }
    private void wrap(String s,int x,int baseline,int width,int size,int color,int count){
        g.setFont(fonts.computeIfAbsent(size*2,key->new Font(FACE,Font.PLAIN,size)));
        int at=0;
        for(int line=0;line<count&&at<s.length();line++){
            int end=at;
            while(end<s.length()){
                int next=s.offsetByCodePoints(end,1);
                if(end>at&&g.getFontMetrics().stringWidth(s.substring(at,next))>width)break;
                end=next;
            }
            String text=s.substring(at,end)+(line+1==count&&end<s.length()?"…":"");
            label(text,x,baseline+line*(size+5),width,size,color);at=end;
        }
    }
    private void lyricBlock(int x,int y,int w,int h,int neighbors){
        List<Lyric> rows=m.displayedLines();
        int idx=m.index(),lineH=neighbors==1?48:50;
        if(rows.isEmpty()){
            center(m.track==null?"播放歌曲后显示歌词":m.prefs.lyricMix==1?"这首歌没有翻译歌词":"这首歌没有可显示的歌词",x,y+h/2+6,w,17,muted);
            return;
        }
        Shape clip=g.getClip();g.clipRect(x,y,w,h);
        int mid=y+h/2;
        for(int i=Math.max(0,idx-neighbors-1);i<=Math.min(rows.size()-1,idx+neighbors+1);i++){
            Lyric row=rows.get(i);double delta=i-idx+shift(idx);
            int at=mid+6+(int)Math.round(delta*lineH);
            String pair=m.paired(row);
            boolean active=i==idx;
            center(row.text(),x,at-(pair.isEmpty()?0:7),w,active?23:16,active?ink:muted);
            if(!pair.isEmpty())labelCentered(pair,x,at+14,w,active?15:13,active?tint:muted);
        }
        g.setClip(clip);
    }
    private void labelCentered(String s,int x,int y,int w,int size,int color){text(s,x,y,w,size,color,false,true);}
    double shift(int idx){
        List<Lyric> rows=m.displayedLines();
        if(m.prefs.motion==0||idx<=0||idx>=rows.size())return 0;
        double f=Settings.unit((m.position()+60-rows.get(idx).at())/450d);
        return Math.pow(1-f,3);
    }
    private void mix(int i){m.prefs.lyricMix=i;m.saveSettings();}
    private void settings(){
        Settings p=m.prefs;
        glass(220,71,766,443,17,surface,m.prefs.dark()?115:149);
        strong("主题",237,97,200,16,ink);
        for(int i=0;i<Settings.THEMES.length;i++){
            final int option=i;
            int x=236+i*92;
            round(x,106,86,53,10,alpha(surface,220));
            for(int j=0;j<3;j++)round(x+17+j*18,115,16,13,i==7?0:5,color(Settings.ACCENTS[i][j]));
            center(Settings.THEMES[i],x+1,149,84,i==5||i==6?11:12,i==p.theme?tint:ink);
            hit(x,106,86,53,()->{p.theme=option;m.saveSettings();});
            if(i==p.theme)segments.add(new Segment("theme",x,106,86,53,p.hue(0)|0x40000000));
        }
        label("歌词样式",238,190,98,15,muted);
        switcher("style",342,167,622,36,Settings.STYLES,p.style,i->{p.style=i;p.visible=true;m.saveSettings();});
        label("歌词组合",238,236,98,15,muted);
        switcher("mix",342,212,622,36,Settings.MIX,p.lyricMix,this::mix);
        lyricSlider(272,"大小",p.scale,60);
        lyricSlider(312,"背景浓度",p.opacity,0);
        label("动画",238,365,98,15,muted);
        switcher("motion",342,342,622,36,Settings.MOTION,p.motion,i->{p.motion=i;m.saveSettings();});
        button(237,399,142,36,p.visible?"隐藏歌词":"显示歌词",false,()->m.lyrics(""));
        button(392,399,142,36,"底部居中",false,()->{p.x=.5;p.y=1;m.saveSettings();});
        button(547,399,166,36,"预览并拖动定位",true,()->m.page("position"));
        button(811,399,153,36,"恢复默认外观",false,()->{
            Settings defaults=new Settings();
            defaults.quality=p.quality;defaults.volume=p.volume;
            m.prefs=defaults;m.saveSettings();
        });
        label("外观设置按角色保存在本机",239,471,632,14,muted);
    }
    private void lyricSlider(int y,String title,int value,int min){
        label(title,238,y+6,110,15,muted);
        float percent=(value-min)/100f;
        int n=Math.round(percent*551);
        fill(345,y-3,551,6,3,field);
        fill(345,y-3,n,6,3,accent);
        fill(338+n,y-7,14,14,7,tint);
        center(value+"%",905,y+6,59,14,ink);
    }
    void sliderValue(int row,int x){
        int v=(int)Math.round(100*Settings.unit((x-345)/551d));
        if(row==1)m.prefs.scale=60+v;else m.prefs.opacity=v;
        m.changed();
    }
    private void playback(){
        glass(220,72,766,441,17,surface,m.prefs.dark()?133:162);
        if(!m.playback){empty("当前服务器需更新后才能使用播放设置",173);return;}
        strong("收听模式",239,111,224,19,ink);
        switcher("mode",240,126,723,39,new String[]{"全服同步","耳机模式"},m.solo?1:0,i->m.mode(i==1));
        label(m.solo?"搜索结果和歌单歌曲只在你的客户端播放":"跟随服务器的队列、暂停状态和进度",240,191,719,14,muted);
        strong("播放音质",239,233,230,19,ink);
        qualityGrid();
        String current=m.qualityLabel();
        if(m.qualityDue!=0||m.streamSeq!=0||m.soloSeq!=0)current="正在请求音源…";
        label(current.isEmpty()?"开始播放后显示实际音质":current,240,419,702,16,ink);
        label(m.decoderHint(),240,452,702,14,muted);
        button(814,462,149,34,m.solo?"重新连接音源":"重新同步",false,m::requestAudio);
    }
    private void qualityGrid(){
        int n=Settings.QUALITY_LABELS.length;
        for(int row=0;row<3;row++)round(240,249+row*48,Math.min(4,n-row*4)*181-6,41,11,alpha(field,207));
        for(int i=0;i<n;i++){
            final int q=i;
            int y=252+i/4*48,x=243+i%4*181;
            boolean active=i==m.prefs.quality;
            center(Settings.QUALITY_LABELS[i],x+5,y+22,159,14,active?tint:ink);
            hit(x,y,169,35,()->m.quality(q));
            if(active)segments.add(new Segment("quality",x,y,169,35,accent|(m.prefs.dark()?0x53000000:0x35000000)));
        }
    }
    private void account(){
        glass(220,72,766,440,19,surface,m.prefs.dark()?144:175);
        Landscape.paint(g,m.prefs,238,90,296,403,0);
        if(m.logged){
            g.setPaint(new GradientPaint(0,214,alpha(0x061925,0),0,415,alpha(0x061925,204)));
            g.fill(new RoundRectangle2D.Float(238,90,296,403,radius(38),radius(38)));
            if(m.prefs.blocks())Landscape.cube(g,386,234,45,0xacea78,0x3d9b68);
            else{
                round(344,192,84,84,42,alpha(0x10132c,195));
                wave(377,234,WHITE,2);
            }
            center(m.nick.isEmpty()?"网易云账号":m.nick,248,322,276,24,WHITE);
            String tier="SVIP".equals(m.tier)?"SVIP 超级黑胶会员":"VIP".equals(m.tier)?"VIP 黑胶会员":m.tier;
            center(tier.isEmpty()?"权益待确认":tier,249,353,274,15,0xffecb5);
            strong("账号已连接",565,158,380,25,ink);
            label("使用当前账号的歌单和播放权益",566,194,390,15,muted);
            button(565,224,151,38,"我的歌单",true,()->m.page("library"));
            button(729,224,152,38,"刷新会员状态",false,m::member);
            button(566,420,132,37,"退出账号",false,m::logout);
        }else{
            int qx=271,qy=159,size=230;
            fill(qx,qy,size,size,14,WHITE);
            if(m.code!=null){
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
                g.drawImage(m.code,qx+9,qy+9,size-18,size-18,null);
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            }else wave(377,274,accent,2);
            strong("扫码登录",565,157,381,27,ink);
            label(m.loginStatus,566,194,388,16,muted);
            button(565,224,138,38,"刷新二维码",true,m::qr);
            label("请仅在你信任的服务器上扫码。",567,449,379,14,muted);
        }
        round(565,291,389,1,0,alpha(muted,50));
        strong("记住登录",566,332,174,18,ink);
        boolean enabled=m.rememberEnabled;
        if(m.rememberAvailable){
            int toggleX=891,toggleY=309;
            round(toggleX,toggleY,57,29,15,color(enabled?accent:mix(field,muted,.47)));
            segments.add(new Segment("remember",toggleX+(enabled?31:3),toggleY+3,23,23,0xffffffff));
            if(!split)fill(toggleX+(enabled?31:3),toggleY+3,23,23,12,WHITE);
            if(m.rememberSeq==0)hit(563,303,391,41,m::toggleRemember);
            else label("正在更新…",756,330,122,13,muted);
        }else label("不可更改",863,330,92,14,muted);
        String detail=!m.rememberLogin?"当前服务器不支持保存登录，仅本次连接有效。":
            !m.rememberAvailable?"当前服务器使用旧版登录设置，请联系服主更新。":
            enabled?"授权按角色加密保存在服务器，下次进服自动登录。":
            "仅本次连接有效，离服后需要重新扫码。";
        wrap(detail,566,365,382,14,muted,2);
    }
    void positionHelp(BufferedImage im){
        start(im,620,56);
        round(0,0,620,56,16,alpha(0x151c27,232));
        center("拖动歌词  ·  方向键微调  ·  回车保存  ·  Esc 取消",8,35,604,19,WHITE);
        g.dispose();
    }
    private void shadow(String s,int x,int y,int w,int sz,int rgb,boolean centered){
        text(s,x+1,y+1,w,sz,0x0c1420,true,centered);
        text(s,x,y,w,sz,rgb,true,centered);
    }
    void hud(BufferedImage image){
        Settings p=m.prefs;
        int height=p.height(),index=m.index(),highlight=p.colors()[9];
        List<Lyric> rows=m.displayedLines();
        start(image,620,height);
        round(1,1,618,height-2,17,alpha(p.colors()[10],p.opacity*255/100));
        Lyric line=index>=0&&index<rows.size()?rows.get(index):null;
        String primary=line==null?(m.track==null?"歌词预览":m.prefs.lyricMix==1&&rows.isEmpty()?"暂无翻译歌词":m.track.name()):line.text();
        String secondary=line==null?(m.track==null&&p.lyricMix>=2?"拖动此处改变歌词位置":""):m.paired(line);
        int offset=secondary.isEmpty()?0:10;
        if(p.style==3){
            cover(14,14,76,13);
            shadow(m.track==null?"回声":m.track.artist(),108,31,488,15,WHITE,false);
            shadow(primary,108,66,486,22,highlight,false);
            if(!secondary.isEmpty())shadow(secondary,108,92,486,16,WHITE,false);
        }else if(p.style==0){
            int mid=height/2+7-offset;
            if(index>0)shadow(rows.get(index-1).text(),24,mid-35,572,16,0xc9d2e4,true);
            if(index>=0&&index+1<rows.size())shadow(rows.get(index+1).text(),24,mid+42+offset,572,16,0xc9d2e4,true);
            int drift=(int)(shift(index)*14);
            shadow(primary,18,mid+drift,584,23,highlight,true);
            if(!secondary.isEmpty())shadow(secondary,18,mid+drift+23,584,16,WHITE,true);
        }else{
            int mid=height/2+7-offset;
            shadow(primary,14,mid,592,23,p.style==2?WHITE:highlight,true);
            if(p.style==2&&line!=null){
                long end=index+1<rows.size()?rows.get(index+1).at():m.track.ms();
                double t=Settings.unit((m.position()-line.at())/(double)Math.max(1,end-line.at()));
                int w=g.getFontMetrics().stringWidth(fit(primary,592));
                Shape clip=g.getClip();g.clipRect((620-w)/2,0,(int)(w*t),height);
                center(primary,14,mid,592,23,highlight);
                g.setClip(clip);
            }
            if(!secondary.isEmpty())shadow(secondary,16,mid+24,588,16,WHITE,true);
        }
        g.dispose();
    }
}
