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
    static final String[] NAV={"home","search","explore","library","queue","history","lyrics","settings"};
    static final String[] HUD={"off","island","fixed","songCard"};
    private final PlayerModel m;
    private final Settings s;
    final Rectangle pane=new Rectangle();
    double designW,designH;
    int radius;
    private Color tint;
    private long gear;
    private int lastDirty;
    private BufferedImage lastCanvas;
    private Rectangle hoverArea;
    private long clockSecond;
    private boolean wasDark;
    Rectangle damage;
    private Hit pressed;
    private double pulse;
    private static final class Tile {
        final BufferedImage source,image;
        final int radius;
        Tile(BufferedImage source,BufferedImage image,int radius){this.source=source;this.image=image;this.radius=radius;}
    }
    private final ArrayDeque<Tile> rounded=new ArrayDeque<>();
    private Rectangle previousHint;
    private boolean noticeDrawn;
    private boolean settled;
    boolean fast(){return s.preset==0;}
    boolean violet(){return s.preset<=1;}
    boolean night(){return s.dark();}
    boolean reduced(){return s.reduced;}
    private long phaseAt;
    private double angle;
    float phase(){
        long tick=PlayerModel.now();
        if(!s.reduced&&phaseAt!=0){
            double speed=violet()?s.flow*.01:1.;
            angle=(angle+(tick-phaseAt)*speed*(Math.PI*2/24000))%(Math.PI*2);
        }
        phaseAt=tick;
        return (float)angle;
    }
    boolean lilac(){return s.scheme==0;}
    int ambient(boolean end,float phase){return Palette.animated(s,end,phase);}
    private void surface(int x,int y,int w,int h,int r,Color color){
        pane.setBounds(x,y,w,h);radius=r;
        box(x,y,w,h,r,color);
        if(painter!=null){painter.box(x,y,w,h,r,new Color(255,255,255,86),true);return;}
        g.setColor(new Color(255,255,255,86));g.draw(new RoundRectangle2D.Double(x+.5,y+.5,w-1.,h-1.,r*2.,r*2.));
    }
    final Chime sound=new Chime();
    // Fabric 1.21.1 batches the same layout and hit targets used by the Java2D fallback.
    interface Painter {
        double scale();
        void transition(String from,String to,Color tint,Color card);
        void box(int x,int y,int w,int h,int radius,Color color,boolean border);
        void gradient(int x,int y,int w,int h,int radius,Color a,Color b,int mode);
        void text(String value,Font font,int x,int baseline,Color color,Rectangle2D clip);
        void icon(String name,int x,int y,int size,Color color,double angle,double scale);
        void art(BufferedImage image,int x,int y,int size,int radius,Color sub,Color raised,Color card);
        void clip(Rectangle bounds);
    }
    Painter painter;
    boolean fullMenu(){return !m.screen.equals("mini")&&!m.screen.equals("position");}
    private Graphics2D g;
    private Color ink,sub,faint,card,raised,accent,accentEnd,onAccent,hover;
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
    private long start,now,turn,confirm,lastNotice;
    private int mx,my,limit,lyric=-1;
    private boolean focused=true;
    private DoubleConsumer drag;
    private int dragX,dragW;
    private boolean editEnd;
    private int pickerDrag;
    boolean inputFocus;
    Deck(PlayerModel model){m=model;s=m.prefs;}
    // Only dummy state on the loader worker. No live account, networking or GL calls.
    static void warm(){
        PlayerModel sample=new PlayerModel(ignored->{},Runnable::run);
        sample.prefs.sounds=false;sample.prefs.reduced=true;
        Deck deck=new Deck(sample);
        BufferedImage canvas=new BufferedImage(W,H,BufferedImage.TYPE_INT_ARGB);
        for(String name:new String[]{"home","settings","playback","lyrics"}){
            sample.screen=name;
            deck.menu(canvas,-1,-1,false);
        }
        deck.hud(new BufferedImage(640,160,BufferedImage.TYPE_INT_ARGB),true,0,-1,0);
    }
    private static final class Backdrop{
        final BufferedImage image;
        final Color tint;
        Backdrop(int width,int height,int preset,boolean night){
            PlayerModel sample=new PlayerModel(ignored->{},Runnable::run);
            sample.prefs.preset=preset;sample.prefs.theme=night?1:0;
            Deck d=new Deck(sample);
            d.colors();tint=d.tint;
            image=new BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB);
            d.g=d.begin(image,W,H);
            d.g.setComposite(AlphaComposite.Src);
            d.surface(0,0,W,H,22,tint);
            d.g.setComposite(AlphaComposite.SrcOver);
            d.sidebarBase();d.homeBase();d.barBase();
            d.g.dispose();
        }
    }
    private volatile Backdrop homeBackdrop;
    private boolean cached;
    Runnable homeCache(int width,int height){
        int preset=s.preset;boolean night=s.dark();
        return ()->homeBackdrop=new Backdrop(width,height,preset,night);
    }
    private void sidebarBase(){
        int tone=violet()?(s.dark()?0x761b1038:0x86f4efff):(s.dark()?0x70101b2a:0x72eff6ff);
        box(0,0,216,H,22,new Color(tone,true));
    }
    private void homeBase(){
        box(232,80,512,232,20,card);box(760,80,256,232,20,card);
        box(232,328,784,216,20,card);
    }
    private void barBase(){box(232,560,784,96,16,card);}
    void enter(boolean gesture){
        folding=0;if(gesture)sound.arm();
        pressed=null;touch=turn=gear=0;start=PlayerModel.now();page="";inputFocus=m.screen.equals("search");lyric=-1;
        sound.play(s,5);
    }
    String t(String key){return m.t(key);}
    static String time(long ms){
        long seconds=ms/1000%60;
        return ms/60000+(seconds<10?":0":":")+seconds;
    }
    static double spring(long ms,double k,double damping){
        double a=damping/2,b=Math.sqrt(k-a*a),t=Math.max(0,ms)/1000.;
        return 1-Math.exp(-a*t)*(Math.cos(b*t)+a/b*Math.sin(b*t));
    }
    private void colors(){
        boolean night=s.dark();
        int[] dark={0x20143c,0x21143f,0x101827,0x080e17,0x321c2b,0x32211b};
        int[] light={0xf5f1ff,0xf8f6ff,0xdce5ff,0xf9fbff,0xffe6f0,0xffefdb};
        int[] vivid={0xd4bdff,0xddc8ff,0x98aaff,0x70f4da,0xff9fc8,0xffbf7b};
        int[] deep={0x6236c6,0x5928b9,0x4458bb,0x004a44,0xa12760,0x984d10};
        int alpha=new int[]{149,122,170,225,170,174}[s.preset];
        tint=new Color((alpha<<24)|(night?dark:light)[s.preset],true);
        ink=new Color(night?0xf7fbff:0x13243b);sub=new Color(night?0xd5e1f1:0x334862);
        faint=sub;card=new Color(night?0x38132640:0x48ffffff,true);
        raised=new Color(night?0x30a5c8f3:0x73ffffff,true);
        accent=new Color((night?vivid:deep)[s.preset]);
        onAccent=new Color(night?0x0b192d:0xffffff);hover=new Color(night?0x26ffffff:0x18233d68,true);
        if(violet()){
            accent=Palette.accent(s,night,false);accentEnd=Palette.accent(s,night,true);
            if(!lilac()){
                Color hue=Palette.tone(s,s.scheme,false);
                Color wash=Palette.mix(night?new Color(0x101325):Color.WHITE,hue,night?.18f:.085f);
                tint=new Color((alpha<<24)|(wash.getRGB()&0xffffff),true);
                card=new Color(night?0x49121a30:0x66ffffff,true);
            }
            ink=night?Color.WHITE:new Color(0x26174a);
            sub=faint=new Color(night?0xede6ff:0x483866);
            if(lilac())card=new Color(night?0x49201044:0x66ffffff,true);
            raised=new Color(night?0x38dfcfff:0x90ffffff,true);
            onAccent=night?new Color(0x261143):Color.WHITE;
            hover=new Color(night?0x30f1eaff:0x1e6b32cd,true);
        }
    }
    private Graphics2D begin(BufferedImage img,int w,int h){
        Graphics2D a=img.createGraphics();
        if(w!=W){a.setComposite(AlphaComposite.Clear);a.fillRect(0,0,img.getWidth(),img.getHeight());lastCanvas=null;}
        a.setComposite(AlphaComposite.SrcOver);
        // The GPU uses a one-pixel scratch canvas. Measure with the same transform as its glyph atlas.
        if(painter!=null)a.scale(painter.scale(),painter.scale());
        else a.scale(img.getWidth()/(double)w,img.getHeight()/(double)h);
        a.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
        a.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        a.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        a.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        return a;
    }
    private void box(int x,int y,int w,int h,int r,Color c){
        if(w<=0||h<=0)return;
        if(violet()&&c==accent){gradient(x,y,w,h,r,c,accentEnd,Palette.LINEAR);return;}
        if(painter!=null){painter.box(x,y,w,h,r,c,false);return;}
        g.setColor(c);if(g.hitClip(x,y,w,h))g.fill(new RoundRectangle2D.Float(x,y,w,h,2*r,2*r));
    }
    private void gradient(int x,int y,int w,int h,int radius,Color a,Color b,int mode){
        if(painter!=null){painter.gradient(x,y,w,h,radius,a,b,mode);return;}
        if(!g.hitClip(x,y,w,h))return;
        Shape rect=new RoundRectangle2D.Float(x,y,w,h,radius*2,radius*2);
        if(mode==Palette.HUE){
            g.setPaint(new LinearGradientPaint(x,y,x+w,y,new float[]{0,1/6f,2/6f,.5f,4/6f,5/6f,1},
                new Color[]{Color.RED,Color.YELLOW,Color.GREEN,Color.CYAN,Color.BLUE,Color.MAGENTA,Color.RED}));
        }else if(mode==Palette.SV){
            g.setPaint(new GradientPaint(x,y,Color.WHITE,x+w,y,a));g.fill(rect);
            g.setPaint(new GradientPaint(x,y,new Color(0,true),x,y+h,Color.BLACK));
        }else g.setPaint(new GradientPaint(x,y,a,x+w,y,b));
        g.fill(rect);
    }
    private void text(String value,int x,int y,int max,int size,Color c){
        if(value==null||value.isEmpty()||max<=0||painter==null&&!g.hitClip(x,y-size,max,size*2))return;
        g.setFont(new Font(FONT,size>=16?Font.BOLD:Font.PLAIN,size));
        FontMetrics metrics=g.getFontMetrics();
        if(metrics.stringWidth(value)>max){
            int n=0,w=metrics.stringWidth("...");
            while(n<value.length()){
                int cp=value.codePointAt(n);w+=metrics.charWidth(cp);if(w>max)break;n+=Character.charCount(cp);
            }
            value=value.substring(0,n)+"...";
        }
        int baseline=y+(metrics.getAscent()-metrics.getDescent())/2;
        if(painter!=null){painter.text(value,g.getFont(),x,baseline,c,null);return;}
        g.setColor(c);g.drawString(value,x,baseline);
    }
    private void center(String value,int x,int y,int w,int size,Color c){
        if(value==null||value.isEmpty()||painter==null&&!g.hitClip(x,y-size,w,size*2))return;
        int n=g.getFontMetrics(new Font(FONT,size>=16?Font.BOLD:Font.PLAIN,size)).stringWidth(value);
        text(value,x+Math.max(0,(w-n)/2),y,w,size,c);
    }
    private void icon(String name,int x,int y,int size,Color c){
        boolean animate=pulse>0&&pressed!=null&&pressed.contains(x+size/2,y+size/2)&&!name.equals("settings");
        if(painter!=null){
            double t=animate?Settings.unit((now-touch)/320.):0;
            double gearTurn=name.equals("settings")&&!s.reduced?Settings.unit((now-gear)/310.):0;
            double angle=animate?Math.PI*2*(1-Math.pow(1-t,3)):gearTurn<1?Math.PI*(1-Math.pow(1-gearTurn,3)):0;
            painter.icon(name,x,y,size,c,angle,animate?1-.16*pulse:1);
            return;
        }
        if(!animate){Words.icon(g,name,x,y,size,c);return;}
        AffineTransform before=g.getTransform();
        g.translate(x+size*.5,y+size*.5);
        double t=Settings.unit((now-touch)/320.);
        double k=1-.16*pulse;
        g.rotate(Math.PI*2*(1-Math.pow(1-t,3)));g.scale(k,k);
        Words.icon(g,name,-size/2,-size/2,size,c);
        g.setTransform(before);
    }
    private void art(BufferedImage im,int x,int y,int w,int r,boolean face){
        if(painter!=null){
            if(im==null)box(x,y,w,w,r,raised);
            if(im!=null||!face)painter.art(im,x,y,w,r,sub,raised,card);
            if(im==null)icon(face?"login":"wave",x+w/2-8,y+w/2-8,16,face?sub:ink);
            return;
        }
        if(!g.hitClip(x,y,w,w))return;
        if(im!=null){
            if(r==0){g.drawImage(im,x,y,w,w,null);return;}
            int side=Math.max(1,(int)Math.round(g.getTransform().getScaleX()*w));
            BufferedImage tile=null;
            for(Tile t:rounded)if(t.source==im&&t.image.getWidth()==side&&t.radius==r){tile=t.image;break;}
            if(tile==null){
                tile=new BufferedImage(side,side,BufferedImage.TYPE_INT_ARGB_PRE);
                Graphics2D a=tile.createGraphics();
                a.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                a.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                double arc=2.*r*side/w;
                a.fill(new RoundRectangle2D.Double(0,0,side,side,arc,arc));
                a.setComposite(AlphaComposite.SrcIn);a.drawImage(im,0,0,side,side,null);
                a.dispose();if(rounded.size()>=32)rounded.removeFirst();rounded.addLast(new Tile(im,tile,r));
            }
            g.drawImage(tile,x,y,w,w,null);
        }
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
    }
    private boolean hit(int x,int y,int w,int h,String label,Runnable run){
        return hit(x,y,w,h,label,run,true);
    }
    private boolean option(int x,int y,int w,int h,Runnable run){
        return hit(x,y,w,h,"",run,false);
    }
    private boolean hit(int x,int y,int w,int h,String label,Runnable run,boolean flash){
        if(run==null)return false;
        Hit target=new Hit(x,y,w,h,label,run);hits.add(target);
        if(flash&&pulse>0&&target.equals(pressed)&&h>=24)box(x,y,w,h,Math.min(12,h/2),new Color(255,255,255,(int)(pulse*55)));
        boolean over=drag==null&&target.contains(mx,my);if(over)hint=label;return over;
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
        int pad=pressed!=null&&pressed.x==x&&pressed.y==y?(int)Math.round(3*pulse):0;
        box(x+pad,y+pad,w-2*pad,32-2*pad,12,primary?accent:raised);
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
            double t=s.reduced?1:Settings.unit((now-since)/250.);
            if(t>=1)return to;
            double k=1-(1-t)*(1-t)*(1-t)*(1+2*t);
            // The leading edge leaves first. Limit the stretch on long sidebar jumps.
            double dx=to.getCenterX()-from.getCenterX(),dy=to.getCenterY()-from.getCenterY();
            double wave=16*t*t*(1-t)*(1-t);
            double width=from.width+(to.width-from.width)*k+wave*Math.min(to.width*.28,Math.abs(dx)*.25);
            double height=from.height+(to.height-from.height)*k+wave*Math.min(to.height*.34,Math.abs(dy)*.26);
            return new Rectangle((int)Math.round(from.getCenterX()+dx*k-width/2),
                (int)Math.round(from.getCenterY()+dy*k-height/2),(int)Math.round(width),(int)Math.round(height));
        }
        void select(Rectangle dest){
            if(to==null)from=to=dest;
            if(!dest.equals(to)){from=current();to=dest;since=now;}
            Rectangle a=current();
            if(!s.reduced&&now-since<250){
                int glow=(int)(46*Math.sin(Math.PI*Settings.unit((now-since)/250.)));
                box(a.x-3,a.y-3,a.width+6,a.height+6,15,new Color(accent.getRed(),accent.getGreen(),accent.getBlue(),glow));
            }
            box(a.x,a.y,a.width,a.height,12,accent);
        }
    }
    // As a pill travels across a label, switch the foreground only inside its footprint.
    private void slidingLabel(String value,int x,int y,int w,Rectangle pill,boolean centered){
        if(centered){
            int size=g.getFontMetrics(new Font(FONT,Font.PLAIN,14)).stringWidth(value);
            x+=Math.max(0,(w-size)/2);
            w=Math.min(w,size);
        }
        if(pill==null||!pill.intersects(x,y-10,w,20)){text(value,x,y,w,14,ink);return;}
        if(pill.contains(x,y-10,w,20)){text(value,x,y,w,14,onAccent);return;}
        text(value,x,y,w,14,ink);
        if(painter!=null){
            painter.clip(pill);
            text(value,x,y,w,14,onAccent);
            painter.clip(null);
        }else{
            Shape previous=g.getClip();
            g.clip(pill);text(value,x,y,w,14,onAccent);g.setClip(previous);
        }
    }
    private final class Toggle{
        boolean target,lit;long since,mid;
        Toggle(boolean b){target=lit=b;}
        void draw(int x,int y,boolean b){
            if(target!=b){target=b;since=now;}
            double u=s.reduced||now-since>380?1:spring(now-since,300,20);
            if(u>=.5&&lit!=b){lit=b;mid=now;sound.play(s,b?3:6);}
            double k=s.reduced?1:Settings.unit((now-mid)/220.);
            Color a=lit?raised:accent,c=lit?accent:raised;
            box(x,y,48,24,12,new Color((int)(a.getRed()*(1-k)+c.getRed()*k),(int)(a.getGreen()*(1-k)+c.getGreen()*k),(int)(a.getBlue()*(1-k)+c.getBlue()*k),(int)(a.getAlpha()*(1-k)+c.getAlpha()*k)));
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
    private void preference(String key,int x,int y,int width,String[] names,int selected,IntConsumer choose){
        choice(key,x,y,width,names,selected,i->{choose.accept(i);m.saveSettings();});
    }
    private void choice(String key,int x,int y,int width,String[] names,int selected,IntConsumer choose){
        int w=width/names.length;
        box(x,y,width,32,12,raised);
        Slide slide=slides.computeIfAbsent(key,k->new Slide());
        slide.select(new Rectangle(x+selected*w,y,w,32));
        Rectangle current=slide.current();
        for(int i=0;i<names.length;i++){
            int left=x+i*w,index=i;
            if(option(left,y,w,32,()->{
                cue=4;
                choose.accept(index);
            }))box(left,y,w,32,12,hover);
            slidingLabel(t(names[i]),left+4,y+16,w-8,current,true);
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
    void drag(int x,int y){
        if(pickerDrag==0){drag(x);return;}
        double u=Settings.unit((x-632)/360.);
        if(pickerDrag==1){
            int saturation=(int)Math.round(100*u);
            int value=(int)Math.round(100*(1-Settings.unit((y-202)/190.)));
            if(editEnd){s.satB=saturation;s.lightB=value;}else{s.satA=saturation;s.lightA=value;}
        }else{
            int hue=(int)Math.round(360*u);
            if(editEnd)s.hueB=hue;else s.hueA=hue;
        }
        m.dirty++;
    }
    void release(){if(drag!=null||pickerDrag!=0){drag=null;pickerDrag=0;m.saveSettings();sound.play(s,13);}}
    boolean click(int x,int y){
        touch=PlayerModel.now();sound.arm();mx=x;my=y;inputFocus=false;
        for(int i=hits.size()-1;i>=0;i--){
            Hit h=hits.get(i);
            if(h.contains(x,y)){pressed=h;cue=0;h.action.run();if(cue>=0&&drag==null)sound.play(s,cue);return true;}
        }
        return false;
    }
    private long scrollAt;
    private double scrollStart,paintedPosition=-1;
    private boolean manual;
    private double cursor(long t){
        if(lyric<0){
            int index=Math.max(0,m.index());
            return index-Karaoke.offset(m,index);
        }
        double remaining=s.reduced?0:1-Settings.unit((t-scrollAt)/220.);
        return lyric+(scrollStart-lyric)*remaining*remaining*remaining;
    }
    void wheel(int delta){
        if(m.screen.equals("lyrics")){
            int count=m.displayedLines().size();
            if(count==0)return;
            long t=PlayerModel.now();
            scrollStart=cursor(t);scrollAt=t;
            lyric=Math.max(0,Math.min(count-1,(lyric<0?Math.max(0,m.index()):lyric)+delta));
            return;
        }
        else if(m.screen.equals("comments"))m.scrollComments(delta);
        else m.scroll=Math.max(0,Math.min(limit,m.scroll+delta));
        m.dirty++;
    }
    private long touch;
    int frameKey(int px,int py,boolean mini){
        long time=PlayerModel.now();
        long animation=Math.max(mini?start:turn,touch);
        int hash=31*m.dirty+m.pageId().hashCode()+(s.dark()?1:0);
        if(m.screen.equals("lyrics")&&lyric>=0){
            hash=31*hash+lyric+1;
            if(!s.reduced&&time-scrollAt<220)return hash*31+(int)time;
        }
        if(time-animation<(s.reduced?60:500)||drag!=null||pickerDrag!=0)return hash*31+(int)time;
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
        if(m.track!=null)hash=hash*31+(int)(m.position()/(m.screen.equals("lyrics")&&(lyric<0||lyric==m.index())?8:mini?250:1000));
        return hash*31+(inputFocus?(int)(time/500):0)+(time<m.noticeUntil?1:0);
    }
    private Color cardBase,lastTint;
    private boolean insideCard;
    private Color cardBase(){
        if(!tint.equals(lastTint)){
            BufferedImage sample=new BufferedImage(1,1,BufferedImage.TYPE_INT_ARGB);
            sample.setRGB(0,0,tint.getRGB());
            Graphics2D context=sample.createGraphics();
            context.setColor(card);context.fillRect(0,0,1,1);context.dispose();
            cardBase=new Color(sample.getRGB(0,0),true);lastTint=tint;
        }
        return cardBase;
    }
    int fps(){return Settings.FPS[s.fps];}
    void menu(BufferedImage image,int x,int y,boolean active){
        now=PlayerModel.now();
        pulse=pressPulse();
        boolean stable=s.reduced||now-turn>=160;
        Hit next=null;
        boolean notice=now<m.noticeUntil;
        long second=m.position()/1000;
        for(Hit a:hits)if(a.contains(x,y))next=a;
        Rectangle clip=null;
        if(painter==null&&stable&&settled&&wasDark==s.dark()&&lastCanvas==image&&m.dirty==lastDirty&&page.equals(m.pageId())
           &&notice==noticeDrawn&&!m.screen.equals("colors")){
            if(drag!=null&&pressed!=null){
                clip=new Rectangle(pressed.x-8,pressed.y-32,pressed.width+16,56);
            }else if(hoverArea!=null)clip=new Rectangle(hoverArea);
            if(!s.reduced&&now-turn<540){
                Rectangle navArea=new Rectangle(8,76,200,448);
                clip=clip==null?navArea:clip.union(navArea);
            }
            if(next!=null&&drag==null)clip=clip==null?new Rectangle(next):clip.union(next);
            if(previousHint!=null)clip=clip==null?new Rectangle(previousHint):clip.union(previousHint);
            if(drag==null&&next!=null&&!next.label.isEmpty()){
                Rectangle tooltip=new Rectangle(Math.min(W-704,Math.max(0,x-352)),Math.max(0,y-56),704,64);
                clip=clip.union(tooltip);
            }
            if(inputFocus){
                Rectangle cursor=new Rectangle(256,104,368,40);
                clip=clip==null?cursor:clip.union(cursor);
            }
            if(m.track!=null&&second!=clockSecond){
                Rectangle clock=new Rectangle(480,610,292,42);
                clip=clip==null?clock:clip.union(clock);
            }
            if(m.screen.equals("lyrics")){
                Rectangle rows=manual!=(lyric>=0)?new Rectangle(256,96,736,336):
                    paintedPosition!=cursor(now)?new Rectangle(256,144,736,288):new Rectangle(280,250,688,52);
                clip=clip==null?rows:clip.union(rows);
            }
            if(clip!=null)clip.grow(10,10);
        }
        previousHint=null;noticeDrawn=notice;
        if(clip!=null&&pressed!=null&&!s.reduced&&now-touch<600){
            Rectangle area=new Rectangle(pressed);area.grow(12,12);
            for(Slide slide:slides.values())if(slide.to!=null&&now-slide.since<620){
                Rectangle range=slide.from.union(slide.to);range.grow(range.width/5+10,range.height/5+10);
                area=area.union(range);
            }
            clip=clip.union(area);
        }
        damage=clip;
        clockSecond=second;wasDark=s.dark();hoverArea=next;lastDirty=m.dirty;lastCanvas=image;settled=stable;
        mx=x;my=y;focused=active;hint="";hits.clear();limit=0;colors();
        if(m.noticeUntil>now&&m.noticeUntil!=lastNotice){lastNotice=m.noticeUntil;sound.play(s,m.error.isEmpty()?20:19);}
        if(!page.equals(m.pageId())){
            settled=false;
            if(!page.isEmpty()&&!s.reduced){
                if(painter!=null)painter.transition(page,m.pageId(),tint,cardBase());
                else {
                    if(old==null||old.getWidth()!=image.getWidth()||old.getHeight()!=image.getHeight())
                        old=new BufferedImage(image.getWidth(),image.getHeight(),BufferedImage.TYPE_INT_ARGB);
                    Graphics2D save=old.createGraphics();save.setComposite(AlphaComposite.Src);
                    save.drawImage(image,0,0,null);save.dispose();
                }
                turn=now;sound.play(s,10);
            }
            page=m.pageId();lyric=-1;inputFocus=page.equals("search");confirm=0;
        }
        if(m.track!=null&&!lastTrack.equals(m.track.id)){lastTrack=m.track.id;lyric=-1;}
        Graphics2D main=begin(image,W,H);
        designW=W;designH=H;g=main;
        if(painter!=null){
            cached=insideCard=false;
            surface(0,0,W,H,22,tint);
        }else{
        if(clip!=null)main.clip(clip);
        // Interior updates can replace both flat fills in a single opaque write to the ARGB raster.
        insideCard=clip!=null&&!m.screen.equals("home")&&new Rectangle(240,102,768,420).contains(clip);
        main.setComposite(AlphaComposite.Src);
        Backdrop background=homeBackdrop;
        cached=clip==null&&m.screen.equals("home")&&background!=null&&background.tint.equals(tint)
            &&background.image.getWidth()==image.getWidth()&&background.image.getHeight()==image.getHeight();
        if(cached){
            pane.setBounds(0,0,W,H);radius=22;
            java.awt.image.DataBufferInt source=(java.awt.image.DataBufferInt)background.image.getRaster().getDataBuffer();
            java.awt.image.DataBufferInt target=(java.awt.image.DataBufferInt)image.getRaster().getDataBuffer();
            System.arraycopy(source.getData(),0,target.getData(),0,image.getWidth()*image.getHeight());
        }else if(insideCard){
            main.setColor(cardBase());main.fillRect(0,0,W,H);
        }else{
            main.setComposite(AlphaComposite.Clear);main.fillRect(0,0,W,H);
            main.setComposite(AlphaComposite.Src);
            surface(0,0,W,H,22,tint);
        }
        main.setComposite(AlphaComposite.SrcOver);
        }
        nav();
        drawPage();
        long elapsed=now-turn;
        int fade=s.reduced?120:160;
        if(painter==null&&turn!=0&&old!=null&&elapsed<fade&&!s.reduced){
            Graphics2D overlay=(Graphics2D)main.create();
            overlay.clipRect(232,24,784,520);
            overlay.setComposite(AlphaComposite.SrcOver.derive(1-elapsed/(float)fade));
            overlay.drawImage(old,0,0,W,H,null);overlay.dispose();
        }
        bar();
        String message=now<m.noticeUntil?m.note:hint;
        if(!message.isEmpty()){
            int w=Math.min(680,Math.max(96,message.length()*16+32));
            int left=hint.equals(message)?Math.min(W-w-16,Math.max(16,mx-w/2)):(W-w)/2;
            int top=hint.equals(message)?Math.max(8,my-48):504;
            previousHint=new Rectangle(left,top,w,40);
            box(left,top,w,40,16,ink);center(message,left+8,top+20,w-16,14,s.dark()?Color.BLACK:Color.WHITE);
        }
        g.dispose();
    }
    private boolean settingsPage(){return m.screen.equals("colors")||m.screen.equals("settings")||m.screen.equals("login")||m.screen.equals("playback");}
    private void nav(){
        if(!cached)sidebarBase();
        box(16,20,184,40,10,raised);
        if(hit(16,20,184,40,"",()->{m.page("search");inputFocus=true;}))box(16,20,184,40,10,hover);
        icon("search",28,30,20,sub);text(m.query.isEmpty()?t("shortSearch"):m.query,60,40,128,14,sub);
        icon("music",28,82,20,accent);text(t("sourceName"),60,92,136,16,ink);
        text(t("discoverGroup"),28,184,170,12,faint);
        text(t("mineGroup"),28,354,170,12,faint);
        String[] ids={"home","explore","ranks","history","library","queue","lyrics"};
        int[] ys={120,204,244,284,376,416,456};
        String selected=m.screen.equals("comments")?"lyrics":m.screen.equals("playlist")?"library":
            m.screen.equals("explore")&&m.library.feed==1?"ranks":m.screen;
        Slide slide=slides.computeIfAbsent("nav",k->new Slide());
        Rectangle navPill=null;
        for(int i=0;i<ids.length;i++)if(ids[i].equals(selected)){
            slide.select(new Rectangle(16,ys[i],184,40));
            navPill=slide.current();
        }
        for(int i=0;i<ids.length;i++){
            String id=ids[i];int y=ys[i];
            if(option(16,y,184,40,()->{
                if(id.equals("explore")||id.equals("ranks"))m.explore(id.equals("ranks")?1:0);else m.page(id);
            }))box(16,y,184,40,10,hover);
            icon(id,30,y+10,20,navPill!=null&&navPill.contains(40,y+20)?onAccent:ink);
            slidingLabel(t(id),64,y+20,128,navPill,false);
        }
        box(16,536,184,48,14,raised);
        tool("palette","theme",32,544,()->{s.theme=s.dark()?0:1;m.saveSettings();});
        tool("refresh","refresh",92,544,m::recommend);
        if(hit(148,540,44,40,t("settings"),()->{gear=PlayerModel.now();m.page("settings");}))box(148,540,44,40,10,hover);
        AffineTransform tr=g.getTransform();
        if(painter==null&&!s.reduced&&now-gear<310)g.rotate(Math.PI*(1-Math.pow(1-Settings.unit((now-gear)/310.),3)),170,560);
        icon("settings",158,548,24,settingsPage()?accent:ink);g.setTransform(tr);
        art(m.portrait(m.avatar),24,608,36,18,true);
        text(m.logged?m.nick:t("guestName"),72,617,128,14,ink);
        text("EchoMusic",72,638,128,12,sub);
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
        if(!cached)barBase();
        art(m.cover,248,578,60,12,false);
        hit(240,568,252,80,t("lyrics"),()->m.page("lyrics"));
        text(m.track==null?t("empty"):m.track.name,320,596,164,16,ink);
        text(m.track==null?t(m.solo?"solo":"shared"):m.track.artist,320,620,164,12,sub);
        transport(552,568);
        text(time(m.position()),492,632,48,12,sub);
        rail(540,622,164,m.track==null?0:m.position()/(double)m.track.ms,m.solo&&m.track!=null?m::seek:null);
        text(time(m.track==null?0:m.track.ms),712,632,48,12,sub);
        tool(m.solo?"solo":"shared","mode",784,592,()->m.mode(!m.solo));
        text(m.actualLabel(),832,590,152,12,sub);
        rail(832,610,152,s.volume*.01,k->{s.volume=(int)Math.round(k*100);m.audio.volume=s.volume*.01f;});
    }
    private void drawPage(){
        boolean back=m.screen.equals("playlist")||m.expandedComment!=null;
        if(back)tool("back","back",232,28,m::back);
        String title=m.screen.equals("playlist")&&m.library.selected!=null?m.library.selected.name:
            t(m.screen.equals("comments")?"lyrics":m.screen.equals("login")&&m.logged?"account":m.screen);
        if(settingsPage()){
            title=t("settings");
            choice("settingsTabs",552,28,464,new String[]{"general","playback","colors",m.logged?"account":"login"},
                m.screen.equals("settings")?0:m.screen.equals("playback")?1:m.screen.equals("colors")?2:3,i->{
                    String target=i==0?"settings":i==1?"playback":i==2?"colors":"login";
                    if(!m.screen.equals(target))m.page(target);
                });
        }else if(m.screen.equals("home"))title=t("welcome")+(m.logged?"  "+m.nick:"");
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
        if(!insideCard)box(232,80,784,464,20,card);
        switch(m.screen){
            case "settings":settings();break;
            case "playback":playback();break;
            case "colors":colorEditor();break;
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
        if(!cached)homeBase();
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
        text(t("recommend"),256,360,360,16,ink);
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
        if(!m.solo)cue=12;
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
                box(256,104,368,40,12,raised);if(inputFocus)box(272,140,332,2,1,accent);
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
            if(option(left,top,w,SMALL,()->{cue=4;change.accept(index);}))box(left,top,w,SMALL,M,hover);
            slidingLabel(t(ids[i]),left+XS,top+PAD,w-S,current,true);
        }
    }
    private void settings(){
        text(t("theme"),256,116,320,16,ink);
        preference("theme",256,144,336,new String[]{"day","night","auto"},s.theme,i->s.theme=i);
        slider("startDay",256,192,152,s.day,0,23,":00",v->s.day=v);
        slider("startNight",432,192,160,s.night,0,23,":00",v->s.night=v);
        preference("lang",256,248,336,new String[]{"zh","en"},s.language,i->s.language=i);
        slider("scale",256,300,336,s.uiScale,60,160,"%",v->s.uiScale=v);
        toggle("motion",256,352,s.reduced,()->{s.reduced=!s.reduced;m.saveSettings();});
        toggle("sound",256,400,s.sounds,()->{s.sounds=!s.sounds;m.saveSettings();});
        slider("level",256,460,336,s.effects,0,100,"%",v->s.effects=v);
        text(t("frameRate")+"   FPS",640,108,348,16,ink);
        preference("fps",640,132,348,new String[]{"20","30","45","60","90","120"},s.fps,i->s.fps=i);
        text(t("look"),640,184,348,16,ink);
        grid("look",640,204,3,120,38,112,new String[]{"fast","soft","clearLook","contrast","rose","amber"},s.preset,i->{s.preset(i);m.saveSettings();});
        text(t("hudType"),640,296,348,16,ink);
        preference("overlay",640,316,352,HUD,s.overlay,this::overlay);
        text(t("islandSize"),640,372,348,16,ink);
        preference("islandSize",640,392,348,new String[]{"normal","large","larger"},s.islandSize,i->s.islandSize=i);
        text(t("islandStyle"),640,448,348,16,ink);
        String[] names={"compact","coverStyle","wordsStyle","vinyl","timeStyle"};
        for(int i=0;i<names.length;i++){
            int bit=1<<i,x=640+i*70;
            boolean on=s.has(bit);
            if(hit(x,464,69,60,t(names[i]),()->{cue=-1;s.flip(bit);m.saveSettings();}))box(x,464,69,60,10,hover);
            center(t(names[i]),x,477,69,13,ink);
            switches.computeIfAbsent(names[i],k->new Toggle(on)).draw(x+11,492,on);
        }
    }
    private void scheme(int value){
        if(!violet())s.preset(0);
        s.scheme=value;
        m.dirty++;
    }
    private void beginPick(int part){
        scheme(Palette.CUSTOM);
        cue=-1;pickerDrag=part;drag(mx,my);
    }
    private void colorEditor(){
        text(t("schemes"),256,114,320,16,ink);
        text(t("spectrum"),632,114,220,16,ink);
        button("resetColors",872,98,120,false,()->{s.resetColors();scheme(0);editEnd=false;m.saveSettings();});
        Slide selected=slides.computeIfAbsent("schemes",k->new Slide());
        for(int i=0;i<=Palette.CUSTOM;i++){
            int x=256+i%2*176,y=146+i/2*92;
            box(x,y,164,80,12,raised);
        }
        if(violet())selected.select(new Rectangle(256+s.scheme%2*176,146+s.scheme/2*92,164,80));
        for(int i=0;i<=Palette.CUSTOM;i++){
            int x=256+i%2*176,y=146+i/2*92,index=i;
            if(option(x,y,164,80,()->{cue=4;scheme(index);m.saveSettings();}))box(x,y,164,80,12,hover);
            Color a=Palette.tone(s,i,false),b=Palette.tone(s,i,true);
            gradient(x+10,y+10,144,34,8,a,b,i==Palette.RAINBOW?Palette.HUE:Palette.LINEAR);
            slidingLabel(t("scheme"+i),x+4,y+61,156,violet()?selected.current():null,true);
        }
        slider("flowSpeed",256,434,340,s.flow,20,200,"%",v->s.flow=v);
        text(t(s.reduced?"flowStill":"colorHelp"),256,502,352,13,sub);

        Color a=Palette.tone(s,Palette.CUSTOM,false),b=Palette.tone(s,Palette.CUSTOM,true);
        Slide stop=slides.computeIfAbsent("colorStop",k->new Slide());
        box(632,146,360,40,12,raised);
        stop.select(new Rectangle(editEnd?812:632,146,180,40));
        for(int i=0;i<2;i++){
            int x=632+i*180;boolean end=i==1;
            if(option(x,146,180,40,()->{cue=4;editEnd=end;scheme(Palette.CUSTOM);m.saveSettings();}))box(x,146,180,40,12,hover);
            Color c=end?b:a;
            box(x+12,156,20,20,10,Color.WHITE);box(x+14,158,16,16,8,c);
            String label=t(end?"colorB":"colorA")+"   #"+Integer.toHexString(c.getRGB()).substring(2).toUpperCase(Locale.ROOT);
            slidingLabel(label,x+42,166,134,stop.current(),false);
        }
        int hue=editEnd?s.hueB:s.hueA,sat=editEnd?s.satB:s.satA,value=editEnd?s.lightB:s.lightA;
        gradient(632,202,360,190,12,Color.getHSBColor(hue/360f,1,1),Color.BLACK,Palette.SV);
        gradient(632,410,360,24,12,Color.WHITE,Color.WHITE,Palette.HUE);
        hit(628,198,368,198,"",()->beginPick(1));
        hit(628,406,368,32,"",()->beginPick(2));
        marker(632+(int)Math.round(sat*3.6),392-(int)Math.round(value*1.9),editEnd?b:a);
        marker(632+hue,422,Color.getHSBColor(hue/360f,1,1));
        gradient(632,458,360,52,12,a,b,Palette.LINEAR);
    }
    private void marker(int x,int y,Color c){
        box(x-10,y-10,20,20,10,new Color(0x88000000,true));
        box(x-9,y-9,18,18,9,Color.WHITE);
        box(x-6,y-6,12,12,6,c);
    }
    private void overlay(int i){s.overlay=i;}
    private void playback(){
        text(t("space"),256,116,204,16,ink);
        button("resetSound",472,96,136,false,()->{s.resetSound();m.saveSettings();});
        preference("direction",256,144,352,new String[]{"direction0","direction1","direction2","direction3"},s.direction,i->s.direction=i);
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
        preference("hud",256,104,336,HUD,s.overlay,this::overlay);
        button("follow",608,104,144,lyric<0,()->lyric=-1);
        button("move",768,104,112,false,()->{overlay(2);m.page("position");});
        button("reset",888,104,104,false,()->{s.x=.5;s.y=1;m.saveSettings();});
        List<PlayerModel.Lyric> lines=m.displayedLines();
        if(lyric>=lines.size())lyric=lines.size()-1;
        manual=lyric>=0;paintedPosition=cursor(now);
        int current=(int)Math.round(paintedPosition);
        if(lines.isEmpty())center(t("noWords"),256,284,736,16,sub);
        Shape prior=g.getClip();g.clipRect(256,144,736,288);
        if(painter!=null)painter.clip(new Rectangle(256,144,736,288));
        for(int j=-3;j<=3;j++){
            int i=current+j;if(i<0||i>=lines.size())continue;
            PlayerModel.Lyric item=lines.get(i);int y=276+(int)Math.round((i-paintedPosition)*56);
            int top=Math.max(144,y-16),bottom=Math.min(432,y+36);
            if(top>=bottom)continue;
            if(hit(256,top,736,bottom-top,time(item.at),()->{if(m.solo){m.seek(item.at/(double)m.track.ms);lyric=-1;}else {lyric=i;scrollStart=i;}}))box(256,y-16,736,52,12,hover);
            if(j==0&&i==m.index())Karaoke.paint(g,m,i,624,y,672,22,sub,accent,painter);
            else center(item.text,288,y,672,j==0?20:14,j==0?ink:sub);
            center(m.paired(item),288,y+24,672,12,faint);
        }
        g.setClip(prior);
        if(painter!=null)painter.clip(null);
        preference("mix",256,440,736,new String[]{"mix0","mix1","mix2","mix3"},s.lyricMix,i->{s.lyricMix=i;lyric=-1;});
        slider("size",256,480,736,s.scale,60,160,"%",v->s.scale=v);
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
    private double pressPulse(){
        if(pressed==null||s.reduced||now-touch>=320)return 0;
        return Math.sin(Math.PI*Settings.unit((now-touch)/320.));
    }
    private long folding;
    private double foldFrom;
    void fold(long opened){
        folding=PlayerModel.now();
        foldFrom=Settings.unit(spring(folding-opened,280,16));
    }
    boolean folding(){return !s.reduced&&folding!=0&&PlayerModel.now()-folding<280;}
    private double expansion(boolean mini,long since){
        if(s.reduced||!mini&&folding==0)return mini?1:0;
        if(mini)return Settings.unit(spring(now-since,280,16));
        double p=Settings.unit((now-folding)/280.);
        return foldFrom*(1-p*p*(3-2*p));
    }
    void hud(BufferedImage image,boolean mini,int blocks,int progress,long since){
        colors();now=PlayerModel.now();hits.clear();mx=my=-1;
        damage=null;pulse=mini?pressPulse():0;
        g=begin(image,640,160);designW=640;designH=160;
        boolean closing=!mini&&folding();
        if(s.overlay==3&&!mini&&!closing){
            surface(12,8,416,120,24,tint);
            if(m.track!=null){
                art(m.cover,28,24,88,16,false);
                text(m.track.name,132,40,272,21,ink);
                text(m.track.artist,132,68,264,15,sub);
                text(time(m.position()),132,96,64,13,ink);
                box(198,94,202,5,3,raised);
                box(198,94,(int)(202*Settings.unit(m.position()/(double)Math.max(1,m.track.ms))),5,3,accent);
            }
        }else if(s.overlay==2&&!mini&&!closing){
            int idx=m.index();
            surface(8,8,624,144,24,new Color(violet()?0xc41d123a:0xb014233a,true));
            if(m.screen.equals("position"))center(t("drag"),32,80,576,16,Color.WHITE);
            else if(idx<0)center(m.track==null?t("lyrics"):m.track.name,32,80,576,20,Color.WHITE);
            else Karaoke.rolling(g,m,violet()?Palette.accent(s,true,false):new Color(0x82ffdb));
        }else{
            double u=expansion(mini,since);
            boolean compact=s.has(Settings.COMPACT);
            int base=compact?496:584;
            int w=(int)(base+(624-base)*u),h=(int)(96+48*u),x=(640-w)/2;
            surface(x,8,w,h,(int)(46+24*u),tint);
            if(closing)g.setComposite(AlphaComposite.SrcOver.derive((float)Settings.unit(Math.abs(2*u-1))));
            if(mini||u>.5){
                g.clipRect(x,8,w,h);
                if(mini&&!s.reduced)g.setComposite(AlphaComposite.SrcOver.derive((float)Settings.unit((now-since-100)/120.)));
                tool("home","home",112,24,()->m.page("home"));tool("lyrics","lyrics",496,24,()->m.page("lyrics"));
                center(m.track==null?t("empty"):m.track.name,152,40,336,16,ink);
                if(mini&&!s.reduced)g.setComposite(AlphaComposite.SrcOver.derive((float)Settings.unit((now-since-130)/120.)));
                transport(252,64);rail(112,120,416,m.track==null?0:m.position()/(double)m.track.ms,m.solo?m::seek:null);
            }else if(module()||progress>=0||blocks>0){
                boolean state=module();
                String id=m.muted?"mute":m.solo?"solo":"shared";
                String label=state?t(id)+"   "+t("on"):progress>=0?t("chest")+"  "+progress+"%":blocks+" "+t("blocks");
                if(!state&&progress>=0){
                    g.setStroke(new BasicStroke(4));g.setColor(accent);g.drawArc(x+36,38,36,36,90,-progress*360/100);
                }else icon(state?id:"blocks",x+36,38,36,accent);
                center(label,x+72,56,w-112,24,ink);
            }else if(m.track!=null){
                boolean cover=s.has(Settings.COVER),vinyl=s.has(Settings.VINYL);
                int left=36;
                if(cover&&vinyl){
                    // Independent artwork and record, with a 12-unit gutter and one album image.
                    if(m.cover==null){
                        box(x+20,24,64,64,16,raised);
                        icon("music",x+36,40,32,ink);
                    }else art(m.cover,x+20,24,64,16,false);
                    box(x+96,30,52,52,26,new Color(0x101421));
                    g.setColor(new Color(0x40587398,true));
                    for(int r=15;r<=23;r+=4)g.drawOval(x+122-r,56-r,2*r,2*r);
                    box(x+112,46,20,20,10,accent);
                    box(x+120,54,4,4,2,new Color(0x101421));
                    left=164;
                }else if(vinyl||cover){
                    if(vinyl){
                        box(x+16,20,72,72,36,new Color(0x101421));
                        art(m.cover,x+28,32,48,24,false);
                    }else art(m.cover,x+16,20,72,18,false);
                    left=104;
                }
                int span=w-left-36,available=span-(s.has(Settings.TIME)?92:0);
                if(s.has(Settings.WORDS)&&m.index()>=0){
                    Karaoke.paint(g,m,m.index(),x+left+available/2,52,available,compact?20:24,sub,accent);
                }else{
                    text(m.track.name,x+left,compact?52:38,available,22,ink);
                    if(!compact)text(m.track.artist,x+left,65,available,16,sub);
                }
                if(s.has(Settings.TIME))text(time(m.position()),x+w-114,52,88,20,accent);
                box(x+left,84,span,4,2,raised);
                box(x+left,84,(int)(span*Settings.unit(m.position()/(double)Math.max(1,m.track.ms))),4,2,accent);
            }
        }
        g.dispose();
    }
}
