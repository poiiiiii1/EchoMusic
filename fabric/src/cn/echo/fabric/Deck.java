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
    // Common desktop rails: 24 units of inset and two equal columns, separated by 2 × 24.
    static final int MAIN=208,RIGHT=W-SMALL,LEFT=MAIN+XL,COLUMN=352,SECOND=RIGHT-XL-COLUMN;
    static final int PANEL_TOP=80,PANEL_BOTTOM=544;
    private static final int[] NAV_Y={80,124,168,212,292,336,380,448};
    static final String[] NAV={"home","search","explore","ranks","library","history","queue","settings"};
    static final String[] HUD={"off","island","fixed","songCard"};
    private final PlayerModel m;
    private final Settings s;
    final Rectangle pane=new Rectangle();
    double designW,designH;
    int radius;
    private Color tint;
    private final Map<Integer,IconMotion> iconStates=new HashMap<>();
    private final Map<Integer,CardMotion> cards=new HashMap<>();
    private Rectangle morphArea;
    private long morphUntil;
    private int miniX=-1,miniY=-1;
    private int lastDirty;
    private BufferedImage lastCanvas;
    private Rectangle hoverArea;
    private long clockSecond;
    private int barPixel;
    private static final int TIMELINE_WIDTH=872;
    private boolean wasDark;
    Rectangle damage;
    private Hit pressed;
    private double pulse;
    private long released;
    private static final class Tile {
        final BufferedImage source,image;
        final int radius;
        Tile(BufferedImage source,BufferedImage image,int radius){this.source=source;this.image=image;this.radius=radius;}
    }
    private final ArrayDeque<Tile> rounded=new ArrayDeque<>();
    private Rectangle previousHint;
    private Hit hintTarget,pendingHint;
    private long hintAt;
    private boolean noticeDrawn;
    private boolean settled;
    boolean fast(){return s.preset==0;}
    float gloss(){return Palette.gloss(s.preset);}
    boolean night(){return s.dark();}
    boolean reduced(){return s.reduced;}
    boolean blur(){return s.blur;}
    private long phaseAt;
    private double angle;
    float phase(){
        long tick=PlayerModel.now();
        if(!s.reduced&&phaseAt!=0){
            double speed=s.flow*.01;
            angle=(angle+(tick-phaseAt)*speed*(Math.PI*2/24000))%(Math.PI*2);
        }
        phaseAt=tick;
        return (float)angle;
    }
    boolean lilac(){return s.scheme==0;}
    int ambient(boolean end,float phase){return Palette.animated(s,end,phase);}
    private void surface(int x,int y,int w,int h,int r,Color color){
        pane.setBounds(x,y,w,h);radius=r;
        // A lyric-only patch is wholly inside the flat part of either HUD panel.
        if(designW==640&&damage!=null){
            g.setColor(color);g.fillRect(x,y,w,h);
            return;
        }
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
        void gradient(double x,double y,double w,double h,int radius,Color a,Color b,int mode);
        void text(String value,Font font,int x,int baseline,Color color,Rectangle2D clip);
        void icon(String from,String to,int x,int y,int size,Color color,int action,int highlight,double push);
        void lyric(String value,Font font,double x,double baseline,double scale,Color color,Rectangle2D clip);
        void art(BufferedImage image,int x,int y,int size,int radius,int textureSize,Color sub,Color raised,Color card);
        void clip(Rectangle bounds);
    }
    Painter painter;
    boolean fullMenu(){return !m.screen.equals("mini")&&!m.screen.equals("position");}
    private Graphics2D g;
    private Color ink,sub,faint,card,raised,accent,accentEnd,hover;
    private Color glass,shine,ice,selection;
    private BufferedImage old;
    private int fadeLeft,fadeTop;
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
    private final Map<Integer,Highlight> highlights=new HashMap<>();
    private final Map<String,Selector> selectors=new HashMap<>();
    private long menuFrame;
    private final Map<String,Toggle> switches=new HashMap<>();
    private int cue;
    private String page="",lastTrack="";
    private long start,now,turn,confirm,lastNotice;
    private int mx,my,limit,lyric=-1;
    private boolean focused=true;
    private DoubleConsumer drag;
    private PlayerModel.Song scrubbing;
    private double preview;
    private boolean displayOpen,showListeners;
    private int recommendations;
    private int previousVolume=54;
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
        deck.hud(new BufferedImage(640,160,BufferedImage.TYPE_INT_ARGB),true,-1,0);
    }
    private static final class Backdrop{
        final BufferedImage image;
        final Color tint;
        Backdrop(int width,int height,int preset,boolean night,boolean blur){
            PlayerModel sample=new PlayerModel(ignored->{},Runnable::run);
            sample.prefs.preset=preset;sample.prefs.theme=night?1:0;sample.prefs.blur=blur;
            Deck d=new Deck(sample);
            d.colors();tint=d.tint;
            image=new BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB);
            d.g=d.begin(image,W,H);
            d.g.setComposite(AlphaComposite.Src);
            d.surface(0,0,W,H,22,tint);
            d.g.setComposite(AlphaComposite.SrcOver);
            d.sidebarBase();d.barBase();
            d.g.dispose();
        }
    }
    private volatile Backdrop homeBackdrop;
    private boolean cached;
    Runnable homeCache(int width,int height){
        int preset=s.preset;boolean night=s.dark(),blur=s.blur;
        return ()->homeBackdrop=new Backdrop(width,height,preset,night,blur);
    }
    private static Color opacity(Color c,int alpha){
        return new Color((c.getRGB()&0xffffff)|(alpha<<24),true);
    }
    private void lens(int x,int y,int w,int h,int r,Color base,Color light,int mode){
        if(painter!=null)painter.gradient(x,y,w,h,r,base,light,mode);
        else GlassSkin.paint(g,x,y,w,h,r,base,light,mode);
    }
    private void halo(int cx,int cy,int w,int h,Color light,int alpha){
        if(alpha>0)lens(cx-w/2,cy-h/2,w,h,0,opacity(light,s.dark()?alpha:alpha/2),light,6);
    }
    private void panel(int x,int y,int w,int h,int r,Color light){
        lens(x,y,w,h,r,glass,light,4);
    }
    private void track(int x,int y,int w,int h){
        lens(x,y,w,h,h/2,glass,shine,4);
    }
    // Hover and press share the same rounded mask as the resting selection.
    private static final class Highlight {
        float start,goal=-1;
        long since;
        float at(long now){
            if(now-since>=145)return goal;
            return start+(goal-start)*(float)LyricMotion.ease((now-since)/145.);
        }
        float set(float value,long now,boolean reduced){
            if(goal<0||reduced){start=goal=value;since=now;}
            else if(goal!=value){start=at(now);goal=value;since=now;}
            return at(now);
        }
    }
    private boolean pressedAt(int x,int y){
        return pressed!=null&&pulse!=0&&pressed.contains(x,y)&&!hits.isEmpty()&&pressed.equals(hits.get(hits.size()-1));
    }
    private void control(int x,int y,int w,int h,int r,boolean active,boolean over,Color idle){
        Highlight light=highlights.computeIfAbsent((x<<12)|y,k->new Highlight());
        float heat=light.set(active?(over?1:.86f):over?.40f:0,now,s.reduced);
        if(heat!=light.goal)animate(new Rectangle(x-2,y-2,w+4,h+4));
        float push=pressedAt(x+w/2,y+h/2)?(float)Math.max(0,pulse):0;
        if(heat<=0&&push<=0){
            if(idle==glass)track(x,y,w,h);
            else if(idle!=null)box(x,y,w,h,r,idle);
            return;
        }
        Color body=controlColor(heat,push);
        int alpha=idle==null?0:idle.getAlpha();
        int amount=Math.round(alpha+(255-alpha)*Math.min(1,heat*1.16f+push*.20f));
        if(idle==glass)body=Palette.mix(glass,body,Math.min(1,heat*1.16f+push*.20f));
        lens(x,y,w,h,r,opacity(body,amount),s.dark()?shine:accent,5);
    }
    private Color controlColor(float heat,float push){
        return Palette.mix(selection,ink,(float)Math.min(.16,Math.max(0,heat-.86f)*.35+push*.10));
    }
    private Selector selector(String key){return selectors.computeIfAbsent(key,k->new Selector());}
    // Register fixed hit areas and paint their backgrounds first. A single selection
    // moves over the backgrounds, underneath all labels and icons in this group.
    private final class Selector {
        final SelectionMotion motion=new SelectionMotion();
        final Highlight light=new Highlight();
        long lastFrame=-1;
        int radius;
        float heat,push;
        boolean item(int x,int y,int w,int h,int r,boolean active,Color idle,Runnable run){
            boolean over=option(x,y,w,h,run);
            if(!active){
                control(x,y,w,h,r,false,over,idle);
                return over;
            }
            highlights.remove((x<<12)|y);
            radius=r;
            boolean snap=s.reduced||lastFrame!=menuFrame-1;
            lastFrame=menuFrame;
            heat=light.set(over?1:.86f,now,snap);
            push=pressedAt(x+w/2,y+h/2)?(float)Math.max(0,pulse):0;
            if(motion.update(x,y,w,h,now,snap)){
                if(idle!=null)box(x,y,w,h,r,idle);
                animate(motion.damage());
            }else if(heat!=light.goal)animate(new Rectangle(x-2,y-2,w+4,h+4));
            return over;
        }
        void paint(){
            if(lastFrame!=menuFrame)return;
            Color body=opacity(controlColor(heat,push),255),lightColor=s.dark()?shine:accent;
            if(painter!=null)painter.gradient(motion.x(),motion.y(),motion.width(),motion.height(),radius,body,lightColor,5);
            else{
                int x=(int)Math.round(motion.x()),y=(int)Math.round(motion.y());
                int right=(int)Math.round(motion.x()+motion.width()),bottom=(int)Math.round(motion.y()+motion.height());
                lens(x,y,right-x,bottom-y,radius,body,lightColor,5);
            }
        }
    }
    private void animate(Rectangle area){
        morphArea=morphArea==null?area:morphArea.union(area);
        morphUntil=now+85;
    }
    private void sidebarBase(){
        panel(12,12,160,532,24,shine);
    }
    private void barBase(){
        panel(12,560,W-24,100,32,ice);
        halo(520,644,360,58,shine,98);
    }
    void enter(boolean gesture){
        folding=0;displayOpen=showListeners=false;cancelScrub();if(gesture)sound.arm();
        iconStates.clear();highlights.clear();selectors.clear();morphUntil=0;morphArea=null;released=0;hintTarget=null;
        pressed=null;touch=turn=0;start=PlayerModel.now();page="";inputFocus=m.screen.equals("search");lyric=-1;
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
        shine=Palette.tone(s,s.scheme,false);
        ice=Palette.tone(s,s.scheme,true);
        accent=Palette.accent(s,night,false);
        accentEnd=Palette.accent(s,night,true);
        // Material controls transmission and reflectivity only. All colours share the editor's endpoints.
        Color hue=Palette.mix(shine,ice,.18f);
        Color neutral=night?new Color(0x0b0c11):new Color(0xfafafc);
        Color wash=Palette.mix(neutral,hue,night?.070f:.056f);
        tint=opacity(wash,blur()?Palette.opacity(s.preset,night):255);
        glass=opacity(Palette.mix(neutral,hue,night?.055f:.035f),Palette.density(s.preset));
        ink=night?new Color(0xf8f9fc):new Color(0x191c25);
        sub=night?new Color(0xd2d4de):new Color(0x404554);
        faint=night?new Color(0xacafbe):new Color(0x5a6070);
        card=opacity(wash,night?82:110);
        raised=opacity(ink,night?24:20);
        hover=opacity(accent,night?36:30);
        selection=Palette.selection(hue,night);
    }
    private Graphics2D begin(BufferedImage img,int w,int h){
        Graphics2D a=img.createGraphics();
        if(w!=W){
            // Set an integral device clip before scaling. Clear and antialiased text
            // must own exactly the same pixels, including at fractional GUI scales.
            if(damage!=null){
                int l=damage.x*img.getWidth()/w,t=damage.y*img.getHeight()/h;
                int r=(int)Math.ceil(damage.getMaxX()*img.getWidth()/w);
                int b=(int)Math.ceil(damage.getMaxY()*img.getHeight()/h);
                a.clipRect(l,t,r-l,b-t);
            }
            a.setComposite(AlphaComposite.Clear);a.fillRect(0,0,img.getWidth(),img.getHeight());lastCanvas=null;
        }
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
        if(c==accent){gradient(x,y,w,h,r,c,accentEnd,Palette.LINEAR);return;}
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
    private void icon(String name,int x,int y,int size,Color color){
        if(painter!=null)painter.icon(name,name,x,y,size,color,0,0,0);
        else if(g.hitClip(x,y,size,size))Words.icon(g,name,x,y,size,color);
    }
    private void actionIcon(String name,int x,int y,int size,Color normal,Color hot,boolean highlighted){
        actionIcon(name,x,y,size,normal,hot,highlighted,pressedAt(x+size/2,y+size/2));
    }
    private void actionIcon(String name,int x,int y,int size,Color normal,Color hot,boolean highlighted,boolean down){
        int slot=(x<<12)|y;
        IconMotion state=iconStates.computeIfAbsent(slot,k->new IconMotion());
        state.update(name,highlighted,now,s.reduced);
        double push=!s.reduced&&down?pulse:0;
        if(state.moving(now))animate(new Rectangle(x-7,y-7,size+14,size+14));
        int level=state.level();
        Color c=level==0?normal:level==Words.ICON_STEPS?hot:Palette.mix(normal,hot,level/(float)Words.ICON_STEPS);
        if(painter!=null)painter.icon(state.from(),state.to(),x,y,size,c,state.change(),level,push);
        else if(g.hitClip(x-3,y-3,size+6,size+6)){
            if(push==0)Words.transition(g,state.from(),state.to(),x,y,size,c,state.change(),level);
            else{
                Graphics2D pen=(Graphics2D)g.create();
                pen.translate(x+size*.5,y+size*.5);
                pen.scale(1-.19*push,1-.26*push);
                Words.transition(pen,state.from(),state.to(),-size/2,-size/2,size,c,state.change(),level);
                pen.dispose();
            }
        }
    }
    static Object interpolation(BufferedImage im,int side){
        int pixels=Math.max(im.getWidth(),im.getHeight());
        return pixels<=64&&side>=pixels*2?RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR:
            RenderingHints.VALUE_INTERPOLATION_BILINEAR;
    }
    private void art(BufferedImage im,int x,int y,int w,int r,boolean face){
        art(im,x,y,w,r,face,w);
    }
    // Resize one cached tile throughout the hover, even as its on-screen size changes.
    private void art(BufferedImage im,int x,int y,int w,int r,boolean face,int textureSize){
        if(painter!=null){
            if(im==null)box(x,y,w,w,r,raised);
            if(im!=null||!face)painter.art(im,x,y,w,r,textureSize,sub,raised,card);
            if(im==null)icon(face?"login":"wave",x+w/2-8,y+w/2-8,16,face?sub:ink);
            return;
        }
        if(!g.hitClip(x,y,w,w))return;
        if(im!=null){
            if(r==0){g.drawImage(im,x,y,w,w,null);return;}
            int side=Math.max(1,(int)Math.round(g.getTransform().getScaleX()*textureSize));
            BufferedImage tile=null;
            for(Tile t:rounded)if(t.source==im&&t.image.getWidth()==side&&t.radius==r){tile=t.image;break;}
            if(tile==null){
                tile=new BufferedImage(side,side,BufferedImage.TYPE_INT_ARGB_PRE);
                Graphics2D a=tile.createGraphics();
                a.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                a.setRenderingHint(RenderingHints.KEY_INTERPOLATION,interpolation(im,side));
                double arc=2.*r*side/textureSize;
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
    private boolean option(int x,int y,int w,int h,Runnable run){
        return hit(x,y,w,h,"",run);
    }
    private boolean hit(int x,int y,int w,int h,String label,Runnable run){
        if(run==null)return false;
        Hit target=new Hit(x,y,w,h,label,run);hits.add(target);
        boolean over=drag==null&&target.contains(mx,my);
        if(over)pendingHint=label.isEmpty()?null:target;
        return over;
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
        control(x,y,w,32,16,primary,over,glass);
        int push=pressedAt(x+w/2,y+16)&&!s.reduced?(int)Math.round(pulse*1.5):0;
        center(t(key),x+4,y+16+push,w-8,14,run==null?faint:ink);
    }
    private void tool(String id,String label,int x,int y,Runnable run){
        boolean over=hit(x,y,32,32,t(label),run);
        control(x,y,32,32,16,false,over,null);
        actionIcon(id,x+6,y+6,20,run==null?faint:ink,accent,over||id.equals("mute"));
    }
    private final class Toggle{
        boolean target,lit;long since;
        Toggle(boolean b){target=lit=b;}
        void draw(int x,int y,boolean b){
            if(target!=b){target=b;since=now;}
            double u=s.reduced||now-since>380?1:spring(now-since,300,20);
            if(u>=.5&&lit!=b){lit=b;sound.play(s,b?3:6);}
            lens(x,y,48,24,12,lit?Palette.selection(shine,true):glass,lit?ice:shine,lit?5:4);
            int grow=(int)Math.round(16*.08*Math.min(1,Math.abs(u-spring(now-since-8,300,20))*14));
            if(s.reduced)grow=0;
            int dot=x+4+(int)Math.round(24*(b?u:1-u));
            if(lit)halo(dot+8,y+12,58,42,shine,136);
            box(dot,y+4,16+grow,16,8,lit?Color.WHITE:sub);
        }
    }
    private void toggle(String key,int x,int y,boolean b,Runnable change){
        if(hit(x-S,y,COLUMN+2*S,ROW,t(b?"on":"off"),change==null?null:()->{cue=-1;change.run();}))box(x-S,y,COLUMN+2*S,ROW,12,hover);
        text(t(key),x,y+20,240,14,change==null?faint:ink);
        if(change!=null)switches.computeIfAbsent(key,k->new Toggle(b)).draw(x+COLUMN-BIG,y+S,b);
        else text(t("unavailable"),x+COLUMN-100,y+20,100,12,sub);
    }
    private void preference(String key,int x,int y,int width,String[] names,int selected,IntConsumer choose){
        choice(key,x,y,width,names,selected,i->{choose.accept(i);m.saveSettings();});
    }
    private void choice(String key,int x,int y,int width,String[] names,int selected,IntConsumer choose){
        track(x,y,width,32);
        Selector group=selector(key);
        group.motion.track(x,width);
        for(int i=0;i<names.length;i++){
            int left=x+width*i/names.length,index=i;
            int w=x+width*(i+1)/names.length-left;
            group.item(left,y,w,32,16,i==selected,null,()->{cue=4;choose.accept(index);});
        }
        group.paint();
        for(int i=0;i<names.length;i++){
            int left=x+width*i/names.length,w=x+width*(i+1)/names.length-left;
            center(t(names[i]),left+4,y+16,w-8,14,ink);
        }
    }
    private void slider(String title,int x,int y,int w,int value,int min,int max,String unit,IntConsumer set){
        text(t(title),x,y+8,w-60,14,sub);text(value+unit,x+w-56,y+8,56,14,ink);
        rail(x,y+20,w,(value-min)/(double)(max-min),a->set.accept(min+(int)Math.round(a*(max-min))));
    }
    private void rail(int x,int y,int w,double percent,DoubleConsumer set){
        int fill=(int)Math.round(w*Settings.unit(percent));
        box(x,y+8,w,4,2,raised);
        gradient(x,y+8,Math.max(1,fill),4,2,shine,ice,Palette.LINEAR);
        if(set!=null){
            hit(x,y,w,20,"",()->{dragX=x;dragW=w;drag=set;drag(mx);});
            halo(x+fill,y+10,38,26,ice,154);
            box(x+fill-5,y+5,10,10,5,s.dark()?Color.WHITE:accent);
        }
    }
    void drag(int x){if(drag!=null)drag.accept(Settings.unit((x-dragX)/(double)dragW));}
    void drag(int x,int y){
        if(pickerDrag==0){drag(x);return;}
        double u=Settings.unit((x-SECOND)/(double)COLUMN);
        if(pickerDrag==1){
            int saturation=(int)Math.round(100*u);
            int value=(int)Math.round(100*(1-Settings.unit((y-200)/192.)));
            if(editEnd){s.satB=saturation;s.lightB=value;}else{s.satA=saturation;s.lightA=value;}
        }else{
            int hue=(int)Math.round(360*u);
            if(editEnd)s.hueB=hue;else s.hueA=hue;
        }
        m.dirty++;
    }
    private static final int[] marks=new int[(TIMELINE_WIDTH+4)/5];
    static {
        for(int i=0;i<marks.length;i++){
            double height=Math.abs(.54*Math.sin(.18*i)+.25*Math.sin(.57*i)+.21*Math.cos(2.1*i));
            marks[i]=4+2*(int)Math.round(7*height);
        }
    }
    private boolean canScrub(){return m.solo&&m.track!=null&&m.track.ms>0;}
    private double progress(){
        if(scrubbing!=null&&scrubbing==m.track&&canScrub())return preview;
        return m.track==null?0:m.position()/(double)Math.max(1,m.track.ms);
    }
    private void timeline(int x,int y,int width){
        if(scrubbing!=null&&(scrubbing!=m.track||!canScrub()))cancelScrub();
        DoubleConsumer seek=canScrub()?value->{
            if(scrubbing==null)scrubbing=m.track;
            preview=value;
        }:null;
        if(width!=TIMELINE_WIDTH||m.track==null){rail(x,y,width,progress(),seek);return;}
        if(seek!=null)hit(x,y,width,20,"",()->{dragX=x;dragW=width;drag=seek;drag(mx);});
        if(painter==null&&!g.hitClip(x-20,y-10,width+40,40))return;
        int fill=(int)Math.round(width*progress());
        Color played=s.dark()?Palette.mix(ink,accent,.20f):accent;
        Color pending=opacity(sub,130);
        // Wave-shaped time marks. The playhead follows the audio clock, including drag previews.
        for(int offset=0;offset<width;offset+=5){
            int height=marks[offset/5];
            box(x+offset,y+10-height/2,2,height,1,offset<fill?played:pending);
        }
        halo(x+fill,y+10,60,36,ice,206);
        box(x+fill-2,y-1,4,22,2,s.dark()?Color.WHITE:accent);
    }
    void cancelScrub(){
        if(scrubbing!=null){scrubbing=null;drag=null;m.dirty++;}
    }
    void release(){
        if(pressed!=null&&released==0)released=PlayerModel.now();
        if(scrubbing!=null){
            boolean valid=scrubbing==m.track&&canScrub();
            cancelScrub();
            if(valid){follow();m.seek(preview);}
        }else if(drag!=null||pickerDrag!=0){
            drag=null;pickerDrag=0;m.saveSettings();sound.play(s,13);
        }
    }
    boolean dismissDisplay(){
        if(!displayOpen)return false;
        displayOpen=false;m.dirty++;return true;
    }
    boolean click(int x,int y){
        touch=PlayerModel.now();released=0;pressed=null;hintTarget=null;sound.arm();mx=x;my=y;inputFocus=false;
        for(int i=hits.size()-1;i>=0;i--){
            Hit h=hits.get(i);
            if(h.contains(x,y)){pressed=h;cue=0;h.action.run();if(cue>=0&&drag==null)sound.play(s,cue);return true;}
        }
        return false;
    }
    private final LyricMotion scroll=new LyricMotion();
    private double paintedPosition=-1;
    private boolean manual;
    private long lyricTime;
    private int playingLine;
    private double cursor(long now,long position,int playing){
        if(lyric>=0)return s.reduced?lyric:scroll.at(now);
        return LyricMotion.follow(m.displayedLines(),playing,position,s.reduced||m.audio.paused);
    }
    private void manualLine(int target,long time){
        if(target==lyric)return;
        long position=m.position();
        double from=cursor(time,position,m.index(position));
        scroll.move(from,target,time,s.reduced);
        lyric=target;
    }
    private void follow(){lyric=-1;scroll.reset();}
    void wheel(double amount){
        if(displayOpen||amount==0)return;
        if(m.screen.equals("lyrics")){
            int count=m.displayedLines().size();
            if(count==0)return;
            int delta=scroll.steps(amount);
            if(delta==0)return;
            int start=lyric<0?Math.max(0,m.index()):lyric;
            manualLine(Math.max(0,Math.min(count-1,start+delta)),PlayerModel.now());
            return;
        }
        int delta=amount<0?-1:1;
        if(m.screen.equals("comments"))m.scrollComments(delta);
        else m.scroll=Math.max(0,Math.min(limit,m.scroll+delta));
        m.dirty++;
    }
    private long touch;
    int frameKey(int px,int py,boolean mini){
        if(mini){miniX=px;miniY=py;}
        long time=PlayerModel.now();
        long animation=Math.max(mini?start:turn,Math.max(touch,released));
        int hash=31*m.dirty+m.pageId().hashCode()+(s.dark()?1:0);
        if(m.screen.equals("lyrics")&&lyric>=0){
            hash=31*hash+lyric+1;
            if(!s.reduced&&scroll.moving(time))return hash*31+(int)time;
        }
        if(time-animation<(s.reduced?60:500)||drag!=null||pickerDrag!=0)return hash*31+(int)time;
        if(!s.reduced&&time<morphUntil)return hash*31+(int)time;
        {
            int hovered=0;
            for(int i=hits.size()-1;i>=0;i--){
                Hit area=hits.get(i);
                if(area.contains(px,py)){
                    hovered=i+1;
                    if(!mini&&hintTarget!=null&&area.equals(hintTarget)&&time>=hintAt)hovered=-hovered;
                    break;
                }
            }
            hash=hash*31+hovered;
        }
        if(m.track!=null){
            long pos=m.position();
            hash=31*hash+(int)Math.round((mini?416:TIMELINE_WIDTH)*pos/(double)Math.max(1,m.track.ms));
            if(!mini)hash=31*hash+(int)(pos/1000);
            if(m.screen.equals("lyrics")){
                int i=m.index(pos);
                hash=31*hash+i;
                if(i>=0&&(lyric<0||lyric==i)){
                    List<PlayerModel.Lyric> lines=m.displayedLines();
                    long end=i+1<lines.size()?lines.get(i+1).at:m.track.ms;
                    hash=31*hash+Double.hashCode(Karaoke.boundary(lines.get(i),pos,end));
                    if(lyric<0)hash=31*hash+Double.hashCode(cursor(time,pos,i));
                }
            }
        }
        return hash*31+(inputFocus?(int)(time/500):0)+(time<m.noticeUntil?1:0);
    }
    private Color cardBase,lastTint,lastGlass;
    private Color cardBase(){
        if(!tint.equals(lastTint)||!glass.equals(lastGlass)){
            BufferedImage sample=new BufferedImage(1,1,BufferedImage.TYPE_INT_ARGB);
            sample.setRGB(0,0,tint.getRGB());
            Graphics2D context=sample.createGraphics();
            context.setColor(glass);context.fillRect(0,0,1,1);context.dispose();
            cardBase=new Color(sample.getRGB(0,0),true);lastTint=tint;lastGlass=glass;
        }
        return cardBase;
    }
    int fps(){return Settings.FPS[s.fps];}
    void menu(BufferedImage image,int x,int y,boolean active){
        menuFrame++;
        now=PlayerModel.now();
        pulse=pressPulse();
        boolean stable=s.reduced||now-turn>=160;
        Hit next=null;
        boolean notice=now<m.noticeUntil;
        lyricTime=m.position();
        playingLine=m.screen.equals("lyrics")?m.index(lyricTime):-1;
        long second=lyricTime/1000;
        int pixel=(int)Math.round(TIMELINE_WIDTH*progress());
        for(Hit a:hits)if(a.contains(x,y))next=a;
        Rectangle clip=null;
        if(painter==null&&stable&&settled&&wasDark==s.dark()&&lastCanvas==image&&m.dirty==lastDirty&&page.equals(m.pageId())
           &&notice==noticeDrawn&&!m.screen.equals("colors")&&!displayOpen){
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
                clip=clip.union(tooltip(next));
            }
            if(inputFocus){
                Rectangle cursor=new Rectangle(LEFT,104,384,40);
                clip=clip==null?cursor:clip.union(cursor);
            }
            if(m.track!=null&&(second!=clockSecond||pixel!=barPixel||scrubbing!=null)){
                Rectangle clock=new Rectangle(24,564,992,30);
                if(m.screen.equals("settings")&&s.overlay!=0)clock=clock.union(new Rectangle(SECOND-12,350,COLUMN+24,70));
                clip=clip==null?clock:clip.union(clock);
            }
            if(m.screen.equals("lyrics")){
                boolean narrow=image.getWidth()<.8*W;
                int left=narrow?60:478,top=narrow?166:84;
                Rectangle rows=manual!=(lyric>=0)?new Rectangle(left,22,1002-left,518):
                    paintedPosition!=cursor(now,lyricTime,playingLine)?new Rectangle(left,top,1000-left,540-top):
                    new Rectangle(left,narrow?292:256,1000-left,112);
                clip=clip==null?rows:clip.union(rows);
            }
            if(clip!=null)clip.grow(10,10);
        }
        previousHint=null;noticeDrawn=notice;
        if(clip!=null&&pressed!=null&&!s.reduced&&now-Math.max(touch,released)<600){
            Rectangle area=new Rectangle(pressed);area.grow(12,12);
            clip=clip.union(area);
        }
        if(clip!=null&&morphArea!=null)clip=clip.union(morphArea);
        morphArea=null;
        damage=clip;
        barPixel=pixel;clockSecond=second;wasDark=s.dark();hoverArea=next;lastDirty=m.dirty;lastCanvas=image;settled=stable;
        mx=x;my=y;focused=active;pendingHint=null;hits.clear();limit=0;colors();
        if(m.noticeUntil>now&&m.noticeUntil!=lastNotice){lastNotice=m.noticeUntil;sound.play(s,m.error.isEmpty()?20:19);}
        if(!page.equals(m.pageId())){
            settled=false;
            if(!page.isEmpty()&&!s.reduced){
                if(painter!=null)painter.transition(page,m.pageId(),tint,cardBase());
                else {
                    fadeTop=contentTop(page,m.pageId());
                    fadeLeft=fadeTop==1?0:184;
                    if(old==null||old.getWidth()!=image.getWidth()||old.getHeight()!=image.getHeight())
                        old=new BufferedImage(image.getWidth(),image.getHeight(),BufferedImage.TYPE_INT_ARGB);
                    Graphics2D save=old.createGraphics();save.setComposite(AlphaComposite.Src);
                    save.drawImage(image,0,0,null);save.dispose();
                }
                turn=now;sound.play(s,10);
            }
            page=m.pageId();cards.clear();follow();inputFocus=page.equals("search");confirm=0;
            displayOpen=showListeners=false;cancelScrub();
        }
        if(m.track!=null&&!lastTrack.equals(m.track.id)){lastTrack=m.track.id;follow();}
        Graphics2D main=begin(image,W,H);
        designW=W;designH=H;g=main;
        if(painter!=null){
            cached=false;
            surface(0,0,W,H,22,tint);
        }else{
        if(clip!=null)main.clip(clip);
        main.setComposite(AlphaComposite.Src);
        Backdrop background=homeBackdrop;
        cached=clip==null&&m.screen.equals("home")&&lilac()&&background!=null&&background.tint.equals(tint)
            &&background.image.getWidth()==image.getWidth()&&background.image.getHeight()==image.getHeight();
        if(cached){
            pane.setBounds(0,0,W,H);radius=22;
            java.awt.image.DataBufferInt source=(java.awt.image.DataBufferInt)background.image.getRaster().getDataBuffer();
            java.awt.image.DataBufferInt target=(java.awt.image.DataBufferInt)image.getRaster().getDataBuffer();
            System.arraycopy(source.getData(),0,target.getData(),0,image.getWidth()*image.getHeight());
        }else if(clip!=null&&new Rectangle(24,4,W-48,H-8).contains(clip)){
            // Restore the interior without rasterizing the outer shell.
            main.setColor(tint);main.fillRect(clip.x,clip.y,clip.width,clip.height);
        }else{
            main.setComposite(AlphaComposite.Clear);main.fillRect(0,0,W,H);
            main.setComposite(AlphaComposite.Src);
            surface(0,0,W,H,22,tint);
        }
        main.setComposite(AlphaComposite.SrcOver);
        }
        if(displayOpen)mx=my=-1;
        if(!m.screen.equals("lyrics"))nav();
        drawPage();
        long elapsed=now-turn;
        int fade=s.reduced?120:160;
        if(painter==null&&turn!=0&&old!=null&&elapsed<fade&&!s.reduced){
            Graphics2D overlay=(Graphics2D)main.create();
            overlay.clipRect(fadeLeft,fadeTop,W-fadeLeft,556-fadeTop);
            overlay.setComposite(AlphaComposite.SrcOver.derive(1-elapsed/(float)fade));
            overlay.drawImage(old,0,0,W,H,null);overlay.dispose();
        }
        bar();
        if(displayOpen){
            hits.clear();pendingHint=null;mx=x;my=y;
            lyricDisplay();
        }
        if(pendingHint==null||!pendingHint.equals(hintTarget)||!pendingHint.label.equals(hintTarget.label)){
            hintTarget=pendingHint;
            hintAt=now+380;
        }
        if(notice){
            int w=hintWidth(m.note);
            previousHint=new Rectangle((W-w)/2,504,w,40);
        }else if(hintTarget!=null&&now>=hintAt)previousHint=tooltip(hintTarget);
        if(previousHint!=null){
            Rectangle a=previousHint;
            String message=notice?m.note:hintTarget.label;
            box(a.x,a.y,a.width,a.height,14,ink);
            center(message,a.x+8,a.y+a.height/2,a.width-16,14,s.dark()?Color.BLACK:Color.WHITE);
        }
        g.dispose();
    }
    private static int hintWidth(String value){return Math.min(680,Math.max(96,value.length()*16+32));}
    private static Rectangle tooltip(Hit target){
        int w=hintWidth(target.label);
        int x=Math.min(W-w-16,Math.max(16,target.x+(target.width-w)/2));
        int y=target.y>=48?target.y-40:target.y+target.height+8;
        return new Rectangle(x,y,w,32);
    }
    static int tab(String page){
        return switch(page){
            case "settings" -> 0;
            case "playback" -> 1;
            case "colors" -> 2;
            case "login" -> 3;
            case "lyrics" -> 4;
            default -> page.startsWith("hot-")||page.startsWith("latest-")?5:-1;
        };
    }
    // Keep persistent selectors out of page transitions, including on the Java2D fallback.
    static int contentTop(String from,String to){
        int a=tab(from),b=tab(to);
        if(a==4||b==4)return 1;
        if(a==5&&b==5)return 144;
        if(a>=0&&a<4&&b>=0&&b<4)return 70;
        if(from.startsWith("explore")&&to.startsWith("explore"))return 184;
        return 6;
    }
    private boolean settingsPage(){int index=tab(m.screen);return index>=0&&index<4;}
    private void nav(){
        if(!cached)sidebarBase();
        icon("wave",28,32,24,accent);text("EchoMusic",60,44,108,18,ink);
        box(28,432,128,1,0,opacity(ink,24));
        String selected=settingsPage()?"settings":m.screen.equals("playlist")?"library":
            m.screen.equals("explore")&&m.library.feed==1?"ranks":m.screen;
        Selector group=selector("nav");
        int hovered=-1,down=-1;
        for(int i=0;i<NAV.length;i++){
            String id=NAV[i];int y=NAV_Y[i];boolean active=id.equals(selected);
            int width=id.equals("settings")?104:144;
            if(group.item(20,y,width,36,18,active,null,()->{
                if(id.equals("explore")||id.equals("ranks"))m.explore(id.equals("ranks")?1:0);
                else m.page(id);
            }))hovered=i;
            if(pressedAt(40,y+18))down=i;
        }
        group.paint();
        text(t("mineGroup"),28,270,128,12,faint);
        for(int i=0;i<NAV.length;i++){
            String id=NAV[i];int y=NAV_Y[i];boolean active=id.equals(selected);
            int width=id.equals("settings")?104:144;
            actionIcon(id,31,y+9,18,sub,active?ink:accent,active||i==hovered,i==down);
            text(t(id),60,y+18,width-44,14,active?ink:sub);
        }
        tool("palette","theme",132,450,()->{s.theme=s.dark()?0:1;m.saveSettings();});
        boolean profile=hit(20,488,144,48,t(m.logged?"account":"login"),()->m.page("login"));
        control(20,488,144,48,16,false,profile,null);
        BufferedImage avatar=m.portrait(m.avatar);
        if(avatar!=null)art(avatar,24,496,32,16,true);
        else{
            box(24,496,32,32,16,raised);
            actionIcon("login",31,503,18,sub,accent,profile||m.screen.equals("login"));
        }
        text(m.logged?m.nick:t("guestName"),64,504,96,14,ink);
        text(m.logged?t(m.rank):t("login"),64,522,96,12,sub);
    }
    private void playControl(int x,int y){
        boolean local=!m.solo&&m.track!=null&&(!m.owner()||m.muted);
        boolean pause=m.track!=null&&!m.muted&&!m.audio.paused&&m.audio.playing;
        String id=local?(m.muted?"mute":"volume"):pause?"pause":"play";
        String label=local?(m.muted?"unmute":"mute"):id;
        boolean over=hit(x,y,48,48,t(label),()->{
            cue=pause?17:24;
            if(local)m.toggleSound();else m.playPause();
        });
        double down=pressedAt(x+24,y+24)?pulse:0;
        halo(x+24,y+24,110,66,ice,(over?174:96)+(int)(60*down));
        Color body=Palette.mix(ink,accent,(float)((over?.10:0)+.21*Math.max(0,down)));
        Color glyph=s.dark()?new Color(0x13151d):Color.WHITE;
        int inset=s.reduced?0:(int)Math.round(3*down);
        box(x+inset,y+inset,48-2*inset,48-2*inset,24-inset,body);
        actionIcon(id,x+12,y+12,24,glyph,glyph,over);
    }
    private String skipLabel(){return m.solo?"next":m.owner()?"skipNow":"voteSkip";}
    private void transport(int x,int y){
        if(m.solo)tool("prev","prev",x,y+8,()->m.advance(-1,false));
        else tool("add","add",x,y+8,()->m.page("search"));
        playControl(x+44,y);
        tool("next",skipLabel(),x+104,y+8,m.track==null?null:m::skip);
    }
    private void volume(int value){
        s.volume=value;m.audio.volume=value*.01f;
        if(value>0)previousVolume=value;
    }
    private void bar(){
        if(!cached)barBase();
        long duration=m.track==null?0:m.track.ms;
        center(time(Math.round(progress()*duration)),24,580,48,12,sub);
        timeline(84,570,TIMELINE_WIDTH);
        center(time(duration),968,580,48,12,sub);
        if(m.screen.equals("lyrics")){
            choice("lyricMode",32,608,256,new String[]{"shared","solo"},m.solo?1:0,i->m.mode(i==1));
        }else{
            if(hit(24,596,320,56,t("lyrics"),()->m.page("lyrics")))box(24,596,320,56,14,hover);
            art(m.cover,32,600,48,10,false);
            text(m.track==null?t("empty"):m.track.name,96,612,232,16,ink);
            text(m.track==null?t(m.solo?"solo":"shared"):m.track.artist,96,636,232,13,sub);
        }
        if(m.solo)transport(452,600);
        else{
            button("add",380,608,96,false,()->m.page("search"));
            playControl(496,600);
            button(skipLabel(),564,608,96,false,m.track==null?null:m::skip);
        }
        if(hit(684,608,112,32,t("quality"),()->m.page("playback")))box(684,608,112,32,16,hover);
        center(m.actualLabel(),688,624,104,13,accent);
        box(808,614,1,20,0,opacity(ink,52));
        boolean muted=m.muted||s.volume==0;
        tool(muted?"mute":"volume",muted?"unmute":"mute",820,608,()->{
            if(m.muted)m.toggleSound();
            else if(s.volume>0){previousVolume=s.volume;volume(0);m.saveSettings();return;}
            if(s.volume==0){volume(previousVolume);m.saveSettings();}
        });
        rail(868,614,92,s.volume*.01,k->volume((int)Math.round(k*100)));
        tool("queue","queue",976,608,()->m.page("queue"));
    }
    private void drawPage(){
        if(m.screen.equals("lyrics")){lyrics();return;}
        boolean back=m.screen.equals("playlist")||m.expandedComment!=null;
        if(back)tool("back","back",MAIN,28,m::back);
        String title=m.screen.equals("playlist")&&m.library.selected!=null?m.library.selected.name:
            t(m.screen.equals("comments")?"lyrics":m.screen.equals("login")&&m.logged?"account":m.screen);
        if(settingsPage()){
            title=t("settings");
            choice("settingsTabs",544,28,464,new String[]{"general","playback","colors",m.logged?"account":"login"},
                m.screen.equals("settings")?0:m.screen.equals("playback")?1:m.screen.equals("colors")?2:3,i->{
                    String target=i==0?"settings":i==1?"playback":i==2?"colors":"login";
                    if(!m.screen.equals(target))m.page(target);
                });
        }else if(m.screen.equals("home")){
            text(t("home"),MAIN,44,440,24,ink);
            choice("mode",728,28,280,new String[]{"shared","solo"},m.solo?1:0,i->m.mode(i==1));
            home();return;
        }
        text(title,back?MAIN+44:MAIN,44,460,24,ink);
        if(m.screen.equals("comments"))
            choice("lyricsTabs",688,28,320,new String[]{"lyrics","comments"},m.screen.equals("lyrics")?0:1,i->{
                String tab=i==0?"lyrics":"comments";if(!m.screen.equals(tab))m.page(tab);
            });
        if(m.screen.equals("history"))button("clear",888,28,120,false,m.history::clear);
        if(m.screen.equals("queue")&&m.admin)button(now<confirm?"confirm":"stop",832,28,176,false,()->{
            if(now<confirm){m.action("clear","");confirm=0;}else confirm=now+3000;
        });
        panel(MAIN,PANEL_TOP,RIGHT-MAIN,PANEL_BOTTOM-PANEL_TOP,XL,shine);
        switch(m.screen){
            case "settings":settings();break;
            case "playback":playback();break;
            case "colors":colorEditor();break;
            case "login":login();break;
            case "comments":comments();break;
            case "queue":
                text(t(m.rank)+"    "+t("limit")+"  "+m.capacity+(m.admin?"":"    "+t("left")+"  "+m.remaining),LEFT,120,520,14,sub);
                button("search",856,104,128,true,()->m.page("search"));songs(m.queue,152,6,true);break;
            case "history":songs(m.history,104,7,false);break;
            default:browse();
        }
    }
    // A few samples once per cover keep the glass in tune with the artwork.
    // The image itself always goes directly to art(), without a colour filter.
    private BufferedImage sampledCover;
    private int accentRGB;
    int coverGlow(){
        BufferedImage image=m.cover;
        if(image==null||!m.screen.equals("lyrics")&&!m.screen.equals("home"))return 0x7858bb;
        if(image!=sampledCover){
            int r=0,g=0,b=0,total=0;
            for(int y=1;y<12;y+=2)for(int x=1;x<12;x+=2){
                int rgb=image.getRGB(x*image.getWidth()/12,y*image.getHeight()/12);
                int a=rgb>>>24,red=rgb>>16&255,green=rgb>>8&255,blue=rgb&255;
                int weight=a*(Math.max(red,Math.max(green,blue))-Math.min(red,Math.min(green,blue))+1);
                r+=red*weight;g+=green*weight;b+=blue*weight;total+=weight;
            }
            accentRGB=total==0?0x7858bb:((r/total)<<16)|((g/total)<<8)|(b/total);
            sampledCover=image;
        }
        return accentRGB;
    }
    private void cover(int x,int y,int w){
        if(painter==null&&!g.hitClip(x-4,y-4,w+8,w+16))return;
        box(x-4,y+4,w+8,w+6,22,new Color(0x12000000,true));
        box(x-1,y-1,w+2,w+2,19,opacity(ink,34));
        if(m.cover!=null&&w>=144&&Math.max(m.cover.getWidth(),m.cover.getHeight())<=64){
            // Avoid stretching thumbnail-only sources across a large panel.
            Color backdrop=Palette.mix(tint,ink,.075f);
            Color glow=Palette.mix(backdrop,new Color(coverGlow()),.21f);
            gradient(x,y,w,w,18,glow,backdrop,Palette.LINEAR);
            int side=w>=300?96:86,pad=(w-side)/2;
            box(x+pad-2,y+pad-2,side+4,side+4,13,opacity(ink,24));
            art(m.cover,x+pad,y+pad,side,11,false);
        }else art(m.cover,x,y,w,Math.min(18,w/6),false);
    }
    private void like(int x,int y){
        if(m.track==null)return;
        boolean liked=m.liked.contains(m.track.id);
        boolean over=hit(x,y,32,32,t(liked?"unlike":"like"),m::like);
        control(x,y,32,32,16,false,over,null);
        actionIcon("like",x+5,y+5,22,sub,s.dark()?new Color(0xff90da):new Color(0xb63276),liked||over);
    }
    private CardMotion cardFocus(int slot,Object item,boolean over,int x,int y,int w,int h){
        CardMotion motion=cards.computeIfAbsent(slot,k->new CardMotion());
        if(motion.update(item,over,now,s.reduced)){
            Rectangle area=new Rectangle(x,y,w,h);
            morphArea=morphArea==null?area:morphArea.union(area);
            morphUntil=now+80;
        }
        return motion;
    }
    private void sweep(int x,int y,int w,CardMotion motion){
        if(motion.scan<0||motion.focus<=0)return;
        int a=(int)(Math.sin(Math.PI*motion.scan)*motion.focus*188);
        int h=y+6+(int)Math.round(motion.scan*(w-12)),pad=w>64?9:4;
        if(a>0){
            halo(x+w/2,h,w-2*pad,Math.min(18,w/3),ice,a);
            box(x+pad,h,w-2*pad,1,0,opacity(Color.WHITE,a));
        }
    }
    private void recommendationCards(Library.Page<Library.Playlist> rec){
        int start=5*recommendations,count=Math.min(5,rec.rows.size()-start);
        double peak=0;
        for(int j=0;j<count;j++){
            Library.Playlist item=rec.rows.get(start+j);
            int left=MAIN+j*164;
            boolean over=option(left-10,354,164,188,()->m.openPlaylist(item));
            CardMotion state=cardFocus(j,item,over,188,340,840,214);
            peak=Math.max(peak,state.focus);
        }
        for(int j=0;j<count;j++){
            Library.Playlist item=rec.rows.get(start+j);
            CardMotion state=cards.get(j);int left=MAIN+j*164;
            double hot=state.focus,move=s.reduced?0:hot;
            int grow=(int)Math.round(6*move),w=144+grow*2;
            int x=left-grow,y=368-grow-(int)Math.round(7*move);
            if(hot>0){
                halo(left+72,502,192,70,shine,(int)(150*hot));
                box(x-2,y-2,w+4,w+4,16,opacity(ink,(int)(172*hot)));
            }
            art(m.playlistCover(item),x,y,w,14,false,156);
            int shade=(int)(Math.max(0,peak-hot)*76);
            if(shade>0)box(x,y,w,w,14,opacity(new Color(0x080819),shade));
            if(hot>0){
                sweep(x,y,w,state);
                int px=x+w-38,py=y+w-38;
                box(px,py,30,30,15,opacity(new Color(0x130e28),(int)(215*hot)));
                Color glyph=opacity(Color.WHITE,(int)(255*hot));
                int level=(int)(Words.ICON_STEPS*hot);
                if(painter!=null)painter.icon("library","library",px+6,py+6,18,glyph,0,level,0);
                else Words.icon(g,"library",px+6,py+6,18,glyph,level);
            }
            text(item.name,left,532-(int)(3*move),144,14,Palette.mix(ink,accent,(float)hot));
        }
    }
    private void home(){
        Color light=shine;
        halo(372,286,352,76,light,126);
        panel(MAIN,80,512,224,24,light);
        cover(220,92,200);
        if(m.track!=null)hit(220,92,200,200,t("lyrics"),()->m.page("lyrics"));
        String by=m.track==null||m.solo||m.track.by==null||m.track.by.trim().isEmpty()?"":"   ·   "+m.track.by;
        icon("wave",444,96,16,accent);
        text(t("nowTitle")+by,468,104,236,13,accent);
        text(m.track==null?t("empty"):m.track.name,444,144,260,26,ink);
        text(m.track==null?t("searchHint"):m.track.artist,444,176,260,15,sub);
        if(!m.solo&&m.connected&&m.error.isEmpty()&&m.audio.error.isEmpty()){
            int count=Math.min(3,m.listeners.size());
            if(hit(436,200,268,36,t("listeners"),()->{showListeners=!showListeners;m.scroll=0;m.dirty++;}))
                box(436,200,268,36,12,hover);
            if(count==0)actionIcon("shared",444,208,20,sub,accent,showListeners||
                (mx>=436&&mx<704&&my>=200&&my<236));
            for(int i=0;i<count;i++){
                int x=444+20*i;
                box(x-1,204,28,28,14,tint);
                art(m.portrait(m.listeners.get(i).avatar),x,205,26,13,true);
            }
            text(t("listeners")+"   "+m.listenerCount,444+Math.max(1,count)*20+12,218,184,14,sub);
        }else text(m.hint(),444,218,260,14,sub);
        button(m.solo||m.track==null?"search":"add",444,260,100,true,()->m.page("search"));
        if(m.track!=null){
            button("lyrics",556,260,100,false,()->m.page("lyrics"));
            like(668,260);
        }
        upcoming();
        text(t("recommend"),MAIN,336,410,19,ink);
        Library.Page<Library.Playlist> rec=m.library.recommended;
        int pages=(rec.rows.size()+4)/5;
        recommendations=Math.max(0,Math.min(recommendations,pages-1));
        if(pages>1){
            tool("prev","previousPage",840,320,recommendations==0?null:()->{recommendations--;m.dirty++;});
            tool("next","nextPage",880,320,recommendations>=pages-1?null:()->{recommendations++;m.dirty++;});
        }
        boolean refresh=hit(920,320,88,32,"",()->{recommendations=0;m.recommend();});
        control(920,320,88,32,16,false,refresh,null);
        actionIcon("refresh",928,328,16,sub,accent,refresh);text(t("refresh"),952,336,56,13,sub);
        if(rec.rows.isEmpty()){
            panel(MAIN,368,RIGHT-MAIN,156,24,shine);
            icon("music",240,432,28,accent);
            text(!m.connected?t("disconnected"):status(rec),284,446,520,16,sub);
            button("search",856,430,128,true,()->m.page("search"));
        }
        recommendationCards(rec);
    }
    private void upcoming(){
        panel(736,80,272,224,24,ice);
        if(showListeners&&!m.solo){
            text(t("listeners")+"   "+m.listenerCount,756,112,200,16,ink);
            tool("close","close",960,96,()->{showListeners=false;m.scroll=0;m.dirty++;});
            if(m.listeners.isEmpty())text(t("nobody"),756,186,228,14,sub);
            limit=Math.max(0,m.listeners.size()-4);m.scroll=Math.min(m.scroll,limit);
            for(int j=0;j<4&&j+m.scroll<m.listeners.size();j++){
                PlayerModel.Listener who=m.listeners.get(j+m.scroll);int y=136+36*j;
                art(m.portrait(who.avatar),756,y,28,14,true);
                text(who.name,796,y+14,188,14,ink);
            }
            if(limit>0)box(996,138+108*m.scroll/limit,3,28,2,sub);
            return;
        }
        List<PlayerModel.Song> list=m.solo?m.history:m.queue;
        String target=m.solo?"history":"queue";
        text(t(m.solo?"history":"upNext"),756,112,186,16,ink);
        tool(m.solo?"history":"queue",target,960,96,()->m.page(target));
        if(list.isEmpty()){
            text(t(m.solo?"noResults":"emptyQueue"),756,176,234,14,sub);
            button("search",756,224,120,false,()->m.page("search"));
        }
        for(int j=0;j<Math.min(2,list.size());j++){
            PlayerModel.Song song=list.get(j);int y=140+68*j;
            boolean over=option(748,y,248,60,()->m.page(target));
            CardMotion motion=cardFocus(30+j,song,over,740,y-4,264,68);
            if(motion.focus>0)lens(748,y,248,60,14,opacity(glass,(int)(230*motion.focus)),ice,5);
            BufferedImage thumb=m.portrait(song.cover);
            if(thumb==null)text("0"+(j+1),756,y+19,24,13,faint);
            else{
                int grow=s.reduced?0:(int)(motion.focus*2);
                art(thumb,752-grow,y+17-grow,26+2*grow,7,false,30);
                sweep(752-grow,y+17-grow,26+2*grow,motion);
            }
            text(song.name,785,y+19,154,15,Palette.mix(ink,accent,(float)motion.focus));
            text(time(song.ms),948,y+19,46,12,faint);
            text(song.artist,785,y+42,196,13,sub);
        }
    }
    private String status(Library.Page<?> p){return !p.error.isEmpty()?p.error:t(p.request!=0?"loading":"noResults");}
    private <T> void rows(List<T> list,int y,int count,BiConsumer<T,Integer> draw){
        limit=Math.max(0,list.size()-count);m.scroll=Math.min(m.scroll,limit);
        if(list.isEmpty())text(t(m.pending?"loading":"noResults"),LEFT,y+32,688,14,sub);
        for(int i=0;i<count&&i+m.scroll<list.size();i++)draw.accept(list.get(m.scroll+i),y+56*i);
        if(limit>0)box(1000,y+(count*56-40)*m.scroll/limit,4,40,4,sub);
    }
    private void request(PlayerModel.Song row,boolean priority){
        if(priority)m.action("priority",row.id);else m.pick(row);
        if(!m.solo)cue=12;
    }
    private CardMotion listCard(Object item,int top,boolean over,BufferedImage image,int index){
        CardMotion state=cardFocus(1000+top,item,over,214,top-5,788,58);
        double hot=state.focus;
        int grow=s.reduced?0:(int)Math.round(2*hot);
        if(hot>0){
            lens(224,top,768,48,16,opacity(Palette.mix(glass,shine,.21f),(int)(220*hot)),ice,5);
            halo(252,top+25,90,54,shine,(int)(108*hot));
        }
        if(image!=null||index<0){
            int x=LEFT-grow,y=top+4-grow,w=40+2*grow;
            art(image,x,y,w,9,false,46);
            sweep(x,y,w,state);
        }else center(Integer.toString(index+1),255,top+24,42,13,hot>.5?accent:sub);
        return state;
    }
    private void songs(List<PlayerModel.Song> items,int y,int count,boolean queue){
        rows(items,y,count,(song,top)->{
            int index=items.indexOf(song);
            Runnable pick=()->request(song,false);
            boolean over=option(224,top,768,48,queue?()->{}:pick);
            BufferedImage image=m.track!=null&&m.track.id.equals(song.id)&&m.cover!=null?m.cover:m.portrait(song.cover);
            CardMotion state=listCard(song,top,over,image,index);
            int push=s.reduced?0:(int)Math.round(5*state.focus);
            text(song.name,288+push,top+24,224-push,14,Palette.mix(ink,accent,(float)state.focus));
            text(song.artist,528,top+24,144,12,sub);
            text(time(song.ms),684,top+24,52,12,sub);
            if(queue){
                text(song.by,748,top+24,104,12,sub);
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
                box(LEFT,104,384,40,12,raised);if(inputFocus)box(248,140,352,2,1,accent);
                text(m.query.isEmpty()?t("searchHint"):m.query,248,124,344,14,m.query.isEmpty()?sub:ink);
                if(inputFocus&&now%1000<560)box(600,116,4,16,4,accent);
                hit(LEFT,104,384,40,"",()->inputFocus=true);
                choice("type",628,108,232,new String[]{"songs","playlist"},lib.searchPlaylists?1:0,i->m.searchType(i==1));
                button("search",872,108,112,true,m::search);
                List<String> terms=m.query.isEmpty()?m.trending:m.suggestions;
                for(int i=0;i<Math.min(4,terms.size());i++){
                    String term=terms.get(i);int x=LEFT+i*190;
                    if(hit(x,152,176,32,term,()->m.useSuggestion(term)))box(x,152,176,32,8,hover);
                    text(term,x+8,168,160,12,sub);
                }
                top=192;count=5;
                if(!lib.searchPlaylists){songs(m.results,top,count,false);return;}break;
            case "explore":
                String[] feeds=Library.FEEDS.clone();feeds[5]="recentFeed";
                grid("feeds",LEFT,104,4,190,40,182,feeds,lib.feed,m::explore);
                top=192;count=5;break;
            case "playlist":
                if(lib.selected==null){button("back",LEFT,104,112,false,m::back);return;}
                button(lib.selected.subscribed?"uncollect":"collect",LEFT,104,112,false,m::collect);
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
                if(!m.logged){button("login",LEFT,104,128,true,()->m.page("login"));return;}
        }
        if(!p.error.isEmpty()||p.request!=0)text(status(p),LEFT,top+24,688,14,sub);
        else if(p==lib.tracks||p==lib.selections)songs(p==lib.tracks?lib.tracks.rows:lib.selections.rows,top,count,false);
        else rows((p==lib.mine?lib.mine:p==lib.search?lib.search:lib.collections).rows,top,count,(item,y)->{
            boolean over=option(224,y,768,48,()->m.openPlaylist(item));
            CardMotion state=listCard(item,y,over,m.playlistCover(item),-1);
            int push=s.reduced?0:(int)Math.round(5*state.focus);
            text(item.name,288+push,y+24,400-push,14,Palette.mix(ink,accent,(float)state.focus));text(item.owner,724,y+24,172,12,sub);text(""+item.count,920,y+24,72,12,sub);
        });
        if(p.offset>0)button("previousPage",704,488,136,false,()->m.browsePage(p.offset-20));
        if(p.more)button("nextPage",848,488,136,false,()->m.browsePage(p.offset+20));
    }
    private void grid(String key,int x,int y,int cols,int stride,int step,int w,String[] ids,int active,IntConsumer change){
        Selector group=selector(key);
        for(int i=0;i<ids.length;i++){
            int left=x+i%cols*stride,top=y+i/cols*step,index=i;
            group.item(left,top,w,SMALL,16,i==active,raised,()->{cue=4;change.accept(index);});
        }
        group.paint();
        for(int i=0;i<ids.length;i++){
            int left=x+i%cols*stride,top=y+i/cols*step;
            center(t(ids[i]),left+XS,top+PAD,w-S,14,ink);
        }
    }
    private void settings(){
        text(t("theme"),LEFT,112,COLUMN,16,ink);
        preference("theme",LEFT,136,COLUMN,new String[]{"day","night","auto"},s.theme,i->s.theme=i);
        if(s.theme==2){
            slider("startDay",LEFT,192,168,s.day,0,23,":00",v->s.day=v);
            slider("startNight",416,192,168,s.night,0,23,":00",v->s.night=v);
        }else text(t("language"),LEFT,216,COLUMN,16,ink);
        preference("lang",LEFT,240,COLUMN,new String[]{"zh","en"},s.language,i->s.language=i);
        slider("scale",LEFT,300,COLUMN,s.uiScale,60,160,"%",v->s.uiScale=v);
        toggle("motion",LEFT,344,s.reduced,()->{s.reduced=!s.reduced;m.saveSettings();});
        toggle("blur",LEFT,384,s.blur,()->{s.blur=!s.blur;m.saveSettings();});
        toggle("sound",LEFT,424,s.sounds,()->{s.sounds=!s.sounds;m.saveSettings();});
        if(s.sounds)slider("level",LEFT,468,COLUMN,s.effects,0,100,"%",v->s.effects=v);
        box(LEFT+COLUMN+XL,104,1,416,0,opacity(ink,24));
        text(t("frameRate")+"   FPS",SECOND,112,COLUMN,16,ink);
        preference("fps",SECOND,136,COLUMN,new String[]{"20","30","45","60","90","120"},s.fps,i->s.fps=i);
        text(t("look"),SECOND,188,COLUMN,16,ink);
        grid("look",SECOND,208,3,120,40,112,new String[]{"fast","soft","clearLook","contrast","rose","amber"},s.preset,i->{s.preset(i);m.saveSettings();});
        text(t("hudType"),SECOND,300,COLUMN,16,ink);
        preference("overlay",SECOND,320,COLUMN,HUD,s.overlay,this::overlay);
        hudPreview();
        if(s.overlay==2){
            slider("size",SECOND,432,COLUMN,s.scale,60,160,"%",v->s.scale=v);
            button("move",SECOND,488,168,false,this::positionLyrics);
            button("reset",816,488,168,false,this::resetLyrics);
        }
        if(s.overlay!=1)return;
        preference("islandSize",SECOND,408,COLUMN,new String[]{"normal","large","larger"},s.islandSize,i->s.islandSize=i);
        text(t("islandStyle"),SECOND,460,COLUMN,14,sub);
        islandPart(SECOND,"coverStyle",Settings.COVER);
        islandPart(SECOND+88,"wordsStyle",Settings.WORDS);
        islandPart(SECOND+176,"vinyl",Settings.VINYL);
        islandPart(SECOND+264,"timeStyle",Settings.TIME);
    }
    private void islandPart(int x,String key,int bit){
        boolean on=s.has(bit);
        if(hit(x,472,88,56,"",()->{cue=-1;s.flip(bit);m.saveSettings();}))box(x,472,88,56,10,hover);
        center(t(key),x,480,88,13,ink);
        switches.computeIfAbsent(key,k->new Toggle(on)).draw(x+20,496,on);
    }
    private String positionFrom="lyrics";
    private void positionLyrics(){
        positionFrom=m.screen;displayOpen=false;overlay(2);m.page("position");
    }
    void endPosition(){m.page(positionFrom);}
    private void resetLyrics(){s.x=.5;s.y=1;m.saveSettings();}
    private void hudPreview(){
        if(s.overlay==0)return;
        boolean island=s.overlay==1;
        int w=island?256+s.islandSize*32:COLUMN;
        int x=SECOND+(COLUMN-w)/2,y=380;
        if(!island)y+=12;
        box(x,y-20,w,40,island?20:12,raised);
        int left=x+16,right=x+w-16;
        if(s.overlay==3||island&&s.has(Settings.COVER)){
            art(m.cover,left-4,y-14,28,6,false);left+=34;
        }
        if(island&&s.has(Settings.VINYL)){
            art(m.cover,left-4,y-14,28,14,false);left+=34;
        }
        if(s.overlay==3||island&&s.has(Settings.TIME)){
            right-=50;text(time(m.position()),right+4,y,46,12,sub);
        }
        int index=m.index();
        boolean line=(s.overlay==2||island&&s.has(Settings.WORDS))&&index>=0;
        String value=line?m.displayedLines().get(index).text:m.track==null?t("empty"):m.track.name;
        center(value,left,y,right-left,14,line?accent:ink);
    }
    private void scheme(int value){
        s.scheme=value;
        m.dirty++;
    }
    private void beginPick(int part){
        scheme(Palette.CUSTOM);
        cue=-1;pickerDrag=part;drag(mx,my);
    }
    private void colorEditor(){
        text(t("schemes"),LEFT,112,COLUMN,16,ink);
        text(t("spectrum"),SECOND,112,216,16,ink);
        button("resetColors",864,96,120,false,()->{s.resetColors();scheme(0);editEnd=false;m.saveSettings();});
        Selector schemes=selector("schemes");
        for(int i=0;i<=Palette.CUSTOM;i++){
            int x=LEFT+i%2*184,y=144+i/2*96,index=i;
            schemes.item(x,y,168,80,12,i==s.scheme,raised,()->{cue=4;scheme(index);m.saveSettings();});
        }
        schemes.paint();
        for(int i=0;i<=Palette.CUSTOM;i++){
            int x=LEFT+i%2*184,y=144+i/2*96;
            Color a=Palette.tone(s,i,false),b=Palette.tone(s,i,true);
            gradient(x+12,y+12,144,32,8,a,b,i==Palette.RAINBOW?Palette.HUE:Palette.LINEAR);
            center(t("scheme"+i),x+4,y+60,160,14,ink);
            if(i==s.scheme)box(x+78,y+72,12,3,2,ink);
        }
        slider("flowSpeed",LEFT,436,COLUMN,s.flow,Settings.FLOW_MIN,Settings.FLOW_MAX,"%",v->s.flow=v);
        text(t(s.reduced?"flowStill":"colorHelp"),LEFT,504,COLUMN,13,sub);

        Color a=Palette.tone(s,Palette.CUSTOM,false),b=Palette.tone(s,Palette.CUSTOM,true);
        track(SECOND,144,COLUMN,40);
        Selector ends=selector("colorEnds");
        for(int i=0;i<2;i++){
            int x=SECOND+i*(COLUMN/2);boolean end=i==1;
            ends.item(x,144,COLUMN/2,40,20,editEnd==end,null,()->{cue=4;editEnd=end;scheme(Palette.CUSTOM);m.saveSettings();});
        }
        ends.paint();
        for(int i=0;i<2;i++){
            int x=SECOND+i*(COLUMN/2);boolean end=i==1;
            Color c=end?b:a;
            box(x+12,154,20,20,10,Color.WHITE);box(x+14,156,16,16,8,c);
            String label=t(end?"colorB":"colorA")+"   #"+Integer.toHexString(c.getRGB()).substring(2).toUpperCase(Locale.ROOT);
            text(label,x+40,164,132,14,ink);
        }
        int hue=editEnd?s.hueB:s.hueA,sat=editEnd?s.satB:s.satA,value=editEnd?s.lightB:s.lightA;
        gradient(SECOND,200,COLUMN,192,12,Color.getHSBColor(hue/360f,1,1),Color.BLACK,Palette.SV);
        gradient(SECOND,408,COLUMN,24,12,Color.WHITE,Color.WHITE,Palette.HUE);
        hit(SECOND-XS,196,COLUMN+S,200,"",()->beginPick(1));
        hit(SECOND-XS,404,COLUMN+S,32,"",()->beginPick(2));
        marker(SECOND+(int)Math.round(sat*COLUMN/100.),392-(int)Math.round(value*1.92),editEnd?b:a);
        marker(SECOND+(int)Math.round(hue*COLUMN/360.),420,Color.getHSBColor(hue/360f,1,1));
        gradient(SECOND,448,COLUMN,64,12,a,b,Palette.LINEAR);
    }
    private void marker(int x,int y,Color c){
        box(x-10,y-10,20,20,10,new Color(0x88000000,true));
        box(x-9,y-9,18,18,9,Color.WHITE);
        box(x-6,y-6,12,12,6,c);
    }
    private void overlay(int i){s.overlay=i;}
    private void playback(){
        text(t("space"),LEFT,112,204,16,ink);
        button("resetSound",448,96,136,false,()->{s.resetSound();m.saveSettings();});
        preference("direction",LEFT,144,COLUMN,new String[]{"direction0","direction1","direction2","direction3"},s.direction,i->s.direction=i);
        slider("width",LEFT,200,168,s.space,0,100,"%",v->s.space=v);
        slider("room",416,200,168,s.room,0,100,"%",v->s.room=v);
        slider("bass",LEFT,264,168,s.bass,-6,6," dB",v->s.bass=v);
        slider("treble",416,264,168,s.treble,-6,6," dB",v->s.treble=v);
        choice("listening",LEFT,336,COLUMN,new String[]{"shared","solo"},m.solo?1:0,i->m.mode(i==1));
        if(m.solo){
            text(t("order"),LEFT,400,COLUMN,14,sub);
            grid("order",LEFT,424,2,180,40,172,new String[]{"order0","order1","order2","order3"},s.order,k->{s.order=k;m.saveSettings();});
        }else{
            text(t("rotation"),LEFT,400,COLUMN,14,sub);
            text(t(m.rotation.equals("off")?"off":m.rotation.equals("sequence")?"order0":"order3")+"   "+m.rotationName,LEFT,436,COLUMN,14,ink);
            if(m.admin)button("playlist",LEFT,480,152,false,()->m.explore(0));
        }
        text(t("quality"),SECOND,112,COLUMN,16,ink);
        String[] levels=new String[Settings.QUALITY_IDS.length];
        for(int i=0;i<levels.length;i++)levels[i]="quality"+i;
        grid("quality",SECOND,144,2,180,40,172,levels,s.quality,m::quality);
        text(m.qualityLabel(),SECOND,368,COLUMN,14,ink);
        text(m.decoderHint(),SECOND,400,COLUMN,12,sub);
        text(m.qualityReason,SECOND,432,COLUMN,12,sub);
        button("reconnect",SECOND,480,152,false,m::requestAudio);
    }
    private void login(){
        if(m.logged){
            art(m.portrait(m.avatar),328,152,160,80,true);
            center(m.nick,LEFT,352,COLUMN,20,ink);center(s.language==1?Words.translate(m.tier):m.tier,LEFT,388,COLUMN,14,sub);
            button("member",SECOND,288,168,false,m::member);button("logout",816,288,168,false,m::logout);
        }else{
            if(m.code!=null)art(m.code,288,136,240,0,false);
            center(m.loginStatus,LEFT,416,COLUMN,14,ink);button("refresh",SECOND,288,168,false,m::qr);
        }
        text(t(m.logged?"account":"scan"),SECOND,164,COLUMN,20,ink);
        toggle("remember",SECOND,208,m.rememberEnabled,m.rememberAvailable&&m.rememberSeq==0?m::toggleRemember:null);
        text(t(m.rank)+"    "+t("limit")+"  "+m.capacity,SECOND,384,COLUMN,14,sub);
        if(!m.admin)text(t("left")+"  "+m.remaining,SECOND,424,COLUMN,14,sub);
    }
    private void comments(){
        if(m.track==null){text(t("empty"),LEFT,116,520,14,sub);return;}
        choice("comment",LEFT,104,288,new String[]{"hot","recent"},m.hotComments?0:1,i->m.commentSort(i==0));
        text(Long.toString(m.commentTotal),568,120,160,14,sub);
        if(m.expandedComment!=null){
            PlayerModel.Comment c=m.expandedComment;
            text(c.author,LEFT,172,680,16,ink);
            List<String> lines=new ArrayList<>();
            FontMetrics metrics=g.getFontMetrics(new Font(FONT,0,14));
            StringBuilder buffer=new StringBuilder();int width=0;
            for(int cp:c.text.codePoints().toArray()){
                if(width+metrics.charWidth(cp)>712){lines.add(buffer.toString());buffer.setLength(0);width=0;}
                buffer.appendCodePoint(cp);width+=metrics.charWidth(cp);
            }
            lines.add(buffer.toString());m.detailMax=Math.max(0,lines.size()-11);
            for(int i=0;i<11&&m.detailScroll+i<lines.size();i++)text(lines.get(i+m.detailScroll),LEFT,212+i*24,736,14,ink);
            tool("prev","previousPage",888,104,()->m.adjacentComment(-1));tool("next","nextPage",944,104,()->m.adjacentComment(1));
        }else if(m.loadingComments()||m.comments.rows.isEmpty())text(status(m.comments),LEFT,192,680,14,sub);
        else for(int i=0;i<4&&i+m.scroll<m.comments.rows.size();i++){
            PlayerModel.Comment c=m.comments.rows.get(i+m.scroll);int y=152+i*80;
            if(hit(224,y,768,72,"",()->m.openComment(c)))box(224,y,768,72,12,hover);
            text(c.author,LEFT,y+20,480,14,ink);icon("like",880,y+12,16,sub);text(""+c.likes,908,y+20,80,12,sub);
            text(c.text,LEFT,y+48,704,14,sub);
        }
        if(m.turnAvailable(-1))button("previousPage",704,488,136,false,()->m.turnComments(-1));
        if(m.turnAvailable(1))button("nextPage",848,488,136,false,()->m.turnComments(1));
    }
    private void lyrics(){
        tool("down","back",28,28,m::back);
        choice("lyricsTabs",408,28,224,new String[]{"lyrics","comments"},0,i->{if(i==1)m.page("comments");});
        button("bilingual",788,28,108,s.lyricMix>=2,()->{
            s.lyricMix=s.lyricMix>=2?s.lyricMix-2:s.lyricMix+2;follow();m.saveSettings();
        });
        button("display",908,28,100,displayOpen,()->{displayOpen=true;m.dirty++;});
        List<PlayerModel.Lyric> lines=m.displayedLines();
        if(lyric>=lines.size())lyric=lines.size()-1;
        manual=lyric>=0;
        if(manual)button("follow",644,28,132,false,()->{follow();m.dirty++;});
        boolean narrow=g.getTransform().getScaleX()<.8;
        int left=narrow?74:492,width=narrow?892:492;
        int top=narrow?166:84;
        int artX=narrow?72:80,artY=narrow?76:100,artW=narrow?76:316;
        if(!narrow){
            Color light=shine;
            halo(251,478,444,140,light,124);
            panel(56,76,364,448,24,light);
        }
        cover(artX,artY,artW);
        int tx=narrow?172:80,ty=narrow?100:452,tw=narrow?660:270;
        text(m.track==null?t("empty"):m.track.name,tx,ty,tw,23,ink);
        text(m.track==null?t(m.solo?"solo":"shared"):m.track.artist,tx,ty+32,tw,15,sub);
        like(narrow?936:364,ty-16);
        if(lines.isEmpty()){center(t("noWords"),left,304,width,20,sub);return;}
        paintedPosition=cursor(now,lyricTime,playingLine);
        int current=(int)Math.round(paintedPosition);
        int size=18+s.scale/10,step=size*2+34,centerY=narrow?334:298;
        boolean moving=!s.reduced&&(manual?scroll.moving(now):Math.abs(playingLine-paintedPosition)>.001);
        Rectangle bounds=new Rectangle(left-14,top,width+28,538-top);
        Shape prior=g.getClip();g.clip(bounds);
        if(painter!=null)painter.clip(bounds);
        Font main=new Font(FONT,Font.BOLD,size),translation=new Font(FONT,Font.PLAIN,16);
        for(int i=Math.max(0,current-4);i<=Math.min(current+4,lines.size()-1);i++){
            int index=i;
            PlayerModel.Lyric item=lines.get(i);
            double distance=i-paintedPosition,abs=Math.abs(distance);
            double y=centerY+distance*step;
            int a=Math.max(top,(int)y-28),b=Math.min(538,(int)y+step-32);
            if(a>=b)continue;
            double focus=LyricMotion.ease(1-abs);
            double visibility=LyricMotion.ease(Math.min(y-top+5,538-y-18)/44.);
            if(hit(left-12,a,width+24,b-a,moving?"":time(item.at),()->{
                if(canScrub()){m.seek(item.at/(double)m.track.ms);follow();}
                else manualLine(index,PlayerModel.now());
                m.dirty++;
            })&&!moving)box(left-12,a,width+24,b-a,12,hover);
            if(visibility<=0)continue;
            double scale=.77+.23*focus;
            int alpha=(int)Math.round(255*visibility*(.46+.37*LyricMotion.ease(1.8-abs*.8)+.17*focus));
            boolean played=index==playingLine||!manual&&index==playingLine-1&&abs<1;
            long end=index+1<lines.size()?lines.get(index+1).at:m.track==null?item.at+4000:m.track.ms;
            double edge=played?Karaoke.boundary(item,lyricTime,end):0;
            lyricText(item.text,main,left,y,width,scale,opacity(ink,alpha),edge,focus);
            String pair=m.paired(item);
            if(!pair.isEmpty())lyricText(pair,translation,left,y+size+5,width,.9+.1*focus,
                opacity(sub,(int)(alpha*.93)),0,0);
        }
        g.setClip(prior);
        if(painter!=null)painter.clip(null);
    }
    private final Karaoke.Advances lyricWidths=new Karaoke.Advances();
    private void lyricText(String value,Font font,int x,double y,int width,double scale,
                           Color color,double chars,double focus){
        if(value==null||value.isEmpty())return;
        FontMetrics metrics=g.getFontMetrics(font);
        if(chars>0)lyricWidths.select(metrics,value);
        double edge=chars>0?lyricWidths.at(chars)*scale:0;
        double origin=x;
        if(edge>width*.6)
            origin-=Math.max(0,Math.min(lyricWidths.width()*scale-width,edge-width*.6))*focus;
        double baseline=y+scale*(metrics.getAscent()-metrics.getDescent())*.5;
        Rectangle2D visible=new Rectangle2D.Double(x,y-font.getSize(),width,font.getSize()*2);
        Color lit=opacity(accent,(int)(color.getAlpha()*focus));
        if(painter!=null){
            painter.lyric(value,font,origin,baseline,scale,color,visible);
            if(edge>0&&lit.getAlpha()>0){
                visible.setRect(x,visible.getY(),Math.min(width,origin+edge-x),visible.getHeight());
                painter.lyric(value,font,origin,baseline,scale,lit,visible);
            }
        }else{
            Graphics2D pen=(Graphics2D)g.create();
            pen.clip(visible);pen.translate(origin,baseline);pen.scale(scale,scale);pen.setFont(font);
            pen.setColor(color);pen.drawString(value,0,0);
            if(edge>0&&lit.getAlpha()>0){
                pen.clip(new Rectangle2D.Double(0,-font.getSize()*2,edge/scale,font.getSize()*4));
                pen.setColor(lit);pen.drawString(value,0,0);
            }
            pen.dispose();
        }
    }
    private void lyricDisplay(){
        option(0,0,W,H,this::dismissDisplay);
        box(534,74,474,334,18,opacity(Palette.mix(glass,ink,.07f),255));
        option(534,74,474,334,()->{});
        text(t("hudType"),558,100,340,16,ink);
        tool("close","close",960,84,this::dismissDisplay);
        preference("hud",558,122,426,HUD,s.overlay,this::overlay);
        text(t("mix"),558,183,394,15,sub);
        preference("mix",558,202,426,new String[]{"mix0","mix1","mix2","mix3"},s.lyricMix,i->{s.lyricMix=i;follow();});
        slider("size",558,260,426,s.scale,60,160,"%",v->s.scale=v);
        button("move",558,338,207,false,this::positionLyrics);
        button("reset",777,338,207,false,this::resetLyrics);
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
        if(pressed==null)return 0;
        if(s.reduced)return released==0?1:0;
        long elapsed=now-touch;
        if(elapsed<70)return .32+.68*LyricMotion.ease(elapsed/70.);
        if(released==0)return 1;
        long after=now-Math.max(released,touch+70);
        if(after>=290)return 0;
        return 1-spring(after,520,21);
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
    private BufferedImage lyricCanvas;
    private final Karaoke hudLine=new Karaoke();
    private int lyricLayout;
    void hud(BufferedImage image,HudClock clock,int progress){
        boolean stable=clock.stationaryLyric()&&!m.screen.equals("position");
        Rectangle clip=stable&&lyricCanvas==image&&lyricLayout==clock.layout()
            ?hudLine.damage(clock.boundary()):null;
        hud(image,false,progress,0,clock.position(),clip);
        lyricCanvas=stable?image:null;
        lyricLayout=clock.layout();
    }
    void hud(BufferedImage image,boolean mini,int progress,long since){
        lyricCanvas=null;
        hud(image,mini,progress,since,m.position(),null);
    }
    private void hud(BufferedImage image,boolean mini,int progress,long since,long position,Rectangle clip){
        colors();now=PlayerModel.now();hits.clear();mx=mini?miniX:-1;my=mini?miniY:-1;
        damage=clip;pulse=mini?pressPulse():0;
        g=begin(image,640,160);designW=640;designH=160;
        boolean closing=!mini&&folding();
        if(s.overlay==3&&!mini&&!closing){
            surface(12,8,416,120,24,tint);
            if(m.track!=null){
                art(m.cover,28,24,88,16,false);
                text(m.track.name,132,40,272,21,ink);
                text(m.track.artist,132,68,264,15,sub);
                text(time(position),132,96,64,13,ink);
                box(198,94,HudClock.CARD_SPAN,5,3,raised);
                box(198,94,HudClock.barPixels(HudClock.CARD_SPAN,position,m.track.ms),5,3,accent);
            }
        }else if(s.overlay==2&&!mini&&!closing){
            int idx=m.index(position);
            surface(8,8,624,144,24,new Color(((blur()?196:255)<<24)|0x191a22,true));
            if(m.screen.equals("position"))center(t("drag"),32,80,576,16,Color.WHITE);
            else if(idx<0)center(m.track==null?t("lyrics"):m.track.name,32,80,576,20,Color.WHITE);
            else hudLine.rolling(g,m,Palette.accent(s,true,false),idx,position);
        }else{
            double u=expansion(mini,since);
            int base=HudClock.ISLAND_WIDTH;
            int w=(int)(base+(624-base)*u),h=(int)(96+48*u),x=(640-w)/2;
            surface(x,8,w,h,(int)(46+24*u),tint);
            if(closing)g.setComposite(AlphaComposite.SrcOver.derive((float)Settings.unit(Math.abs(2*u-1))));
            if(mini||u>.5){
                g.clipRect(x,8,w,h);
                if(mini&&!s.reduced)g.setComposite(AlphaComposite.SrcOver.derive((float)Settings.unit((now-since-100)/120.)));
                tool("home","home",112,24,()->m.page("home"));tool("lyrics","lyrics",496,24,()->m.page("lyrics"));
                center(m.track==null?t("empty"):m.track.name,152,40,336,16,ink);
                if(mini&&!s.reduced)g.setComposite(AlphaComposite.SrcOver.derive((float)Settings.unit((now-since-130)/120.)));
                transport(252,64);timeline(112,120,416);
            }else if(module()||progress>=0){
                boolean state=module();
                String id=m.muted?"mute":m.solo?"solo":"shared";
                String label=state?t(id)+"   "+t("on"):t("chest")+"  "+progress+"%";
                if(!state&&progress>=0){
                    g.setStroke(new BasicStroke(4));g.setColor(accent);g.drawArc(x+36,38,36,36,90,-progress*360/100);
                }else icon(id,x+36,38,36,accent);
                center(label,x+72,56,w-112,24,ink);
            }else if(m.track!=null){
                boolean cover=s.has(Settings.COVER),vinyl=s.has(Settings.VINYL);
                int left=HudClock.islandInset(s);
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
                }else if(vinyl||cover){
                    if(vinyl){
                        box(x+16,20,72,72,36,new Color(0x101421));
                        art(m.cover,x+28,32,48,24,false);
                    }else art(m.cover,x+16,20,72,18,false);
                }
                int span=w-left-36,available=span-(s.has(Settings.TIME)?92:0);
                int index=s.has(Settings.WORDS)?m.index(position):-1;
                if(index>=0){
                    hudLine.paint(g,m,index,x+left+available/2,52,available,24,sub,accent,null,false,position);
                }else{
                    text(m.track.name,x+left,38,available,22,ink);
                    text(m.track.artist,x+left,65,available,16,sub);
                }
                if(s.has(Settings.TIME))text(time(position),x+w-114,52,88,20,accent);
                box(x+left,84,span,4,2,raised);
                box(x+left,84,HudClock.barPixels(span,position,m.track.ms),4,2,accent);
            }
        }
        g.dispose();
    }
}
