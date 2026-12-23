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
    private int[] previous;
    Identifier id(){return id;}
    Surface(String name){id=Identifier.of("echomusic",name);}
    void draw(DrawContext ctx,int left,int top,int w,int h,int stamp,int interval,Consumer<BufferedImage> render){
        prepare(w,h,stamp,interval,render);
        paint(ctx,left,top,w,h,1);
    }
    void prepare(int baseW,int baseH,int stamp,int interval,Consumer<BufferedImage> render){
        MinecraftClient mc=MinecraftClient.getInstance();
        double zoom=mc.getWindow().getScaleFactor();
        double scale=zoom;
        int tw=Math.max(1,(int)Math.round(baseW*scale)),th=Math.max(1,(int)Math.round(baseH*scale));
        if(canvas==null||canvas.getWidth()!=tw||canvas.getHeight()!=th){
            release();
            canvas=new BufferedImage(tw,th,BufferedImage.TYPE_INT_ARGB);
            previous=new int[tw*th];
            texture=new NativeImageBackedTexture(tw,th,false);
            mc.getTextureManager().registerTexture(id,texture);
            last=0;
        }
        long now=PlayerModel.now();
        // Limit updates even while moving the mouse. Static menus keep their GPU texture.
        if(last==0||now-last>=interval&&(stamp!=key||now-last>=500)){
            boolean full=last==0;
            last=now;key=stamp;
            render.accept(canvas);
            int[] px=((DataBufferInt)canvas.getRaster().getDataBuffer()).getData();
            NativeImage data=texture.getImage();
            int i=0,x0=tw,y0=th,x1=-1,y1=-1;
            for(int y=0;y<th;y++)for(int x=0;x<tw;x++){
                int v=px[i];
                if(!full&&v==previous[i]){i++;continue;}
                previous[i++]=v;
                x0=Math.min(x0,x);x1=Math.max(x1,x);y0=Math.min(y0,y);y1=y;
                data.setColor(x,y,(v&0xff00ff00)|((v&255)<<16)|((v>>>16)&255));
            }
            if(x1<0)return;
            if(full){texture.upload();texture.setFilter(true,false);}
            else{
                texture.bindTexture();
                data.upload(0,x0,y0,x0,y0,x1-x0+1,y1-y0+1,false,false);
            }
        }
    }
    void paint(DrawContext ctx,int left,int top,int w,int h,double opacity){
        if(canvas==null||opacity<=0||w<=0||h<=0)return;
        int tw=canvas.getWidth(),th=canvas.getHeight();
        float u=0;int pixels=tw;
        float a=(float)Settings.unit(opacity);
        RenderSystem.setShaderColor(1,1,1,a);
        RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
        ctx.drawTexture(id,left,top,w,h,u,0f,pixels,th,tw,th);
        RenderSystem.disableBlend();
        RenderSystem.setShaderColor(1,1,1,1);
    }
    void release(){
        if(texture!=null)MinecraftClient.getInstance().getTextureManager().destroyTexture(id);
        texture=null;canvas=null;previous=null;
    }
}
