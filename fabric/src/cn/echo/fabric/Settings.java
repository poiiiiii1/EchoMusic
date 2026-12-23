package cn.echo.fabric;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/** Local preferences. Includes no session, QR code, music profile or server address. */
final class Settings {
    private static final Gson GSON=new Gson();
    int theme=1, style, scale=100, uiScale=100, quality=2, lyricMix=2, volume=54, order;
    int overlay=1,world,day=7,night=19,language,effects=35;
    boolean reduced,sounds=true;
    static final class Glass { double edgeRefraction=.35,dispersion=.25,specular=.5; }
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
        world=clamp(world,0,3);day=clamp(day,0,23);night=clamp(night,0,23);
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
            if(p!=null){p.validate();return p;}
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
