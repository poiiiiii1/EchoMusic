package cn.echo.fabric;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;
import java.awt.Rectangle;
import java.util.*;

final class PlayerScreen extends Screen {
    final PlayerModel m;
    final Art art;
    final Surface surface,preview=new Surface("position"),help=new Surface("help");
    private final Map<String,Slide> sliders=new HashMap<>();
    private final Map<String,Surface> thumbTextures=new HashMap<>();
    private final Map<Rectangle,Hover> hover=new LinkedHashMap<>();
    private final Deque<Surface> hoverTextures=new ArrayDeque<>();
    private String previousPage="";
    private long hoverFrame;
    private static final class Slide {
        double from,target;
        long start;
        Slide(int x,long time){from=target=x;start=time;}
        double position(long time){
            double progress=Settings.unit((time-start)/175d);
            return target+(from-target)*(1-progress)*(1-progress)*(1-progress);
        }
        int move(int x,long time,boolean animated){
            if(!animated){from=target=x;return x;}
            if(target!=x){from=position(time);target=x;start=time;}
            return (int)Math.round(position(time));
        }
    }
    private static final class Hover {
        final Surface texture;
        double alpha;
        Hover(Surface texture){this.texture=texture;}
    }
    int x,y,w,h,drag,grabX,grabY,helpY,helpH,frameStamp;
    double originalX,originalY;
    long opened,closing;
    boolean positioning;
    PlayerScreen(PlayerModel model,Art artwork,Surface menu){
        super(Text.literal("回声"));m=model;art=artwork;surface=menu;
        for(int i=0;i<6;i++)hoverTextures.addLast(new Surface("hover_"+i));
    }
    @Override public boolean shouldPause(){return false;}
    private double zoom(){return client.getWindow().getScaleFactor();}
    private void moveTo(int left,int top){m.prefs.move(left,top,width,height,zoom());m.changed();}
    private int[] bounds(){return m.prefs.bounds(width,height,zoom());}
    private void finish(boolean save){
        if(save){m.prefs.visible=true;m.saveSettings();}
        else{m.prefs.x=originalX;m.prefs.y=originalY;}
        positioning=false;drag=0;m.page("settings");
    }
    @Override public void render(DrawContext ctx,int mx,int my,float dt){
        if(positioning){
            ctx.fill(0,0,width,height,0x34060916);
            int[] b=bounds();int bw=Math.min(width-14,Math.max(212,(int)(640/zoom())));
            helpH=bw*56/620;helpY=b[1]+b[3]/2<height/2?height-helpH-10:10;
            preview.draw(ctx,b[0],b[1],b[2],b[3],m.dirty,45,art::hud);
            help.draw(ctx,(width-bw)/2,helpY,bw,helpH,1,10000,art::positionHelp);
            return;
        }
        long now=PlayerModel.now();
        int motion=m.prefs.motion;
        double t=motion==0?1:closing!=0?1-Settings.unit((now-closing)/170d):opened==0?0:Settings.unit((now-opened)/230d);
        double ease=1-Math.pow(1-t,3);
        double zoomIn=motion==1?1+.07*(2.35*Math.pow(t-1,3)+1.35*Math.pow(t-1,2)):1;
        double slide=(motion==2?.16:.055)*(1-ease);
        ctx.fill(0,0,width,height,((int)(124*ease)<<24)|0x080b15);
        double margin=width>=440&&height>=330?24d:12d;
        double fit=Math.min(Math.min((width-margin)/Art.W,(height-margin)/Art.H),Math.max(1.3/zoom(),.62));
        int baseW=(int)Math.round(Art.W*fit),baseH=(int)Math.round(Art.H*fit);
        w=Math.max(1,(int)Math.round(baseW*zoomIn));h=Math.max(1,(int)Math.round(baseH*zoomIn));
        x=(width-w)/2;y=(height-h)/2+(int)Math.round(slide*height);
        int ax=rx(mx),ay=ry(my);
        boolean settled=t>=1&&closing==0;
        if(settled||opened==0)frameStamp=m.dirty;
        int interval=0;
        if(settled){
            int idx=m.index();
            boolean scrolling=(m.screen.equals("home")||m.screen.equals("lyrics"))&&idx>=0&&art.shift(idx)>.006&&!m.audio.paused;
            interval=scrolling?58:m.track!=null||m.noticeUntil>now-800?245:0;
        }
        surface.scaled(ctx,x,y,w,h,baseW,baseH,frameStamp,interval,im->art.menu(im,ax,ay));
        for(Art.Segment segment:art.segments){
            Slide animation=sliders.computeIfAbsent(segment.key,k->new Slide(segment.x,now));
            int thumb=animation.move(segment.x,now,motion!=0);
            Slide vertical=sliders.computeIfAbsent(segment.key+"/y",k->new Slide(segment.y,now));
            int row=vertical.move(segment.y,now,motion!=0);
            Surface mask=thumbTextures.computeIfAbsent(segment.key,k->new Surface("thumb_"+k.toLowerCase(Locale.ROOT)));
            roundedThumb(ctx,mask,thumb,row,segment.w,segment.h,segment.color);
        }
        paintHover(ctx,settled?art.hoverAt(ax,ay):null,now);
        if(m.track!=null){
            int end=Art.PROGRESS_X+(int)(Art.PROGRESS_W*m.position()/Math.max(1,m.track.ms()));
            ctx.fill(sx(Art.PROGRESS_X),sy(Art.PROGRESS_Y),sx(end),sy(Art.PROGRESS_Y+3),m.prefs.colors()[2]|0xff000000);
        }
        if(opened==0)opened=PlayerModel.now();
    }
    private void paintHover(DrawContext ctx,Rectangle target,long now){
        if(!m.screen.equals(previousPage)){
            previousPage=m.screen;
            for(Hover old:hover.values())hoverTextures.addLast(old.texture);
            hover.clear();
        }
        long elapsed=hoverFrame==0?16:Math.min(44,Math.max(0,now-hoverFrame));
        hoverFrame=now;
        if(target!=null&&!hover.containsKey(target)){
            if(hoverTextures.isEmpty()){
                Iterator<Map.Entry<Rectangle,Hover>> oldest=hover.entrySet().iterator();
                hoverTextures.addLast(oldest.next().getValue().texture);
                oldest.remove();
            }
            hover.put(target,new Hover(hoverTextures.removeFirst()));
        }
        double weight=m.prefs.motion==0?1:1-Math.exp(-elapsed/46d);
        Iterator<Map.Entry<Rectangle,Hover>> iterator=hover.entrySet().iterator();
        while(iterator.hasNext()){
            Map.Entry<Rectangle,Hover> entry=iterator.next();
            Rectangle area=entry.getKey();
            Hover overlay=entry.getValue();
            double goal=area.equals(target)?1:0;
            overlay.alpha+=(goal-overlay.alpha)*weight;
            if(goal==0&&overlay.alpha<.015){
                hoverTextures.addLast(overlay.texture);
                iterator.remove();
                continue;
            }
            int tint=m.prefs.dark()?m.prefs.colors()[9]:m.prefs.colors()[2];
            int color=tint|((int)Math.round(overlay.alpha*(m.prefs.dark()?41:28))<<24);
            roundedThumb(ctx,overlay.texture,area.x,area.y,area.width,area.height,color);
        }
    }
    private void roundedThumb(DrawContext ctx,Surface shape,int left,int top,int width,int height,int color){
        if((color>>>24)==0)return;
        int pixelWidth=Math.max(1,(int)Math.round(width*w/(double)Art.W));
        int pixelHeight=Math.max(1,(int)Math.round(height*h/(double)Art.H));
        int stamp=31*(31*color+width)+height;
        shape.draw(ctx,sx(left),sy(top),pixelWidth,pixelHeight,stamp,0,
            image->Highlight.paint(image,width,height,color));
    }
    @Override public void tick(){
        super.tick();
        if(closing!=0&&PlayerModel.now()-closing>=170)super.close();
    }
    @Override public void close(){
        if(positioning){finish(false);return;}
        if(m.prefs.motion==0)super.close();
        else if(closing==0)closing=PlayerModel.now();
    }
    private int rx(double a){return (int)((a-x)*Art.W/Math.max(1,w));}
    private int ry(double b){return (int)((b-y)*Art.H/Math.max(1,h));}
    private int sx(int value){return x+(int)Math.round(value*w/(double)Art.W);}
    private int sy(int value){return y+(int)Math.round(value*h/(double)Art.H);}
    @Override public boolean mouseClicked(double a,double b,int button){
        if(button!=0||closing!=0)return false;
        if(positioning){
            if(b>=helpY&&b<=helpY+helpH){finish(true);return true;}
            int[] box=bounds();
            boolean inside=a>=box[0]&&a<=box[0]+box[2]&&b>=box[1]&&b<=box[1]+box[3];
            grabX=inside?(int)a-box[0]:box[2]/2;grabY=inside?(int)b-box[1]:box[3]/2;
            drag=4;moveTo((int)a-grabX,(int)b-grabY);return true;
        }
        int px=rx(a),py=ry(b);
        if(px>=Art.VOLUME_X-6&&px<=Art.VOLUME_X+Art.VOLUME_W+6&&Math.abs(py-Art.VOLUME_Y)<12){drag=3;art.volume(px);return true;}
        if(m.screen.equals("settings")&&px>=334&&px<=904&&py>=258&&py<=324){
            drag=py<292?1:2;art.sliderValue(drag,px);return true;
        }
        if(px>=945&&px<=983&&py>=20&&py<=54){close();return true;}
        art.click(px,py);
        if(m.screen.equals("position")){
            positioning=true;originalX=m.prefs.x;originalY=m.prefs.y;
        }
        return true;
    }
    @Override public boolean mouseDragged(double a,double b,int button,double dx,double dy){
        if(drag==4)moveTo((int)a-grabX,(int)b-grabY);
        else if(drag==3)art.volume(rx(a));
        else if(drag!=0)art.sliderValue(drag,rx(a));
        return drag!=0;
    }
    @Override public boolean mouseReleased(double a,double b,int button){
        if(drag>=1&&drag<=3)m.saveSettings();
        drag=0;return true;
    }
    @Override public boolean mouseScrolled(double a,double b,double dx,double dy){
        if(m.screen.equals("search")||m.screen.equals("queue")||m.screen.equals("playlist")||
           m.screen.equals("library")||m.screen.equals("history")||m.screen.equals("comments")){m.scroll-=(int)Math.signum(dy);m.dirty++;}
        return true;
    }
    private void input(String value){
        String v=(m.query+value).replaceAll("[\\p{Cntrl}§]","");
        m.editQuery(v.substring(0,v.offsetByCodePoints(0,Math.min(60,v.codePointCount(0,v.length())))));
    }
    @Override public boolean charTyped(char ch,int mods){
        if(m.screen.equals("search")&&ch>=32){input(String.valueOf(ch));return true;}return false;
    }
    @Override public boolean keyPressed(int key,int scancode,int mods){
        if(closing!=0)return true;
        if(positioning){
            if(key==GLFW.GLFW_KEY_ESCAPE){finish(false);return true;}
            if(key==GLFW.GLFW_KEY_ENTER||key==GLFW.GLFW_KEY_KP_ENTER){finish(true);return true;}
            int[] box=bounds();int amount=(mods&1)!=0?5:1;
            if(key==GLFW.GLFW_KEY_UP)box[1]-=amount;
            if(key==GLFW.GLFW_KEY_DOWN)box[1]+=amount;
            if(key==GLFW.GLFW_KEY_LEFT)box[0]-=amount;
            if(key==GLFW.GLFW_KEY_RIGHT)box[0]+=amount;
            moveTo(box[0],box[1]);return true;
        }
        if(key==GLFW.GLFW_KEY_F8){close();return true;}
        if(key==GLFW.GLFW_KEY_ESCAPE){if(m.screen.equals("home"))close();else m.back();return true;}
        if(m.screen.equals("search")){
            if(key==GLFW.GLFW_KEY_ENTER||key==GLFW.GLFW_KEY_KP_ENTER)m.search();
            else if(key==GLFW.GLFW_KEY_BACKSPACE&&!m.query.isEmpty())m.editQuery(m.query.substring(0,m.query.offsetByCodePoints(m.query.length(),-1)));
            else if(isPaste(key))input(client.keyboard.getClipboard());
            else if(key==GLFW.GLFW_KEY_DELETE)m.editQuery("");
            m.dirty++;return true;
        }
        if(key==GLFW.GLFW_KEY_SPACE){m.playPause();return true;}
        return super.keyPressed(key,scancode,mods);
    }
    @Override public void removed(){
        if(positioning)finish(false);
        if(drag>=1&&drag<=3)m.saveSettings();
        if(m.screen.equals("login"))m.cancelQr();
        preview.release();help.release();
        for(Surface texture:hoverTextures)texture.release();
        for(Hover overlay:hover.values())overlay.texture.release();
        for(Surface texture:thumbTextures.values())texture.release();
        super.removed();
    }
}
