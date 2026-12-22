package cn.echo.fabric;

import com.google.gson.*;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

public final class EchoClient implements ClientModInitializer {
    private PlayerModel model;
    private Art art;
    private final Surface hud=new Surface("lyrics");
    private final Surface island=new Surface("island");
    private int direction=-1;
    private float origin;
    private long islandChange,islandFrame;
    private int islandSerial;
    private boolean islandPaused;
    private double expansion;
    private final Surface menu=new Surface("player");
    private final ByteArrayOutputStream chunks=new ByteArrayOutputStream();
    private KeyBinding key,mini;
    private long retry;
    public void onInitializeClient(){
        PayloadTypeRegistry.playC2S().register(Wire.TYPE,Wire.CODEC);
        PayloadTypeRegistry.playS2C().register(Wire.TYPE,Wire.CODEC);
        ClientPlayNetworking.registerGlobalReceiver(Wire.TYPE,(packet,ctx)->receive(packet.bytes()));
        String category="category.echomusic";
        key=KeyBindingHelper.registerKeyBinding(new KeyBinding("key.echomusic.open",GLFW.GLFW_KEY_F8,category));
        mini=KeyBindingHelper.registerKeyBinding(new KeyBinding("key.echomusic.mini",GLFW.GLFW_KEY_F9,category));
        ClientPlayConnectionEvents.JOIN.register((handler,sender,mc)->{
            chunks.reset();retry=0;
            model=new PlayerModel(this::send,mc::execute);art=new Art(model);
            if(mc.player!=null)model.loadSettings(FabricLoader.getInstance().getConfigDir().resolve("echomusic").resolve(mc.player.getUuid()+".json"));
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler,mc)->{
            if(model!=null){model.connected=false;model.audio.stop();}
            model=null;art=null;chunks.reset();hud.release();island.release();menu.release();direction=-1;
        });
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        HudRenderCallback.EVENT.register((ctx,tick)->drawHud(ctx));
    }
    private void send(JsonObject d){
        if(model!=null&&MinecraftClient.getInstance().getNetworkHandler()!=null)
            ClientPlayNetworking.send(new Wire(d.toString().getBytes(StandardCharsets.UTF_8)));
    }
    private void tick(MinecraftClient mc){
        if(model==null||mc.player==null)return;
        if(!model.connected&&PlayerModel.now()>=retry){
            retry=PlayerModel.now()+1600;
            if(ClientPlayNetworking.canSend(Wire.TYPE)){
                JsonObject msg=new JsonObject();msg.addProperty("op","hello");msg.addProperty("protocol",2);send(msg);
            }
        }
        float yaw=mc.player.getYaw();
        if(direction!=model.prefs.direction){origin=yaw;direction=model.prefs.direction;}
        model.prefs.bearing=Math.toRadians(origin-yaw);
        model.tick();
        while(mini.wasPressed())if(model.connected)open(model.track==null?"home":"mini");
        while(key.wasPressed()){
            if(model.connected)open("home");
            else mc.player.sendMessage(Text.literal("回声 · 当前服务器未连接 EchoMusic"),true);
        }
    }
    private void receive(byte[] bytes){
        if(model==null||bytes.length==0)return;
        if(chunks.size()+bytes.length>1024*1024){chunks.reset();return;}
        chunks.write(bytes,1,bytes.length-1);
        if(bytes[0]!=1)return;
        String raw=new String(chunks.toByteArray(),StandardCharsets.UTF_8);chunks.reset();
        try{
            JsonObject msg=new JsonParser().parse(raw).getAsJsonObject();
            String op=msg.get("op").getAsString();
            if(op.equals("open"))open(msg.get("value").getAsString());
            else if(op.equals("searchBox")){open("search");model.searchType(false);model.editQuery(msg.get("value").getAsString());if(!model.query.trim().isEmpty())model.search();}
            else if(op.equals("lyrics"))model.lyrics(msg.get("value").getAsString());
            else model.response(msg);
        }catch(RuntimeException invalid){model.notice("同步信息不完整，请重试");}
    }
    private void open(String page){
        MinecraftClient mc=MinecraftClient.getInstance();
        if(!(mc.currentScreen instanceof PlayerScreen))mc.setScreen(new PlayerScreen(model,art,menu));
        model.page(page);
    }
    private void drawIsland(DrawContext ctx,int sw,double zoom){
        long now=PlayerModel.now();
        boolean paused=model.audio.paused||model.muted;
        if(islandSerial!=model.coverVersion||paused!=islandPaused){
            islandChange=now;islandSerial=model.coverVersion;islandPaused=paused;
        }
        long age=now-islandChange;
        int mode=model.prefs.island;
        if(paused&&age>=10000&&mode!=3)return;
        boolean open=mode==3||mode==1&&age<4200;
        double dt=Math.max(0,Math.min(70,now-islandFrame));
        expansion=model.prefs.motion==0||islandFrame==0?(open?1:0):
            expansion+((open?1:0)-expansion)*(1-Math.exp(-dt*(open?model.prefs.expandSpeed:model.prefs.collapseSpeed)/9000d));
        islandFrame=now;
        int w=(int)Math.min(sw-12,Math.max(155,490/zoom)),h=(int)Math.round(w*108d/490);
        double opacity=paused&&mode!=3&&model.prefs.motion!=0?Settings.unit((10000-age)/300d):1;
        int key=31*model.dirty+model.index();
        island.prepare(w,h,key,model.prefs.motion==0?250:Math.abs((open?1:0)-expansion)>.003?15:42,
            im->art.island(im,expansion));
        if(model.prefs.islandStyle==3&&model.prefs.motion!=0&&age<350){
            double stretch=Math.sin(Math.PI*age/350)*.045;
            w=(int)Math.round(w*(1+stretch));h=(int)Math.round(h*(1-stretch*.6));
        }
        island.paint(ctx,(sw-w)/2,4,w,h,opacity);
    }
    private void drawHud(DrawContext ctx){
        MinecraftClient mc=MinecraftClient.getInstance();
        if(model==null||model.track==null||mc.options.hudHidden||mc.currentScreen!=null)return;
        net.minecraft.client.util.Window win=mc.getWindow();
        int sw=win.getScaledWidth(),sh=win.getScaledHeight();
        if(model.prefs.island!=0)drawIsland(ctx,sw,win.getScaleFactor());
        if(model.lyrics==0)return;
        int[] b=model.prefs.bounds(sw,sh,win.getScaleFactor());
        int idx=model.index();
        boolean moving=model.prefs.style==2||(idx>=0&&model.prefs.style==0&&art.shift(idx)>.001);
        hud.draw(ctx,b[0],b[1],b[2],b[3],model.dirty+idx*31,moving?38:250,art::hud);
    }
}
