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
        mouseX=x;int i=clickTarget(x,y);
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
        if(m.prefs.layout==1){
            g.clip(new RoundRectangle2D.Float(0,0,W,H,arc,arc));
            round(0,0,W,H,0,alpha(surface,223));
            round(0,0,197,521,0,alpha(field,136));
            round(196,0,1,522,0,alpha(muted,35));
            round(0,521,W,99,0,alpha(surface,242));round(0,521,W,1,0,alpha(muted,41));
            g.setClip(clip);
        }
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
            if(m.prefs.layout==1){
                round(388,20,221,34,17,alpha(field,211));icon("search",404,29,tint);
                label("搜索歌曲或歌单",431,42,165,14,muted);hit(388,20,221,34,()->m.page("search"));
                button(622,20,128,34,"发现音乐",false,()->m.explore(0));
                button(763,20,158,34,"音效与声场",false,()->m.page("studio"));
            }else{
            button(541,20,114,34,"发现音乐",false,()->m.explore(0));
            button(666,20,126,34,"空间音效",false,()->m.page("studio"));
            button(805,20,125,34,m.solo?"耳机模式":"全服同步",false,()->m.page("playback"));
            }
        }
        switch(m.screen){
            case "appearance": appearance();break;
            case "login": account();break;
            case "settings": settings();break;
            case "playback": playback();break;
            case "studio": studio();break;
            case "explore": explore();break;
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
            case "appearance":return "界面与动画";
            case "settings":return "外观与歌词";
            case "playback":return "播放设置";
            case "studio":return "空间音效";
            case "explore":return "发现音乐";
            case "lyrics":return "歌词";
            case "comments":return m.expandedComment==null?"歌曲评论":"评论详情";
            case "login":return "网易云音乐账号";
            default:return "为你推荐";
        }
    }
    private void sidebar(){
        if(m.prefs.layout==1){
            round(28,23,32,32,16,color(accent));wave(35,39,WHITE,2);
            strong("Echo Music",70,46,124,18,ink);
            label("在线音乐",34,85,121,12,muted);
            nav("home","为你推荐",95);nav("search","搜索",133);nav("lyrics","正在播放",171);
            label("我的音乐",34,232,115,12,muted);
            nav("library","我的歌单",243);nav("history","最近播放",281);nav("queue","全服队列",319);
            round(33,368,134,1,0,alpha(muted,42));
            nav("playback","播放设置",378);nav("settings","外观与歌词",417);
            nav("login",m.logged?m.nick:"扫码登录",464);
            if(m.logged&&!m.tier.isEmpty())strong(m.tier,130,487,49,11,memberColor());
            return;
        }
        if(m.prefs.layout==2){
            glass(17,18,181,498,19,surface,202);
            cover(29,30,68,12);
            strong("回声",108,57,80,20,ink);
            label(m.solo?"耳机模式":"全服同步",108,82,80,13,tint);
            nav("home","播放中心",116);nav("search","搜索",156);nav("library","我的歌单",196);
            nav("queue","全服队列",236);nav("lyrics","歌词",276);nav("history","最近播放",316);
            nav("playback","播放设置",376);nav("settings","外观与歌词",416);nav("login",m.logged?m.nick:"扫码登录",458);
            if(m.logged&&!m.tier.isEmpty())strong(m.tier,130,481,49,11,memberColor());
            return;
        }
        glass(19,19,180,496,24,surface,m.prefs.dark()?100:185);
        if(!m.prefs.blocks()){
            Shape orig=g.getClip();g.clip(new RoundRectangle2D.Float(19,19,180,496,48,48));
            haze(38,28,166,m.prefs.hue(0));haze(172,507,110,m.prefs.hue(2));g.setClip(orig);
        }
        if(m.prefs.blocks()){
            Landscape.cube(g,52,52,19,0xb2e971,0x56a658);
        }else{
            g.setPaint(new GradientPaint(35,37,color(m.prefs.hue(1)),67,69,color(accent)));
            g.fillRoundRect(35,37,32,32,19,19);
            g.setColor(alpha(WHITE,72));g.drawRoundRect(35,37,32,32,19,19);
            wave(42,53,WHITE,2);
        }
        strong("回声",78,60,65,23,ink);
        strong("ECHO",137,58,51,11,tint);
        fill(37,90,7,7,4,m.connected?0x25b686:0x9e8e9e);
        label(m.connected?(m.solo?"耳机模式":"全服同步"):"连接中",51,98,129,13,muted);
        nav("home","为你推荐",118);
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
        if(m.screen.equals("appearance"))return "settings";
        if(m.screen.equals("studio"))return "playback";
        if(m.screen.equals("explore"))return "home";
        if(m.screen.equals("playlist"))return m.library.from.equals("explore")?"home":m.library.from;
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
    private void alternateHome(){
        boolean classic=m.prefs.layout==2;
        Library.Page<Library.Playlist> page=m.library.recommended;
        if(classic){
            glass(220,69,765,442,24,surface,170);
            cover(242,95,275,21);
            hit(242,95,275,275,()->m.page(m.track==null?"search":"lyrics"));
            strong(m.track==null?"回声电台":m.track.name(),244,406,279,24,ink);
            label(m.track==null?"搜索一首歌开始播放":m.track.artist(),244,431,279,14,muted);
            button(244,452,128,36,m.track==null?"搜索":m.audio.paused?"继续播放":"暂停",true,m::playPause);
            button(383,452,133,36,m.track==null?"排行榜":"歌曲评论",false,()->{if(m.track==null)m.explore(1);else m.page("comments");});
            strong("推荐歌单",550,117,175,21,ink);
            button(839,92,117,35,"查看全部",false,()->m.explore(0));
            for(int i=0;i<Math.min(4,page.rows.size());i++){
                Library.Playlist list=page.rows.get(i);int y=145+74*i;
                tile(m.playlistCover(list),551,y,59,10,accent);
                strong(list.name,624,y+23,325,16,ink);
                label(list.count+" 首歌曲",624,y+46,285,13,muted);
                hit(546,y-3,410,66,()->m.openPlaylist(list));
            }
            button(550,452,128,36,"每日推荐",false,()->m.explore(2));
            button(690,452,126,36,"私人 FM",false,()->m.explore(3));
            button(829,452,128,36,"我喜欢",false,()->m.explore(4));
        }else{
            String[] names={"每日推荐","私人 FM","排行榜"};
            String[] captions={"每天都有新声音","听你喜欢的歌","正在流行"};
            for(int i=0;i<3;i++){
                final int choice=i;int x=221+i*257;
                Shape old=g.getClip();
                Shape tile=new RoundRectangle2D.Float(x,77,245,135,radius(30),radius(30));
                g.clip(tile);
                int hue=m.prefs.hue(i);
                g.setPaint(new GradientPaint(x,187,color(mix(hue,0x101425,.62)),x+238,77,color(hue)));
                g.fill(tile);
                g.setStroke(new BasicStroke(1.4f));
                for(int j=0;j<14;j++){
                    int r=18+j*5;g.setColor(alpha(WHITE,86-j*4));
                    if(i==0)g.drawRoundRect(x+199-r,184-r,r*2,r*2,r/2,r/2);
                    else if(i==1)g.drawOval(x+196-r,179-r,r*2,r*2);
                    else round(x+113+j*11,116+(13-j)*7,6,106,3,alpha(WHITE,96));
                }
                g.setClip(old);
                strong(names[i],x+19,121,185,23,WHITE);label(captions[i],x+20,148,164,14,0xf8f5ff);
                round(x+20,165,30,30,15,alpha(WHITE,219));g.setColor(color(mix(hue,0, .35)));
                g.fillPolygon(new int[]{x+32,x+32,x+42},new int[]{174,186,180},3);
                hit(x,77,245,135,()->m.explore(choice==2?1:choice+2));
            }
            strong("推荐歌单  ›",222,253,240,20,ink);hit(220,222,180,39,()->m.explore(0));
            button(849,226,132,34,"热门播客",false,()->m.explore(6));
            for(int i=0;i<Math.min(5,page.rows.size());i++){
                Library.Playlist list=page.rows.get(i);int x=222+154*i;
                tile(m.playlistCover(list),x,273,139,12,accent);
                wrap(list.name,x+1,437,138,14,ink,2);
                label(list.count+" 首",x+1,482,131,12,muted);
                hit(x,272,139,216,()->m.openPlaylist(list));
            }
        }
        if(page.rows.isEmpty()){
            int x=classic?560:255;
            label(page.request!=0?"读取中…":page.error.isEmpty()?"暂无推荐":page.error,x,classic?236:344,312,15,muted);
            if(page.request==0)button(x,classic?256:367,112,36,"重新获取",false,m::recommend);
        }
    }
    private void home(){
        if(m.prefs.layout!=0){alternateHome();return;}
        boolean playing=m.track!=null,blocks=m.prefs.blocks();
        Shape shell=new RoundRectangle2D.Float(220,68,765,218,radius(48),radius(48));
        if(blocks)Landscape.paint(g,m.prefs,220,68,765,218,0);
        else{
            Shape original=g.getClip();g.clip(shell);
            BufferedImage art=softCover();
            g.setPaint(new GradientPaint(220,226,color(0x18182e),925,87,color(mix(accent,m.prefs.hue(1),.45))));
            g.fill(shell);
            if(art!=null){
                g.drawImage(art,220,68,985,286,3,5,21,18,null);
            }else{
                for(int i=0;i<38;i++){
                    g.setColor(alpha(WHITE,44-i));g.setStroke(new BasicStroke(1.2f));
                    g.draw(new CubicCurve2D.Float(445,293+i*2,650,99-i*4,706,452-i*9,1005,128-i*2));
                }
            }
            g.setPaint(new LinearGradientPaint(220,68,985,236,new float[]{0,.52f,1},
                new Color[]{alpha(0x101020,233),alpha(0x17132c,153),alpha(0x131327,18)}));
            g.fill(shell);haze(877,193,265,m.prefs.hue(2));
            g.setClip(original);
            g.setColor(alpha(WHITE,90));g.draw(shell);
        }
        if(!blocks){
            g.setPaint(new GradientPaint(755,84,color(0x454251),862,243,color(0x070711)));
            g.fillOval(721,88,176,176);
            g.setStroke(new BasicStroke(1));
            for(int i=0;i<17;i++){
                int r=83-i*3;g.setColor(alpha(WHITE,i%4==1?53:19));g.drawOval(809-r,176-r,r*2,r*2);
            }
            g.setColor(color(m.prefs.hue(1)));g.fillOval(778,145,62,62);
        }
        if(playing||!blocks){
            for(int d=6;d>0;d--)round(781-d,91+d,171+2*d,171,18,alpha(0x081021,18));
            if(playing){
                cover(781,91,171,18);
                hit(781,91,171,171,()->m.page("lyrics"));
            }else{
                BufferedImage preview=m.library.recommended.rows.isEmpty()?null:m.playlistCover(m.library.recommended.rows.get(0));
                tile(preview,781,91,171,18,m.prefs.hue(1));
                hit(781,91,171,171,()->m.explore(0));
            }
        }
        round(246,89,128,26,13,alpha(WHITE,32));
        if(!split)wave(257,102,WHITE,2);
        strong(playing?m.audio.paused?"暂停中":"正在收听":blocks?"方块电台":"回声电台",286,107,81,13,WHITE);
        strong(playing?m.track.name():blocks?"在方块间听歌":"今天，听点什么？",245,157,467,33,WHITE);
        label(playing?m.track.artist():"从每一天的推荐，听到属于你的歌",247,187,462,16,0xe7eefa);
        if(playing)label(credit(),248,208,462,13,0xe2f9ff);
        heroButton(246,"每日推荐",true,()->m.explore(2));
        heroButton(362,"私人 FM",false,()->m.explore(3));
        heroButton(478,playing?"歌曲评论":"排行榜",false,()->{if(playing)m.page("comments");else m.explore(1);});
        heroButton(594,playing?(m.liked.contains(m.track.id())?"取消喜欢":"喜欢歌曲"):"热门播客",false,
            ()->{if(playing)m.like();else m.explore(6);});
        glass(220,297,765,74,20,surface,m.prefs.dark()?165:206);
        if(playing){
            wave(241,334,tint,2);
            if(!split)lyricBlock(272,307,581,53,0);
            button(864,317,101,34,"完整歌词",false,()->m.page("lyrics"));
        }else{
            String[] titles={"搜索音乐","我喜欢","我的歌单","听歌记录"};
            for(int i=0;i<4;i++){
                final int item=i;
                int x=228+i*188;
                round(x+15,315,39,39,14,alpha(m.prefs.hue(i%3),48));
                icon(new String[]{"search","lyrics","library","history"}[i],x+26,326,tint);
                strong(titles[i],x+65,340,109,16,ink);
                if(i!=3)round(x+185,319,1,30,0,alpha(muted,42));
                hit(x,302,183,62,()->{if(item==0)m.page("search");else if(item==2)m.page("library");else m.explore(item==1?4:5);});
            }
        }
        recommendPanel();
    }
    private void heroButton(int x,String title,boolean main,Runnable task){
        round(x,227,106,36,18,alpha(main?WHITE:0x121222,main?242:142));
        g.setStroke(new BasicStroke(1));g.setColor(alpha(WHITE,89));
        g.draw(new RoundRectangle2D.Float(x,227,106,36,radius(36),radius(36)));
        center(title,x+4,250,98,14,main?0x242238:WHITE);hit(x,227,106,36,task);
    }
    private void recommendPanel(){
        label("查看全部  ›",891,400,90,14,tint);
        hit(878,377,105,32,()->m.explore(0));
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
        if(m.prefs.layout!=1)glass(19,527,970,73,25,surface,m.prefs.dark()?229:241);
        if(m.prefs.layout!=1&&!m.prefs.blocks()&&m.cover!=null){
            Shape before=g.getClip();g.clip(new RoundRectangle2D.Float(19,527,970,73,50,50));
            g.setComposite(AlphaComposite.SrcOver.derive(.105f));g.drawImage(softCover(),19,527,989,600,4,7,20,17,null);
            g.setComposite(AlphaComposite.SrcOver);g.setClip(before);
        }
        cover(34,540,46,10);
        String title=m.track==null?"回声播放器":m.track.name();
        strong(title,92,558,209,17,ink);
        label(m.track==null?m.hint():m.track.artist()+"  ·  "+credit(),92,580,209,12,muted);
        if(m.track!=null)hit(29,534,275,56,()->m.page("lyrics"));
        button(325,537,85,33,m.solo?"上一首":m.muted?"恢复收听":"本机静音",false,
            m.solo?()->m.advance(-1,false):m::toggleSound);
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
        button(590,537,96,33,m.solo||m.owner()?"下一首":"投票切歌",false,m::skip);
        if(m.solo&&m.track!=null)hit(PROGRESS_X,578,PROGRESS_W,19,()->m.seek((mouseX-PROGRESS_X)/(double)PROGRESS_W));
        round(PROGRESS_X,PROGRESS_Y,PROGRESS_W,3,1,alpha(tint,m.prefs.dark()?49:38));
        if(!split)label(clockText(),705,591,106,11,muted);
        button(707,537,111,33,m.actualLabel(),false,()->m.page("playback"));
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
        List<String> hints=m.query.isEmpty()?m.trending:m.suggestions;
        int chipX=224;
        if(m.query.isEmpty()&&!hints.isEmpty()){strong("热搜",225,191,50,14,tint);chipX=276;}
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
    private void explore(){
        Library lib=m.library;
        switcher("discovery",220,68,765,39,Library.LABELS,lib.feed,m::explore);
        Library.Page<?> page=lib.channel();
        if(!m.logged&&lib.feed!=0&&lib.feed!=1&&lib.feed!=6){
            empty("扫码登录，查看你的"+Library.LABELS[lib.feed],238);
            button(528,270,150,38,"扫码登录",true,()->m.page("login"));return;
        }
        if(lib.lists())playlistRows(lib.collections,119);
        else if(!page.error.isEmpty())empty(page.error,251);
        else songs(lib.selections.rows,123,7,"暂时没有歌曲",page.request!=0,false,false);
        button(806,21,121,34,lib.feed==3?"换一组":"刷新",false,()->m.browsePage(page.offset));
        pageBar(page);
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
        label(list.count+(list.station?" 期节目":" 首歌曲")+(list.owner==null||list.owner.isEmpty()?"":"  ·  "+list.owner),225,85,510,15,muted);
        if(m.library.extended)button(822,64,151,33,list.station?(list.subscribed?"取消订阅":"订阅播客"):(list.subscribed?"取消收藏":"收藏歌单"),false,m::collect);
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
            label(list.count+(list.station?" 期":" 首")+(list.owner==null||list.owner.isEmpty()?"":"  ·  "+list.owner),277,y+38,518,12,muted);
            hit(225,y,626,44,()->m.openPlaylist(list));button(866,y+7,103,31,"打开",false,()->m.openPlaylist(list));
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
            if(!queued)hit(225,y,622,44,()->m.pick(song));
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
        if(m.track!=null&&m.library.extended)button(758,20,161,34,m.liked.contains(m.track.id())?"取消喜欢":"喜欢歌曲",false,m::like);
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
            if(active&&m.prefs.style==2&&m.track!=null){
                double t=karaoke(row,i+1<rows.size()?rows.get(i+1).at():m.track.ms());
                int width=g.getFontMetrics().stringWidth(fit(row.text(),w));
                Shape before=g.getClip();g.clipRect(x+(w-width)/2,at-30,(int)(width*t),36);
                center(row.text(),x,at-(pair.isEmpty()?0:7),w,23,tint);
                g.setClip(before);
            }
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
    private void appearance(){
        Settings p=m.prefs;
        button(790,20,139,34,"返回外观",false,()->m.page("settings"));
        glass(220,70,766,446,20,surface,p.dark()?169:181);
        String[] labels={"播放器风格","页面切换","窗口开关","灵动岛样式"};
        for(int i=0;i<4;i++)label(labels[i],237,108+i*47,116,15,muted);
        switcher("layout",355,85,610,36,Settings.LAYOUTS,p.layout,i->{p.layout=i;m.saveSettings();});
        switcher("route",355,132,610,36,Settings.ROUTES,p.route,i->{p.route=i;if(i!=0&&p.motion==0)p.motion=1;m.saveSettings();});
        switcher("opening",355,179,610,36,Settings.OPENINGS,p.opening,i->{p.opening=i;if(i!=0&&p.motion==0)p.motion=1;m.saveSettings();});
        switcher("capsule",355,226,610,36,Settings.CAPSULES,p.islandStyle,i->{p.islandStyle=i;m.saveSettings();});
        int[] values={p.pageSpeed,p.menuSpeed,p.expandSpeed,p.collapseSpeed};
        String[] titles={"页面切换速度","窗口开关速度","灵动岛展开","灵动岛收起"};
        for(int i=0;i<4;i++){
            int y=294+i*39;
            int width=(values[i]-(i<2?30:40))*465/(i<2?270:210);
            label(titles[i],237,y+5,130,15,muted);
            round(368,y-3,465,6,3,alpha(muted,45));fill(368,y-3,width,6,3,accent);
            round(358+width,y-10,20,20,10,alpha(accent,75));fill(361+width,y-7,14,14,7,tint);
            strong(String.format(Locale.ROOT,"%.2f ×",values[i]*.01),866,y+5,85,15,tint);
        }
        label("窗口缩放",237,483,114,15,muted);
        switcher("adaptive",353,459,302,36,new String[]{"跟随游戏","自适应"},p.adaptive?1:0,i->{p.adaptive=i==1;m.saveSettings();});
        button(760,459,197,36,p.motion==0?"开启动画":"关闭全部动画",false,()->{p.motion=p.motion==0?1:0;m.saveSettings();});
    }
    void speed(int row,int x){
        Settings p=m.prefs;double fraction=Settings.unit((x-368)/465d);
        int value=(int)Math.round(fraction*(row<2?270:210))+(row<2?30:40);
        switch(row){case 0:p.pageSpeed=value;break;case 1:p.menuSpeed=value;break;case 2:p.expandSpeed=value;break;case 3:p.collapseSpeed=value;break;}
        m.dirty++;
    }
    private void settings(){
        button(688,20,237,34,"界面风格 · 动画 · 灵动岛",true,()->m.page("appearance"));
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
            defaults.quality=p.quality;defaults.volume=p.volume;defaults.order=p.order;
            defaults.space=p.space;defaults.room=p.room;defaults.direction=p.direction;defaults.bass=p.bass;defaults.treble=p.treble;
            m.prefs=defaults;m.saveSettings();
        });
        label("灵动岛  F9",238,483,101,15,muted);
        switcher("island",342,459,622,36,Settings.ISLANDS,p.island,i->{p.island=i;m.saveSettings();});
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
    private void studio(){
        Settings p=m.prefs;
        button(781,20,148,34,"播放与音质",false,()->m.page("playback"));
        Shape shell=new RoundRectangle2D.Float(220,70,765,134,radius(40),radius(40));
        g.setPaint(new GradientPaint(220,70,color(0x18162c),985,204,color(mix(accent,0x071a28,.55))));
        g.fill(shell);
        Shape old=g.getClip();g.clip(shell);
        haze(844,133,213,p.hue(2));
        for(int i=0;i<13;i++){
            g.setStroke(new BasicStroke(1.3f));g.setColor(alpha(WHITE,32+i*6));
            g.draw(new Ellipse2D.Double(818-i*13,120-i*4,74+i*26,28+i*8));
        }
        g.setClip(old);wave(845,134,WHITE,3);
        strong(Settings.DIRECTION[p.direction],245,115,390,27,WHITE);
        label(new String[]{"保留原始左右声道，可独立调节音色","用耳机听到更宽的左右声场","声源固定在当前朝向，转身时听感随之变化","声音每 18 秒环绕一周，戴耳机效果更明显"}[p.direction],246,148,451,15,0xe0e2fa);
        label("本机实时处理   /   "+(m.audio.signal.isEmpty()?"等待音源":m.audio.signal),246,181,460,13,0xd1deeb);
        switcher("stage",220,216,765,41,Settings.DIRECTION,p.direction,i->{
            p.direction=i;if(i!=0&&p.space==0)p.space=76;m.saveSettings();
        });
        glass(220,270,765,242,19,surface,p.dark()?157:202);
        String[] titles={"声场强度","空间混响","低音","高音"};
        int[] values={p.space,p.room,p.bass,p.treble};
        for(int i=0;i<4;i++){
            int y=303+i*43,v=values[i],width=i<2?485*v/100:485*(v+6)/12;
            label(titles[i],245,y+5,110,15,ink);
            round(353,y-3,485,6,3,alpha(muted,45));
            fill(353,y-3,width,6,3,i==0&&p.direction==0?muted:accent);
            round(343+width,y-10,20,20,10,alpha(accent,75));fill(346+width,y-7,14,14,7,tint);
            strong(i<2?v+"%":(v>0?"+":"")+v+" dB",868,y+5,89,15,tint);
            hoverAreas.add(new Rectangle(343,y-13,504,26));
        }
        String[] names={"原声","清澈人声","现场","环绕影院"};
        int[][] profiles={{0,0,0,0,0},{1,34,5,-2,3},{2,79,53,2,1},{3,88,31,4,2}};
        for(int i=0;i<4;i++){
            int[] v=profiles[i];
            button(243+i*181,460,170,35,names[i],false,()->{
                p.direction=v[0];p.space=v[1];p.room=v[2];p.bass=v[3];p.treble=v[4];m.saveSettings();
            });
        }
    }
    void adjust(int row,int x){
        Settings p=m.prefs;
        double value=Settings.unit((x-353)/485d);
        switch(row){
            case 0:p.space=(int)Math.round(100*value);if(p.space>0&&p.direction==0)p.direction=1;break;
            case 1:p.room=(int)Math.round(100*value);break;
            case 2:p.bass=(int)Math.round(12*value)-6;break;
            case 3:p.treble=(int)Math.round(12*value)-6;break;
        }
        m.dirty++;
    }
    private void playback(){
        glass(220,72,766,441,17,surface,m.prefs.dark()?133:162);
        if(!m.playback){empty("当前服务器需更新后才能使用播放设置",173);return;}
        strong("收听模式",239,111,224,19,ink);
        switcher("mode",240,126,723,39,new String[]{"全服同步","耳机模式"},m.solo?1:0,i->m.mode(i==1));
        label(m.solo?"当前页播放顺序":"跟随服务器的队列、暂停状态和进度",240,191,719,14,muted);
        strong("播放音质",239,233,230,19,ink);
        qualityGrid();
        String current=m.qualityLabel();
        if(m.qualityDue!=0||m.streamSeq!=0||m.soloSeq!=0)current="正在请求音源…";
        label(current.isEmpty()?"开始播放后显示实际音质":current,240,419,702,16,ink);
        label(m.decoderHint(),240,448,702,14,muted);
        label(m.qualityReason,240,482,555,14,muted);
        button(783,19,146,36,"空间音效",true,()->m.page("studio"));
        if(m.solo)switcher("order",505,173,458,34,Settings.ORDERS,m.prefs.order,i->{m.prefs.order=i;m.saveSettings();});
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
    void miniPlayer(BufferedImage image,int hover,int preview){
        start(image,532,196);palette();
        if(m.track==null){g.dispose();return;}
        Shape shell=new RoundRectangle2D.Float(3,3,526,188,radius(60),radius(60));
        g.setPaint(new GradientPaint(0,0,alpha(mix(0x0b0c19,accent,.19),251),532,156,alpha(0x090a12,251)));
        g.fill(shell);Shape before=g.getClip();g.clip(shell);
        if(softCover()!=null){
            g.setComposite(AlphaComposite.SrcOver.derive(.16f));g.drawImage(softCover(),0,0,532,194,3,6,21,19,null);
            g.setComposite(AlphaComposite.SrcOver);
        }
        g.setClip(before);g.setColor(alpha(WHITE,84));g.draw(shell);
        cover(21,20,74,18);
        strong(m.track.name(),110,46,337,20,WHITE);
        int idx=m.index();
        label(idx<0?m.track.artist():m.displayedLines().get(idx).text(),110,76,348,16,0xe0e4fc);
        int color=m.prefs.hue(2);
        wave(477,51,color,3);
        int progress=preview<0?(int)(480*m.position()/Math.max(1,m.track.ms())):preview;
        round(24,107,480,5,3,alpha(WHITE,60));fill(24,107,progress,5,3,color);
        if(m.solo)fill(19+progress,104,11,11,6,WHITE);
        String[] titles={m.solo?"上一首":m.muted?"恢复":"静音",m.audio.paused||m.muted?"继续":"暂停",m.solo||m.owner()?"下一首":"投票切歌","歌词","打开"};
        for(int i=0;i<5;i++){
            int x=23+i*98;
            round(x,131,89,39,19,alpha(i==1?color:WHITE,hover==i?105:i==1?67:27));
            center(titles[i],x+3,156,83,16,WHITE);
        }
        g.dispose();
    }
    void island(BufferedImage image,double open){
        palette();start(image,490,108);
        int style=m.prefs.islandStyle;
        int closed=style==1?215:style==0?282:310;
        int w=closed+(int)Math.round((480-closed)*open),x=(490-w)/2,h=58+(int)Math.round(41*open);
        int size=h-18,tx=x+size+22;
        boolean paused=m.audio.paused||m.muted;
        int highlight=m.prefs.hue(2);
        for(int i=4;i>0;i--)round(x-i,5,w+i*2,h+i,30,alpha(0,13));
        Shape shell=new RoundRectangle2D.Float(x,2,w,h,radius(56),radius(56));
        g.setPaint(new GradientPaint(x,2,alpha(mix(0x080914,accent,.17),249),x+w,h,alpha(0x06070c,247)));
        if(style==2)g.setPaint(new GradientPaint(x,2,alpha(mix(accent,0x172736,.71),197),x+w,h,alpha(0x243047,182)));
        if(style==3)g.setPaint(new GradientPaint(x,0,color(0x15162b),x+w,h,color(mix(accent,0x101124,.55))));
        g.fill(shell);
        if(style==2){
            g.setPaint(new GradientPaint(0,2,alpha(WHITE,96),0,h/2f,alpha(WHITE,0)));g.fill(shell);
        }
        g.setColor(alpha(WHITE,style==2?148:64));g.setStroke(new BasicStroke(1.2f));g.draw(shell);
        cover(x+10,11,size,Math.min(size/2,21));
        int idx=m.index();
        String line=idx>=0?m.displayedLines().get(idx).text():m.track.artist();
        String headline=paused?"已暂停  ·  "+m.track.name():m.track.name();
        int width=x+w-tx-62,mid=8+h/2,offset=(int)Math.round(open*15);
        if(open<1){
            g.setComposite(AlphaComposite.SrcOver.derive((float)Settings.unit(1-open*2)));
            strong(style==1?time(m.position()):style==0||idx<0||paused?headline:line,tx,mid,width,17,WHITE);
        }
        g.setComposite(AlphaComposite.SrcOver.derive((float)Settings.unit(open*2)));
        strong(headline,tx,mid-offset-3,width,18,WHITE);
        label(paused?m.track.artist():line,tx,mid+offset-4,width,15,0xd4d9ee);
        g.setComposite(AlphaComposite.SrcOver);
        int bar=x+w-tx-64;
        if(style==4||open>.5){
        round(tx,h-10,bar,3,2,alpha(WHITE,42));
        fill(tx,h-10,(int)(bar*Settings.unit(m.position()/(double)Math.max(1,m.track.ms()))),3,2,highlight);
        }
        for(int i=0;i<5;i++){
            double amplitude=paused?0:m.prefs.motion==0?.4:m.audio.level*(.62+.38*Math.cos(now()*.014+i*1.42));
            int height=5+(int)(amplitude*25);
            fill(x+w-45+i*6,h/2+2-height/2,4,height,2,mix(highlight,WHITE,i*.12));
        }
        g.dispose();
    }
    private double karaoke(Lyric line,long next){
        int[] timing=line.words;
        double at=m.position();
        if(timing==null||timing.length<3)return Settings.unit((at-line.at())/Math.max(1,next-line.at()));
        int previous=0;
        FontMetrics fm=g.getFontMetrics();
        for(int i=0;i+2<timing.length;i+=3){
            int end=Math.max(previous,Math.min(line.text.length(),timing[i+2]));
            if(at<timing[i]+timing[i+1]){
                double part=Settings.unit((at-timing[i])/Math.max(1,timing[i+1]));
                int a=fm.stringWidth(line.text.substring(0,previous)),b=fm.stringWidth(line.text.substring(0,end));
                return Settings.unit((a+(b-a)*part)/Math.max(1,fm.stringWidth(line.text)));
            }
            previous=end;
        }
        return 1;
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
                double t=karaoke(line,end);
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
