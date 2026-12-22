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
    private int ticks,step;
    private long start;
    private PlayerModel model;
    private PlayerScreen screen;
    private void click(int x,int y){
        double a=screen.x+x*screen.w/(double)Art.W,b=screen.y+y*screen.h/(double)Art.H;
        screen.mouseClicked(a,b,0);screen.mouseReleased(a,b,0);
    }
    private void next(){step++;ticks=0;}
    public void onInitializeClient(){
        if(new File("isolated-test").isFile())ClientTickEvents.END_CLIENT_TICK.register(this::tick);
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
        if(System.currentTimeMillis()-start>79000){check("Timed out at "+step);mc.scheduleStop();return;}
        ticks++;
        if(step==0&&mc.currentScreen instanceof TitleScreen&&mc.getOverlay()==null){
            var server=new ServerInfo("EchoMusic QA","127.0.0.1:25565",ServerInfo.ServerType.OTHER);
            server.setResourcePackPolicy(ServerInfo.ResourcePackPolicy.ENABLED);
            ConnectScreen.connect(mc.currentScreen,mc,ServerAddress.parse(server.address),server,false,null);
            next();
        }
        if(mc.player==null||mc.getNetworkHandler()==null)return;
        if(mc.currentScreen instanceof PlayerScreen s)screen=s;
        if(step==1&&ticks>110&&mc.getOverlay()==null){
            mc.getNetworkHandler().sendChatCommand("music");next();
        }else if(step==2&&screen!=null&&ticks>30){
            model=screen.m;model.audio.volume=0;
            check("Connected="+model.connected+" playlist="+model.library.available+" levels="+model.qualityLevels);
            screenshot(mc,"home3");click(86,442);next();
        }else if(step==3&&ticks>12){
            click(908,131);click(870,230);click(748,183);
            check("Settings theme="+model.prefs.theme+" mix="+model.prefs.lyricMix+" style="+model.prefs.style);
            next();
        }else if(step==4&&ticks>16){
            screenshot(mc,"appearance3");click(611,418);next();
        }else if(step==5&&ticks>12){
            screen.mouseClicked(295,116,0);screen.mouseDragged(226,88,0,-69,-28);screen.mouseReleased(226,88,0);
            screen.keyPressed(GLFW.GLFW_KEY_ENTER,0,0);
            check("Lyric placement "+model.prefs.x+","+model.prefs.y);
            click(85,219);next();
        }else if(step==6&&ticks>18){
            check("Library opens without exposing private results: "+model.screen+" rows="+model.library.mine.rows.size());
            click(84,180);model.editQuery("周杰伦");next();
        }else if(step==7&&(model.suggestions.size()>0||ticks>100)){
            check("Keyword suggestions="+model.suggestions.size());
            screenshot(mc,"search3");click(422,90);click(922,140);next();
        }else if(step==8&&(model.library.search.loaded||!model.library.search.error.isEmpty()||ticks>240)){
            check("Public playlist results="+model.library.search.rows.size()+" search="+model.library.searchPlaylists
                +" pending="+(model.library.search.request!=0)+" error="+model.library.search.error);
            if(!model.library.search.rows.isEmpty())click(918,236);
            next();
        }else if(step==9&&(model.library.tracks.loaded||!model.library.tracks.error.isEmpty()||ticks>240)){
            check("Playlist tracks="+model.library.tracks.rows.size()+" error="+model.library.tracks.error);
            if(model.screen.equals("playlist"))screenshot(mc,"playlist3");
            click(77,484);next();
        }else if(step==10&&(model.code!=null||ticks>280)){
            check("QR received="+(model.code!=null)+" status="+model.loginStatus);
            click(82,403);next();
        }else if(step==11&&ticks>14){
            screenshot(mc,"playback3");click(781,144);
            if(!model.solo){check("Personal mode not selected");mc.scheduleStop();return;}
            var song=new PlayerModel.Song();song.id="1384026889";model.pick(song);next();
        }else if(step==12&&(model.audio.playing||ticks>240)){
            check("Personal playback="+model.audio.playing+" quality="+model.qualityLabel()+" "+model.hint());
            click(82,309);next();
        }else if(step==13&&ticks>14){
            screenshot(mc,"lyrics3");
            click(976,37);check("Closing animation started="+(screen.closing!=0));
            next();
        }else if(step==14&&ticks>17){
            check("Closed="+(mc.currentScreen==null));mc.scheduleStop();
        }
    }
}
