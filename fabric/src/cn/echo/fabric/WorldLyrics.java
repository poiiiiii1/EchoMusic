package cn.echo.fabric;

import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.*;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.*;

final class WorldLyrics {
    private final Surface texture=new Surface("scene_lyrics");
    private Vec3d anchor;
    private float yaw;
    private long revision;
    private Object dimension;
    void release(){texture.release();anchor=null;dimension=null;}
    void draw(WorldRenderContext c,PlayerModel m,Deck art){
        MinecraftClient mc=MinecraftClient.getInstance();
        if(m==null||mc.player==null||mc.options.hudHidden||m.track==null||m.prefs.world==0||m.index()<0||c.consumers()==null)return;
        Vec3d camera=c.camera().getPos();
        int mode=m.prefs.world;
        if(mode==4&&(anchor==null||dimension!=mc.world||revision!=m.prefs.pinRevision)){
            yaw=c.camera().getYaw();double angle=Math.toRadians(yaw);
            anchor=camera.add(-Math.sin(angle)*5,0,Math.cos(angle)*5);
            revision=m.prefs.pinRevision;dimension=mc.world;
        }
        if(mode==4&&anchor.squaredDistanceTo(camera)>1600)return;
        int width=(int)Math.ceil(1280/mc.getWindow().getScaleFactor());
        texture.prepare(width,width/4,(int)(m.position()/8)+31*m.dirty,m.prefs.interval(),art::worldPanel);
        MatrixStack pose=c.matrixStack();
        VertexConsumer out=c.consumers().getBuffer(RenderLayer.getEntityTranslucentEmissive(texture.id()));
        for(int bit=1;bit<=4;bit*=2){
            if((mode&bit)==0)continue;
            boolean sky=bit==2;
            pose.push();
            try{
                if(bit==4){
                    pose.translate(anchor.x-camera.x,anchor.y-camera.y+1.05,anchor.z-camera.z);
                    pose.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-yaw));
                }else{
                    pose.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-c.camera().getYaw()));
                    pose.translate(0,sky?6:mc.player.getY()-camera.y+.035,sky?14:3);
                    if(!sky)pose.multiply(RotationAxis.POSITIVE_X.rotationDegrees(90));
                }
                float w=sky?7f:bit==4?2.65f:1.9f,h=w/4;
                vertex(out,pose,w,h,0,0);vertex(out,pose,w,-h,0,1);
                vertex(out,pose,-w,-h,1,1);vertex(out,pose,-w,h,1,0);
            }finally{pose.pop();}
        }
    }
    private static void vertex(VertexConsumer out,MatrixStack pose,float x,float y,float u,float v){
        out.vertex(pose.peek().getPositionMatrix(),x,y,0).color(255,255,255,255).texture(u,v)
            .overlay(OverlayTexture.DEFAULT_UV).light(15728880).normal(pose.peek(),0,0,-1);
    }
}
