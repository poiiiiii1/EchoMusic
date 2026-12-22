package cn.echo.fabric;

import java.io.*;
import java.nio.file.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.ConnectScreen;
import net.minecraft.client.network.*;
import net.minecraft.client.util.ScreenshotRecorder;
import org.lwjgl.glfw.GLFW;

// Runs only as a separate test mod in the isolated local QA directory.
public class Probe implements ClientModInitializer {
    int tick,step; long start; boolean hidden; PlayerModel m; PlayerScreen player;
    private void click(int x,int y){
        double a=player.x+x*player.w/(double)Art.W,b=player.y+y*player.h/(double)Art.H;
        player.mouseClicked(a,b,0);player.mouseReleased(a,b,0);
    }
    public void onInitializeClient(){
        if(!new File("isolated-test").isFile())return;
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }
    private void write(String s){
        try{Files.writeString(Path.of("checks.log"),s+System.lineSeparator(),StandardOpenOption.CREATE,StandardOpenOption.APPEND);}catch(IOException ignored){}
    }
    private void shot(MinecraftClient client,String name){
        try(var image=ScreenshotRecorder.takeScreenshot(client.getFramebuffer())){
            image.writeTo(new File(name+".png"));
        }catch(Exception e){write(e.getClass().getName());}
    }
    private void tick(MinecraftClient mc){
        if(!hidden){hidden=true;GLFW.glfwHideWindow(mc.getWindow().getHandle());start=System.currentTimeMillis();}
        if(System.currentTimeMillis()-start>80000){write("Timeout at "+step);mc.scheduleStop();return;}
        tick++;
        if(tick%100==0)write("step "+step+" screen="+(mc.currentScreen==null?"HUD":mc.currentScreen.getClass().getSimpleName()));
        if(step==0 && mc.currentScreen instanceof TitleScreen && mc.getOverlay()==null){
            var server=new ServerInfo("EchoMusic local QA","127.0.0.1:25565",ServerInfo.ServerType.OTHER);
            server.setResourcePackPolicy(ServerInfo.ResourcePackPolicy.ENABLED);
            ConnectScreen.connect(mc.currentScreen,mc,ServerAddress.parse(server.address),server,false,null);
            step=1;tick=0;write("Connecting to local Paper");
        }
        if(mc.player==null||mc.getNetworkHandler()==null)return;
        if(mc.currentScreen instanceof PlayerScreen s)player=s;
        var net=mc.getNetworkHandler();
        if(step==1 && tick>140 && mc.getOverlay()==null){
            net.sendChatCommand("music");step++;tick=0;
        }else if(step==2 && mc.currentScreen instanceof PlayerScreen s){
            player=s;m=s.m;m.audio.volume=0;
            write("Native screen, connected="+m.connected);
            write("Restored settings theme="+m.prefs.theme+" style="+m.prefs.style+" scale="+m.prefs.scale+" x="+m.prefs.x+" y="+m.prefs.y);
            step++;tick=0;
        }else if(step==3&&tick>34){
            shot(mc,"home");click(480,43);step=20;tick=0;
        }else if(step==20&&tick>12){
            shot(mc,"appearance");click(752,270);click(846,321);click(723,361);click(770,401);click(845,444);
            write("Settings "+m.screen+" theme="+m.prefs.theme+" style="+m.prefs.style+" scale="+m.prefs.scale+" opacity="+m.prefs.opacity+" animation="+m.prefs.motion);
            step++;tick=0;
        }else if(step==21&&tick>13){
            shot(mc,"night");click(820,500);step++;tick=0;
        }else if(step==22&&tick>10){
            player.mouseClicked(294,116,0);player.mouseDragged(228,87,0,-66,-29);player.mouseReleased(228,87,0);
            step++;tick=0;
        }else if(step==23&&tick>10){
            shot(mc,"position");player.keyPressed(GLFW.GLFW_KEY_ENTER,0,0);
            write("position="+m.prefs.x+","+m.prefs.y);
            step++;tick=0;
        }else if(step==24&&tick>10){
            click(909,46);write("closing="+(player.closing!=0));step++;tick=0;
        }else if(step==25&&tick>14){
            write("closed="+(mc.currentScreen==null));net.sendChatCommand("music login");step=4;tick=0;
        }else if(step==4 && m.code!=null && tick>40){
            write("In-game QR image decoded, "+m.code.getWidth()+" px");m.page("home");
            click(345,43);step=30;tick=0;
        }else if(step==30&&tick>12){
            shot(mc,"playback");click(763,224);step++;tick=0;
        }else if(step==31&&tick>12){
            if(!m.solo){write("Personal mode was not selected: "+m.screen);mc.scheduleStop();return;}
            PlayerModel.Song candidate=new PlayerModel.Song();
            candidate.id="1384026889";
            m.pick(candidate);step++;tick=0;
        }else if(step==32&&(m.audio.playing||tick>230)){
            write("Personal play="+m.audio.playing+" solo="+m.solo+" id="+(m.track==null?"":m.track.id())+" bitrate="+m.actualBitrate+" ms="+m.position()+" "+m.hint());
            if(m.track==null){mc.scheduleStop();return;}
            shot(mc,"personal");click(345,43);step++;tick=0;
        }else if(step==33&&tick>15){
            click(m.prefs.quality==0?670:513,373);step++;tick=0;
        }else if(step==34&&tick>104){
            write("Quality switched playing="+m.audio.playing+" quality="+m.prefs.quality+" bitrate="+m.actualBitrate+" ms="+m.position());
            m.playPause();step++;tick=0;
        }else if(step==35&&tick>18){
            write("Personal pause="+m.audio.paused+" ms="+m.position());m.playPause();step++;tick=0;
        }else if(step==36&&tick>22){
            write("Personal resume="+m.audio.playing+" ms="+m.position());m.mode(false);step++;tick=0;
        }else if(step==37&&tick>40){
            write("Returned to shared solo="+m.solo+" id="+(m.track==null?"":m.track.id()));
            if(net.getPlayerList().size()>1||m.track!=null){mc.scheduleStop();return;}
            net.sendChatCommand("music play 1384026889");step=5;tick=0;
        }else if(step==5 && tick>135){
            write("Play: "+m.audio.playing+" cover="+(m.cover!=null)+" lines="+m.lines.size()+" ms="+m.position()+" status="+m.hint());
            shot(mc,"player");net.sendChatCommand("music pause");step++;tick=0;
        }else if(step==6 && tick>45){
            write("Pause: "+m.audio.paused+" playing="+m.audio.playing+" ms="+m.position());net.sendChatCommand("music pause");step++;tick=0;
        }else if(step==7 && tick>68){
            write("Resume: "+m.audio.playing+" ms="+m.position()+" status="+m.hint());
            mc.setScreen(null);step++;tick=0;
        }else if(step==8 && tick>26){
            shot(mc,"hud");net.sendChatCommand("music skip");step++;tick=0;
        }else if(step==9 && tick>20){
            write("Cleared: "+(m.track==null));mc.scheduleStop();step++;
        }
    }
}
