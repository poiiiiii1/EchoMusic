package cn.echo.fabric;

import java.io.File;
import java.nio.file.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.ConnectScreen;
import net.minecraft.client.network.*;
import net.minecraft.client.util.ScreenshotRecorder;
import org.lwjgl.glfw.GLFW;

// Loaded only in the dedicated local QA instance.
public class Probe implements ClientModInitializer {
    private int ticks,step,attempt,frames;
    private long sampleStart;
    private long prevFrame,worst;
    private final String[] ids={"2041026502","108254","108914"};
    private final File qr=new File("temporary-scan.png");
    private long start;
    private PlayerModel model;
    private PlayerScreen screen;
    private void click(int x,int y){
        double a=screen.x+x*screen.w/(double)Deck.W,b=screen.y+y*screen.h/(double)Deck.H;
        screen.mouseClicked(a,b,0);screen.mouseReleased(a,b,0);
    }
    private void next(){step++;ticks=0;}
    public void onInitializeClient(){
        if(!new File("isolated-test").isFile())return;
        net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback.EVENT.register((ctx,dt)->{
            if(step==5&&sampleStart!=0){
                long now=System.nanoTime();
                if(prevFrame!=0)worst=Math.max(worst,now-prevFrame);
                prevFrame=now;frames++;
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }
    private void check(String value){
        try{Files.writeString(Path.of("checks.log"),value+System.lineSeparator(),StandardOpenOption.CREATE,StandardOpenOption.APPEND);}
        catch(Exception ignored){}
    }
    private void screenshot(MinecraftClient client,String name){
        try(var im=ScreenshotRecorder.takeScreenshot(client.getFramebuffer())){im.writeTo(new File(name+".png"));}
        catch(Exception e){check("Screenshot failed "+e.getClass().getSimpleName());}
    }
    private void tick(MinecraftClient mc){
        if(start==0){GLFW.glfwHideWindow(mc.getWindow().getHandle());start=System.currentTimeMillis();}
        if(System.currentTimeMillis()-start>900000){check("Timed out at "+step);mc.scheduleStop();return;}
        ticks++;
        if(step==0&&mc.currentScreen instanceof TitleScreen&&mc.getOverlay()==null){
            var server=new ServerInfo("EchoMusic QA","127.0.0.1:25576",ServerInfo.ServerType.OTHER);
            server.setResourcePackPolicy(ServerInfo.ResourcePackPolicy.ENABLED);
            ConnectScreen.connect(mc.currentScreen,mc,ServerAddress.parse(server.address),server,false,null);
            next();
        }
        if(mc.player==null||mc.getNetworkHandler()==null)return;
        if(mc.currentScreen instanceof PlayerScreen s)screen=s;
        if(step==2&&screen==null&&ticks%100==0)mc.getNetworkHandler().sendChatCommand("music");
        if(step==1&&ticks>85&&mc.getOverlay()==null){
            mc.getNetworkHandler().sendChatCommand("music");next();
        }else if(step==2&&screen!=null&&ticks>25){
            model=screen.m;model.prefs.sounds=false;model.audio.volume=0;model.prefs.language=0;model.prefs.uiScale=100;
            model.prefs.theme=1;model.prefs.preset(1);mc.player.setPitch(-5);
            check("connected "+model.connected+" library "+model.library.available);next();
        }else if(step==3&&ticks>10&&new File("test-master").exists()){model.mode(true);model.page("login");step=10;ticks=0;}else if(step==3&&ticks>112){
            screenshot(mc,"home410");click(170,560);next();
        }else if(step==4&&ticks>20){
            check("settings "+model.screen);click(412,160);click(850,148);model.prefs.uiScale=160;next();
        }else if(step==5&&ticks>14){
            if(sampleStart==0)sampleStart=System.nanoTime();
            mc.player.setYaw(mc.player.getYaw()+1.5f);
            if(ticks<115)return;
            if(ticks==115)check("Rotating scene FPS="+Math.round(frames*1e9/(System.nanoTime()-sampleStart))+" worst_ms="+worst/1000000);
            if(ticks==115){
                frames=0;worst=0;prevFrame=0;sampleStart=System.nanoTime();
                return;
            }
            if(ticks<216){
                if(ticks%10==0)click(669+58*((ticks/10)%6),148);
                return;
            }
            check("Repeated changes FPS="+Math.round(frames*1e9/(System.nanoTime()-sampleStart))+" worst_ms="+worst/1000000);
            check("UI scale "+model.prefs.uiScale+" FPS "+Settings.FPS[model.prefs.fps]);screenshot(mc,"settings410");click(770,44);next();
        }else if(step==6&&ticks>14){
            screenshot(mc,"playback40");click(464,352);next();
        }else if(step==7&&ticks>14){
            check("solo "+model.solo+" screen="+model.screen);click(84,40);next();
        }else if(step==8&&ticks>14){
            model.editQuery("晚风");model.search();next();
        }else if(step==9&&ticks>16&&(!model.pending||ticks>300)){
            check("results "+model.results.size()+" "+model.note);screenshot(mc,"search40");
            click(170,560);step=23;ticks=0;
        }else if(step==23&&ticks>16){click(946,44);check("after login click "+model.screen);step=10;ticks=0;
        }else if(step==10&&ticks>20&&(model.code!=null||ticks>250)){
            if(!new File("test-master").exists()){
                check("QR "+(model.code!=null)+" status="+model.loginStatus);screen.close();
                model.prefs.islandSize=2;model.prefs.overlay=3;model.prefs.style=2;model.prefs.lyricMix=0;
                model.track=new PlayerModel.Song();model.track.id="1";model.track.name="晚风与星光";model.track.artist="EchoMusic";model.track.ms=180000;
                var prev=new PlayerModel.Lyric();prev.text="在晚风吹来的时候";prev.at=0;
                var line=new PlayerModel.Lyric();line.text="我收集了一整片星空";line.at=1000;
                line.words=new int[]{1000,900,1,1900,900,2,2800,900,3,3700,900,4,4600,900,5,5500,900,6,6400,900,7,7300,900,8,8200,900,9};
                var following=new PlayerModel.Lyric();following.text="沿着月光走到你身旁";following.at=9200;
                model.lines=java.util.List.of(prev,line,following);model.audio.sync(2700,false);
                mc.player.setPitch(0);step=17;ticks=0;return;
            }
            if(model.code==null){check("QR failed "+model.loginStatus);mc.scheduleStop();return;}
            if(model.rememberEnabled){check("Unexpected persistence");mc.scheduleStop();return;}
            try{javax.imageio.ImageIO.write(model.code,"png",qr);}catch(Exception ex){throw new RuntimeException(ex);}
            check("QR ready, remember=false");next();
        }else if(step==11){
            if(model.logged){
                qr.delete();check("Authenticated, saved="+model.savedLogin);
                model.page("playback");next();
            }else if(ticks%60==0){
                check("Waiting "+model.loginStatus);
                if(new File("refresh-qr").delete()||model.code==null&&model.nextCheck==0&&model.checkSeq==0){
                    model.qr();step=10;ticks=0;
                }
            }
        }else if(step==12&&ticks>24){
            click(912,336);
            check("Quality "+model.prefs.quality+" solo="+model.solo);
            if(model.prefs.quality!=9||!model.solo){mc.scheduleStop();return;}
            model.audio.volume=0;
            var song=new PlayerModel.Song();song.id=ids[attempt];model.pick(song);next();
        }else if(step==13){
            if(ticks%40==0)check("Track "+ids[attempt]+" actual="+model.actualLevel+" br="+model.actualBitrate+" output="+model.audio.signal+" playing="+model.audio.playing+" ms="+model.position()+" cause="+model.qualityReason+" "+model.error+" "+model.audio.error);
            if(ticks>=240&&model.audio.playing||ticks>900||ticks>100&&!model.error.isEmpty()){
                screenshot(mc,"quality40-"+attempt);
                boolean pass=model.audio.playing&&model.actualLevel.equals("jymaster");
                model.audio.stop();
                if(pass||++attempt>=ids.length||model.qualityReason.contains("-460")){
                    check("Master success="+pass);next();
                }else{step=12;ticks=0;}
            }
        }else if(step==14&&ticks>20){
            if(ticks==21){check("Signed-in session retained");screen.close();step=15;ticks=0;return;}

        }else if(step==17&&ticks>24){
            screenshot(mc,"song410");model.prefs.overlay=2;model.prefs.x=.5;model.prefs.y=.8;model.prefs.scale=120;mc.player.setPitch(0);next();
        }else if(step==18&&ticks>24){
            screenshot(mc,"fixed410");model.prefs.overlay=1;model.prefs.islandParts=31;next();
        }else if(step==19&&ticks>24){
            if(ticks<40)return;
            screenshot(mc,"island410");model.page("mini");mc.setScreen(new PlayerScreen(model,screen.deck,screen.surface));step=24;ticks=0;
        }else if(step==24&&ticks>14){
            screenshot(mc,"open412");screen.close();next();
        }else if(step==25&&ticks==3){
            check("folding="+screen.deck.folding()+" height="+screen.deck.pane.height);
            screenshot(mc,"fold412");
        }else if(step==25&&ticks>10){
            screenshot(mc,"closed412");step=19;model.track=null;model.prefs.overlay=2;
            model.lines=java.util.List.of();model.translated=java.util.List.of();
            if(!new File("test-live-track").isFile()){step=15;ticks=0;return;}
            model.prefs.quality=0;
            var song=new PlayerModel.Song();song.id="108254";model.pick(song);next();
        }else if(step==22&&(ticks>400||model.audio.playing&&ticks>80)){
            check("live track audio="+model.audio.playing+" rows="+model.lines.size()+" timed="+model.lines.stream().filter(row->row.words!=null).count());
            model.audio.stop();model.track=null;step=15;ticks=0;
        }else if(step==15&&ticks>16){
            mc.getNetworkHandler().sendChatCommand("music listen");next();
        }else if(step==16&&ticks>22){
            check("native listen "+(mc.currentScreen instanceof PlayerScreen));mc.scheduleStop();
        }
    }
}
