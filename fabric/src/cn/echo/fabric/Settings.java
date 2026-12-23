package cn.echo.fabric;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/** Local preferences. Includes no session, QR code, music profile or server address. */
final class Settings {
    private static final Gson GSON=new Gson();
    transient long pinRevision;
    int theme=1, style=2, scale=100, uiScale=100, quality=2, lyricMix=2, volume=54, order;
    int overlay=1,world,day=7,night=19,language,effects=35;
    boolean reduced,sounds=true;
    static final int[] FPS={20,30,45,60,90,120};
    int fps=1,preset=1,islandSize=1,islandStyle=1;
    int interval(){return (1000+FPS[fps]-1)/FPS[fps];}
    int islandScale(){return 100+25*islandSize;}
    void preset(int i){
        preset=i;
        double[][] values={{0,0,.12},{.25,.12,.36},{.56,.32,.64},{.12,0,.8}};
        glass.edgeRefraction=values[i][0];glass.dispersion=values[i][1];glass.specular=values[i][2];
    }
    static final class Glass { double edgeRefraction=.25,dispersion=.12,specular=.36; }
    Glass glass=new Glass();
    volatile int bass,treble,space=64,room,direction;
    transient volatile double bearing;
    double x=.5,y=1;
    static final int[] BITRATES={128000,192000,320000};
    static final String[] QUALITY_IDS={"standard","higher","exhigh","lossless","hires","jyeffect","sky","vivid","dolby","jymaster"};
    boolean dark(){
        int hour=java.time.LocalTime.now().getHour();
        return theme==1||theme==2&&(day<=night?hour<day||hour>=night:hour<day&&hour>=night);
    }
    static double unit(double v){return Double.isFinite(v)?Math.max(0,Math.min(1,v)):.5;}
    private static int clamp(int v,int lo,int hi){return Math.max(lo,Math.min(hi,v));}
    void validate(){
        bass=clamp(bass,-6,6);treble=clamp(treble,-6,6);
        space=clamp(space,0,100);room=clamp(room,0,100);
        if(glass==null)glass=new Glass();
        glass.edgeRefraction=unit(glass.edgeRefraction);glass.dispersion=unit(glass.dispersion);glass.specular=unit(glass.specular);
        direction=clamp(direction,0,3);overlay=clamp(overlay,0,2);order=clamp(order,0,3);
        fps=clamp(fps,0,FPS.length-1);preset=clamp(preset,0,3);
        islandSize=clamp(islandSize,0,2);islandStyle=clamp(islandStyle,0,2);
        world=clamp(world,0,4);day=clamp(day,0,23);night=clamp(night,0,23);
        theme=clamp(theme,0,2);style=clamp(style,0,2);effects=clamp(effects,0,100);
        language=clamp(language,0,1);uiScale=clamp(uiScale,60,160);scale=clamp(scale,60,160);
        quality=clamp(quality,0,QUALITY_IDS.length-1);
        lyricMix=clamp(lyricMix,0,3);volume=clamp(volume,0,100);
        x=unit(x);y=unit(y);
    }
    static Settings load(Path file){
        if(file!=null&&Files.isRegularFile(file))try{
            if(Files.size(file)>4096)return new Settings();
            Settings p=GSON.fromJson(new String(Files.readAllBytes(file),StandardCharsets.UTF_8),Settings.class);
            if(p!=null){
                // Earlier versions shared the island scale with subtitles.
                if(!new String(Files.readAllBytes(file),StandardCharsets.UTF_8).contains("\"islandSize\"")){
                    p.preset(1);
                    if(p.world!=0){p.world=0;p.overlay=2;p.style=2;p.scale=112;p.x=.5;p.y=.86;}
                }
                p.validate();return p;}
        }catch(IOException|RuntimeException ignored){}
        return new Settings();
    }
    void save(Path file)throws IOException{
        if(file==null)return;
        validate();
        Files.createDirectories(file.getParent());
        Path tmp=Files.createTempFile(file.getParent(),"echo-",".tmp");
        try{
            Files.write(tmp,GSON.toJson(this).getBytes(StandardCharsets.UTF_8));
            try{Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}
            catch(AtomicMoveNotSupportedException ex){Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);}
        }finally{Files.deleteIfExists(tmp);}
    }
}
