package cn.echo.fabric;

import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.List;

public final class HudTest {
    private static void check(boolean value,String label){
        if(!value)throw new AssertionError(label);
    }
    private static void preferences()throws Exception{
        Path dir=Files.createDirectories(Path.of("build/test-hud-flow"));
        Path file=Files.createTempFile(dir,"old-settings-",".json");
        try{
            int[] legacyStyles={0,2,4,8,18};
            for(int i=0;i<legacyStyles.length;i++){
                Files.writeString(file,"{\"islandStyle\":"+i+"}");
                check(Settings.load(file).parts()==legacyStyles[i],"legacy island style "+i);
            }
            for(int mask=0;mask<32;mask++){
                Files.writeString(file,"{\"islandParts\":"+mask+",\"islandSize\":2,\"theme\":0}");
                Settings prefs=Settings.load(file);
                int expected=mask&30;
                check(prefs.parts()==expected&&prefs.islandScale()==170&&prefs.theme==0,"legacy island parts "+mask);
                prefs.save(file);
                check(Settings.load(file).islandParts==expected,"persist supported island parts "+mask);
            }
            Files.writeString(file,"{\"islandStyle\":4,\"theme\":0}");
            Settings old=Settings.load(file);
            check(old.blur&&old.theme==0&&old.parts()==(Settings.COVER|Settings.TIME),"legacy preferences");
            old.blur=false;old.save(file);
            Settings saved=Settings.load(file);
            check(!saved.blur&&saved.parts()==old.parts(),"blur off persisted");
            saved.blur=true;saved.save(file);
            check(Settings.load(file).blur,"blur on persisted");
            check(saved.flow==100,"default gradient speed");
            for(int value:new int[]{20,100,200,375,500}){
                saved.flow=value;saved.save(file);
                check(Settings.load(file).flow==value,"gradient speed "+value+"% must persist");
            }
            saved.flow=999;saved.validate();check(saved.flow==500,"upper speed limit");
            saved.flow=0;saved.validate();check(saved.flow==20,"lower speed limit");
            saved.reduced=true;saved.flow=500;saved.save(file);
            var still=Settings.load(file);
            check(still.reduced&&still.flow==500,"reduced motion retains preferred speed");
            still.resetColors();check(still.flow==100&&still.reduced,"reset speed respects reduced motion");
            still.sounds=false;still.save(file);
            var model=new PlayerModel(msg->{},Runnable::run);
            model.loadSettings(file);model.page("colors");
            var deck=new Deck(model);
            deck.menu(new BufferedImage(Deck.W,Deck.H,BufferedImage.TYPE_INT_ARGB),0,0,true);
            check(deck.click(324,464),"start gradient drag");
            deck.drag(596,464);deck.release();
            check(model.prefs.flow==500&&Settings.load(file).flow==500,"gradient slider reaches and saves 500%");
            float phase=deck.phase();Thread.sleep(12);
            check(deck.phase()==phase,"reduced motion must stop the gradient");
            check(deck.click(926,114)&&Settings.load(file).flow==100,"reset gradient to 100%");
        }finally{Files.deleteIfExists(file);}
    }
    private final PlayerModel m=new PlayerModel(msg->{},Runnable::run);
    private final HudClock clock=new HudClock();
    private final Settings s=m.prefs;
    private final PlayerModel.Lyric row=new PlayerModel.Lyric();
    private HudTest(){
        m.track=new PlayerModel.Song();m.track.ms=180000;m.track.id="1";
        m.track.name="晚风";m.track.artist="EchoMusic";
        s.sounds=false;s.islandParts=Settings.WORDS|Settings.COVER;
        row.text="晚风";row.at=2000;row.words=new int[]{2000,400,1,3000,400,2};
    }
    // Freeze the audio clock at each simulated sample for deterministic comparisons.
    private int stamp(int ms,int progress,boolean module,boolean closing){
        m.audio.sync(ms,true);
        return clock.stamp(m,closing,module,progress,ms);
    }
    private int at(int ms){return stamp(ms,-1,false,false);}
    private void checkProgress(int ms,boolean changes,String label){
        // Compare the key against the actual raster at either side of a pixel or second boundary.
        var deck=new Deck(m);
        var image=new BufferedImage(640,160,BufferedImage.TYPE_INT_ARGB);
        int before=at(ms-1);
        deck.hud(image,false,-1,0);
        int[] pixels=((java.awt.image.DataBufferInt)image.getRaster().getDataBuffer()).getData();
        int[] previous=pixels.clone();
        int after=at(ms);
        deck.hud(image,false,-1,0);
        boolean changed=!java.util.Arrays.equals(previous,pixels);
        check(changed==changes,label+" raster");
        check((before!=after)==changes,label+" invalidation");
        check((after!=at(ms-1))==changes,label+" rewind");
    }
    private void progress(){
        checkProgress(405,false,"same island pixel");
        checkProgress(406,true,"island with cover");
        checkProgress(1000,false,"hidden island time");
        m.lines=List.of(row);
        checkProgress(2433,true,"progress between timed words");
        s.islandParts|=Settings.TIME;
        checkProgress(1000,true,"visible island time");
        s.islandParts=Settings.VINYL;
        checkProgress(406,true,"island with vinyl");
        s.islandParts=0;
        checkProgress(352,true,"text only");
        s.islandParts=Settings.COVER|Settings.VINYL;
        checkProgress(469,true,"island with two icons");
        int before=at(469);
        s.islandParts|=1;
        check(at(469)==before,"retired bit leaves island unchanged");
        checkProgress(469,true,"legacy island with two icons");
        s.overlay=3;
        checkProgress(892,true,"card progress");
        checkProgress(1000,true,"card time");
        m.track.ms=10000;
        checkProgress(50,true,"short track");
    }
    private void test(){
        check(at(30)==at(80),"island without lyrics");
        check(at(80)!=at(1030),"island progress");
        s.overlay=2;
        check(at(30)==at(4000),"fixed title without lyrics");
        m.lines=List.of(row);
        check(at(100)==at(1900),"pending first line");
        check(at(1900)!=at(1950),"enter line during lead-in");
        check(at(2010)!=at(2030),"fixed word fill");
        check(at(2410)==at(2960),"gap between timed words");
        check(at(3010)!=at(3030),"second word fill");
        check(at(3600)==at(4500),"finished fixed line");
        var next=new PlayerModel.Lyric();next.at=5000;next.text="星光";next.words=new int[]{5600,400,1};
        m.lines=List.of(row,next);
        check(at(5010)==at(5030)&&Karaoke.offset(m,1)==0,"pause holds the selected line");
        m.audio.sync(5010,false);
        int rolling=clock.stamp(m,false,false,-1,5010);
        m.audio.sync(5190,false);
        check(rolling!=clock.stamp(m,false,false,-1,5190),"rolling before first word");
        s.reduced=true;
        check(at(5010)==at(5030),"rolling disabled");
        check(at(5610)!=at(5630),"reduced motion retains word fill");
        s.reduced=false;s.overlay=1;
        check(at(2010)!=at(2030),"island word fill");
        check(at(3050)==at(3050),"stationary music is stable");
        check(stamp(2010,0,false,false)==stamp(3070,0,false,false),"container priority");
        check(stamp(3070,0,false,false)!=stamp(3070,1,false,false),"container occupancy");
        check(stamp(2010,25,true,false)==stamp(3050,35,true,false),"mode priority");
        int shared=stamp(3050,-1,true,false);m.solo=true;
        check(shared!=stamp(3050,-1,true,false),"mode changed");
        int solo=stamp(3050,-1,true,false);m.muted=true;
        check(solo!=stamp(3050,-1,true,false),"mute changed");
        m.muted=false;
        check(stamp(3050,-1,true,false)!=at(3050),"mode expired");
        check(stamp(3050,-1,false,true)!=stamp(3060,-1,false,true),"folding");
        check(stamp(3060,-1,false,true)!=at(3060),"fold complete");
        int before=at(3060);s.islandParts=Settings.COVER;
        check(before!=at(3060)&&at(3060)==at(3090),"disable words");
        check(at(1910)==at(1950),"hidden lyric transition");
        before=at(3060);s.overlay=3;
        check(before!=at(3060)&&at(3060)==at(3090)&&at(3090)!=at(4010),"song card");
        before=at(4010);s.theme=0;
        check(before!=at(4010),"automatic theme appearance");
        before=at(4010);s.blur=false;
        check(before!=at(4010),"opaque appearance");
        before=at(4010);m.dirty++;
        check(before!=at(4010),"artwork or settings updated");
        s.overlay=2;row.words=null;
        check(at(2010)!=at(2030)&&at(2030)!=at(2010),"estimated timing and rewind");
    }
    private void raster(){
        var a=new Deck(m);var b=new Deck(m);
        s.islandParts=Settings.COVER|Settings.WORDS|Settings.TIME;
        row.at=0;row.words=null;row.text="晚风在身边 · Moonlight 🎶";
        var next=new PlayerModel.Lyric();next.at=6000;next.text="一二三四五六七八九十".repeat(6);
        var translation=new PlayerModel.Lyric();translation.at=0;translation.text="The evening breeze";
        m.lines=List.of(row,next);m.translated=List.of(translation);
        m.cover=new BufferedImage(16,16,BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<16;y++)for(int x=0;x<16;x++)m.cover.setRGB(x,y,0xff404080+x*0xb0000+y*0xb00);
        int partial=0,narrow=0;
        for(int w:new int[]{384,647,928,1088}){
            var image=new BufferedImage(w,w/4,BufferedImage.TYPE_INT_ARGB);
            var ref=new BufferedImage(w,w/4,BufferedImage.TYPE_INT_ARGB);
            int[] pixels=((java.awt.image.DataBufferInt)image.getRaster().getDataBuffer()).getData();
            int[] expected=((java.awt.image.DataBufferInt)ref.getRaster().getDataBuffer()).getData();
            for(int overlay:new int[]{1,2,1}){
                s.overlay=overlay;
                for(int ms:new int[]{0,12,70,320,324,336,511,880,993,1007,1041,1180,4983,4791,5900,5950,6020,6150,7300,9671,9899,17712,17670,401,405,396}){
                    at(ms);
                    a.hud(image,clock,-1);
                    b.hud(ref,false,-1,0);
                    int k=java.util.Arrays.mismatch(pixels,expected);
                    check(k<0,"cached lyric changed pixel "+k%w+","+k/w+" at "+ms+" view "+overlay+" width "+w);
                    if(a.damage!=null&&a.damage.height<80)partial++;
                    if(a.damage!=null&&a.damage.width<=24)narrow++;
                }
                s.theme=1-s.theme;s.blur=!s.blur;
                s.islandParts^=Settings.VINYL|Settings.TIME;
            }
        }
        check(partial>100,"expected partial updates during fill, got "+partial);
        check(narrow>50,"word fill must not repaint a full line, got "+narrow+" narrow updates");
        System.out.println("PASS "+partial+" partial lyric frames identical to full renders, "+narrow+" narrow updates");
        // At 170%, a clip ending on a half pixel can be rounded differently by
        // the Java2D clear and the antialiased glyph. Exercise every frame of a pan.
        s.overlay=1;s.theme=1;s.blur=true;s.islandParts=Settings.COVER|Settings.WORDS|Settings.TIME;
        next.text="夜色渐渐漫过湖面".repeat(4);
        var end=new PlayerModel.Lyric();end.at=8000;end.text="尾声";
        m.lines=List.of(row,next,end);m.dirty++;
        var image=new BufferedImage(1088,272,BufferedImage.TYPE_INT_ARGB);
        var ref=new BufferedImage(1088,272,BufferedImage.TYPE_INT_ARGB);
        for(int f=720;f<960;f++){
            at(f*1000/120);
            a.hud(image,clock,-1);b.hud(ref,false,-1,0);
            check(java.util.Arrays.equals(((java.awt.image.DataBufferInt)image.getRaster().getDataBuffer()).getData(),
                ((java.awt.image.DataBufferInt)ref.getRaster().getDataBuffer()).getData()),"half-pixel patch seam at frame "+f);
        }
    }
    private void benchmark(String name,int overlay,int progress){
        s.overlay=overlay;
        Deck deck=new Deck(m);
        var image=new BufferedImage(1088,272,BufferedImage.TYPE_INT_ARGB);
        for(int i=0;i<20;i++)deck.hud(image,false,progress,0);
        int oldCount=0,newCount=0,oldKey=0,newKey=0;
        long paint=0;
        for(int frame=0;frame<1200;frame++){
            int ms=frame*1000/120;
            int key=stamp(ms,progress,false,false);
            int old=m.dirty+31*m.index()+progress+ms/8;
            if(frame==0||old!=oldKey)oldCount++;
            if(frame==0||key!=newKey){
                long start=System.nanoTime();
                deck.hud(image,clock,progress);
                paint+=System.nanoTime()-start;
                newCount++;
            }
            oldKey=old;newKey=key;
        }
        System.out.printf("10s @120Hz %s: %d -> %d invalidations, %.2fms new Java2D paint total%n",name,oldCount,newCount,paint/1e6);
    }
    public static void main(String[] args)throws Exception{
        preferences();
        new HudTest().progress();
        new HudTest().test();
        new HudTest().raster();
        var bench=new HudTest();
        bench.benchmark("no lyrics",2,-1);
        bench.benchmark("island without lyrics",1,-1);
        bench.m.lines=List.of(bench.row);
        bench.benchmark("container",1,25);
        bench.benchmark("two timed words",2,-1);
        bench.row.at=0;bench.row.words=null;
        bench.benchmark("continuous fill",2,-1);
        bench.row.text="晚风在身边 · Moonlight 🎶";
        bench.s.islandParts=Settings.COVER|Settings.WORDS|Settings.TIME;
        bench.benchmark("island lyrics, time and cover",1,-1);
        System.out.println("PASS HUD clock, blur and gradient speed preferences");
    }
}
