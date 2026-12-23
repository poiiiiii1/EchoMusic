package cn.echo.fabric;
import java.awt.image.*;
import static org.lwjgl.opengl.GL12C.*;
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
    private Deck deck;
    private final GlassRenderer glass=new GlassRenderer();
    private java.nio.IntBuffer buffer;
    void style(Deck deck){this.deck=deck;}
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
            previous=new int[tw*th];buffer=org.lwjgl.system.MemoryUtil.memAllocInt(tw*th);
            texture=new NativeImageBackedTexture(tw,th,false);
            mc.getTextureManager().registerTexture(id,texture);
            last=0;
        }
        long now=PlayerModel.now();
        // Limit updates even while moving the mouse. Static menus keep their GPU texture.
        if(last==0||now-last>=interval&&(stamp!=key||now-last>=1500)){
            boolean full=last==0;
            last=now;key=stamp;
            render.accept(canvas);
            int[] px=((DataBufferInt)canvas.getRaster().getDataBuffer()).getData();
            int top=th,bottom=-1;
            java.awt.Rectangle rect=deck==null?null:deck.damage;
            int first=rect==null?0:Math.max(0,rect.y*th/Deck.H-2);
            int end=rect==null?th:Math.min(th,(rect.y+rect.height)*th/Deck.H+3);
            if(full){top=0;bottom=th-1;}
            else for(int y=first;y<end;y++){
                int k=y*tw;
                if(!java.util.Arrays.equals(previous,k,k+tw,px,k,k+tw)){
                    top=Math.min(top,y);bottom=y;
                }
            }
            if(bottom<0)return;
            int offset=top*tw,count=(bottom-top+1)*tw;
            System.arraycopy(px,offset,previous,offset,count);
            buffer.clear().put(px,offset,count).flip();
            texture.bindTexture();
            if(full)texture.setFilter(true,false);
            glTexSubImage2D(GL_TEXTURE_2D,0,0,top,tw,bottom-top+1,GL_BGRA,GL_UNSIGNED_INT_8_8_8_8_REV,buffer);
        }
    }
    void paint(DrawContext ctx,int left,int top,int w,int h,double opacity){
        if(canvas==null||opacity<=0||w<=0||h<=0)return;
        int tw=canvas.getWidth(),th=canvas.getHeight();
        ctx.draw();
        float u=0;int pixels=tw;
        float a=(float)Settings.unit(opacity);
        RenderSystem.setShaderColor(1,1,1,a);
        RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
        glass.draw(deck,left,top,w,h);
        ctx.drawTexture(id,left,top,w,h,u,0f,pixels,th,tw,th);
        RenderSystem.disableBlend();
        RenderSystem.setShaderColor(1,1,1,1);
    }
    void release(){
        if(!RenderSystem.isOnRenderThread()){RenderSystem.recordRenderCall(this::release);return;}
        if(texture!=null)MinecraftClient.getInstance().getTextureManager().destroyTexture(id);
        if(buffer!=null)org.lwjgl.system.MemoryUtil.memFree(buffer);
        buffer=null;texture=null;canvas=null;previous=null;
        glass.close();
    }
}
