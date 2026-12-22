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
    private final Surface menu=new Surface("player");
    private final ByteArrayOutputStream chunks=new ByteArrayOutputStream();
    private KeyBinding key;
    private long retry;
    public void onInitializeClient(){
        PayloadTypeRegistry.playC2S().register(Wire.TYPE,Wire.CODEC);
        PayloadTypeRegistry.playS2C().register(Wire.TYPE,Wire.CODEC);
        ClientPlayNetworking.registerGlobalReceiver(Wire.TYPE,(packet,ctx)->receive(packet.bytes()));
        key=KeyBindingHelper.registerKeyBinding(new KeyBinding("key.echomusic.open",GLFW.GLFW_KEY_F8,"category.echomusic"));
        ClientPlayConnectionEvents.JOIN.register((handler,sender,mc)->{
            chunks.reset();retry=0;
            model=new PlayerModel(this::send,mc::execute);art=new Art(model);
            if(mc.player!=null)model.loadSettings(FabricLoader.getInstance().getConfigDir().resolve("echomusic").resolve(mc.player.getUuid()+".json"));
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler,mc)->{
            if(model!=null){model.connected=false;model.audio.stop();}
            model=null;art=null;chunks.reset();hud.release();menu.release();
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
        model.tick();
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
    private void drawHud(DrawContext ctx){
        MinecraftClient mc=MinecraftClient.getInstance();
        if(model==null||model.track==null||model.lyrics==0||mc.options.hudHidden||mc.currentScreen!=null)return;
        net.minecraft.client.util.Window win=mc.getWindow();
        int sw=win.getScaledWidth(),sh=win.getScaledHeight();
        int[] b=model.prefs.bounds(sw,sh,win.getScaleFactor());
        int idx=model.index();
        boolean moving=model.prefs.style==2||(idx>=0&&model.prefs.style==0&&art.shift(idx)>.001);
        hud.draw(ctx,b[0],b[1],b[2],b[3],model.dirty+idx*31,moving?38:250,art::hud);
    }
}
