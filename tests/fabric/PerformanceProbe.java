package cn.echo.fabric;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.ConnectScreen;
import net.minecraft.client.network.*;
import org.lwjgl.glfw.GLFW;

/** Measures frame spacing and UI paint calls independently in a local 1.21.1 world. */
public final class PerformanceProbe implements ClientModInitializer {
    private static final String[] CASES={"idle","scroll","slider","tabs","rapid","resize","from-island"};
    private static final long MS=1_000_000L;
    private static final Stats paints=new Stats();
    private final Stats frames=new Stats();
    private static String capture;
    private static long captureAfter;
    static void rendered(MinecraftClient client){
        if(capture==null||System.nanoTime()<captureAfter)return;
        try(var image=net.minecraft.client.util.ScreenshotRecorder.takeScreenshot(client.getFramebuffer())){
            image.writeTo(new java.io.File(capture+".png"));
        }catch(IOException e){throw new UncheckedIOException(e);}
        capture=null;
    }
    private int phase=-1,ticks,action;
    private long started,stage;
    private boolean connected;
    private PerfScreen screen;
    private final PlayerModel model=new PlayerModel(ignored->{},Runnable::run);

    static final class Stats {
        private final long[] gaps=new long[32768];
        int count;
        long prev;
        void reset(){count=0;prev=0;}
        void mark(long t){
            if(prev!=0&&count<gaps.length)gaps[count++]=t-prev;
            prev=t;
        }
        String summary(long ns){
            if(count==0)return "no intervals";
            Arrays.sort(gaps,0,count);
            return String.format(Locale.ROOT,"%d (%.1f/s) p50=%.2f p95=%.2f worst=%.2f ms",
                count+1,(count+1)*1e9/ns,gaps[count/2]/1e6,gaps[count*95/100]/1e6,gaps[count-1]/1e6);
        }
    }
    static void repaint(){paints.mark(System.nanoTime());}
    private static void log(String line){
        try{Files.writeString(Path.of("checks.log"),line+System.lineSeparator(),StandardOpenOption.CREATE,StandardOpenOption.APPEND);}
        catch(IOException e){throw new UncheckedIOException(e);}
    }
    @Override public void onInitializeClient(){
        if(!Files.exists(Path.of("isolated-test")))return;
        HudRenderCallback.EVENT.register((ctx,dt)->measure());
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }
    private void tick(MinecraftClient mc){
        if(started==0){
            started=System.nanoTime();
            GLFW.glfwHideWindow(mc.getWindow().getHandle());
        }
        if(System.nanoTime()-started>100_000*MS){log("TIMEOUT phase="+phase);mc.scheduleStop();return;}
        if(!connected&&mc.currentScreen instanceof TitleScreen&&mc.getOverlay()==null){
            connected=true;
            var server=new ServerInfo("EchoMusic QA","127.0.0.1:25576",ServerInfo.ServerType.OTHER);
            ConnectScreen.connect(mc.currentScreen,mc,ServerAddress.parse(server.address),server,false,null);
        }
        if(mc.player==null||mc.getOverlay()!=null||screen!=null||++ticks<65)return;
        model.prefs.sounds=false;model.prefs.reduced=false;model.prefs.fps=5;model.prefs.preset=0;
        model.track=new PlayerModel.Song();
        model.track.id="1";model.track.name="夏夜";model.track.artist="EchoMusic";model.track.ms=180000;
        model.lines=new ArrayList<>();model.translated=new ArrayList<>();
        for(int i=0;i<90;i++){
            var row=new PlayerModel.Lyric();row.at=i*2000;row.text="在晚风吹来的时候  "+i;model.lines.add(row);
            var translation=new PlayerModel.Lyric();translation.at=row.at;translation.text="Under the stars  "+i;model.translated.add(translation);
        }
        mc.player.setPitch(0);mc.player.setYaw(0);
        screen=new PerfScreen(model,new Deck(model),new Surface("perf"));
        mc.setScreen(screen);
        log("UI cap="+Settings.FPS[model.prefs.fps]+" game framebuffer="+mc.getWindow().getFramebufferWidth()+"x"+mc.getWindow().getFramebufferHeight());
        advance();
    }
    private void advance(){
        if(++phase>=CASES.length*2){
            stage=System.nanoTime();action=0;
            click(842,44);
            if(!model.screen.equals("colors"))throw new IllegalStateException("Color tab missed");
            capture="large-colors";captureAfter=stage+420*MS;
            return;
        }
        model.prefs.uiScale=phase%2==0?100:160;
        model.prefs.effects=35;
        model.audio.sync(70000,true);
        if(phase==12){
            screen.surface.release();
            screen=new PerfScreen(model,new Deck(model),new Surface("lyrics"));
            MinecraftClient.getInstance().setScreen(screen);
        }
        model.page(phase/2==1?"lyrics":phase/2==6?"mini":"settings");
        if(phase==5){
            model.prefs.theme=0;model.prefs.preset=1;model.prefs.reduced=true;model.dirty++;
            capture="day-reduced";
            captureAfter=System.nanoTime()+300*MS;
        }
        if(phase==1||phase==3){
            capture=phase==1?"large-settings":"large-lyrics";
            captureAfter=System.nanoTime()+400*MS;
        }
        action=-1;stage=System.nanoTime();frames.reset();paints.reset();
    }
    private double x(int x){return screen.x+x*screen.w/(double)Deck.W;}
    private double y(int y){return screen.y+y*screen.h/(double)Deck.H;}
    private void click(int px,int py){
        if(!screen.mouseClicked(x(px),y(py),0))throw new IllegalStateException("Missed "+px+","+py);
        screen.mouseReleased(x(px),y(py),0);
    }
    private void preview(){
        long t=System.nanoTime(),age=(t-stage)/MS;
        if(action==0&&age>650){
            click(324,364);
            if(model.prefs.scheme!=Palette.RAINBOW)throw new IllegalStateException("Rainbow preset missed");
            capture="rainbow";captureAfter=t+450*MS;
            action++;
        }else if(action==1&&age>1330){
            click(927,166);click(678,422);
            screen.mouseClicked(x(872),y(241),0);
            screen.mouseDragged(x(894),y(219),0,22,-22);
            screen.mouseReleased(x(894),y(219),0);
            if(model.prefs.scheme!=Palette.CUSTOM||Math.abs(model.prefs.hueB-46)>1||
               Math.abs(model.prefs.satB-73)>1||Math.abs(model.prefs.lightB-91)>1)
                throw new IllegalStateException("HSV picker missed");
            capture="custom-colors";captureAfter=t+400*MS;
            action++;
        }else if(action==2&&age>2000){
            screen.close();capture="mid-close";captureAfter=t+72*MS;
            action++;
        }else if(action==3&&age>2350){
            var mc=MinecraftClient.getInstance();
            if(mc.currentScreen==screen)throw new IllegalStateException("Close did not finish");
            log("PASS theme presets, HSV drag and animated close");
            screen.surface.release();log("DONE");phase++;mc.scheduleStop();
        }
    }
    private void measure(){
        if(phase==CASES.length*2){preview();return;}
        if(phase<0||phase>=CASES.length*2)return;
        long t=System.nanoTime(),age=(t-stage)/MS;
        int mode=phase/2;
        if(phase==5&&age>=475&&model.prefs.reduced){
            model.prefs.theme=1;model.prefs.preset=0;model.prefs.reduced=false;model.dirty++;
        }
        if(mode==6&&age>=250&&model.screen.equals("mini")){
            double a=screen.x+128.*screen.w/640,b=screen.y+40.*screen.h/160;
            screen.mouseClicked(a,b,0);screen.mouseReleased(a,b,0);
            if(!model.screen.equals("home"))throw new IllegalStateException("Island to home missed");
            model.page("settings");
        }
        if(age>=600){
            int n=(int)((age-600)/(mode==3?350:90));
            if(mode==1&&n!=action)screen.mouseScrolled(x(540),y(276),0,(n/10)%2==0?-1:1);
            if(mode==2){
                if(action<0)screen.mouseClicked(x(350),y(490),0);
                screen.mouseDragged(x(420+(int)(145*Math.sin(age*.006))),y(490),0,1,0);
            }
            if(mode==4&&n!=action){
                String[] pages={"lyrics","home","settings","playback","queue","history"};
                model.page(pages[n%pages.length]);
            }
            if(mode==5&&n!=action){
                // Exercise each real slider release, which changes the framebuffer dimensions.
                double value=phase%2==0?90:150;
                double pos=x(256+(int)Math.round((value+10*Math.sin(n*.8)-60)*3.36));
                screen.mouseClicked(pos,y(330),0);screen.mouseReleased(pos,y(330),0);
            }
            if((mode==3||mode==6)&&n!=action){
                double px=x(n%2==0?780:620);
                if(!screen.mouseClicked(px,y(44),0))throw new IllegalStateException("Settings tab missed");
                screen.mouseReleased(px,y(44),0);
                if(n==0&&phase==7){capture="mid-tabs";captureAfter=t+106*MS;}
            }
            action=n;
        }
        if(age<1050){paints.reset();return;}
        frames.mark(t);
        if(age<3550)return;
        if(mode==2)screen.mouseReleased(x(420),y(490),0);
        long duration=t-stage-1050*MS;
        int w=(int)Math.round(screen.w*MinecraftClient.getInstance().getWindow().getScaleFactor());
        log(CASES[mode]+" "+(phase%2==0?100:160)+"% width="+w+" game="+frames.summary(duration)+" paint="+paints.summary(duration));
        if(mode!=5&&Math.abs(w-Deck.W*model.prefs.uiScale/100)>2)log("WARNING display clipped the requested scale");
        advance();
    }
}
