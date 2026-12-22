package cn.echo.fabric;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

final class PlayerScreen extends Screen {
    final PlayerModel m;
    final Art art;
    final Surface surface,preview=new Surface("position"),help=new Surface("help");
    int x,y,w,h,hover=-1,drag,grabX,grabY,helpY,helpH,frameStamp;
    double originalX,originalY;
    long opened,closing;
    boolean positioning;
    PlayerScreen(PlayerModel model,Art artwork,Surface menu){
        super(Text.literal("回声"));m=model;art=artwork;surface=menu;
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
        ctx.fill(0,0,width,height,((int)(111*ease)<<24)|0xd0b24);
        double fit=Math.min(Math.min((width-12d)/Art.W,(height-12d)/Art.H),Math.max(1.3/zoom(),.62));
        int baseW=(int)Math.round(Art.W*fit),baseH=(int)Math.round(Art.H*fit);
        w=Math.max(1,(int)Math.round(baseW*zoomIn));h=Math.max(1,(int)Math.round(baseH*zoomIn));
        x=(width-w)/2;y=(height-h)/2+(int)Math.round(slide*height);
        int ax=rx(mx),ay=ry(my);
        boolean settled=t>=1&&closing==0;
        if(settled||opened==0){
            int hit=art.hoverAt(ax,ay);
            if(hit!=hover){hover=hit;m.dirty++;}
            frameStamp=m.dirty;
        }
        int interval=0;
        if(settled){
            int idx=m.index();
            boolean scrolling=m.screen.equals("home")&&idx>=0&&art.shift(idx)>.006&&!m.audio.paused;
            interval=scrolling?90:m.track!=null||m.noticeUntil>now-800||m.screen.equals("search")?250:0;
        }
        surface.scaled(ctx,x,y,w,h,baseW,baseH,frameStamp,interval,im->art.menu(im,ax,ay));
        if(opened==0)opened=PlayerModel.now();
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
        if(px>=74&&px<=292&&py>=537&&py<=573){drag=3;art.volume(px);return true;}
        if(m.screen.equals("settings")&&px>=524&&px<=851&&py>=344&&py<=418){
            drag=py<381?1:2;art.sliderValue(drag,px);return true;
        }
        if(px>=890&&px<=932&&py>=24&&py<=62){close();return true;}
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
        if(drag==1||drag==2)m.saveSettings();
        drag=0;return true;
    }
    @Override public boolean mouseScrolled(double a,double b,double dx,double dy){
        if(m.screen.equals("search")||m.screen.equals("queue")){m.scroll-=(int)Math.signum(dy);m.dirty++;}
        return true;
    }
    private void input(String value){
        String v=(m.query+value).replaceAll("[\\p{Cntrl}§]","");
        m.query=v.substring(0,v.offsetByCodePoints(0,Math.min(60,v.codePointCount(0,v.length()))));m.dirty++;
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
        if(key==GLFW.GLFW_KEY_ESCAPE){if(m.screen.equals("home"))close();else m.page("home");return true;}
        if(m.screen.equals("search")){
            if(key==GLFW.GLFW_KEY_ENTER||key==GLFW.GLFW_KEY_KP_ENTER)m.search();
            else if(key==GLFW.GLFW_KEY_BACKSPACE&&!m.query.isEmpty())m.query=m.query.substring(0,m.query.offsetByCodePoints(m.query.length(),-1));
            else if(isPaste(key))input(client.keyboard.getClipboard());
            else if(key==GLFW.GLFW_KEY_DELETE)m.query="";
            m.dirty++;return true;
        }
        if(key==GLFW.GLFW_KEY_SPACE){m.playPause();return true;}
        return super.keyPressed(key,scancode,mods);
    }
    @Override public void removed(){
        if(positioning)finish(false);
        if(drag==1||drag==2)m.saveSettings();
        if(m.screen.equals("login"))m.cancelQr();
        preview.release();help.release();super.removed();
    }
}
