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
    private GpuMenu menu;
    private boolean menuFailed,hardware,blur;
    private int targetWidth,targetHeight;
    private long resizeAt;
    void style(Deck deck){
        this.deck=deck;
        // Switch tint and background together, even inside the current frame interval.
        if(blur!=deck.blur()){blur=deck.blur();invalidate();}
    }
    Surface(String name){id=Identifier.of("echomusic",name);}
    void draw(DrawContext ctx,int left,int top,int w,int h,int stamp,int interval,Consumer<BufferedImage> render){
        hardware=false;
        prepareRaster(w,h,stamp,interval,render);
        paint(ctx,left,top,w,h,1);
    }
    void invalidate(){
        cap=-1;
        if(menu!=null)menu.cancelTransition();
    }
    void warm(Deck art,boolean small,int percent){
        var window=MinecraftClient.getInstance().getWindow();
        int w=small?640:Deck.W,h=small?160:Deck.H;
        double scale=Math.min(percent*.01/window.getScaleFactor(),
            Math.min((window.getScaledWidth()-8.)/w,(window.getScaledHeight()-8.)/h));
        int baseWidth=Math.max(1,(int)Math.round(w*scale));
        int baseHeight=Math.max(1,(int)Math.round(h*scale));
        if(small)reserve(baseWidth,baseHeight);
        else tryMenu((int)Math.round(baseWidth*window.getScaleFactor()),
                     (int)Math.round(baseHeight*window.getScaleFactor()),null);
        if(art.blur())glass.warm();
    }
    private void reserve(int baseW,int baseH){
        MinecraftClient mc=MinecraftClient.getInstance();
        double scale=mc.getWindow().getScaleFactor();
        int tw=Math.max(1,(int)Math.round(baseW*scale)),th=Math.max(1,(int)Math.round(baseH*scale));
        if(canvas==null||canvas.getWidth()!=tw||canvas.getHeight()!=th){
            releaseRaster();
            canvas=new BufferedImage(tw,th,BufferedImage.TYPE_INT_ARGB);
            previous=new int[tw*th];buffer=org.lwjgl.system.MemoryUtil.memAllocInt(tw*th);
            texture=new NativeImageBackedTexture(tw,th,false);
            mc.getTextureManager().registerTexture(id,texture);
            nextFrame=0;
        }
    }
    void prepare(int baseW,int baseH,int stamp,int interval,Consumer<BufferedImage> render){
        double zoom=MinecraftClient.getInstance().getWindow().getScaleFactor();
        int w=Math.max(1,(int)Math.round(baseW*zoom)),h=Math.max(1,(int)Math.round(baseH*zoom));
        boolean wasHardware=hardware;
        hardware=deck!=null&&deck.fullMenu()&&!menuFailed;
        if(wasHardware!=hardware)invalidate();
        if(hardware){
            long now=System.nanoTime();
            if(w!=targetWidth||h!=targetHeight){
                targetWidth=w;targetHeight=h;resizeAt=now;
            }
            // During a burst of scale changes composite the current layer at the
            // requested size. Rasterize new glyphs once the size has settled.
            boolean settling=wasHardware&&menu!=null&&!menu.sized(w,h)&&now-resizeAt<110_000_000L;
            if(settling){
                w=menu.width();
                h=menu.height();
            }
            boolean resized=menu==null||!menu.sized(w,h);
            if(resized||needsFrame(stamp,interval,now)){
                if(tryMenu(w,h,render))schedule(stamp,interval,now,resized);
                else{hardware=false;invalidate();}
            }
            if(hardware)return;
        }
        prepareRaster(baseW,baseH,stamp,interval,render);
    }
    private void prepareRaster(int baseW,int baseH,int stamp,int interval,Consumer<BufferedImage> render){
        reserve(baseW,baseH);
        int tw=canvas.getWidth(),th=canvas.getHeight();
        // Carry the fractional deadline forward instead of rounding every period to milliseconds.
        long now=System.nanoTime();
        boolean full=nextFrame==0;
        if(needsFrame(stamp,interval,now)){
            schedule(stamp,interval,now,full);
            render.accept(canvas);
            if(blur)glass.capture(deck);
            int[] px=((DataBufferInt)canvas.getRaster().getDataBuffer()).getData();
            java.awt.Rectangle rect=full||deck==null?null:deck.damage;
            int first=rect==null?0:Math.max(0,(int)(rect.y*th/deck.designH)-2);
            int end=rect==null?th:Math.min(th,(int)(rect.getMaxY()*th/deck.designH)+3);
            int x0=rect==null?0:Math.max(0,(int)(rect.x*tw/deck.designW)-2);
            int x1=rect==null?tw:Math.min(tw,(int)(rect.getMaxX()*tw/deck.designW)+3);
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
    private boolean needsFrame(int stamp,int interval,long now){
        return nextFrame==0||cap!=interval||stamp!=key&&now+300_000L>=nextFrame;
    }
    private void schedule(int stamp,int interval,long now,boolean resized){
        long period=interval==250||deck==null?interval*1_000_000L:1_000_000_000L/deck.fps();
        nextFrame=resized||cap!=interval||now-nextFrame>=period?now+period:nextFrame+period;
        cap=interval;key=stamp;
    }
    private boolean tryMenu(int w,int h,Consumer<BufferedImage> render){
        if(menuFailed)return false;
        try{
            if(menu==null)menu=new GpuMenu();
            if(render==null)menu.warm(Math.max(1,w),Math.max(1,h));
            else{
                menu.update(w,h,deck,render);
                if(blur)glass.capture(deck);
            }
            return true;
        }catch(RuntimeException failure){
            if(menu!=null)menu.close();
            menu=null;menuFailed=true;
            System.err.println("EchoMusic menu renderer fallback: "+failure);
            return false;
        }
    }
    void paint(DrawContext ctx,int left,int top,int w,int h,double opacity){
        if((canvas==null&&!hardware)||opacity<=0||w<=0||h<=0)return;
        ctx.draw();
        float u=0;
        float a=(float)Settings.unit(opacity);
        RenderSystem.setShaderColor(1,1,1,a);
        RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
        if(blur)glass.draw(deck,left,top,w,h,a);
        if(hardware)menu.draw(deck,left,top,w,h,a);
        else ctx.drawTexture(id,left,top,w,h,u,0f,canvas.getWidth(),canvas.getHeight(),canvas.getWidth(),canvas.getHeight());
        RenderSystem.disableBlend();
        RenderSystem.setShaderColor(1,1,1,1);
    }
    void release(){
        if(!RenderSystem.isOnRenderThread()){RenderSystem.recordRenderCall(this::release);return;}
        releaseRaster();
        if(menu!=null)menu.close();
        menu=null;hardware=false;menuFailed=false;blur=false;targetWidth=targetHeight=0;deck=null;nextFrame=0;
        glass.close();
    }
    private void releaseRaster(){
        if(texture!=null)MinecraftClient.getInstance().getTextureManager().destroyTexture(id);
        if(buffer!=null)org.lwjgl.system.MemoryUtil.memFree(buffer);
        buffer=null;texture=null;canvas=null;previous=null;
    }
}
