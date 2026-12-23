package cn.echo.fabric;

import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.RotationAxis;

final class WorldLyrics {
    static void draw(WorldRenderContext c,PlayerModel m){
        MinecraftClient mc=MinecraftClient.getInstance();
        if(m==null||mc.player==null||mc.options.hudHidden||m.track==null||m.prefs.world==0||m.index()<0||c.consumers()==null)return;
        String line=m.displayedLines().get(m.index()).text;
        MatrixStack pose=c.matrixStack();
        for(int bit=1;bit<=2;bit++){
            if((m.prefs.world&bit)==0)continue;
            boolean sky=bit==2;
            pose.push();
            pose.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-c.camera().getYaw()));
            pose.translate(0,sky?6:mc.player.getY()-c.camera().getPos().y+.035,sky?14:3);
            if(!sky)pose.multiply(RotationAxis.POSITIVE_X.rotationDegrees(90));
            int w=mc.textRenderer.getWidth(line);
            float k=Math.min(sky?.18f:.04f,(sky?18f:4f)/Math.max(1,w));
            pose.scale(-k,-k,k);
            mc.textRenderer.draw(line,-w*.5f,0,0xffedfffa,true,pose.peek().getPositionMatrix(),c.consumers(),TextRenderer.TextLayerType.NORMAL,0,15728880);
            pose.pop();
        }
    }
}
