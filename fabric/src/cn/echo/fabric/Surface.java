package cn.echo.fabric;
import java.awt.image.*;
import java.util.function.Consumer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.*;
import net.minecraft.util.Identifier;
import com.mojang.blaze3d.systems.RenderSystem;

final class Surface {
    private NativeImageBackedTexture texture;
    private BufferedImage canvas;
    private final Identifier id;
    private long last;
    private int key;
    Surface(String name){id=Identifier.of("echomusic",name);}
    void draw(DrawContext ctx,int left,int top,int w,int h,int stamp,int interval,Consumer<BufferedImage> render){
        scaled(ctx,left,top,w,h,w,h,stamp,interval,render);
    }
    void scaled(DrawContext ctx,int left,int top,int w,int h,int baseW,int baseH,int stamp,int interval,Consumer<BufferedImage> render){
        prepare(baseW,baseH,stamp,interval,render);
        paint(ctx,left,top,w,h,1);
    }
    void prepare(int baseW,int baseH,int stamp,int interval,Consumer<BufferedImage> render){
        MinecraftClient mc=MinecraftClient.getInstance();
        double zoom=mc.getWindow().getScaleFactor();
        double scale=Math.min(zoom,1440d/Math.max(1,baseW));
        int tw=Math.max(1,(int)Math.round(baseW*scale)),th=Math.max(1,(int)Math.round(baseH*scale));
        if(canvas==null||canvas.getWidth()!=tw||canvas.getHeight()!=th){
            release();
            canvas=new BufferedImage(tw,th,BufferedImage.TYPE_INT_ARGB);
            texture=new NativeImageBackedTexture(tw,th,false);
            mc.getTextureManager().registerTexture(id,texture);
            last=0;
        }
        long now=PlayerModel.now();
        if(last==0||stamp!=key||interval>0&&now-last>=interval){
            last=now;key=stamp;
            render.accept(canvas);
            int[] px=((DataBufferInt)canvas.getRaster().getDataBuffer()).getData();
            NativeImage data=texture.getImage();
            int i=0;
            for(int y=0;y<th;y++)for(int x=0;x<tw;x++){
                int v=px[i++];
                data.setColor(x,y,(v&0xff00ff00)|((v&255)<<16)|((v>>>16)&255));
            }
            texture.upload();texture.setFilter(true,false);
        }
    }
    void paint(DrawContext ctx,int left,int top,int w,int h,double opacity){
        region(ctx,left,top,w,h,opacity,0,1);
    }
    void region(DrawContext ctx,int left,int top,int w,int h,double opacity,double from,double to){
        if(canvas==null||opacity<=0||w<=0||h<=0)return;
        int tw=canvas.getWidth(),th=canvas.getHeight();
        float u=(float)(tw*Settings.unit(from));
        int pixels=Math.max(1,(int)Math.round(tw*Settings.unit(to)-u));
        float a=(float)Settings.unit(opacity);
        RenderSystem.setShaderColor(1,1,1,a);
        RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
        ctx.drawTexture(id,left,top,w,h,u,0f,pixels,th,tw,th);
        RenderSystem.disableBlend();
        RenderSystem.setShaderColor(1,1,1,1);
    }
    BufferedImage pixels(){return canvas;}
    void release(){
        if(texture!=null)MinecraftClient.getInstance().getTextureManager().destroyTexture(id);
        texture=null;canvas=null;
    }
}
