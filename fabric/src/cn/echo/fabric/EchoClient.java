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
    private Deck art;
    private final Surface hud=new Surface("lyrics");
    private int direction=-1;
    private float origin;
    private final Surface menu=new Surface("player");
    private final ByteArrayOutputStream chunks=new ByteArrayOutputStream();
    private KeyBinding key,mini;
    private long retry;
    private int warmStage;
    public void onInitializeClient(){
        Thread warmup=new Thread(()->Deck.warm(),"EchoMusic-UI");
        warmup.setDaemon(true);warmup.start();
        PayloadTypeRegistry.playC2S().register(Wire.TYPE,Wire.CODEC);
        PayloadTypeRegistry.playS2C().register(Wire.TYPE,Wire.CODEC);
        ClientPlayNetworking.registerGlobalReceiver(Wire.TYPE,(packet,ctx)->receive(packet.bytes()));
        String category="category.echomusic";
        key=KeyBindingHelper.registerKeyBinding(new KeyBinding("key.echomusic.open",GLFW.GLFW_KEY_F8,category));
        mini=KeyBindingHelper.registerKeyBinding(new KeyBinding("key.echomusic.mini",GLFW.GLFW_KEY_F9,category));
        ClientPlayConnectionEvents.JOIN.register((handler,sender,mc)->{
            chunks.reset();retry=0;warmStage=0;
            model=new PlayerModel(this::send,mc::execute);
            if(mc.player!=null)model.loadSettings(FabricLoader.getInstance().getConfigDir().resolve("echomusic").resolve(mc.player.getUuid()+".json"));
            art=new Deck(model);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler,mc)->mc.execute(()->{
            if(model!=null){model.connected=false;model.audio.stop();}
            model=null;art=null;chunks.reset();hud.release();menu.release();direction=-1;
        }));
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
        if(model.connected&&warmStage<2&&!(mc.currentScreen instanceof PlayerScreen)){
            boolean small=warmStage++==1;
            (small?hud:menu).warm(art,small,small?model.prefs.islandScale():model.prefs.uiScale);
        }
        while(mini.wasPressed())if(model.connected)open(model.track==null?"home":"mini");
        while(key.wasPressed()){
            if(model.connected)open("home");
            else mc.player.sendMessage(Text.literal(model.t("disconnected")),true);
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
        }catch(RuntimeException invalid){model.notice(model.t("invalid"));}
    }
    private void open(String page){
        MinecraftClient mc=MinecraftClient.getInstance();
        if(!(mc.currentScreen instanceof PlayerScreen))mc.setScreen(new PlayerScreen(model,art,page.equals("mini")?hud:menu));
        model.page(page);
    }
    private void drawHud(DrawContext ctx){
        MinecraftClient mc=MinecraftClient.getInstance();
        if(model==null||!model.connected||mc.options.hudHidden||mc.player==null)return;
        boolean closing=art.folding();
        if(!closing&&model.prefs.overlay==0)return;
        boolean island=closing||model.prefs.overlay==1;
        net.minecraft.item.ItemStack stack=mc.player.getMainHandStack();
        int blocks=island&&stack.getItem() instanceof net.minecraft.item.BlockItem?stack.getCount():0;
        int progress=-1;
        if(island&&mc.player.currentScreenHandler instanceof net.minecraft.screen.GenericContainerScreenHandler){
            net.minecraft.screen.GenericContainerScreenHandler chest=(net.minecraft.screen.GenericContainerScreenHandler)mc.player.currentScreenHandler;
            int slots=chest.getRows()*9,empty=0;
            for(int i=0;i<slots;i++)if(chest.getSlot(i).getStack().isEmpty())empty++;
            if(empty<slots)progress=empty*100/slots;
        }
        if(mc.currentScreen!=null&&progress<0)return;
        boolean module=island&&art.module();
        if(!closing&&!module&&blocks==0&&progress<0&&(model.track==null||model.audio.paused||model.muted))return;
        net.minecraft.client.util.Window win=mc.getWindow();
        int sw=win.getScaledWidth(),sh=win.getScaledHeight();
        boolean songCard=!closing&&model.prefs.overlay==3;
        int pct=island?model.prefs.islandScale():songCard?100:model.prefs.scale;
        int w=Math.min(island?Math.min(sw-8,4*(sh-8)):sw,(int)Math.round(640*pct*.01/win.getScaleFactor())),h=Math.max(1,w/4);
        int x=songCard?0:island?(sw-w)/2:(int)((sw-w)*model.prefs.x);
        int y=island||songCard?4:(int)((sh-h-32)*model.prefs.y);
        int percent=progress;
        boolean timed=(!island&&!songCard)||(island&&model.prefs.has(Settings.WORDS));
        int tick=closing?(int)PlayerModel.now():timed?(int)(model.position()/8):(int)(model.position()/1000);
        hud.style(art);
        hud.draw(ctx,x,y,w,h,model.dirty+31*model.index()+blocks*1000+progress+(module?100000:0)+tick,model.prefs.interval(),
            im->art.hud(im,false,blocks,percent,0));
    }
}
