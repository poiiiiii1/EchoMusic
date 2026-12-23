package cn.echo.fabric;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

final class PlayerScreen extends Screen {
    final PlayerModel m;
    final Deck deck;
    final Surface surface;
    int x,y,w,h;
    private int dw,dh;
    private boolean moving;
    private double oldX,oldY;
    private int priorOverlay;
    private boolean resizing;
    private final long opened=PlayerModel.now();
    PlayerScreen(PlayerModel model,Deck deck,Surface surface){
        super(Text.literal("EchoMusic"));this.m=model;this.deck=deck;this.surface=surface;
        deck.enter(true);surface.invalidate();
    }
    @Override public boolean shouldPause(){return false;}
    @Override public void render(DrawContext ctx,int mx,int my,float dt){
        boolean mini=m.screen.equals("mini"),position=m.screen.equals("position");
        double zoom=client.getWindow().getScaleFactor();
        boolean focus=GLFW.glfwGetWindowAttrib(client.getWindow().getHandle(),GLFW.GLFW_FOCUSED)!=0;
        dw=mini||position?640:Deck.W;dh=mini||position?160:Deck.H;
        double factor=Math.min(Math.min((width-8.)/dw,(height-8.)/dh),(mini?m.prefs.islandScale():position?m.prefs.scale:m.prefs.uiScale)*.01/zoom);
        if(!resizing){w=Math.max(1,(int)Math.round(factor*dw));h=Math.max(1,(int)Math.round(factor*dh));}
        x=position?(int)((width-w)*m.prefs.x):(width-w)/2;
        y=position?(int)((height-h-32)*m.prefs.y):mini?4:(height-h)/2;
        // Move a cached texture rather than rerasterizing the entire page for each spring step.
        double opacity=1;
        if(!mini&&!position&&!m.prefs.reduced){
            long age=PlayerModel.now()-opened;
            if(age<380){
                y+=(int)Math.round(Math.min(y,18/zoom)*(1-Deck.spring(age,280,16)));
                opacity=Settings.unit((age+16)/150.);
            }
        }
        int px=px(mx),py=py(my);
        int interval=focus?m.prefs.interval():250;
        int stamp=deck.frameKey(px,py,mini);
        surface.style(deck);
        surface.prepare(w,h,stamp,interval,im->{
            if(mini||position)deck.hud(im,mini,0,-1,opened);else deck.menu(im,px,py,focus);
        });
        surface.paint(ctx,x,y,w,h,opacity);
    }
    private int px(double a){return (int)((a-x)*dw/Math.max(1,w));}
    private int py(double b){return (int)((b-y)*dh/Math.max(1,h));}
    @Override public boolean mouseClicked(double a,double b,int button){
        if(m.screen.equals("position")){moving=true;return true;}
        if(a<x||a>x+w||b<y||b>y+h){close();return true;}
        oldX=m.prefs.x;oldY=m.prefs.y;priorOverlay=m.prefs.overlay;
        resizing=m.screen.equals("settings")&&px(a)>=256&&px(a)<=592&&py(b)>=320&&py(b)<=340;
        return deck.click(px(a),py(b));
    }
    @Override public boolean mouseDragged(double a,double b,int button,double dx,double dy){
        if(moving){
            m.prefs.x=Settings.unit((a-w*.5)/Math.max(1,width-w));
            m.prefs.y=Settings.unit((b-h*.5)/Math.max(1,height-h-32));
        }else deck.drag(px(a));
        return true;
    }
    @Override public boolean mouseReleased(double a,double b,int button){
        if(moving){moving=false;m.saveSettings();m.page("lyrics");}
        resizing=false;deck.release();return true;
    }
    @Override public boolean mouseScrolled(double a,double b,double dx,double dy){
        if(dy!=0)deck.wheel(dy<0?1:-1);return true;
    }
    private void input(String part){
        String q=(m.query+part).replaceAll("\\p{Cntrl}","");
        if(q.codePointCount(0,q.length())<=60)m.editQuery(q);
    }
    @Override public boolean charTyped(char ch,int mods){
        if(m.screen.equals("search")&&deck.inputFocus){input(String.valueOf(ch));return true;}
        return false;
    }
    @Override public boolean keyPressed(int key,int scancode,int mods){
        if(key==GLFW.GLFW_KEY_F8||key==GLFW.GLFW_KEY_F9){close();return true;}
        if(key==GLFW.GLFW_KEY_ESCAPE){
            if(m.screen.equals("position")){m.prefs.overlay=priorOverlay;m.prefs.x=oldX;m.prefs.y=oldY;moving=false;m.page("lyrics");}
            else if(m.screen.equals("home")||m.screen.equals("mini"))close();else m.back();
            return true;
        }
        if(m.screen.equals("search")&&deck.inputFocus){
            if(key==GLFW.GLFW_KEY_ENTER||key==GLFW.GLFW_KEY_KP_ENTER)m.search();
            else if(key==GLFW.GLFW_KEY_BACKSPACE&&!m.query.isEmpty())m.editQuery(m.query.substring(0,m.query.offsetByCodePoints(m.query.length(),-1)));
            else if(isPaste(key))input(client.keyboard.getClipboard());
            return true;
        }
        if(key==GLFW.GLFW_KEY_UP||key==GLFW.GLFW_KEY_DOWN){deck.wheel(key==GLFW.GLFW_KEY_DOWN?1:-1);return true;}
        if(m.screen.equals("comments")){
            if(key==GLFW.GLFW_KEY_LEFT||key==GLFW.GLFW_KEY_RIGHT)m.adjacentComment(key==GLFW.GLFW_KEY_LEFT?-1:1);
            if(key==GLFW.GLFW_KEY_PAGE_UP||key==GLFW.GLFW_KEY_PAGE_DOWN)m.turnComments(key==GLFW.GLFW_KEY_PAGE_UP?-1:1);
        }
        if(key==GLFW.GLFW_KEY_SPACE)m.playPause();
        return super.keyPressed(key,scancode,mods);
    }
    @Override public void removed(){if(m.screen.equals("mini"))deck.fold(opened);if(m.screen.equals("position"))m.page("lyrics");deck.release();m.cancelQr();deck.sound.play(m.prefs,7);}
}
