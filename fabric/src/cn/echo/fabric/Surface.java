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
    private long nextFrame;
    private int cap;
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
    void invalidate(){cap=-1;}
    void warm(Deck art,boolean small,int percent){
        var window=MinecraftClient.getInstance().getWindow();
        int w=small?640:Deck.W,h=small?160:Deck.H;
        double scale=Math.min(percent*.01/window.getScaleFactor(),
            Math.min((window.getScaledWidth()-8.)/w,(window.getScaledHeight()-8.)/h));
        reserve(Math.max(1,(int)Math.round(w*scale)),Math.max(1,(int)Math.round(h*scale)));
        if(!small){
            Thread worker=new Thread(art.homeCache(canvas.getWidth(),canvas.getHeight()),"EchoMusic-backdrop");
            worker.setDaemon(true);worker.start();
        }
        glass.warm();
    }
    private void reserve(int baseW,int baseH){
        MinecraftClient mc=MinecraftClient.getInstance();
        double zoom=mc.getWindow().getScaleFactor();
        double scale=zoom;
        int tw=Math.max(1,(int)Math.round(baseW*scale)),th=Math.max(1,(int)Math.round(baseH*scale));
        if(canvas==null||canvas.getWidth()!=tw||canvas.getHeight()!=th){
            Deck current=deck;release();deck=current;
            canvas=new BufferedImage(tw,th,BufferedImage.TYPE_INT_ARGB);
            previous=new int[tw*th];buffer=org.lwjgl.system.MemoryUtil.memAllocInt(tw*th);
            texture=new NativeImageBackedTexture(tw,th,false);
            mc.getTextureManager().registerTexture(id,texture);
            nextFrame=0;
        }
    }
    void prepare(int baseW,int baseH,int stamp,int interval,Consumer<BufferedImage> render){
        reserve(baseW,baseH);
        int tw=canvas.getWidth(),th=canvas.getHeight();
        // Carry the fractional deadline forward instead of rounding every period to milliseconds.
        long now=System.nanoTime();
        boolean full=nextFrame==0;
        if(full||cap!=interval||stamp!=key&&now+300_000L>=nextFrame){
            long period=interval==250||deck==null?interval*1_000_000L:1_000_000_000L/deck.fps();
            nextFrame=full||cap!=interval||now-nextFrame>=period?now+period:nextFrame+period;
            cap=interval;key=stamp;
            render.accept(canvas);
            if(deck!=null)glass.capture(deck);
            int[] px=((DataBufferInt)canvas.getRaster().getDataBuffer()).getData();
            java.awt.Rectangle rect=full||deck==null?null:deck.damage;
            int first=rect==null?0:Math.max(0,rect.y*th/Deck.H-2);
            int end=rect==null?th:Math.min(th,(rect.y+rect.height)*th/Deck.H+3);
            int x0=rect==null?0:Math.max(0,rect.x*tw/Deck.W-2);
            int x1=rect==null?tw:Math.min(tw,(rect.x+rect.width)*tw/Deck.W+3);
            int top=0,bottom=th,left=0,right=tw;
            if(!full){
                top=th;bottom=0;left=tw;right=0;
                for(int y=first;y<end;y++){
                    int k=y*tw;
                    int changed=java.util.Arrays.mismatch(previous,k+x0,k+x1,px,k+x0,k+x1);
                    if(changed<0)continue;
                    top=Math.min(top,y);bottom=y+1;
                    left=Math.min(left,x0+changed);
                    int last=x1;
                    while(last>right&&previous[k+last-1]==px[k+last-1])last--;
                    right=Math.max(right,last);
                }
                if(bottom<=top)return;
            }
            buffer.clear();
            int stride=right-left;
            if(stride==tw){
                int count=(bottom-top)*tw;
                System.arraycopy(px,top*tw,previous,top*tw,count);
                buffer.put(px,top*tw,count);
            }else for(int y=top;y<bottom;y++){
                int offset=y*tw+left;
                System.arraycopy(px,offset,previous,offset,stride);
                buffer.put(px,offset,stride);
            }
            buffer.flip();
            texture.bindTexture();
            if(full)texture.setFilter(true,false);
            glTexSubImage2D(GL_TEXTURE_2D,0,left,top,stride,bottom-top,GL_BGRA,GL_UNSIGNED_INT_8_8_8_8_REV,buffer);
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
        glass.draw(deck,left,top,w,h,a);
        ctx.drawTexture(id,left,top,w,h,u,0f,pixels,th,tw,th);
        RenderSystem.disableBlend();
        RenderSystem.setShaderColor(1,1,1,1);
    }
    void release(){
        if(!RenderSystem.isOnRenderThread()){RenderSystem.recordRenderCall(this::release);return;}
        if(texture!=null)MinecraftClient.getInstance().getTextureManager().destroyTexture(id);
        if(buffer!=null)org.lwjgl.system.MemoryUtil.memFree(buffer);
        buffer=null;texture=null;canvas=null;previous=null;deck=null;
        glass.close();
    }
}
