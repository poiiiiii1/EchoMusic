package cn.echo.fabric;

import java.io.File;
import java.nio.file.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.ConnectScreen;
import net.minecraft.client.network.*;
import net.minecraft.client.util.ScreenshotRecorder;
import org.lwjgl.glfw.GLFW;

// Loaded only in the dedicated local QA instance.
public class Probe implements ClientModInitializer {
    private int ticks,step,transitionIndex;
    private static final String[] TOUR={"search","library","queue","history","lyrics","comments","playback","settings","home"};
    private long start,frameTime;
    private final java.util.List<Long> deltas=new java.util.ArrayList<>();
    private PlayerModel model;
    private PlayerScreen screen;
    private void click(int x,int y){
        double a=screen.x+x*screen.w/(double)Art.W,b=screen.y+y*screen.h/(double)Art.H;
        screen.mouseClicked(a,b,0);screen.mouseReleased(a,b,0);
    }
    private void next(){step++;ticks=0;}
    public void onInitializeClient(){
        if(!new File("isolated-test").isFile())return;
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        HudRenderCallback.EVENT.register((ctx,delta)->{
            long now=System.nanoTime();
            if(frameTime!=0&&step==26&&transitionIndex>0&&ticks<8)deltas.add((now-frameTime)/1000000);
            frameTime=now;
        });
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
        if(System.currentTimeMillis()-start>150000){check("Timed out at "+step);mc.scheduleStop();return;}
        ticks++;
        if(step==0&&mc.currentScreen instanceof TitleScreen&&mc.getOverlay()==null){
            var server=new ServerInfo("EchoMusic QA","127.0.0.1:25565",ServerInfo.ServerType.OTHER);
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
            model=screen.m;model.audio.volume=0;model.prefs.layout=0;model.prefs.island=1;model.prefs.theme=6;model.prefs.motion=1;model.dirty++;
            check("Connected="+model.connected+" discovery="+model.discovery+" rememberLogin="+model.rememberLogin);next();
        }else if(step==3&&ticks>165&&(model.library.recommended.loaded||!model.library.recommended.error.isEmpty()||ticks>255)){
            check("Recommendations="+model.library.recommended.rows.size()+" error="+model.library.recommended.error);
            if(!model.library.recommended.rows.isEmpty()){
                check("Recommendation artwork="+(model.playlistCover(model.library.recommended.rows.get(0))!=null));
            }
            screenshot(mc,"home34");click(88,440);next();
        }else if(step==4&&ticks>16){
            click(929,132);next();
        }else if(step==5&&ticks>16){
            check("Minecraft style="+model.prefs.blocks());screenshot(mc,"settings34");
            click(86,137);next();
        }else if(step==6&&ticks>16){
            screenshot(mc,"blocks34");click(78,482);next();
        }else if(step==7&&ticks>34&&(model.code!=null||ticks>260||!model.loginStatus.startsWith("正在"))){
            check("QR available="+(model.code!=null)+" status="+model.loginStatus+" toggle="+model.rememberAvailable+" before="+model.rememberEnabled);
            click(919,323);next();
        }else if(step==8&&ticks>16){
            check("Remember on="+model.rememberEnabled+" stored="+model.savedLogin);
            click(919,323);next();
        }else if(step==9&&ticks>16){
            check("Remember off="+!model.rememberEnabled+" stored="+model.savedLogin);
            click(82,404);next();
        }else if(step==10&&ticks>15){
            screenshot(mc,"playback34");
            click(517,367);click(784,145);
            PlayerModel.Song song=new PlayerModel.Song();song.id="1384026889";model.pick(song);
            check("Personal selected="+model.solo+" preferred="+model.prefs.quality);next();
        }else if(step==11&&(model.audio.playing||ticks>610)){
            check("Playing="+model.audio.playing+" output="+model.audio.signal+" quality="+model.qualityLabel()+" preferred="+model.prefs.quality+" status="+model.hint());
            if(model.track==null){mc.scheduleStop();return;}
            model.page("home");next();
        }else if(step==12&&ticks>23&&(model.cover!=null||ticks>145)){
            screenshot(mc,"player34");check("Audio meter="+(model.audio.level>0));
            click(113,551);check("Footer target="+model.screen);next();
        }else if(step==13&&ticks>15){
            click(925,86);next();
        }else if(step==14&&(model.comments.loaded||!model.comments.error.isEmpty()||ticks>260)){
            check("Comments="+model.comments.rows.size()+" error="+model.comments.error+" cover="+(model.cover!=null));
            next();
        }else if(step==15&&ticks>11){
            screenshot(mc,"comments341-blocks");
            click(925,490);next();
        }else if(step==16&&ticks>9){
            check("Comments scrolled="+model.scroll);
            click(407,178);next();
        }else if(step==17&&ticks>10){
            check("Comment expanded="+(model.expandedComment!=null));screenshot(mc,"comment-detail341");
            click(863,37);next();
        }else if(step==18&&ticks>10){
            check("Comments return="+(model.expandedComment==null)+" restored="+model.scroll);
            click(868,38);next();
        }else if(step==19&&!model.loadingComments()&&ticks>16){
            check("Newest="+!model.hotComments+" rows="+model.comments.rows.size()+" error="+model.comments.error);
            click(760,38);next();
        }else if(step==20&&ticks>12){
            check("Popular restored="+(model.hotComments&&model.scroll==4));
            model.prefs.theme=0;model.dirty++;model.scrollComments(-4);next();
        }else if(step==21&&ticks>15){
            screenshot(mc,"comments341");click(89,443);next();
        }else if(step==22&&ticks>=3){
            screenshot(mc,"transition341");next();
        }else if(step==23&&ticks>14){
            click(274,132);next();
        }else if(step==24&&ticks>14){
            click(86,135);next();
        }else if(step==25&&ticks>18){
            screenshot(mc,"lilac34");click(738,36);step=39;next();
        }else if(step==40&&ticks>16){
            click(698,237);next();
        }else if(step==41&&ticks>18){
            check("Studio="+model.screen+" mode="+model.prefs.direction+" strength="+model.prefs.space);
            screenshot(mc,"studio35");model.explore(1);next();
        }else if(step==42&&ticks>25&&(model.library.collections.request==0||ticks>260)){
            check("Ranks="+model.library.collections.rows.size()+" error="+model.library.collections.error);
            screenshot(mc,"discovery35");model.explore(6);next();
        }else if(step==43&&ticks>25&&(model.library.collections.request==0||ticks>260)){
            check("Podcasts="+model.library.collections.rows.size()+" error="+model.library.collections.error);
            if(!model.library.collections.rows.isEmpty())model.openPlaylist(model.library.collections.rows.get(0));next();
        }else if(step==44&&ticks>25&&(model.library.tracks.request==0||ticks>260)){
            check("Episodes="+model.library.tracks.rows.size()+" error="+model.library.tracks.error);
            model.page("search");next();
        }else if(step==45&&ticks>25&&(!model.trending.isEmpty()||ticks>165)){
            check("Trending="+model.trending.size()+" Timed words="+model.lines.stream().anyMatch(row->row.words!=null));
            model.page("playback");next();
        }else if(step==46&&ticks>15){
            screenshot(mc,"quality35");model.page("settings");next();
        }else if(step==47&&ticks>16){
            click(805,36);next();
        }else if(step==48&&ticks>16){
            screenshot(mc,"appearance35");click(645,106);next();
        }else if(step==49&&ticks>14){
            check("Layout="+model.prefs.layout+" route="+model.prefs.route);model.page("home");next();
        }else if(step==50&&ticks>20){
            screenshot(mc,"splayer35");model.prefs.layout=2;model.dirty++;next();
        }else if(step==51&&ticks>16){
            screenshot(mc,"classic35");model.prefs.layout=0;model.dirty++;step=25;next();
        }else if(step==26&&ticks>9){
            // Separate frame timing from blocking PNG readback and disk writes.
            if(transitionIndex<TOUR.length){
                model.page(TOUR[transitionIndex++]);ticks=0;
            }else{
                click(964,36);next();
            }
        }else if(step==27&&ticks>17){
            if(!deltas.isEmpty()){
                java.util.Collections.sort(deltas);
                int n=deltas.size();
                check("Transition frame time at 120 FPS cap (ms): n="+n+" median="+deltas.get(n/2)+" p95="+deltas.get(n*95/100)+" max="+deltas.get(n-1));
            }
            check("Closed="+(mc.currentScreen==null));screenshot(mc,"island35");next();
        }else if(step==28&&ticks>100){
            screenshot(mc,"compact35");model.page("mini");mc.setScreen(new PlayerScreen(model,new Art(model),new Surface("miniprobe")));next();
        }else if(step==29&&ticks>12){
            screenshot(mc,"miniplayer35");
            screen.mouseClicked(screen.x+screen.w*160d/532,screen.y+screen.h*149d/196,0);next();
        }else if(step==30&&ticks>8){
            check("Mini pause="+model.audio.paused);
            screen.mouseClicked(screen.x+screen.w*160d/532,screen.y+screen.h*149d/196,0);next();
        }else if(step==31&&ticks>12){
            check("Mini resumed="+model.audio.playing);mc.scheduleStop();
        }
    }
}
