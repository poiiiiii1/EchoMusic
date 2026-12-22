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
        if(System.currentTimeMillis()-start>95000){check("Timed out at "+step);mc.scheduleStop();return;}
        ticks++;
        if(step==0&&mc.currentScreen instanceof TitleScreen&&mc.getOverlay()==null){
            var server=new ServerInfo("EchoMusic QA","127.0.0.1:25565",ServerInfo.ServerType.OTHER);
            server.setResourcePackPolicy(ServerInfo.ResourcePackPolicy.ENABLED);
            ConnectScreen.connect(mc.currentScreen,mc,ServerAddress.parse(server.address),server,false,null);
            next();
        }
        if(mc.player==null||mc.getNetworkHandler()==null)return;
        if(mc.currentScreen instanceof PlayerScreen s)screen=s;
        if(step==1&&ticks>85&&mc.getOverlay()==null){
            mc.getNetworkHandler().sendChatCommand("music");next();
        }else if(step==2&&screen!=null&&ticks>25){
            model=screen.m;model.audio.volume=0;
            check("Connected="+model.connected+" discovery="+model.discovery+" rememberLogin="+model.rememberLogin);next();
        }else if(step==3&&ticks>165&&(model.library.recommended.loaded||!model.library.recommended.error.isEmpty()||ticks>255)){
            check("Recommendations="+model.library.recommended.rows.size()+" error="+model.library.recommended.error);
            if(!model.library.recommended.rows.isEmpty()){
                check("Recommendation artwork="+(model.playlistCover(model.library.recommended.rows.get(0))!=null));
            }
            screenshot(mc,"home32");click(82,404);next();
        }else if(step==4&&ticks>15){
            screenshot(mc,"playback33");
            click(852,270);click(784,145);
            PlayerModel.Song song=new PlayerModel.Song();song.id="1384026889";model.pick(song);
            check("Personal selected="+model.solo+" preferred="+model.prefs.quality);next();
        }else if(step==5&&(model.audio.playing||ticks>610)){
            check("Playing="+model.audio.playing+" quality="+model.qualityLabel()+" preferred="+model.prefs.quality+" status="+model.hint());
            if(model.track==null){mc.scheduleStop();return;}
            model.page("home");next();
        }else if(step==6&&ticks>23&&(model.cover!=null||ticks>145)){
            screenshot(mc,"player32");
            click(113,551);check("Footer target="+model.screen);next();
        }else if(step==7&&ticks>15){
            click(925,86);next();
        }else if(step==8&&(model.comments.loaded||!model.comments.error.isEmpty()||ticks>260)){
            check("Comments="+model.comments.rows.size()+" error="+model.comments.error+" cover="+(model.cover!=null));
            next();
        }else if(step==9&&ticks>11){
            screenshot(mc,"comments32");click(964,36);next();
        }else if(step==10&&ticks>17){
            check("Closed="+(mc.currentScreen==null));mc.scheduleStop();
        }
    }
}
