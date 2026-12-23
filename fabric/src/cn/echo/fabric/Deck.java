package cn.echo.fabric;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;
import java.util.function.*;

/** Coordinates and hit targets share a single design space, independent of Minecraft GUI scale. */
final class Deck {
    static final int W=1040,H=672;
    static final int XS=4,S=8,M=12,PAD=16,L=20,XL=24,SMALL=32,ROW=40,BIG=48;
    static final String[] NAV={"home","search","explore","library","queue","history","lyrics","playback","settings"};
    static final String[] HUD={"off","island","fixed"};
    private final PlayerModel m;
    private final Settings s;
    private final Frost frost=new Frost(W,H);
    final Chime sound=new Chime();
    private Graphics2D g;
    private Color ink,sub,faint,card,raised,accent,onAccent,hover;
    private BufferedImage old;
    static final String FONT=fontFamily();
    private static String fontFamily(){
        List<String> fonts=Arrays.asList(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames(Locale.ENGLISH));
        for(String family:new String[]{"PingFang SC","Microsoft YaHei","Noto Sans CJK SC","WenQuanYi Micro Hei"})if(fonts.contains(family))return family;
        return "SansSerif";
    }
    private static final class Hit extends Rectangle{
        final String label;final Runnable action;
        Hit(int x,int y,int w,int h,String label,Runnable action){super(x,y,w,h);this.label=label;this.action=action;}
    }
    private final List<Hit> hits=new ArrayList<>();
    private final Map<String,Slide> slides=new HashMap<>();
    private final Map<String,Toggle> switches=new HashMap<>();
    private int cue;
    private String page="",hint="",lastTrack="";
    private long start,now,turn,flow,confirm,lastNotice;
    private int mx,my,limit,lyric=-1,sourceX,sourceY;
    private boolean focused=true;
    private DoubleConsumer drag;
    private int dragX,dragW;
    boolean inputFocus;
    Deck(PlayerModel model){m=model;s=m.prefs;}
    void enter(boolean gesture){
        if(gesture)sound.arm();
        start=PlayerModel.now();page="";inputFocus=m.screen.equals("search");lyric=-1;
        sound.play(s,5);
    }
    String t(String key){return m.t(key);}
    static String time(long ms){return String.format(Locale.ROOT,"%d:%02d",ms/60000,ms/1000%60);}
    static double spring(long ms,double k,double damping){
        double a=damping/2,b=Math.sqrt(k-a*a),t=Math.max(0,ms)/1000.;
        return 1-Math.exp(-a*t)*(Math.cos(b*t)+a/b*Math.sin(b*t));
    }
    private void colors(){
        boolean night=s.dark();
        ink=new Color(night?0xf3f7f6:0x172320);sub=new Color(night?0xb2c2c1:0x4c6260);
        faint=new Color(night?0x91a3a4:0x627572);card=new Color(night?0x1d272b:0xffffff);
        raised=new Color(night?0x2a363a:0xeef3f2);accent=new Color(night?0x82e1c6:0x096e5b);
        if(s.preset==3){
            ink=night?Color.WHITE:Color.BLACK;sub=night?new Color(0xdde8eb):new Color(0x243632);
            faint=sub;card=night?new Color(0x090d11):Color.WHITE;
            raised=night?new Color(0x283438):new Color(0xe0eeeb);
            accent=night?new Color(0x69ffd1):new Color(0x00513f);
        }
        onAccent=new Color(night?0x102b25:0xffffff);hover=new Color(night?0x17ffffff:0x13000000,true);
    }
    private Graphics2D begin(BufferedImage img,int w,int h){
        Graphics2D a=img.createGraphics();
        a.setComposite(AlphaComposite.Clear);a.fillRect(0,0,img.getWidth(),img.getHeight());
        a.setComposite(AlphaComposite.SrcOver);a.scale(img.getWidth()/(double)w,img.getHeight()/(double)h);
        a.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        a.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        a.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        return a;
    }
    private void box(int x,int y,int w,int h,int r,Color c){g.setColor(c);g.fillRoundRect(x,y,w,h,2*r,2*r);}
    private void text(String value,int x,int y,int max,int size,Color c){
        if(value==null||value.isEmpty()||max<=0)return;
        g.setFont(new Font(FONT,size>=16?Font.BOLD:Font.PLAIN,size));
        FontMetrics metrics=g.getFontMetrics();
        if(metrics.stringWidth(value)>max){
            int n=0,w=metrics.stringWidth("...");
            while(n<value.length()){
                int cp=value.codePointAt(n);w+=metrics.charWidth(cp);if(w>max)break;n+=Character.charCount(cp);
            }
            value=value.substring(0,n)+"...";
        }
        g.setColor(c);g.drawString(value,x,y+(metrics.getAscent()-metrics.getDescent())/2);
    }
    private void center(String value,int x,int y,int w,int size,Color c){
        if(value==null||value.isEmpty())return;
        int n=g.getFontMetrics(new Font(FONT,size>=16?Font.BOLD:Font.PLAIN,size)).stringWidth(value);
        text(value,x+Math.max(0,(w-n)/2),y,w,size,c);
    }
    private void icon(String name,int x,int y,int size,Color c){Words.icon(g,name,x,y,size,c);}
    private void art(BufferedImage im,int x,int y,int w,int r,boolean face){
        Shape clip=g.getClip();g.clip(new RoundRectangle2D.Double(x,y,w,w,r*2,r*2));
        if(im!=null)g.drawImage(im,x,y,w,w,null);
        else{
            box(x,y,w,w,r,raised);
            if(face)icon("login",x+w/2-8,y+w/2-8,16,sub);
            else{
                g.setPaint(new GradientPaint(x,y,sub,x+w,y+w,card));
                g.fillOval(x+w/16,y+w/16,w*7/8,w*7/8);
                g.setColor(raised);
                for(int d=w*7/8;d>w/3;d-=4)g.drawOval(x+(w-d)/2,y+(w-d)/2,d,d);
                box(x+w*3/8,y+w*3/8,w/4,w/4,w/8,card);
                icon("wave",x+w/2-8,y+w/2-8,16,ink);
            }
        }
        g.setClip(clip);
    }
    private boolean hit(int x,int y,int w,int h,String label,Runnable run){
        if(run==null)return false;
        Hit target=new Hit(x,y,w,h,label,run);hits.add(target);
        boolean over=target.contains(mx,my);if(over)hint=label;return over;
    }
    private void button(String key,int x,int y,int w,boolean primary,Runnable run){
        boolean over=hit(x,y,w,32,"",run==null?null:()->{
            switch(key){
                case "refresh":cue=1;break;
                case "login":cue=2;break;
                case "clear":case "logout":cue=8;break;
                case "collect":case "uncollect":cue=9;break;
                case "confirm":cue=11;break;
                case "follow":cue=14;break;
                case "reset":cue=15;break;
                case "all":cue=16;break;
                case "stop":cue=18;break;
                case "member":cue=21;break;
                case "reconnect":cue=22;break;
                case "search":cue=23;break;
                default:cue=4;
            }
            run.run();
        });
        box(x,y,w,32,12,primary?accent:raised);
        if(over)box(x,y,w,32,12,hover);
        center(t(key),x+4,y+16,w-8,14,primary?onAccent:run==null?faint:ink);
    }
    private void tool(String id,String label,int x,int y,Runnable run){
        if(hit(x,y,32,32,t(label),run))box(x,y,32,32,12,hover);
        icon(id,x+6,y+6,20,run==null?faint:ink);
    }
    private final class Slide{
        Rectangle from,to;long since;
        Rectangle current(){
            double k=s.reduced?1:spring(now-since,288,18);
            int stretch=(int)(8*Math.sin(Math.PI*Settings.unit((now-since)/240.)));
            if(s.reduced)stretch=0;
            return new Rectangle((int)Math.round(from.x+(to.x-from.x)*k)-stretch/2,
                (int)Math.round(from.y+(to.y-from.y)*k),(int)Math.round(from.width+(to.width-from.width)*k)+stretch,to.height);
        }
        void select(Rectangle dest){
            if(to==null)from=to=dest;
            if(!dest.equals(to)){from=current();to=dest;since=now;}
            Rectangle a=current();box(a.x,a.y,a.width,a.height,12,accent);
        }
    }
    private final class Toggle{
        boolean target,lit;long since,mid;
        Toggle(boolean b){target=lit=b;}
        void draw(int x,int y,boolean b){
            if(target!=b){target=b;since=now;}
            double u=s.reduced||now-since>380?1:spring(now-since,300,20);
            if(u>=.5&&lit!=b){lit=b;mid=now;sound.play(s,b?3:6);}
            double k=Settings.unit((now-mid)/220.);
            Color a=lit?raised:accent,c=lit?accent:raised;
            box(x,y,48,24,12,new Color((int)(a.getRed()*(1-k)+c.getRed()*k),(int)(a.getGreen()*(1-k)+c.getGreen()*k),(int)(a.getBlue()*(1-k)+c.getBlue()*k)));
            int grow=(int)Math.round(16*.08*Math.min(1,Math.abs(u-spring(now-since-8,300,20))*14));
            if(s.reduced)grow=0;
            box(x+4+(int)Math.round(24*(b?u:1-u)),y+4,16+grow,16,8,lit?onAccent:sub);
        }
    }
    private void toggle(String key,int x,int y,boolean b,Runnable change){
        if(hit(x,y,320,40,t(b?"on":"off"),change==null?null:()->{cue=-1;change.run();}))box(x,y,320,40,12,hover);
        text(t(key),x+8,y+20,232,14,change==null?faint:ink);
        if(change!=null)switches.computeIfAbsent(key,k->new Toggle(b)).draw(x+264,y+8,b);
        else text(t("unavailable"),x+220,y+20,100,12,sub);
    }
    private void choice(String key,int x,int y,int width,String[] names,int selected,IntConsumer choose){
        int w=width/names.length;
        box(x,y,width,32,12,raised);
        slides.computeIfAbsent(key,k->new Slide()).select(new Rectangle(x+selected*w,y,w,32));
        for(int i=0;i<names.length;i++){
            int left=x+i*w,index=i;
            if(hit(left,y,w,32,"",()->{cue=4;choose.accept(index);m.saveSettings();}))box(left,y,w,32,12,hover);
            center(t(names[i]),left+4,y+16,w-8,14,slides.get(key).current().contains(left+w/2,y+16)?onAccent:ink);
        }
    }
    private void slider(String title,int x,int y,int w,int value,int min,int max,String unit,IntConsumer set){
        text(t(title),x,y+8,w-60,14,sub);text(value+unit,x+w-56,y+8,56,14,ink);
        rail(x,y+20,w,(value-min)/(double)(max-min),a->set.accept(min+(int)Math.round(a*(max-min))));
    }
    private void rail(int x,int y,int w,double percent,DoubleConsumer set){
        int fill=(int)Math.round(w*Settings.unit(percent));
        box(x,y+8,w,4,4,raised);box(x,y+8,fill,4,4,accent);
        if(set!=null){
            hit(x,y,w,20,"",()->{dragX=x;dragW=w;drag=set;drag(mx);});
            box(x+fill-6,y+4,12,12,8,accent);
        }
    }
    void drag(int x){if(drag!=null)drag.accept(Settings.unit((x-dragX)/(double)dragW));}
    void release(){if(drag!=null){drag=null;m.saveSettings();sound.play(s,13);}}
    boolean click(int x,int y){
        touch=PlayerModel.now();sound.arm();mx=x;my=y;inputFocus=false;
        for(int i=hits.size()-1;i>=0;i--){
            Hit h=hits.get(i);
            if(h.contains(x,y)){cue=0;h.action.run();if(cue>=0&&drag==null&&flow!=now)sound.play(s,cue);return true;}
        }
        return false;
    }
    void wheel(int delta){
        if(m.screen.equals("lyrics"))lyric=Math.max(0,Math.min(m.displayedLines().size()-1,(lyric<0?Math.max(0,m.index()):lyric)+delta));
        else if(m.screen.equals("comments"))m.scrollComments(delta);
        else m.scroll=Math.max(0,Math.min(limit,m.scroll+delta));
        m.dirty++;
    }
    private void panel(int index,Runnable render){
        Graphics2D parent=g;g=(Graphics2D)g.create();
        long age=now-start-(s.reduced?0:index*45);
        if(!s.reduced)g.translate(0,32*(1-spring(age,280,16)));
        g.setComposite(AlphaComposite.SrcOver.derive((float)Settings.unit(age/120.)));
        render.run();g.dispose();g=parent;
    }
    private long touch;
    int frameKey(int px,int py,boolean mini){
        long time=PlayerModel.now();
        long animation=Math.max(Math.max(start,turn),Math.max(flow,touch));
        int hash=31*m.dirty+m.pageId().hashCode();
        if(time-animation<720||drag!=null)return hash*31+(int)time;
        if(!mini){
            int hovered=0;
            for(int i=hits.size()-1;i>=0;i--){
                Hit area=hits.get(i);
                if(area.contains(px,py)){
                    hovered=i+1;
                    if(!area.label.isEmpty())hovered=hovered*31+(px/8)*65537+py/8;
                    break;
                }
            }
            hash=hash*31+hovered;
        }
        if(m.track!=null)hash=hash*31+(int)(m.position()/(m.screen.equals("lyrics")?8:250));
        return hash*31+(inputFocus?(int)(time/500):0)+(time<m.noticeUntil?1:0);
    }
    void menu(BufferedImage image,int x,int y,boolean active){
        now=PlayerModel.now();mx=x;my=y;focused=active;hint="";hits.clear();limit=0;colors();
        if(m.noticeUntil>now&&m.noticeUntil!=lastNotice){lastNotice=m.noticeUntil;sound.play(s,m.error.isEmpty()?20:19);}
        if(!page.equals(m.pageId())){
            if(!page.isEmpty()){
                if(old==null||old.getWidth()!=image.getWidth()||old.getHeight()!=image.getHeight())
                    old=new BufferedImage(image.getWidth(),image.getHeight(),BufferedImage.TYPE_INT_ARGB);
                Graphics2D save=old.createGraphics();save.setComposite(AlphaComposite.Src);
                save.drawImage(image,0,0,null);save.dispose();turn=now;sound.play(s,10);
            }
            page=m.pageId();lyric=-1;inputFocus=page.equals("search");confirm=0;
        }
        if(m.track!=null&&!lastTrack.equals(m.track.id)){lastTrack=m.track.id;lyric=-1;}
        Graphics2D main=begin(image,W,H);
        main.clip(new RoundRectangle2D.Double(0,0,W,H,48,48));
        g=main;frost.background(g,s,focused);
        panel(0,this::nav);
        panel(1,this::drawPage);
        long elapsed=now-turn;
        int fade=s.reduced?120:160;
        if(old!=null&&elapsed<fade){
            Graphics2D overlay=(Graphics2D)main.create();
            overlay.clipRect(232,24,784,520);
            overlay.setComposite(AlphaComposite.SrcOver.derive(1-elapsed/(float)fade));
            overlay.drawImage(old,0,0,W,H,null);overlay.dispose();
        }
        panel(2,this::bar);
        if(now-flow<460&&!s.reduced){
            double u=(now-flow)/460.;
            g.setColor(accent);g.setStroke(new BasicStroke((float)(4*Math.sin(Math.PI*u))));
            g.draw(new QuadCurve2D.Double(sourceX,sourceY+8,224,552,224+(sourceX-224)*(1-u)*(1-u),552-268*u*u));
        }
        String message=now<m.noticeUntil?m.note:hint;
        if(!message.isEmpty()){
            int w=Math.min(680,Math.max(96,message.length()*16+32));
            int left=hint.equals(message)?Math.min(W-w-16,Math.max(16,mx-w/2)):(W-w)/2;
            int top=hint.equals(message)?Math.max(8,my-48):504;
            box(left,top,w,40,16,ink);center(message,left+8,top+20,w-16,14,card);
        }
        g.dispose();
    }
    private void nav(){
        frost.glass(g,24,24,192,520,20,44,s.glass);
        icon("wave",44,44,24,accent);text("EchoMusic",80,56,128,20,ink);
        int selected=Arrays.asList(NAV).indexOf(m.screen);
        if(m.screen.equals("comments"))selected=6;
        if(selected>=7)selected++;
        if(selected<0)selected=m.screen.equals("playlist")?3:10;
        int top=selected==10?488:88+selected*40;
        slides.computeIfAbsent("nav",k->new Slide()).select(new Rectangle(40,top,160,40));
        for(int i=0;i<NAV.length;i++){
            String id=NAV[i];int y=88+(i>=7?i+1:i)*40;
            if(hit(40,y,160,40,"",()->{if(id.equals("explore"))m.explore(0);else m.page(id);}))box(40,y,160,40,12,hover);
            Color c=slides.get("nav").current().contains(112,y+20)?onAccent:ink;
            icon(id,52,y+10,20,c);text(t(id),84,y+20,112,14,c);
        }
        if(hit(40,488,160,40,"",()->m.page("login")))box(40,488,160,40,12,hover);
        art(m.portrait(m.avatar),48,492,32,16,true);text(m.logged?m.nick:t("login"),88,508,108,14,selected==10?onAccent:ink);
    }
    private void transport(int x,int y){
        if(m.solo)tool("prev","prev",x,y+8,()->m.advance(-1,false));
        else tool(m.muted?"mute":"volume","mute",x,y+8,m::toggleSound);
        boolean pause=m.track!=null&&!m.muted&&!m.audio.paused&&m.audio.playing;
        boolean over=hit(x+44,y,48,48,t(pause?"pause":"play"),()->{cue=pause?17:24;m.playPause();});
        box(x+44,y,48,48,24,accent);if(over)box(x+44,y,48,48,24,hover);
        icon(pause?"pause":"play",x+56,y+12,24,onAccent);
        tool("next","next",x+104,y+8,m.track==null?null:m::skip);
    }
    private void bar(){
        frost.glass(g,24,560,992,88,20,44,s.glass);
        art(m.cover,48,580,48,12,false);
        hit(40,576,280,56,t("lyrics"),()->m.page("lyrics"));
        text(m.track==null?t("empty"):m.track.name,108,592,208,16,ink);
        text(m.track==null?t(m.solo?"solo":"shared"):m.track.artist,108,616,208,12,sub);
        transport(448,568);
        text(time(m.position()),332,628,52,12,sub);
        rail(384,618,264,m.track==null?0:m.position()/(double)m.track.ms,m.solo&&m.track!=null?m::seek:null);
        text(time(m.track==null?0:m.track.ms),660,628,60,12,sub);
        tool(m.solo?"solo":"shared","mode",728,588,()->m.page("playback"));
        text(m.actualLabel(),768,604,92,12,sub);
        rail(864,594,120,s.volume*.01,k->{s.volume=(int)Math.round(k*100);m.audio.volume=s.volume*.01f;});
    }
    private void drawPage(){
        boolean back=m.screen.equals("playlist")||m.expandedComment!=null;
        if(back)tool("back","back",232,28,m::back);
        String title=m.screen.equals("playlist")&&m.library.selected!=null?m.library.selected.name:
            t(m.screen.equals("comments")?"lyrics":m.screen.equals("login")&&m.logged?"account":m.screen);
        text(title,back?276:236,44,460,24,ink);
        if(m.screen.equals("lyrics")||m.screen.equals("comments"))
            choice("lyricsTabs",696,28,320,new String[]{"lyrics","comments"},m.screen.equals("lyrics")?0:1,i->{
                String tab=i==0?"lyrics":"comments";if(!m.screen.equals(tab))m.page(tab);
            });
        if(m.screen.equals("history"))button("clear",896,28,120,false,m.history::clear);
        if(m.screen.equals("queue")&&m.admin)button(now<confirm?"confirm":"stop",840,28,176,false,()->{
            if(now<confirm){m.action("clear","");confirm=0;}else confirm=now+3000;
        });
        if(m.screen.equals("home"))choice("mode",728,28,288,new String[]{"shared","solo"},m.solo?1:0,i->m.mode(i==1));
        if(m.screen.equals("home")){home();return;}
        box(232,80,784,464,20,card);
        switch(m.screen){
            case "settings":settings();break;
            case "playback":playback();break;
            case "lyrics":lyrics();break;
            case "login":login();break;
            case "comments":comments();break;
            case "queue":
                text(t(m.rank)+"    "+t("limit")+"  "+m.capacity+(m.admin?"":"    "+t("left")+"  "+m.remaining),256,120,520,14,sub);
                button("search",864,104,128,true,()->m.page("search"));songs(m.queue,152,6,true);break;
            case "history":songs(m.history,104,7,false);break;
            default:browse();
        }
    }
    private void home(){
        box(232,80,512,232,20,card);box(760,80,256,232,20,card);
        art(m.cover,256,104,184,16,false);
        hit(256,104,184,184,t("lyrics"),()->m.page("lyrics"));
        text(t(m.solo?"solo":"shared"),464,120,244,12,sub);
        text(m.track==null?t("empty"):m.track.name,464,160,256,24,ink);
        text(m.track==null?"EchoMusic":m.track.artist,464,192,248,14,sub);
        text(m.hint(),464,220,248,12,sub);
        if(m.track==null)button("search",464,256,136,true,()->m.page("search"));
        else{
            button("lyrics",464,256,112,true,()->m.page("lyrics"));
            tool("like",m.liked.contains(m.track.id)?"unlike":"like",592,256,m::like);
        }
        text(t("listeners"),784,116,168,16,ink);text(""+m.listenerCount,956,116,48,16,accent);
        if(m.listeners.isEmpty())text(t("nobody"),784,164,208,14,sub);
        limit=Math.max(0,m.listeners.size()-4);m.scroll=Math.min(m.scroll,limit);
        for(int j=0;j<4&&j+m.scroll<m.listeners.size();j++){
            PlayerModel.Listener who=m.listeners.get(j+m.scroll);
            art(m.portrait(who.avatar),784,136+40*j,32,16,true);
            text(who.name,828,152+40*j,164,14,ink);
        }
        box(232,328,784,216,20,card);text(t("recommend"),256,360,360,16,ink);
        button("refresh",888,344,104,false,m::recommend);
        Library.Page<Library.Playlist> rec=m.library.recommended;
        if(rec.rows.isEmpty())text(status(rec),256,428,712,14,sub);
        for(int j=0;j<Math.min(6,rec.rows.size());j++){
            Library.Playlist item=rec.rows.get(j);int left=256+j*124;
            if(hit(left,384,112,144,item.name,()->m.openPlaylist(item)))box(left-4,380,120,152,16,hover);
            art(m.playlistCover(item),left,384,112,12,false);text(item.name,left,516,112,12,sub);
        }
    }
    private String status(Library.Page<?> p){return !p.error.isEmpty()?p.error:t(p.request!=0?"loading":"noResults");}
    private <T> void rows(List<T> list,int y,int count,BiConsumer<T,Integer> draw){
        limit=Math.max(0,list.size()-count);m.scroll=Math.min(m.scroll,limit);
        if(list.isEmpty())text(t(m.pending?"loading":"noResults"),256,y+32,688,14,sub);
        for(int i=0;i<count&&i+m.scroll<list.size();i++)draw.accept(list.get(m.scroll+i),y+56*i);
        if(limit>0)box(1000,y+(count*56-40)*m.scroll/limit,4,40,4,sub);
    }
    private void request(PlayerModel.Song row,boolean priority){
        if(priority)m.action("priority",row.id);else m.pick(row);
        if(!m.solo){sourceX=mx;sourceY=544;flow=now;sound.play(s,12);}
    }
    private void songs(List<PlayerModel.Song> items,int y,int count,boolean queue){
        rows(items,y,count,(song,top)->{
            int index=items.indexOf(song);
            Runnable pick=()->request(song,false);
            if(hit(248,top,744,48,queue?song.name:t(m.solo?"play":"add"),queue?null:pick))box(248,top,744,48,12,hover);
            text(""+(index+1),264,top+24,32,12,faint);
            text(song.name,304,top+24,212,14,ink);text(song.artist,528,top+24,144,12,sub);
            text(time(song.ms),684,top+24,64,12,sub);
            if(queue){
                text(song.by,748,top+24,112,12,sub);
                if(m.admin){
                    tool("up","up",864,top+8,index==0?null:()->m.sort(song.id,index));
                    tool("down","down",904,top+8,index==items.size()-1?null:()->m.sort(song.id,index+2));
                }
                if(m.admin||m.me.equals(song.owner)&&!m.rank.equals("guest"))tool("close","remove",944,top+8,()->m.action("remove",song.id));
            }else{
                if(!m.solo&&(m.remaining!=0||m.admin)&&!m.queue.isEmpty())button("priority",748,top+8,104,false,()->request(song,true));
                button(m.solo?"play":"add",864,top+8,112,false,pick);
            }
        });
    }
    private void browse(){
        Library lib=m.library;Library.Page<?> p=m.browsePage();
        int top=104,count=7;
        switch(m.screen){
            case "search":
                box(256,104,368,40,12,inputFocus?accent:raised);box(260,108,360,32,8,raised);
                text(m.query.isEmpty()?t("searchHint"):m.query,272,124,328,14,m.query.isEmpty()?sub:ink);
                if(inputFocus&&now%1000<560)box(608,116,4,16,4,accent);
                hit(256,104,368,40,"",()->inputFocus=true);
                choice("type",636,108,232,new String[]{"songs","playlist"},lib.searchPlaylists?1:0,i->m.searchType(i==1));
                button("search",880,108,112,true,m::search);
                List<String> terms=m.query.isEmpty()?m.trending:m.suggestions;
                for(int i=0;i<Math.min(4,terms.size());i++){
                    String term=terms.get(i);int x=256+i*184;
                    if(hit(x,152,176,32,term,()->m.useSuggestion(term)))box(x,152,176,32,8,hover);
                    text(term,x+8,168,160,12,sub);
                }
                top=192;count=5;
                if(!lib.searchPlaylists){songs(m.results,top,count,false);return;}break;
            case "explore":
                String[] feeds=Library.FEEDS.clone();feeds[5]="recentFeed";
                grid("feeds",256,104,4,188,40,172,feeds,lib.feed,m::explore);
                top=192;count=5;break;
            case "playlist":
                if(lib.selected==null){button("back",256,104,112,false,m::back);return;}
                button(lib.selected.subscribed?"uncollect":"collect",256,104,112,false,m::collect);
                if(!lib.selected.station){
                    if(m.solo)button("all",384,104,144,true,()->m.whole(""));
                    else if(m.admin){
                        text(t("rotation"),392,120,176,14,sub);
                        button("order0",576,104,144,false,()->m.rotate("sequence"));
                        button("order3",736,104,128,false,()->m.rotate("shuffle"));
                        button("off",880,104,112,false,()->m.rotate("off"));
                    }else button("solo",384,104,160,false,()->m.mode(true));
                }
                top=152;count=6;break;
            case "library":
                if(!m.logged){button("login",256,104,128,true,()->m.page("login"));return;}
        }
        if(!p.error.isEmpty()||p.request!=0)text(status(p),256,top+24,688,14,sub);
        else if(p==lib.tracks||p==lib.selections)songs(p==lib.tracks?lib.tracks.rows:lib.selections.rows,top,count,false);
        else rows((p==lib.mine?lib.mine:p==lib.search?lib.search:lib.collections).rows,top,count,(item,y)->{
            if(hit(248,y,744,48,item.name,()->m.openPlaylist(item)))box(248,y,744,48,12,hover);
            art(m.playlistCover(item),256,y+4,40,8,false);
            text(item.name,312,y+24,400,14,ink);text(item.owner,724,y+24,172,12,sub);text(""+item.count,920,y+24,72,12,sub);
        });
        if(p.offset>0)button("previousPage",712,488,136,false,()->m.browsePage(p.offset-20));
        if(p.more)button("nextPage",856,488,136,false,()->m.browsePage(p.offset+20));
    }
    private void grid(String key,int x,int y,int cols,int stride,int step,int w,String[] ids,int active,IntConsumer change){
        for(int i=0;i<ids.length;i++)box(x+i%cols*stride,y+i/cols*step,w,SMALL,M,raised);
        Slide slide=slides.computeIfAbsent(key,k->new Slide());
        slide.select(new Rectangle(x+active%cols*stride,y+active/cols*step,w,SMALL));
        Rectangle current=slide.current();
        for(int i=0;i<ids.length;i++){
            int left=x+i%cols*stride,top=y+i/cols*step,index=i;
            if(hit(left,top,w,SMALL,"",()->{cue=4;change.accept(index);}))box(left,top,w,SMALL,M,hover);
            center(t(ids[i]),left+XS,top+PAD,w-S,14,current.contains(left+w/2,top+PAD)?onAccent:ink);
        }
    }
    private void settings(){
        text(t("theme"),256,116,320,16,ink);
        choice("theme",256,144,336,new String[]{"day","night","auto"},s.theme,i->s.theme=i);
        slider("startDay",256,192,152,s.day,0,23,":00",v->s.day=v);
        slider("startNight",432,192,160,s.night,0,23,":00",v->s.night=v);
        choice("lang",256,248,336,new String[]{"zh","en"},s.language,i->s.language=i);
        slider("scale",256,300,336,s.uiScale,60,160,"%",v->s.uiScale=v);
        toggle("motion",256,352,s.reduced,()->{s.reduced=!s.reduced;m.saveSettings();});
        toggle("sound",256,400,s.sounds,()->{s.sounds=!s.sounds;m.saveSettings();});
        slider("level",256,460,336,s.effects,0,100,"%",v->s.effects=v);
        choice("overlay",640,28,351,HUD,s.overlay,this::overlay);
        text(t("frameRate")+"   FPS",640,108,348,16,ink);
        choice("fps",640,132,348,new String[]{"20","30","45","60","90","120"},s.fps,i->s.fps=i);
        text(t("look"),640,188,348,16,ink);
        choice("look",640,212,348,new String[]{"fast","soft","clearLook","contrast"},s.preset,s::preset);
        text(t("islandSize"),640,268,348,16,ink);
        choice("islandSize",640,292,348,new String[]{"normal","large","larger"},s.islandSize,i->s.islandSize=i);
        text(t("islandStyle"),640,348,348,16,ink);
        choice("islandStyle",640,372,348,new String[]{"compact","coverStyle","wordsStyle"},s.islandStyle,i->s.islandStyle=i);
        text(t("world"),640,428,348,16,ink);
        choice("world",640,452,350,new String[]{"off","ground","sky","both",s.world==4?"locate":"pin"},s.world,this::world);
    }
    private void overlay(int i){
        s.overlay=i;if(i==2)s.world=0;
    }
    private void world(int i){
        s.world=i;s.pinRevision++;
        if(i!=0&&s.overlay==2)s.overlay=0;
    }
    private void playback(){
        text(t("space"),256,116,360,16,ink);
        choice("direction",256,144,352,new String[]{"direction0","direction1","direction2","direction3"},s.direction,i->s.direction=i);
        slider("width",256,200,160,s.space,0,100,"%",v->s.space=v);
        slider("room",440,200,168,s.room,0,100,"%",v->s.room=v);
        slider("bass",256,264,160,s.bass,-6,6," dB",v->s.bass=v);
        slider("treble",440,264,168,s.treble,-6,6," dB",v->s.treble=v);
        choice("listening",256,336,352,new String[]{"shared","solo"},m.solo?1:0,i->m.mode(i==1));
        if(m.solo){
            text(t("order"),256,400,336,14,sub);
            grid("order",256,424,2,180,40,172,new String[]{"order0","order1","order2","order3"},s.order,k->{s.order=k;m.saveSettings();});
        }else{
            text(t("rotation"),256,400,320,14,sub);
            text(t(m.rotation.equals("off")?"off":m.rotation.equals("sequence")?"order0":"order3")+"   "+m.rotationName,256,436,344,14,ink);
            if(m.admin)button("playlist",256,472,152,false,()->m.explore(0));
        }
        text(t("quality"),648,116,320,16,ink);
        String[] levels=new String[Settings.QUALITY_IDS.length];
        for(int i=0;i<levels.length;i++)levels[i]="quality"+i;
        grid("quality",648,144,2,176,44,168,levels,s.quality,m::quality);
        text(m.qualityLabel(),648,384,336,14,ink);
        text(m.decoderHint(),648,416,336,12,sub);
        text(m.qualityReason,648,444,336,12,sub);
        button("reconnect",648,480,152,false,m::requestAudio);
    }
    private void login(){
        if(m.logged){
            art(m.portrait(m.avatar),312,152,160,80,true);
            center(m.nick,256,352,272,20,ink);center(s.language==1?Words.translate(m.tier):m.tier,256,388,272,14,sub);
            button("member",608,288,152,false,m::member);button("logout",776,288,152,false,m::logout);
        }else{
            if(m.code!=null)art(m.code,288,136,240,0,false);
            center(m.loginStatus,256,416,336,14,ink);button("refresh",608,288,152,false,m::qr);
        }
        text(t(m.logged?"account":"scan"),608,164,368,20,ink);
        toggle("remember",600,208,m.rememberEnabled,m.rememberAvailable&&m.rememberSeq==0?m::toggleRemember:null);
        text(t(m.rank)+"    "+t("limit")+"  "+m.capacity,608,384,368,14,sub);
        if(!m.admin)text(t("left")+"  "+m.remaining,608,424,368,14,sub);
    }
    private void comments(){
        if(m.track==null){text(t("empty"),256,116,520,14,sub);return;}
        choice("comment",256,104,288,new String[]{"hot","recent"},m.hotComments?0:1,i->m.commentSort(i==0));
        text(Long.toString(m.commentTotal),568,120,160,14,sub);
        if(m.expandedComment!=null){
            PlayerModel.Comment c=m.expandedComment;
            text(c.author,256,172,680,16,ink);
            List<String> lines=new ArrayList<>();
            FontMetrics metrics=g.getFontMetrics(new Font(FONT,0,14));
            StringBuilder buffer=new StringBuilder();int width=0;
            for(int cp:c.text.codePoints().toArray()){
                if(width+metrics.charWidth(cp)>712){lines.add(buffer.toString());buffer.setLength(0);width=0;}
                buffer.appendCodePoint(cp);width+=metrics.charWidth(cp);
            }
            lines.add(buffer.toString());m.detailMax=Math.max(0,lines.size()-11);
            for(int i=0;i<11&&m.detailScroll+i<lines.size();i++)text(lines.get(i+m.detailScroll),256,212+i*24,736,14,ink);
            tool("prev","previousPage",888,104,()->m.adjacentComment(-1));tool("next","nextPage",944,104,()->m.adjacentComment(1));
        }else if(m.loadingComments()||m.comments.rows.isEmpty())text(status(m.comments),256,192,680,14,sub);
        else for(int i=0;i<4&&i+m.scroll<m.comments.rows.size();i++){
            PlayerModel.Comment c=m.comments.rows.get(i+m.scroll);int y=152+i*80;
            if(hit(248,y,744,72,"",()->m.openComment(c)))box(248,y,744,72,12,hover);
            text(c.author,264,y+20,480,14,ink);icon("like",880,y+12,16,sub);text(""+c.likes,908,y+20,80,12,sub);
            text(c.text,264,y+48,704,14,sub);
        }
        if(m.turnAvailable(-1))button("previousPage",712,488,136,false,()->m.turnComments(-1));
        if(m.turnAvailable(1))button("nextPage",856,488,136,false,()->m.turnComments(1));
    }
    private void lyrics(){
        choice("hud",256,104,336,HUD,s.overlay,this::overlay);
        button("follow",608,104,144,lyric<0,()->lyric=-1);
        button("move",768,104,112,false,()->{overlay(2);m.page("position");});
        button("reset",888,104,104,false,()->{s.x=.5;s.y=1;m.saveSettings();});
        List<PlayerModel.Lyric> lines=m.displayedLines();
        int current=lyric<0?Math.max(0,m.index()):lyric;
        if(lines.isEmpty())center(t("noWords"),256,284,736,16,sub);
        int shift=lyric<0&&!lines.isEmpty()?(int)(56*Karaoke.offset(m,current)):0;
        Shape prior=g.getClip();g.clipRect(256,144,736,288);
        for(int j=-3;j<=2;j++){
            int i=current+j;if(i<0||i>=lines.size())continue;
            PlayerModel.Lyric item=lines.get(i);int y=276+j*56+shift;
            if(y<128||y>=440)continue;
            if(hit(256,y-16,736,52,time(item.at),()->{if(m.solo){m.seek(item.at/(double)m.track.ms);lyric=-1;}else lyric=i;}))box(256,y-16,736,52,12,hover);
            if(j==0&&i==m.index()&&s.style==2)Karaoke.paint(g,m,i,624,y,672,22,sub,accent);
            else center(item.text,288,y,672,j==0?20:14,j==0?ink:sub);
            center(m.paired(item),288,y+24,672,12,faint);
        }
        g.setClip(prior);
        choice("mix",256,440,736,new String[]{"mix0","mix1","mix2","mix3"},s.lyricMix,i->{s.lyricMix=i;lyric=-1;});
        choice("style",256,488,384,new String[]{"style0","style1","style2"},s.style,i->s.style=i);
        slider("size",672,480,320,s.scale,60,160,"%",v->s.scale=v);
    }
    private long modeUntil;
    private boolean oldSolo,oldMuted;
    boolean module(){
        if(oldSolo!=m.solo||oldMuted!=m.muted){
            modeUntil=PlayerModel.now()+1600;
            oldSolo=m.solo;oldMuted=m.muted;
        }
        return PlayerModel.now()<modeUntil;
    }
    void worldPanel(BufferedImage image){
        Graphics2D canvas=begin(image,640,160);
        canvas.setColor(new Color(0xe00d1518,true));canvas.fillRoundRect(8,8,624,144,48,48);
        Karaoke.rolling(canvas,m,true);canvas.dispose();
    }
    void hud(BufferedImage image,boolean mini,int blocks,int progress,long since){
        colors();now=PlayerModel.now();hits.clear();mx=my=-1;
        g=begin(image,640,160);
        if(s.overlay==2&&!mini){
            int idx=m.index();
            box(8,8,624,144,24,new Color(0xcd10191b,true));
            if(m.screen.equals("position"))center(t("drag"),32,80,576,16,Color.WHITE);
            else if(idx<0)center(m.track==null?t("lyrics"):m.track.name,32,80,576,20,Color.WHITE);
            else Karaoke.rolling(g,m,false);
        }else{
            double u=mini?(s.reduced?1:Settings.unit(spring(now-since,280,16))):0;
            int base=s.islandStyle==0?328:400;
            int w=(int)(base+(480-base)*u),h=(int)(72+72*u),x=(640-w)/2;
            box(x,8,w,h,28,card);
            if(mini){
                g.clipRect(x,8,w,h);
                g.setComposite(AlphaComposite.SrcOver.derive((float)Settings.unit((now-since-(s.reduced?0:100))/120.)));
                tool("home","home",112,24,()->m.page("home"));tool("lyrics","lyrics",496,24,()->m.page("lyrics"));
                center(m.track==null?t("empty"):m.track.name,152,40,336,16,ink);
                g.setComposite(AlphaComposite.SrcOver.derive((float)Settings.unit((now-since-(s.reduced?0:130))/120.)));
                transport(252,64);rail(112,120,416,m.track==null?0:m.position()/(double)m.track.ms,m.solo?m::seek:null);
            }else if(module()||progress>=0||blocks>0){
                String id=m.muted?"mute":m.solo?"solo":"shared";
                String label=module()?t(id)+"   "+t("on"):progress>=0?t("chest")+"  "+progress+"%":blocks+" "+t("blocks");
                icon(module()?id:progress>=0?"wave":"blocks",x+24,30,28,accent);
                center(label,x+52,44,w-76,18,ink);
            }else if(m.track!=null){
                if(s.islandStyle==1){
                    art(m.cover,x+12,18,52,16,false);
                    text(m.track.name,x+80,32,w-104,18,ink);
                    text(m.track.artist,x+80,55,w-104,14,sub);
                }else if(s.islandStyle==2&&m.index()>=0){
                    Karaoke.paint(g,m,m.index(),320,42,w-32,19,sub,accent);
                }else{
                    icon(m.solo?"solo":"shared",x+20,30,26,accent);
                    text(m.track.name,x+60,42,w-84,18,ink);
                }
                int left=s.islandStyle==1?80:28,span=w-left-28;
                box(x+left,69,span,3,2,raised);
                box(x+left,69,(int)(span*Settings.unit(m.position()/(double)Math.max(1,m.track.ms))),3,2,accent);
            }
        }
        g.dispose();
    }
}
