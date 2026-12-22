package cn.echo.fabric;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;
import java.awt.Rectangle;
import java.util.*;

final class PlayerScreen extends Screen {
    final PlayerModel m;
    final Art art,body;
    private final Surface page=new Surface("page_a"),previous=new Surface("page_b");
    private final Surface star=new Surface("sparkle"),notice=new Surface("notice");
    private final Surface clock=new Surface("clock"),words=new Surface("words");
    private double blend=1,closeFrom=1;
    private int snapshotId,route,previewProgress=-1;
    private final Surface compact=new Surface("compact");
    private boolean onPage;
    private int slidePixels;
    private int openSpeed(){
        return m.prefs.motion==0||m.prefs.opening==0?0:m.prefs.menuSpeed;
    }
    private final Map<String,Rectangle> previousThumbs=new HashMap<>();
    private String pageId="";
    private long pageStart,meterTime,positionStart;
    private final double[] levels=new double[6];
    private int baseW,baseH;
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
    int x,y,w,h,drag,grabX,grabY,helpY,helpH;
    double originalX,originalY;
    long opened,closing;
    boolean positioning;
    PlayerScreen(PlayerModel model,Art artwork,Surface menu){
        super(Text.literal("回声"));m=model;art=artwork;body=new Art(model);surface=menu;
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
    private int miniButton(int px,int py){
        return py>=131&&py<170&&px>=23&&px<504&&(px-23)%98<89?(px-23)/98:-1;
    }
    private void mini(DrawContext ctx,int mx,int my){
        if(m.track==null){super.close();return;}
        w=(int)Math.min(width-12,Math.max(210,620/zoom()));h=w*196/532;x=(width-w)/2;y=5;
        int button=miniButton((mx-x)*532/w,(my-y)*196/h);
        int stamp=Objects.hash(m.dirty,m.index(),button,previewProgress,m.audio.paused,m.muted);
        compact.draw(ctx,x,y,w,h,stamp,75,im->body.miniPlayer(im,button,previewProgress));
    }
    @Override public void render(DrawContext ctx,int mx,int my,float dt){
        if(m.screen.equals("mini")){mini(ctx,mx,my);return;}
        if(positioning){
            double f=m.prefs.motion==0?1:Settings.unit((PlayerModel.now()-positionStart)/195d);
            int rise=(int)Math.round(12*Math.pow(1-f,3));
            ctx.fill(0,0,width,height,((int)(52*f)<<24)|0x060916);
            int[] b=bounds();int bw=Math.min(width-14,Math.max(212,(int)(640/zoom())));
            helpH=bw*56/620;helpY=b[1]+b[3]/2<height/2?height-helpH-10:10;
            preview.draw(ctx,b[0],b[1],b[2],b[3],m.dirty,45,art::hud);
            help.prepare(bw,helpH,m.prefs.theme,0,art::positionHelp);
            help.paint(ctx,(width-bw)/2,helpY+rise,bw,helpH,f);
            return;
        }
        long now=PlayerModel.now();
        int motion=m.prefs.motion;
        int speed=openSpeed();
        double t=speed==0?1:closing!=0?closeFrom*(1-Settings.unit((now-closing)*speed/17000d)):opened==0?0:Settings.unit((now-opened)*speed/23000d);
        double ease=t*t*(3-2*t);
        ctx.fill(0,0,width,height,((int)(124*ease)<<24)|0x080b15);
        double margin=width>=440&&height>=330?24d:12d;
        double fit=Math.min(Math.min((width-margin)/Art.W,(height-margin)/Art.H),m.prefs.adaptive?Math.max(1.3/zoom(),.62):1.0);
        baseW=(int)Math.round(Art.W*fit);baseH=(int)Math.round(Art.H*fit);
        double expansion=m.prefs.opening==1?.90+.10*ease:1;
        w=(int)Math.round(baseW*expansion);h=(int)Math.round(baseH*expansion);x=(width-w)/2;y=(height-h)/2;
        String next=m.pageId();
        boolean changed=!next.equals(pageId);
        boolean fading=changed&&!pageId.isEmpty()&&motion!=0&&m.prefs.route!=0;
        if(changed){
            if(fading)freezeVisiblePage();
            route=m.prefs.route;pageId=next;
        }
        int ax=rx(mx),ay=ry(my);
        boolean content=insideBody(ax,ay);
        // Only the clock, lyric strip and small masks change while a song plays.
        int frameKey=Objects.hash(m.prefs.layout,m.prefs.theme,m.prefs.volume,m.connected,m.logged,m.nick,m.tier,
            m.solo,m.muted,m.audio.paused,m.audio.playing,m.track,m.cover,m.qualityLabel(),m.hint(),m.owner());
        surface.prepare(baseW,baseH,frameKey,0,art::frame);
        art.selectNav();
        page.prepare(bw(Art.PAGE_W),bh(Art.PAGE_H),m.dirty,0,im->body.page(im,ax));
        if(changed)pageStart=fading?PlayerModel.now():0;
        if(opened==0)opened=PlayerModel.now();
        blend=pageStart==0?1:PageMotion.progress((now-pageStart)*m.prefs.pageSpeed/125,motion);
        if(blend>=1)pageStart=0;
        double visibility=m.prefs.opening==2?ease:1;
        slidePixels=route==1?(int)Math.round((sx(Art.LEFT+Art.PAGE_W)-sx(Art.LEFT))*(1-blend)):0;
        surface.paint(ctx,x,y,w,h,visibility);
        clock.prepare(bw(116),bh(24),31*m.prefs.theme+art.clockText().hashCode(),0,art::clock);
        layer(ctx,clock,705,575,116,24,visibility);
        onPage=true;
        layer(ctx,page,Art.LEFT,Art.TOP,Art.PAGE_W,Art.PAGE_H,visibility);
        boolean home=pageId.equals("home")&&m.prefs.layout==0;
        if(home&&m.track!=null||pageId.equals("lyrics")){
            int ww=home?581:718,hh=home?53:341;
            int idx=m.index();
            boolean scrolling=(m.prefs.style==2||body.shift(idx)>.001)&&!m.audio.paused;
            int wordStamp=31*m.dirty+idx;
            words.prepare(bw(ww),bh(hh),wordStamp,scrolling?20:250,body::words);
            layer(ctx,words,home?272:243,home?307:144,ww,hh,visibility);
        }
        previousThumbs.clear();
        onPage=false;segments(ctx,art,visibility,now);onPage=true;
        segments(ctx,body,visibility,now);
        onPage=false;
        Rectangle area=content?body.hoverAt(ax,ay):art.hoverAt(ax,ay);
        paintHover(ctx,t>=1&&closing==0&&(!content||blend>=1)?area:null,now);
        if(home&&blend>=1){
            meter(ctx,now,visibility);
            if(motion!=0)stars(ctx,now,visibility);
        }
        if(blend<1){
            int left=sx(Art.LEFT),top=sy(Art.TOP),total=sx(Art.LEFT+Art.PAGE_W)-left;
            int ph=sy(Art.TOP+Art.PAGE_H)-top;
            if(route==1)previous.region(ctx,left,top,slidePixels,ph,visibility,1-slidePixels/(double)total,1);
            else if(route==2)previous.region(ctx,left,top,(int)Math.round(total*(1-blend)),ph,visibility,0,1-blend);
            else previous.paint(ctx,left,top,total,ph,visibility*(1-blend));
        }
        if(now<m.noticeUntil){
            long left=m.noticeUntil-now;
            double fade=motion==0?1:Settings.unit(Math.min(left/190d,(3400-left)/170d));
            notice.prepare(bw(421),bh(32),31*m.prefs.theme+m.note.hashCode(),0,body::notice);
            int top=pageId.equals("playlist")?474:22;
            int anchor=home?370:508;
            layer(ctx,notice,anchor,top+(int)(9*(1-fade)),421,32,fade*visibility);
        }
        if(m.track!=null){
            int end=Art.PROGRESS_X+(int)(Art.PROGRESS_W*m.position()/Math.max(1,m.track.ms()));
            int progress=m.prefs.blocks()?m.prefs.hue(0):m.prefs.colors()[2];
            int color=progress|((int)(255*visibility)<<24);
            if(m.prefs.blocks()){
                for(int p=Art.PROGRESS_X;p<end;p+=8)
                    ctx.fill(sx(p),sy(Art.PROGRESS_Y-1),sx(Math.min(p+6,end)),sy(Art.PROGRESS_Y+4),color);
            }else ctx.fill(sx(Art.PROGRESS_X),sy(Art.PROGRESS_Y),sx(end),sy(Art.PROGRESS_Y+3),color);
        }
    }
    private int bw(int v){return Math.max(1,(int)Math.round(v*baseW/(double)Art.W));}
    private int bh(int v){return Math.max(1,(int)Math.round(v*baseH/(double)Art.H));}
    private static boolean insideBody(int x,int y){return x>=Art.LEFT&&y<Art.TOP+Art.PAGE_H&&!(x>=945&&y<=56);}
    private void layer(DrawContext ctx,Surface image,int left,int top,int width,int height,double opacity){
        int px=sx(left),span=sx(left+width)-px;
        if(onPage&&slidePixels>0){
            px+=slidePixels;
            int remaining=Math.min(span,sx(Art.LEFT+Art.PAGE_W)-px);
            if(remaining>0)image.region(ctx,px,sy(top),remaining,sy(top+height)-sy(top),opacity,0,remaining/(double)span);
        }else image.paint(ctx,px,sy(top),span,sy(top+height)-sy(top),opacity);
    }
    private void freezeVisiblePage(){
        if(page.pixels()==null||surface.pixels()==null)return;
        previous.prepare(bw(Art.PAGE_W),bh(Art.PAGE_H),++snapshotId,0,out->PageMotion.captureRoute(out,blend,route,g->{
            int pw=out.getWidth(),ph=out.getHeight();
            java.awt.image.BufferedImage frame=surface.pixels();
            int left=frame.getWidth()*Art.LEFT/Art.W,top=frame.getHeight()*Art.TOP/Art.H;
            g.drawImage(frame,0,0,pw,ph,left,top,left+frame.getWidth()*Art.PAGE_W/Art.W,top+frame.getHeight()*Art.PAGE_H/Art.H,null);
            g.drawImage(page.pixels(),0,0,pw,ph,null);
            g.scale(pw/(double)Art.PAGE_W,ph/(double)Art.PAGE_H);
            g.translate(-Art.LEFT,-Art.TOP);
            if(pageId.equals("home")&&m.prefs.layout==0&&m.track!=null)g.drawImage(words.pixels(),272,307,581,53,null);
            else if(pageId.equals("lyrics"))g.drawImage(words.pixels(),243,144,718,341,null);
            previousThumbs.forEach((key,rect)->g.drawImage(thumbTextures.get(key).pixels(),rect.x,rect.y,rect.width,rect.height,null));
            // Leave the live close button in the stationary frame.
            g.setComposite(java.awt.AlphaComposite.Clear);g.fillRect(940,12,50,47);
        }));
    }
    private void stars(DrawContext ctx,long now,double opacity){
        star.prepare(bw(16),bh(16),m.prefs.theme,0,body::sparkle);
        for(int i=0;i<7;i++){
            double phase=(now%(5200+i*330))/(5200d+i*330);
            double light=Math.sin(Math.PI*phase);
            int px=514+i*34+(int)Math.round(15*Math.sin(phase*4+i));
            int py=82+(i*17)%24+(int)Math.round((1-phase)*28);
            int size=5+(int)(light*(i%3+1)*2);
            layer(ctx,star,px,py,size,size,opacity*light*.85);
        }
    }
    private void meter(DrawContext ctx,long now,double opacity){
        double dt=Math.min(50,Math.max(0,now-meterTime));meterTime=now;
        boolean live=m.audio.playing&&!m.muted&&!m.audio.paused&&m.prefs.motion!=0;
        for(int i=0;i<levels.length;i++){
            double target=live?m.audio.level*(.64+.36*Math.sin(now*.012+i*1.24)):0;
            if(m.prefs.motion==0)levels[i]=0;
            else levels[i]+=(target-levels[i])*(1-Math.exp(-dt/(target>levels[i]?38:117)));
            int height=2+(int)Math.round(6*levels[i])+(i==2?2:i%2);
            int left=255+i*4;
            int rgb=m.prefs.hue(i/2)|((int)(255*opacity)<<24);
            ctx.fill(sx(left),sy(102-height),sx(left+2),sy(102+height),rgb);
        }
    }
    private void segments(DrawContext ctx,Art content,double opacity,long now){
        for(Art.Segment segment:content.segments){
            Slide animation=sliders.computeIfAbsent(segment.key,k->new Slide(segment.x,now));
            int thumb=animation.move(segment.x,now,m.prefs.motion!=0);
            Slide vertical=sliders.computeIfAbsent(segment.key+"/y",k->new Slide(segment.y,now));
            int row=vertical.move(segment.y,now,m.prefs.motion!=0);
            Surface mask=thumbTextures.computeIfAbsent(segment.key,k->new Surface("thumb_"+k.toLowerCase(Locale.ROOT)));
            roundedThumb(ctx,mask,thumb,row,segment.w,segment.h,segment.color,opacity);
            if(content==body)previousThumbs.put(segment.key,new Rectangle(thumb,row,segment.w,segment.h));
            if(segment.key.equals("nav")){
                int tint=m.prefs.blocks()?m.prefs.hue(0):m.prefs.dark()?m.prefs.colors()[9]:m.prefs.colors()[2];
                ctx.fill(sx(thumb+2),sy(row+9),sx(thumb+5),sy(row+27),tint|((int)(230*opacity)<<24));
            }
        }
    }
    private void paintHover(DrawContext ctx,Rectangle target,long now){
        if(!pageId.equals(previousPage)){
            previousPage=pageId;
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
            int color=tint|(m.prefs.dark()?0x30000000:0x22000000);
            roundedThumb(ctx,overlay.texture,area.x,area.y,area.width,area.height,color,overlay.alpha);
        }
    }
    private void roundedThumb(DrawContext ctx,Surface shape,int left,int top,int width,int height,int color,double opacity){
        boolean block=m.prefs.blocks();
        int stamp=31*(31*color+width)+height+(block?1:0);
        shape.prepare(bw(width),bh(height),stamp,0,image->Highlight.paint(image,width,height,color,block));
        layer(ctx,shape,left,top,width,height,opacity);
    }
    @Override public void tick(){
        super.tick();
        if(closing!=0&&(PlayerModel.now()-closing)*Math.max(1,openSpeed())>=17000)super.close();
    }
    @Override public void close(){
        if(positioning){finish(false);return;}
        if(openSpeed()==0||m.screen.equals("mini"))super.close();
        else if(closing==0){
            closing=PlayerModel.now();
            closeFrom=opened==0?0:Settings.unit((closing-opened)*openSpeed()/23000d);
        }
    }
    private int rx(double a){return (int)((a-x)*Art.W/Math.max(1,w));}
    private int ry(double b){return (int)((b-y)*Art.H/Math.max(1,h));}
    private int sx(int value){return x+(int)Math.round(value*w/(double)Art.W);}
    private int sy(int value){return y+(int)Math.round(value*h/(double)Art.H);}
    @Override public boolean mouseClicked(double a,double b,int button){
        if(button!=0||closing!=0)return false;
        if(m.screen.equals("mini")){
            int px=(int)((a-x)*532/Math.max(w,1)),py=(int)((b-y)*196/Math.max(h,1));
            if(px<0||px>=532||py<0||py>=196){close();return true;}
            if(m.solo&&py>=98&&py<=123){
                previewProgress=Math.max(0,Math.min(480,px-24));return true;
            }
            switch(miniButton(px,py)){
                case 0:if(m.solo)m.advance(-1,false);else m.toggleSound();break;
                case 1:m.playPause();break;
                case 2:m.skip();break;
                case 3:m.page("lyrics");break;
                case 4:m.page("home");break;
                default:if(py<96)m.page("lyrics");
            }
            return true;
        }
        if(positioning){
            if(b>=helpY&&b<=helpY+helpH){finish(true);return true;}
            int[] box=bounds();
            boolean inside=a>=box[0]&&a<=box[0]+box[2]&&b>=box[1]&&b<=box[1]+box[3];
            grabX=inside?(int)a-box[0]:box[2]/2;grabY=inside?(int)b-box[1]:box[3]/2;
            drag=4;moveTo((int)a-grabX,(int)b-grabY);return true;
        }
        int px=rx(a),py=ry(b);
        if(px>=Art.VOLUME_X-6&&px<=Art.VOLUME_X+Art.VOLUME_W+6&&Math.abs(py-Art.VOLUME_Y)<12){drag=3;art.volume(px);return true;}
        if(px>=945&&px<=983&&py>=20&&py<=54){close();return true;}
        boolean content=insideBody(px,py);
        if(content&&(!pageId.equals(m.pageId())||blend<(route==1?.99:.4)))return true;
        if(m.screen.equals("appearance")&&px>=357&&px<=844){
            int row=(py-294+19)/39;
            if(row>=0&&row<4&&Math.abs(py-294-row*39)<16){drag=9+row;body.speed(row,px);return true;}
        }
        if(m.screen.equals("studio")&&px>=343&&px<=848){
            int row=(py-303+21)/43;
            if(row>=0&&row<4&&Math.abs(py-303-row*43)<16){drag=5+row;body.adjust(row,px);return true;}
        }
        if(m.screen.equals("settings")&&px>=334&&px<=904&&py>=258&&py<=324){
            drag=py<292?1:2;art.sliderValue(drag,px);return true;
        }
        if(content)body.click(px,py);else art.click(px,py);
        if(m.screen.equals("position")){
            positioning=true;positionStart=PlayerModel.now();pageId="";originalX=m.prefs.x;originalY=m.prefs.y;
        }
        return true;
    }
    @Override public boolean mouseDragged(double a,double b,int button,double dx,double dy){
        if(previewProgress>=0){previewProgress=Math.max(0,Math.min(480,(int)((a-x)*532/w)-24));return true;}
        if(drag==4)moveTo((int)a-grabX,(int)b-grabY);
        else if(drag>=9)body.speed(drag-9,rx(a));
        else if(drag>=5)body.adjust(drag-5,rx(a));
        else if(drag==3)art.volume(rx(a));
        else if(drag!=0)art.sliderValue(drag,rx(a));
        return drag!=0;
    }
    @Override public boolean mouseReleased(double a,double b,int button){
        if(previewProgress>=0){m.seek(previewProgress/480d);previewProgress=-1;}
        if(drag>=1&&drag!=4)m.saveSettings();
        drag=0;return true;
    }
    @Override public boolean mouseScrolled(double a,double b,double dx,double dy){
        if(m.screen.equals("comments")){
            m.scrollComments(-(int)Math.signum(dy));return true;
        }
        if(m.screen.equals("search")||m.screen.equals("queue")||m.screen.equals("playlist")||
           m.screen.equals("explore")||m.screen.equals("library")||m.screen.equals("history")){m.scroll-=(int)Math.signum(dy);m.dirty++;}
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
        if(key==GLFW.GLFW_KEY_F9&&m.track!=null){
            if(m.screen.equals("mini"))close();else m.page("mini");return true;
        }
        if(m.screen.equals("mini")&&key==GLFW.GLFW_KEY_ESCAPE){close();return true;}
        if(key==GLFW.GLFW_KEY_F8){if(m.screen.equals("mini"))m.page("home");else close();return true;}
        if(key==GLFW.GLFW_KEY_ESCAPE){if(m.screen.equals("home"))close();else m.back();return true;}
        if(m.screen.equals("comments")){
            if(m.expandedComment!=null&&(key==GLFW.GLFW_KEY_LEFT||key==GLFW.GLFW_KEY_RIGHT)){
                m.adjacentComment(key==GLFW.GLFW_KEY_LEFT?-1:1);return true;
            }
            if(key==GLFW.GLFW_KEY_UP||key==GLFW.GLFW_KEY_DOWN){m.scrollComments(key==GLFW.GLFW_KEY_UP?-1:1);return true;}
            if(key==GLFW.GLFW_KEY_PAGE_UP||key==GLFW.GLFW_KEY_PAGE_DOWN){m.turnComments(key==GLFW.GLFW_KEY_PAGE_UP?-1:1);return true;}
        }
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
        if(drag>=1&&drag!=4)m.saveSettings();
        if(m.screen.equals("login"))m.cancelQr();
        compact.release();preview.release();help.release();star.release();notice.release();clock.release();words.release();page.release();previous.release();
        for(Surface texture:hoverTextures)texture.release();
        for(Hover overlay:hover.values())overlay.texture.release();
        for(Surface texture:thumbTextures.values())texture.release();
        super.removed();
    }
}
