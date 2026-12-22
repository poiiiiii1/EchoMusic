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
        g.setColor(color);g.fillRoundRect(x,y,w,h,2*radius,2*radius);
    }
    private void fill(int x,int y,int w,int h,int radius,int rgb){round(x,y,w,h,radius,color(rgb));}
    private void glass(int x,int y,int w,int h,int radius,int rgb,int opacity){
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
        if(primary){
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
    void menu(BufferedImage image,int x,int y){
        palette();mouseX=x;hits.clear();hoverAreas.clear();segments.clear();start(image,W,H);
        int[] c=m.prefs.colors();
        Shape clip=g.getClip();
        g.clip(new RoundRectangle2D.Float(0,0,W,H,54,54));
        int base=m.prefs.dark()?0x0d1019:0xf9f7fb;
        g.setPaint(new LinearGradientPaint(0,0,W,H,new float[]{0,.53f,1},
            new Color[]{alpha(mix(c[6],base,.65),253),alpha(mix(c[7],base,.76),249),alpha(mix(c[8],base,.6),250)}));
        g.fillRect(0,0,W,H);
        haze(919,110,367,accent);
        haze(96,615,295,c[9]);
        g.setClip(clip);
        g.setPaint(new GradientPaint(0,0,alpha(WHITE,m.prefs.dark()?81:245),W,H,alpha(WHITE,26)));
        g.draw(new RoundRectangle2D.Double(.65,.65,W-1.3,H-1.3,54,54));
        sidebar();
        if(m.screen.equals("playlist"))button(222,21,72,29,"返回",false,m::back);
        String heading=heading();
        int titleX=m.screen.equals("playlist")?309:224;
        strong(heading,titleX,48,930-titleX,27,ink);
        glass(945,20,38,34,11,surface,m.prefs.dark()?142:208);
        g.setColor(color(muted));g.setStroke(new BasicStroke(1.7f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        g.drawLine(960,33,968,41);g.drawLine(968,33,960,41);
        hoverAreas.add(new Rectangle(945,20,38,34));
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
        footer();
        if(now()<m.noticeUntil){
            round(553,477,421,32,11,alpha(m.prefs.dark()?0x0b1826:0x202843,238));
            center(m.note,562,498,400,13,WHITE);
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
            case "comments":return "网易云评论";
            case "login":return "网易云音乐账号";
            default:return "正在播放";
        }
    }
    private void sidebar(){
        glass(19,19,180,496,20,surface,m.prefs.dark()?81:170);
        g.setPaint(new GradientPaint(35,37,color(mix(accent,tint,.60)),67,69,color(accent)));
        g.fillRoundRect(35,37,32,32,19,19);
        g.setColor(alpha(WHITE,72));g.drawRoundRect(35,37,32,32,19,19);
        wave(42,53,WHITE,2);
        strong("回声",78,62,85,24,ink);
        fill(37,90,7,7,4,m.connected?0x25b686:0x9e8e9e);
        label(m.connected?(m.solo?"耳机模式":"全服同步"):"连接中",51,98,129,13,muted);
        nav("home","正在播放",118);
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
        boolean active=key.equals(m.screen)||(key.equals(m.library.from)&&m.screen.equals("playlist"));
        if(active){
            round(29,y,158,36,11,alpha(accent,m.prefs.dark()?52:32));
            round(31,y+10,2,16,1,alpha(tint,208));
        }
        icon(key,41,y+10,active?tint:muted);
        int room=key.equals("login")&&m.logged?69:116;
        text(title,68,y+23,room,14,active?tint:ink,active,false);
        hit(29,y,158,36,()->m.page(key));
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
        Shape shape=new RoundRectangle2D.Float(x,y,size,size,radius*2,radius*2);
        if(image!=null){
            g.setPaint(new TexturePaint(image,new Rectangle(x,y,size,size)));g.fill(shape);
        }else{
            int light=mix(hue,0xf6bfde,.37),bottom=mix(hue,0x151528,.60);
            g.setPaint(new GradientPaint(x,y,color(light),x+size*.85f,y+size,color(bottom)));
            g.fill(shape);
            double diameter=size*.72,diskX=x+(size-diameter)*.5,diskY=y+(size-diameter)*.5;
            Ellipse2D disk=new Ellipse2D.Double(diskX,diskY,diameter,diameter);
            g.setPaint(new GradientPaint((float)diskX,(float)diskY,alpha(WHITE,94),
                x+size*.8f,y+size*.72f,alpha(0x080a1a,156)));
            g.fill(disk);g.setColor(alpha(WHITE,85));g.draw(disk);
            int midX=x+size/2,midY=y+size/2;
            for(int i=0;i<4;i++){
                int r=Math.round(size*(.14f+.057f*i));
                g.setColor(alpha(WHITE,58-i*8));g.drawOval(midX-r,midY-r,2*r,2*r);
            }
            int r=Math.max(2,size/13);
            round(midX-r,midY-r,2*r,2*r,r,alpha(WHITE,224));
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
        glass(219,71,767,211,23,surface,m.prefs.dark()?153:189);
        Shape clip=g.getClip();
        g.clip(new RoundRectangle2D.Float(220,72,765,209,44,44));
        BufferedImage blur=softCover();
        if(blur!=null){
            g.setComposite(AlphaComposite.SrcOver.derive(m.prefs.dark()?.46f:.40f));
            g.drawImage(blur,474,60,997,297,3,3,21,21,null);
            g.setComposite(AlphaComposite.SrcOver);
            g.setPaint(new GradientPaint(428,140,alpha(surface,233),824,197,alpha(surface,0)));
            g.fillRect(471,72,517,209);
        }else{
            haze(883,140,275,tint);
            haze(887,245,192,accent);
        }
        g.setClip(clip);
        for(int depth=4;depth>0;depth--)round(771-depth,88+depth*2,184+depth*2,180+depth,20,alpha(0x080a19,17));
        cover(771,85,182,19);
        boolean playing=m.track!=null;
        String subtitle=m.solo?"耳机模式":"全服同步";
        round(244,91,102,27,13,alpha(accent,m.prefs.dark()?64:31));
        fill(255,101,6,6,3,tint);strong(subtitle,269,110,69,12,tint);
        strong(playing?m.track.name():"听点喜欢的",244,159,500,34,ink);
        label(playing?m.track.artist():"打开歌单，或搜索一首歌",246,187,502,16,muted);
        label(playing?credit():"",246,210,482,13,tint);
        button(244,230,112,34,"搜索音乐",true,()->m.page("search"));
        button(366,230,106,34,"我的歌单",false,()->m.page("library"));
        if(playing)button(482,230,106,34,"歌曲评论",false,()->m.page("comments"));
        glass(219,293,767,89,18,surface,m.prefs.dark()?120:170);
        strong("歌词",241,321,100,16,ink);
        button(853,305,110,29,"查看全部",false,()->m.page("lyrics"));
        lyricBlock(245,327,707,46,0);
        recommendPanel();
    }
    private void recommendPanel(){
        glass(219,394,767,119,19,surface,m.prefs.dark()?108:159);
        strong("推荐歌单",241,422,190,16,ink);
        Library.Page<Library.Playlist> page=m.library.recommended;
        if(page.rows.isEmpty()){
            String status=page.request!=0?"正在加载推荐歌单…":page.error.isEmpty()?"暂时没有推荐歌单":page.error;
            label(status,242,472,610,14,muted);
            if(!page.error.isEmpty())button(855,404,106,27,"重试",false,m::recommend);
            return;
        }
        for(int i=0;i<Math.min(3,page.rows.size());i++){
            Library.Playlist list=page.rows.get(i);
            int x=240+i*245;
            glass(x,435,235,61,12,surface,m.prefs.dark()?133:206);
            tile(m.playlistCover(list),x+8,443,45,8,Settings.COLORS[(m.prefs.theme+i)%Settings.COLORS.length][2]);
            strong(list.name,x+63,460,156,13,ink);
            label(list.count>0?list.count+" 首歌曲":"打开歌单",x+63,479,156,12,muted);
            hit(x,435,235,61,()->m.openPlaylist(list));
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
        g.setPaint(new GradientPaint(480,532,color(mix(accent,WHITE,.18)),523,575,color(accent)));
        g.fillOval(480,532,43,43);
        g.setColor(alpha(WHITE,82));g.setStroke(new BasicStroke(1));g.drawOval(480,532,43,43);
        g.setColor(Color.WHITE);
        if(paused)g.fillPolygon(new int[]{495,495,511},new int[]{543,562,552},3);
        else{fill(494,544,5,16,2,WHITE);fill(504,544,5,16,2,WHITE);}
        hit(480,531,43,43,m::playPause);
        button(590,537,96,33,m.solo?"搜索选歌":m.owner()?"下一首":"投票切歌",false,
            m.solo?()->m.page("search"):m::skip);
        round(PROGRESS_X,PROGRESS_Y,PROGRESS_W,3,1,alpha(tint,m.prefs.dark()?49:38));
        label(time(m.position())+" / "+time(m.track==null?0:m.track.ms()),705,591,106,11,muted);
        String quality=m.qualityLabel();
        if(!quality.isEmpty())label(quality,717,557,105,12,tint);
        label("音量 "+m.prefs.volume+"%",838,555,121,12,muted);
        fill(VOLUME_X,VOLUME_Y,VOLUME_W,4,2,field);
        int n=Math.round(m.audio.volume*VOLUME_W);
        fill(VOLUME_X,VOLUME_Y,n,4,2,accent);
        fill(VOLUME_X+n-5,VOLUME_Y-3,10,10,5,tint);
        hit(VOLUME_X-6,VOLUME_Y-9,VOLUME_W+12,23,()->volume(mouseX));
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
        lyricBlock(243,144,718,341,3);
    }
    private void commentsPage(){
        if(m.track==null){empty("播放一首歌曲后可查看评论",265);return;}
        label(m.track.name()+"  ·  "+m.track.artist(),224,79,738,16,muted);
        if(!m.discovery){empty("服务器需要更新才能查看评论",265);return;}
        if(m.expandedComment!=null){
            commentDetail(m.expandedComment);return;
        }
        switcher("commentSort",222,95,252,35,new String[]{"热门","最新"},m.hotComments?0:1,i->m.commentSort(i==0));
        label(m.commentTotal+" 条评论",492,117,172,13,muted);
        button(866,95,112,35,"返回歌词",false,()->m.page("lyrics"));
        List<Comment> rows=m.comments.rows;
        if(!m.comments.error.isEmpty()){
            empty(m.comments.error,274);
            button(546,299,122,34,"重新读取",false,()->m.readComments(m.comments.offset));
        }else if(rows.isEmpty()){
            empty(m.comments.request!=0?"正在读取评论…":"暂无评论",274);
        }else{
            int start=scroll(rows.size(),4);
            for(int i=start;i<Math.min(start+4,rows.size());i++){
                Comment c=rows.get(i);int y=142+(i-start)*79;
                glass(223,y,755,73,13,surface,m.prefs.dark()?126:190);
                round(236,y+12,28,28,14,alpha(accent,m.prefs.dark()?74:36));
                String first=c.author==null||c.author.isEmpty()?"乐":c.author.substring(0,c.author.offsetByCodePoints(0,1));
                center(first,236,y+31,28,13,tint);
                strong(c.author,275,y+23,543,14,ink);
                label("赞 "+c.likes,841,y+22,117,13,tint);
                wrap(c.text,275,y+43,670,14,ink,2);
                hit(223,y,755,73,()->{m.expandedComment=c;m.dirty++;});
            }
        }
        if(!m.hotComments&&m.comments.offset>0)
            button(229,473,93,31,"上一页",false,()->m.readComments(m.comments.offset-10));
        if(!m.hotComments&&m.comments.more)
            button(876,473,93,31,"下一页",false,()->m.readComments(m.comments.offset+10));
    }
    private void commentDetail(Comment c){
        button(224,99,108,35,"返回评论",false,()->{m.expandedComment=null;m.dirty++;});
        glass(220,150,766,363,16,surface,m.prefs.dark()?139:173);
        strong(c.author,241,183,552,18,ink);label("赞 "+c.likes,857,183,100,14,tint);
        wrap(c.text,242,210,715,14,ink,17);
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
            int at=mid+(int)Math.round(delta*lineH);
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
        if(idx<=0||idx>=rows.size())return 0;
        double f=Settings.unit((m.position()+60-rows.get(idx).at())/450d);
        return Math.pow(1-f,3);
    }
    private void mix(int i){m.prefs.lyricMix=i;m.saveSettings();}
    private void settings(){
        Settings p=m.prefs;
        glass(220,71,766,443,17,surface,m.prefs.dark()?115:149);
        strong("主题",237,99,200,16,ink);
        for(int i=0;i<Settings.THEMES.length;i++){
            final int option=i;
            int x=237+i*104;
            round(x,110,97,47,10,alpha(surface,220));
            fill(x+42,117,13,13,4,Settings.COLORS[i][2]);
            center(Settings.THEMES[i],x+2,147,93,12,i==p.theme?tint:ink);
            hit(x,110,97,47,()->{p.theme=option;m.saveSettings();});
            if(i==p.theme)segments.add(new Segment("theme",x,110,97,47,accent|0x38000000));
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
        glass(220,72,766,440,17,surface,m.prefs.dark()?136:163);
        if(m.logged){
            fill(495,129,67,67,19,accent);wave(520,162,WHITE,2);
            strong(m.nick.isEmpty()?"网易云账号":m.nick,581,154,371,25,ink);
            String tier="SVIP".equals(m.tier)?"SVIP 超级黑胶会员":"VIP".equals(m.tier)?"VIP 黑胶会员":m.tier;
            strong(tier.isEmpty()?"权益待确认":tier,581,186,310,18,memberColor());
            button(336,255,168,40,"查看我的歌单",true,()->m.page("library"));
            button(519,255,158,40,"刷新会员状态",false,m::member);
            button(693,255,139,40,"退出账号",false,m::logout);
        }else{
            int qx=490,qy=102,size=223;
            fill(qx,qy,size,size,15,WHITE);
            if(m.code!=null){
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
                g.drawImage(m.code,qx+9,qy+9,size-18,size-18,null);
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            }else wave(593,213,accent,2);
            center(m.loginStatus,249,359,708,18,ink);
            button(528,379,148,38,"刷新二维码",true,m::qr);
        }
        String session=savedAccountHint();
        center(session,247,479,712,14,muted);
    }
    private String savedAccountHint(){
        if(m.savedLogin)return "已为当前角色保存登录。退出账号可清除记录。";
        if(m.rememberLogin&&!m.logged)return "扫码后会为当前角色保存登录，下次进服自动恢复。";
        return "此授权仅用于本次连接，离服时清除。";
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
