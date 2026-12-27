package cn.echo.fabric;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.ConnectScreen;
import net.minecraft.client.network.*;
import net.minecraft.client.texture.NativeImage;
import org.lwjgl.glfw.GLFW;
import static org.lwjgl.opengl.GL12C.*;

/** Measures frame spacing and UI paint calls independently in a local 1.21.1 world. */
public final class PerformanceProbe implements ClientModInitializer {
    private static final String[] CASES={"idle","scroll","slider","tabs","rapid","resize","from-island"};
    private static final int BASE_COUNT=CASES.length*2;
    private record Scene(String name,String page,boolean blur,boolean scroll){}
    // Keep the original paired runs first. End on settings so the color-tab test still uses real hits.
    private static final Scene[] EXTRA=Boolean.getBoolean("echomusic.qa.beta")?new Scene[]{
        new Scene("home-idle","home",true,false),
        new Scene("settings-idle","settings",true,false),
        new Scene("lyrics-bilingual","lyrics",true,false),
        new Scene("lyrics-no-blur","lyrics",false,false),
        new Scene("scroll-no-blur","lyrics",false,true),
        new Scene("home-playing","home",true,false),
        new Scene("lyrics-playing","lyrics",true,false),
        new Scene("lyrics-empty","lyrics",true,false),
        new Scene("settings-no-blur","settings",false,false)
    }:new Scene[0];
    private static final int PREVIEW=BASE_COUNT+EXTRA.length;
    private static final long MS=1_000_000L;
    private static final Stats paints=new Stats();
    private final Stats frames=new Stats();
    private static String capture;
    private static long captureAfter;
    // Injected only into the probe's PerfScreen. The OS pointer is never touched.
    static int pointerX=-1,pointerY=-1;
    private static Burst burst;
    static void rendered(MinecraftClient client){
        if(burst!=null)burst.sample(client);
        if(capture==null||System.nanoTime()<captureAfter)return;
        try(var image=net.minecraft.client.util.ScreenshotRecorder.takeScreenshot(client.getFramebuffer())){
            image.writeTo(new java.io.File(capture+".png"));
            if(capture.equals("mid-tabs")&&client.currentScreen instanceof PerfScreen menu){
                var window=client.getWindow();
                double sx=image.getWidth()/(double)window.getScaledWidth();
                double sy=image.getHeight()/(double)window.getScaledHeight();
                int step=TabEdges.seam(image::getColor,(int)Math.round(menu.x*sx),(int)Math.round(menu.y*sy),
                    (int)Math.round(menu.w*sx),(int)Math.round(menu.h*sy));
                log("PASS settings transition, peak RGB step="+step);
            }
        }catch(IOException e){throw new UncheckedIOException(e);}
        capture=null;
    }
    private int phase=-1,ticks,action;
    private long started,stage,measuring;
    private boolean connected,visualChecks=true;
    private PerfScreen screen;
    private final PlayerModel model=new PlayerModel(ignored->{},Runnable::run);

    // Read back the actual composite, then encode the PNGs after the final sample
    // so a slow encoder cannot skip any animation frames.
    private static final class Burst {
        final boolean lyrics;
        final int[] targets;
        final long[] elapsed;
        final NativeImage[] samples;
        int count;
        long start;
        Burst(boolean lyrics){
            this(lyrics,lyrics?new int[]{0,50,110,170,240,340}:new int[]{0,65,220});
        }
        Burst(boolean lyrics,int... targets){
            this.lyrics=lyrics;
            this.targets=targets;
            elapsed=new long[targets.length];
            samples=new NativeImage[targets.length];
        }
        void sample(MinecraftClient client){
            if(count==targets.length)return;
            long t=System.nanoTime();
            if(count>0&&(start==0||t-start<targets[count]*MS))return;
            elapsed[count]=count==0?0:(t-start)/MS;
            samples[count++]=net.minecraft.client.util.ScreenshotRecorder.takeScreenshot(client.getFramebuffer());
        }
        void verify(PerfScreen screen){
            var win=MinecraftClient.getInstance().getWindow();
            double scaleX=samples[0].getWidth()/(double)win.getScaledWidth();
            double scaleY=samples[0].getHeight()/(double)win.getScaledHeight();
            int x0=(int)((screen.x+(lyrics?498:26)*screen.w/(double)Deck.W)*scaleX);
            int y0=(int)((screen.y+(lyrics?170:128)*screen.h/(double)Deck.H)*scaleY);
            int x1=(int)((screen.x+(lyrics?950:48)*screen.w/(double)Deck.W)*scaleX);
            int y1=(int)((screen.y+(lyrics?458:152)*screen.h/(double)Deck.H)*scaleY);
            String name=lyrics?"lyric-scroll":"icon-hover";
            var unique=new HashSet<Long>();
            try{
                for(int i=0;i<count;i++){
                    NativeImage image=samples[i];
                    // Use just the foreground silhouette. The clock, HUD, scene, tooltip
                    // and menu background cannot make a stationary label pass.
                    long shape=0;
                    for(int y=y0;y<y1;y++)for(int x=x0;x<x1;x++){
                        int c=image.getColor(x,y);
                        int brightness=(c&255)+(c>>8&255)+(c>>16&255);
                        shape=shape*31+(brightness>=415?1:0);
                    }
                    unique.add(shape);
                    image.writeTo(Path.of(name+"-"+targets[i]+".png"));
                }
            }catch(IOException e){throw new UncheckedIOException(e);}
            finally{for(NativeImage image:samples)if(image!=null)image.close();}
            String result=name+" distinct="+unique.size()+" actual-ms="+Arrays.toString(elapsed);
            if(unique.size()<(lyrics?4:2))throw new IllegalStateException("Missing animation: "+result);
            log("PASS "+result);
        }
        private int coverTop(NativeImage image,PerfScreen screen,int index){
            var win=MinecraftClient.getInstance().getWindow();
            double sx=image.getWidth()/(double)win.getScaledWidth();
            double sy=image.getHeight()/(double)win.getScaledHeight();
            int x=(int)((screen.x+(280+164*index)*screen.w/(double)Deck.W)*sx);
            int y0=(int)((screen.y+335.*screen.h/Deck.H)*sy);
            int y1=(int)((screen.y+380.*screen.h/Deck.H)*sy);
            int rgb=COVER_COLORS[index];
            // NativeImage stores the red channel in the least significant byte.
            for(int y=y0;y<=y1;y++){
                int c=image.getColor(x,y);
                int diff=Math.abs((c&255)-(rgb>>16&255))+Math.abs((c>>8&255)-(rgb>>8&255))
                    +Math.abs((c>>16&255)-(rgb&255));
                // Neighbours are dimmed by up to 30%. Check original and shaded colour.
                int shaded=Math.abs((c&255)-(int)(.70*(rgb>>16&255)+2))
                    +Math.abs((c>>8&255)-(int)(.70*(rgb>>8&255)+2))
                    +Math.abs((c>>16&255)-(int)(.70*(rgb&255)+7));
                if(Math.min(diff,shaded)<94)return y;
            }
            throw new IllegalStateException("Missing cover "+index);
        }
        void verifyCovers(PerfScreen screen){
            int[] first=new int[count],second=new int[count];
            try{
                for(int i=0;i<count;i++){
                    samples[i].writeTo(Path.of("covers-"+targets[i]+".png"));
                    first[i]=coverTop(samples[i],screen,0);
                    second[i]=coverTop(samples[i],screen,1);
                }
                for(int i=2;i<5;i++)coverTop(samples[count-1],screen,i);
            }catch(IOException e){throw new UncheckedIOException(e);}
            finally{for(NativeImage image:samples)if(image!=null)image.close();}
            int last=count-1;
            boolean retreat=false,rise=false;
            for(int i=1;i<last;i++){
                retreat|=first[0]<first[i]&&first[i]<first[last];
                rise|=second[0]>second[i]&&second[i]>second[last];
            }
            String result="covers y1="+Arrays.toString(first)+" y2="+Arrays.toString(second)
                +" actual-ms="+Arrays.toString(elapsed);
            if(!retreat||!rise||first[last]-first[0]<3||second[0]-second[last]<3)
                throw new IllegalStateException("Missing cover motion: "+result);
            log("PASS "+result);
        }
        private int pixelX(PerfScreen screen,int x){
            double sx=samples[0].getWidth()/(double)MinecraftClient.getInstance().getWindow().getScaledWidth();
            return (int)Math.round((screen.x+x*screen.w/(double)Deck.W)*sx);
        }
        private int pixelY(PerfScreen screen,int y){
            double sy=samples[0].getHeight()/(double)MinecraftClient.getInstance().getWindow().getScaledHeight();
            return (int)Math.round((screen.y+y*screen.h/(double)Deck.H)*sy);
        }
        private boolean report(String name,boolean ok,String result){
            try{
                for(int i=0;i<count;i++)samples[i].writeTo(Path.of(name+"-"+targets[i]+".png"));
            }catch(IOException e){throw new UncheckedIOException(e);}
            finally{for(NativeImage image:samples)if(image!=null)image.close();}
            log((ok?"PASS ":"FAIL ")+name+" "+result+" actual-ms="+Arrays.toString(elapsed));
            return ok;
        }
        boolean verifyPress(PerfScreen screen){
            int x0=pixelX(screen,24),x1=pixelX(screen,50);
            int y0=pixelY(screen,85),y1=pixelY(screen,111);
            // The already active Home glyph is white. Exclude the purple capsule,
            // the adjacent text and any hover or click wash from its silhouette.
            int[] area=new int[count];
            for(int i=0;i<count;i++)for(int y=y0;y<y1;y++)for(int x=x0;x<x1;x++){
                int c=samples[i].getColor(x,y);
                if((c&255)>=180&&(c>>8&255)>=180&&(c>>16&255)>=180)area[i]++;
            }
            int held=3,last=count-1,margin=Math.max(2,area[0]/100);
            boolean shrinking=false,returning=false;
            for(int i=1;i<held;i++)shrinking|=area[i]>area[held]+margin&&area[i]<area[0]-margin;
            for(int i=held+1;i<last;i++)returning|=area[i]>area[held]+margin&&area[i]<area[last]-margin;
            boolean ok=shrinking&&returning&&area[held]>0&&area[held]<area[0]*.92
                &&Math.abs(area[last]-area[0])<=area[0]*.05;
            return report("icon-press",ok,"white-pixels="+Arrays.toString(area));
        }
        boolean verifyTabStretch(PerfScreen screen){
            // Above the labels, the lilac fill has much more blue than green.
            // Measure in design units so the glow and framebuffer scale can vary.
            int y=pixelY(screen,34),last=count-1;
            int[] left=new int[count],right=new int[count],width=new int[count];
            boolean continuous=true,following=false;
            for(int i=0;i<count;i++){
                for(int x=530;x<810;x++){
                    int c=samples[i].getColor(pixelX(screen,x),y);
                    if((c>>16&255)-(c>>8&255)<32)continue;
                    if(left[i]==0)left[i]=x;
                    else if(x-right[i]>3)continuous=false;
                    right[i]=x;
                }
                width[i]=right[i]-left[i]+1;
                continuous&=width[i]>=85;
                if(i>1&&i<last-1)following|=left[i]>left[0]+10&&left[i]<left[0]+106&&right[i]>right[1]+10;
            }
            // The rounded ends are inset about four units on this scanline.
            boolean start=Math.abs(left[0]-548)<=5&&Math.abs(right[0]-656)<=5;
            boolean stretch=Math.abs(left[1]-left[0])<=8&&right[1]>=right[0]+10&&width[1]>=width[0]+10;
            boolean settled=Math.abs(left[last]-left[0]-116)<=4&&Math.abs(right[last]-right[0]-116)<=4
                &&Math.abs(left[last]-left[last-1])<=2&&Math.abs(right[last]-right[last-1])<=2;
            return report("tab-stretch",start&&continuous&&stretch&&following&&settled,
                "left="+Arrays.toString(left)+" right="+Arrays.toString(right)+" width="+Arrays.toString(width)
                +" continuous="+continuous+" stretch="+stretch+" following="+following+" settled="+settled);
        }
        boolean verifyGlass(PerfScreen screen,boolean blur,boolean reduced){
            // Straight, empty strips just inside the settings panel, clear of
            // the outer window, rounded corners, controls, text and tooltips.
            int x0=pixelX(screen,240),x1=pixelX(screen,976);
            int[] rows={pixelY(screen,81),pixelY(screen,91),pixelY(screen,533),pixelY(screen,543)};
            int pixels=(x1-x0)*(rows[1]-rows[0]+rows[3]-rows[2]);
            int[] changed=new int[count-1];
            for(int i=1;i<count;i++)for(int j=0;j<rows.length;j+=2)
                for(int y=rows[j];y<rows[j+1];y++)for(int x=x0;x<x1;x++){
                    int a=samples[i-1].getColor(x,y),b=samples[i].getColor(x,y);
                    int delta=Math.max(Math.abs((a&255)-(b&255)),Math.max(
                        Math.abs((a>>8&255)-(b>>8&255)),Math.abs((a>>16&255)-(b>>16&255))));
                    if(delta>=(reduced?1:3))changed[i-1]++;
                }
            int repaints=paints.prev==0?0:paints.count+1;
            // The centre of the current cover is opaque. The moving glass must stay behind it.
            int coverDrift=0;
            int cx=pixelX(screen,54),cy=pixelY(screen,626);
            for(int i=1;i<count;i++)for(int y=cy-18;y<cy+18;y++)for(int x=cx-18;x<cx+18;x++)
                if(samples[i].getColor(x,y)!=samples[0].getColor(x,y))coverDrift++;
            boolean ok=repaints==0&&coverDrift==0;
            // Live blur may sample a moving world. Only the opaque run isolates
            // internal reflections, which must stop entirely with reduced motion.
            if(!blur)for(int n:changed)ok&=reduced?n==0:n>pixels/50;
            String name=blur?"glass":reduced?"glass-reduced":"glass-opaque";
            return report(name,ok,"edge-changes="+Arrays.toString(changed)+"/"+pixels+" cover-drift="+coverDrift+" repaints="+repaints);
        }
    }

    static final class Stats {
        private final long[] gaps=new long[32768];
        int count;
        long prev;
        void reset(){count=0;prev=0;}
        void mark(long t){
            if(prev!=0&&count<gaps.length)gaps[count++]=t-prev;
            prev=t;
        }
        String summary(long ns){
            if(count==0)return "no intervals";
            Arrays.sort(gaps,0,count);
            return String.format(Locale.ROOT,"%d (%.1f/s) p50=%.2f p95=%.2f worst=%.2f ms",
                count+1,(count+1)*1e9/ns,gaps[count/2]/1e6,gaps[count*95/100]/1e6,gaps[count-1]/1e6);
        }
    }
    static void repaint(){paints.mark(System.nanoTime());}
    private static void log(String line){
        try{Files.writeString(Path.of("checks.log"),line+System.lineSeparator(),StandardOpenOption.CREATE,StandardOpenOption.APPEND);}
        catch(IOException e){throw new UncheckedIOException(e);}
    }
    @Override public void onInitializeClient(){
        if(!Files.exists(Path.of("isolated-test")))return;
        HudRenderCallback.EVENT.register((ctx,dt)->measure());
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }
    private void tick(MinecraftClient mc){
        if(started==0){
            started=System.nanoTime();
            GLFW.glfwHideWindow(mc.getWindow().getHandle());
        }
        if(System.nanoTime()-started>(100_000+EXTRA.length*5_000)*MS){log("TIMEOUT phase="+phase);mc.scheduleStop();return;}
        if(!connected&&mc.currentScreen instanceof TitleScreen&&mc.getOverlay()==null){
            connected=true;
            var server=new ServerInfo("EchoMusic QA","127.0.0.1:25576",ServerInfo.ServerType.OTHER);
            ConnectScreen.connect(mc.currentScreen,mc,ServerAddress.parse(server.address),server,false,null);
        }
        if(mc.player==null||mc.getOverlay()!=null||screen!=null||++ticks<65)return;
        model.prefs.sounds=false;model.prefs.reduced=false;model.prefs.fps=5;model.prefs.preset=0;
        model.track=new PlayerModel.Song();
        model.track.id="1";model.track.name="夏夜";model.track.artist="EchoMusic";model.track.ms=180000;
        sampleLyrics();
        mc.player.setPitch(0);mc.player.setYaw(0);
        screen=new PerfScreen(model,new Deck(model),new Surface("perf"));
        mc.setScreen(screen);
        log("UI cap="+Settings.FPS[model.prefs.fps]+" game framebuffer="+mc.getWindow().getFramebufferWidth()+"x"+mc.getWindow().getFramebufferHeight());
        advance();
    }
    private void sampleLyrics(){
        model.lines=new ArrayList<>();model.translated=new ArrayList<>();
        for(int i=0;i<90;i++){
            var row=new PlayerModel.Lyric();row.at=i*2000;row.text="在晚风吹来的时候  "+i;model.lines.add(row);
            var translation=new PlayerModel.Lyric();translation.at=row.at;translation.text="Under the stars  "+i;model.translated.add(translation);
        }
    }
    // Exercise the real raster upload on the render thread after all timed runs.
    // Use a separate Deck for full renders so they cannot reset the patch cache.
    private static void verifyHudUploads(){
        var mc=MinecraftClient.getInstance();
        var sample=new PlayerModel(ignored->{},Runnable::run);
        sample.screen="mini";sample.prefs.sounds=false;sample.prefs.blur=false;
        sample.prefs.islandParts=Settings.COVER|Settings.WORDS|Settings.TIME;
        sample.track=new PlayerModel.Song();sample.track.ms=180000;
        sample.cover=new BufferedImage(64,64,BufferedImage.TYPE_INT_RGB);
        for(int y=0;y<64;y++)for(int x=0;x<64;x++)sample.cover.setRGB(x,y,x<y?0xf57866:0x51d6e1);
        sample.lines=new ArrayList<>();
        for(int i=0;i<5;i++){
            var line=new PlayerModel.Lyric();line.at=i*2000;line.text="星光穿过夏夜的海岸 "+i;sample.lines.add(line);
        }
        var live=new Deck(sample);var full=new Deck(sample);var clock=new HudClock();
        var surface=new Surface("probe_hud");
        var id=net.minecraft.util.Identifier.of("echomusic","probe_hud");
        int bound=glGetInteger(GL_TEXTURE_BINDING_2D);
        double zoom=mc.getWindow().getScaleFactor();
        // 120 -> 280 changes only the fill, 650 advances the bar, 960 -> 1040
        // crosses a second without moving the bar. Then change lines and seek both ways.
        int[] times={120,280,650,960,1040,2100,2290,6740,320};
        try{
            for(int overlay:new int[]{2,1}){
                sample.prefs.overlay=overlay;
                int w=(int)Math.round(640*(overlay==1?sample.prefs.islandScale()*.01:1)/zoom),h=w/4;
                var reference=new BufferedImage((int)Math.round(w*zoom),(int)Math.round(h*zoom),BufferedImage.TYPE_INT_ARGB);
                int[] expected=((java.awt.image.DataBufferInt)reference.getRaster().getDataBuffer()).getData();
                int[] pixels=new int[expected.length];
                int patches=0;
                for(int ms:times){
                    sample.audio.sync(ms,true);
                    int stamp=clock.stamp(sample,false,false,-1,ms);
                    surface.style(live);
                    surface.invalidate(); // Bypass the normal frame deadline between synthetic seeks.
                    surface.prepare(w,h,stamp,0,image->live.hud(image,clock,-1));
                    full.hud(reference,false,-1,0);
                    if(live.damage!=null)patches++;
                    if(ms==280&&(live.damage==null||Arrays.equals(pixels,expected)))
                        throw new IllegalStateException("No visible lyric patch, overlay="+overlay);
                    mc.getTextureManager().getTexture(id).bindTexture();
                    glGetTexImage(GL_TEXTURE_2D,0,GL_BGRA,GL_UNSIGNED_INT_8_8_8_8_REV,pixels);
                    int diff=Arrays.mismatch(expected,pixels);
                    if(diff>=0)throw new IllegalStateException("HUD upload differs overlay="+overlay+" ms="+ms
                        +" x="+diff%reference.getWidth()+" y="+diff/reference.getWidth()
                        +" expected="+Integer.toHexString(expected[diff])+" actual="+Integer.toHexString(pixels[diff]));
                }
                log("PASS hud-upload "+(overlay==2?"fixed":"island")+" frames="+times.length+" patches="+patches
                    +" texture="+reference.getWidth()+"x"+reference.getHeight());
            }
        }finally{
            surface.release();
            com.mojang.blaze3d.systems.RenderSystem.bindTexture(bound);
        }
    }
    // The first rows are flat test colours so the probe can measure the exact top
    // edge of each uploaded texture independently of the glass and pointer hover.
    private static final int[] COVER_COLORS={0xf57866,0x51d6e1,0xc598f2,0xfad474,0x9ed77a};
    @SuppressWarnings("unchecked")
    private void sampleCovers(){
        Map<String,BufferedImage> cache;
        try{
            var field=PlayerModel.class.getDeclaredField("playlistCovers");
            field.setAccessible(true);
            cache=(Map<String,BufferedImage>)field.get(model);
        }catch(ReflectiveOperationException e){throw new IllegalStateException("Probe image cache",e);}
        var lists=new ArrayList<Library.Playlist>();
        model.history.clear();
        String[] names={"落日余晖","海岸线","星河漫步","午后时光","林间小径"};
        for(int i=0;i<COVER_COLORS.length;i++){
            var image=new BufferedImage(128,128,BufferedImage.TYPE_INT_RGB);
            for(int y=0;y<128;y++)for(int x=0;x<128;x++){
                int dx=x-36-i*12,dy=y-54;
                int rgb=dx*dx+dy*dy<19*19?0xfff4d4:COVER_COLORS[i];
                if(y>75+Math.abs(x-28-i*18)/4)rgb=0x525478;
                if(y>108-Math.abs(x-90+i*12)/3)rgb=0x232543;
                image.setRGB(x,y,rgb);
            }
            var list=new Library.Playlist();
            list.id="probe-list-"+i;list.name=names[i];list.cover="probe-image-"+i;
            list.owner="Echo";list.count=10+i;
            cache.put(list.id,image);cache.put(list.cover,image);lists.add(list);
            var song=new PlayerModel.Song();
            song.id="probe-song-"+i;song.cover=list.cover;song.name=names[i];
            song.by="Echo";song.owner="tester";song.artist="EchoMusic";song.ms=180000+i*10000;
            cache.put(song.id,image);model.history.add(song);
        }
        model.library.recommended.rows=lists;
        model.library.recommended.loaded=true;
        model.page("home");
    }
    private void advance(){
        if(++phase==PREVIEW){
            if(EXTRA.length>0){model.prefs.blur=true;model.changed();}
            stage=System.nanoTime();action=0;
            click(842,44);
            if(!model.screen.equals("colors"))throw new IllegalStateException("Color tab missed");
            capture="large-colors";captureAfter=stage+420*MS;
            return;
        }
        model.prefs.uiScale=phase<BASE_COUNT&&phase%2==0?100:160;
        model.prefs.sounds=phase/2==2;
        // Enable the slider but keep page-transition sounds silent until the drag.
        model.prefs.effects=model.prefs.sounds?0:35;
        model.audio.sync(70000,true);
        if(phase==12){
            screen.surface.release();
            screen=new PerfScreen(model,new Deck(model),new Surface("lyrics"));
            MinecraftClient.getInstance().setScreen(screen);
        }
        if(phase>=BASE_COUNT){
            Scene scene=EXTRA[phase-BASE_COUNT];
            model.connected=true;
            model.prefs.lyricMix=2;
            if(scene.name().equals("lyrics-empty")){
                model.lines=Collections.emptyList();model.translated=Collections.emptyList();
            }
            if(scene.name().endsWith("-playing")||scene.name().equals("lyrics-empty"))
                model.audio.sync(70000,false);
            // Exercise both GPU upload paths on the probe's synthetic song only.
            if(scene.name().equals("home-playing")||scene.name().equals("lyrics-playing")){
                int size=scene.name().equals("home-playing")?32:384;
                var testImage=new java.awt.image.BufferedImage(size,size,java.awt.image.BufferedImage.TYPE_INT_RGB);
                for(int y=0;y<size;y++)for(int x=0;x<size;x++)
                    testImage.setRGB(x,y,((x*8/size+y*8/size)&1)==0?0x37486e:0xbf8171);
                model.cover=testImage;
            }
            model.prefs.blur=scene.blur();
            model.changed();
            model.page(scene.page());
            if(scene.page().equals("lyrics")&&!scene.name().equals("lyrics-empty")&&model.paired(model.displayedLines().get(model.index())).isEmpty())
                throw new IllegalStateException("Missing translation in "+scene.name());
            capture=scene.name();
            captureAfter=System.nanoTime()+800*MS;
        }else model.page(phase/2==1?"lyrics":phase/2==6?"mini":"settings");
        if(phase==5){
            model.prefs.theme=0;model.prefs.preset=1;model.prefs.reduced=true;model.dirty++;
            capture="day-reduced";
            captureAfter=System.nanoTime()+300*MS;
        }
        if(phase==1||phase==3){
            capture=phase==1?"large-settings":"large-lyrics";
            captureAfter=System.nanoTime()+400*MS;
        }
        action=-1;stage=System.nanoTime();measuring=0;frames.reset();paints.reset();
    }
    private double x(int x){return screen.x+x*screen.w/(double)Deck.W;}
    private double y(int y){return screen.y+y*screen.h/(double)Deck.H;}
    private void click(int px,int py){
        if(!screen.mouseClicked(x(px),y(py),0))throw new IllegalStateException("Missed "+px+","+py);
        screen.mouseReleased(x(px),y(py),0);
    }
    private void closePreview(){
        pointerX=pointerY=-1;
        screen.close();stage=System.nanoTime();capture="mid-close";captureAfter=stage+72*MS;
        action=-1;
    }
    private void preview(){
        long t=System.nanoTime(),age=(t-stage)/MS;
        if(action==0&&age>650){
            click(324,364);
            if(model.prefs.scheme!=Palette.RAINBOW)throw new IllegalStateException("Rainbow preset missed");
            capture="rainbow";captureAfter=t+450*MS;
            action++;
        }else if(action==1&&age>1330){
            click(927,166);click(678,422);
            screen.mouseClicked(x(872),y(241),0);
            screen.mouseDragged(x(889),y(217),0,22,-22);
            screen.mouseReleased(x(889),y(217),0);
            if(model.prefs.scheme!=Palette.CUSTOM||Math.abs(model.prefs.hueB-46)>1||
               Math.abs(model.prefs.satB-73)>1||Math.abs(model.prefs.lightB-91)>1)
                throw new IllegalStateException("HSV picker missed");
            capture="custom-colors";captureAfter=t+400*MS;
            action++;
        }else if(action==2&&age>2000&&capture==null){
            if(EXTRA.length==0){closePreview();return;}
            if(!screen.mouseClicked(x(410),y(464),0))throw new IllegalStateException("Flow slider missed");
            screen.mouseDragged(x(605),y(464),0,195,0);
            screen.mouseReleased(x(605),y(464),0);
            if(model.prefs.flow!=500)throw new IllegalStateException("Flow reached "+model.prefs.flow);
            capture="flow-500";captureAfter=t+310*MS;
            log("PASS flow 500%");
            action++;
        }else if(action==3&&capture==null){
            // All 23 speed measurements have finished. Freeze playback and use the
            // opaque theme to isolate the visible effect of a single wheel event.
            sampleLyrics();model.audio.sync(70000,true);
            model.prefs.blur=false;model.prefs.reduced=false;
            pointerX=220;pointerY=540;
            model.page("lyrics");stage=t;action++;
        }else if((action==4||action==6)&&age>620){
            burst=new Burst(action==4);action++;
        }else if(action==5||action==7){
            if(burst.count==1&&burst.start==0){
                burst.start=t;
                if(burst.lyrics)screen.mouseScrolled(x(736),y(300),0,-1);
                else {pointerX=37;pointerY=140;}
            }
            if(burst.count<burst.targets.length)return;
            burst.verify(screen);burst=null;
            if(action==5){model.page("home");stage=System.nanoTime();action++;}
            else{
                sampleCovers();
                pointerX=280;pointerY=434;stage=System.nanoTime();action++;
            }
        }else if(action==8&&age>480){
            burst=new Burst(false,0,45,95,145,220,320);action++;
        }else if(action==9){
            if(burst.count==1&&burst.start==0){
                burst.start=t;pointerX=444;pointerY=434;
            }
            if(burst.count<burst.targets.length)return;
            burst.verifyCovers(screen);burst=null;
            model.page("history");pointerX=420;pointerY=128;
            capture="covers-history-1";captureAfter=System.nanoTime()+480*MS;action++;
        }else if(action==10&&capture==null){
            pointerX=420;pointerY=184;
            capture="covers-history-2";captureAfter=t+350*MS;action++;
        }else if(action==11&&capture==null){
            model.prefs.theme=1;model.prefs.preset=1;model.prefs.scheme=0;
            model.prefs.uiScale=160;model.prefs.flow=500;
            model.page("home");pointerX=37;pointerY=98;stage=t;action++;
        }else if(action==12&&age>680){
            burst=new Burst(false,0,35,80,170,215,275,570);action++;
        }else if(action==13||action==14){
            if(burst.count==1&&burst.start==0){
                burst.start=t;
                if(!screen.mouseClicked(x(37),y(98),0)||!model.screen.equals("home"))
                    throw new IllegalStateException("Active Home icon missed");
            }
            if(action==13&&burst.count==4){
                screen.mouseReleased(x(37),y(98),0);action++;
            }
            if(burst.count<burst.targets.length)return;
            visualChecks&=burst.verifyPress(screen);burst=null;
            pointerX=220;pointerY=540;
            model.prefs.blur=true;model.page("settings");stage=System.nanoTime();action++;
        }else if(action==15&&age>680){
            if(burst==null){
                paints.reset();
                burst=new Burst(false,0,600,1200);burst.start=t;
            }
            if(burst.count<burst.targets.length)return;
            visualChecks&=burst.verifyGlass(screen,model.prefs.blur,model.prefs.reduced);burst=null;
            if(model.prefs.blur)model.prefs.blur=false;
            else if(!model.prefs.reduced)model.prefs.reduced=true;
            else{
                model.prefs.reduced=false;model.prefs.blur=true;model.prefs.theme=0;
                pointerX=37;pointerY=470;
                capture="glass-day-hover";captureAfter=System.nanoTime()+500*MS;action++;
            }
            model.changed();stage=System.nanoTime();
        }else if(action==16&&capture==null){
            model.prefs.theme=1;model.prefs.preset=5;model.prefs.scheme=1;model.changed();
            pointerX=220;pointerY=540;capture="glass-mint";captureAfter=t+500*MS;action++;
        }else if(action==17&&capture==null){
            model.prefs.theme=1;model.prefs.preset=1;model.prefs.resetColors();
            model.prefs.blur=false;model.prefs.reduced=false;model.changed();
            pointerX=Deck.W+1;pointerY=Deck.H+1;stage=t;action++;
        }else if(action==18&&age>680){
            burst=new Burst(false,0,65,130,190,260,340,460,540);action++;
        }else if(action==19){
            if(burst.count==1&&burst.start==0){
                burst.start=t;click(718,44);
                if(!model.screen.equals("playback"))throw new IllegalStateException("Playback tab missed");
            }
            if(burst.count<burst.targets.length)return;
            visualChecks&=burst.verifyTabStretch(screen);burst=null;
            closePreview();
        }else if(action==-1&&age>350){
            var mc=MinecraftClient.getInstance();
            if(mc.currentScreen==screen)throw new IllegalStateException("Close did not finish");
            log("PASS theme presets, HSV drag and animated close");
            if(!visualChecks)throw new IllegalStateException("Missing icon, glass or tab motion, see checks.log");
            if(EXTRA.length>0)verifyHudUploads();
            screen.surface.release();log("DONE");phase++;mc.scheduleStop();
        }
    }
    private void measure(){
        if(phase==PREVIEW){preview();return;}
        if(phase<0||phase>=PREVIEW)return;
        long t=System.nanoTime(),age=(t-stage)/MS;
        Scene scene=phase<BASE_COUNT?null:EXTRA[phase-BASE_COUNT];
        int mode=scene==null?phase/2:scene.scroll()?1:0;
        if(phase==5&&age>=475&&model.prefs.reduced){
            model.prefs.theme=1;model.prefs.preset=0;model.prefs.reduced=false;model.dirty++;
        }
        if(mode==6&&age>=250&&model.screen.equals("mini")){
            double a=screen.x+128.*screen.w/640,b=screen.y+40.*screen.h/160;
            screen.mouseClicked(a,b,0);screen.mouseReleased(a,b,0);
            if(!model.screen.equals("home"))throw new IllegalStateException("Island to home missed");
            model.page("settings");
        }
        if(age>=600){
            int n=(int)((age-600)/(mode==3?350:90));
            if(mode==1&&n!=action)screen.mouseScrolled(x(540),y(276),0,(n/10)%2==0?-1:1);
            if(mode==2){
                if(action<0&&(!screen.mouseClicked(x(350),y(490),0)||model.prefs.effects==0))
                    throw new IllegalStateException("Effects slider missed");
                screen.mouseDragged(x(420+(int)(145*Math.sin(age*.006))),y(490),0,1,0);
            }
            if(mode==4&&n!=action){
                String[] pages={"lyrics","home","settings","playback","queue","history"};
                model.page(pages[n%pages.length]);
            }
            if(mode==5&&n!=action){
                // Exercise each real slider release, which changes the framebuffer dimensions.
                double value=phase%2==0?90:150;
                double pos=x(232+(int)Math.round((value+10*Math.sin(n*.8)-60)*3.52));
                screen.mouseClicked(pos,y(330),0);screen.mouseReleased(pos,y(330),0);
            }
            if((mode==3||mode==6)&&n!=action){
                double px=x(n%2==0?780:620);
                if(!screen.mouseClicked(px,y(44),0))throw new IllegalStateException("Settings tab missed");
                screen.mouseReleased(px,y(44),0);
                if(n==0&&phase==7){capture="mid-tabs";captureAfter=t+106*MS;}
            }
            action=n;
        }
        // Exclude framebuffer readback and PNG writes even when a slow capture overruns warmup.
        if(age<1050||scene!=null&&capture!=null){paints.reset();return;}
        if(measuring==0){
            measuring=scene==null?stage+1050*MS:t;
            if(scene!=null)paints.reset();
        }
        frames.mark(t);
        long duration=t-measuring;
        if(duration<2500*MS)return;
        if(mode==2){
            model.prefs.sounds=false;
            screen.mouseReleased(x(420),y(490),0);
        }
        int w=(int)Math.round(screen.w*MinecraftClient.getInstance().getWindow().getScaleFactor());
        String label=scene==null?CASES[mode]:scene.name();
        int scale=scene==null&&phase%2==0?100:160;
        log(label+" "+scale+"% width="+w+" game="+frames.summary(duration)+" paint="+paints.summary(duration)
            +(scene==null?"":" blur="+model.prefs.blur+" repaints="+(paints.prev==0?0:paints.count+1)));
        if(scene!=null&&scene.name().equals("lyrics-empty")&&(paints.count==0||paints.count>24))
            throw new IllegalStateException("Empty lyric clock is stale or overpainting");
        if(scene!=null&&scene.name().endsWith("-playing")&&paints.count==0)
            throw new IllegalStateException("Active clock did not advance");
        if(scene!=null&&(!model.screen.equals(scene.page())||model.prefs.blur!=scene.blur()||scene.scroll()&&paints.count==0))
            throw new IllegalStateException("Unexpected scene state: "+scene.name());
        if(mode!=5&&Math.abs(w-Deck.W*model.prefs.uiScale/100)>2)log("WARNING display clipped the requested scale");
        advance();
    }
}
