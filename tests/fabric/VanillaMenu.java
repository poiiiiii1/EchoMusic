package cn.echo.fabric;

import java.io.File;
import java.nio.file.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.ingame.GenericContainerScreen;
import net.minecraft.client.gui.screen.multiplayer.ConnectScreen;
import net.minecraft.client.network.*;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.item.Items;
import net.minecraft.screen.slot.SlotActionType;
import org.lwjgl.glfw.GLFW;

/** Real 1.21.1 client with only the QA probe and Fabric API installed. */
public final class VanillaMenu implements ClientModInitializer {
    private int ticks,step,home;
    private long start;
    public void onInitializeClient(){
        if(new File("isolated-test").isFile())ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }
    private void finish(MinecraftClient mc,String result){
        try{Files.writeString(Path.of("checks.log"),result+System.lineSeparator());}
        catch(Exception ex){throw new RuntimeException(ex);}
        mc.scheduleStop();
    }
    private void tick(MinecraftClient mc){
        if(start==0){
            GLFW.glfwHideWindow(mc.getWindow().getHandle());start=System.currentTimeMillis();
            if(FabricLoader.getInstance().isModLoaded("echomusic")){finish(mc,"Unexpected player mod");return;}
        }
        if(System.currentTimeMillis()-start>60000){finish(mc,"Timeout at "+step);return;}
        ticks++;
        if(step==0&&mc.currentScreen instanceof TitleScreen&&mc.getOverlay()==null){
            var server=new ServerInfo("EchoMusic menu QA","127.0.0.1:25565",ServerInfo.ServerType.OTHER);
            server.setResourcePackPolicy(ServerInfo.ResourcePackPolicy.DISABLED);
            ConnectScreen.connect(mc.currentScreen,mc,ServerAddress.parse(server.address),server,false,null);
            step++;ticks=0;return;
        }
        if(mc.player==null||mc.getNetworkHandler()==null||ticks<16)return;
        if(step==1&&ticks>84&&mc.getOverlay()==null){
            mc.getNetworkHandler().sendChatCommand("music");step++;ticks=0;return;
        }
        if(!(mc.currentScreen instanceof GenericContainerScreen screen))return;
        var menu=screen.getScreenHandler();
        int slot;
        switch(step){
            case 2:
                int count=0;
                for(int i=0;i<54;i++)if(!menu.getSlot(i).getStack().isEmpty())count++;
                if(count!=10||!menu.getSlot(4).getStack().isOf(Items.COMPASS)||!menu.getSlot(10).getStack().isOf(Items.JUKEBOX)){
                    finish(mc,"Unexpected button layout");return;
                }
                try(var im=ScreenshotRecorder.takeScreenshot(mc.getFramebuffer())){im.writeTo(new File("vanilla-menu.png"));}
                catch(Exception ex){throw new RuntimeException(ex);}
                home=menu.syncId;slot=0;break;
            case 3:
                if(menu.syncId!=home){finish(mc,"Empty slot changed the menu");return;}
                slot=7;break;
            case 4:
                if(menu.syncId==home||!menu.getSlot(46).getStack().isOf(Items.ARROW))return;
                slot=46;break;
            case 5:
                if(menu.getSlot(10).getStack().isOf(Items.JUKEBOX))
                    finish(mc,"PASS no player mod, resource packs off, 10 buttons, empty slot inert, queue and return");
                return;
            default:return;
        }
        mc.interactionManager.clickSlot(menu.syncId,slot,0,SlotActionType.PICKUP,mc.player);
        step++;ticks=0;
    }
}
