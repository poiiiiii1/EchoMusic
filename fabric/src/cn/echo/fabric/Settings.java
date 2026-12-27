package cn.echo.fabric;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/** Local preferences. Includes no session, QR code, music profile or server address. */
final class Settings {
    private static final Gson GSON=new Gson();
    int theme=1, scale=100, uiScale=100, quality=2, lyricMix=2, volume=54, order;
    int overlay=1,day=7,night=19,language,effects=35;
    boolean reduced,sounds=true,blur=true;
    static final int FLOW_MIN=20,FLOW_MAX=500;
    int scheme,flow=100;
    // Separate HSV components preserve the chosen hue even at black or white.
    int hueA=260,satA=65,lightA=100,hueB=190,satB=48,lightB=100;
    void resetColors(){
        scheme=0;flow=100;
        hueA=260;satA=65;lightA=100;hueB=190;satB=48;lightB=100;
    }
    static final int[] FPS={20,30,45,60,90,120};
    int fps=1,preset=1,islandSize=1,islandStyle=1;
    // Keep the original bit positions so existing component selections survive upgrades.
    static final int COVER=2,WORDS=4,VINYL=8,TIME=16;
    private static final int[] LEGACY={0,COVER,WORDS,VINYL,COVER|TIME};
    int islandParts=-1;
    int parts(){return islandParts<0?LEGACY[clamp(islandStyle,0,4)]:islandParts&(COVER|WORDS|VINYL|TIME);}
    boolean has(int flag){return (parts()&flag)!=0;}
    void flip(int flag){islandParts=parts()^flag;}
    void resetSound(){direction=room=bass=treble=0;space=64;bearing=0;}
    int interval(){return (1000+FPS[fps]-1)/FPS[fps];}
    int islandScale(){return 120+islandSize*25;}
    void preset(int i){preset=i;}
    volatile int bass,treble,space=64,room,direction;
    transient volatile double bearing;
    double x=.5,y=1;
    static final int[] BITRATES={128000,192000,320000};
    static final String[] QUALITY_IDS={"standard","higher","exhigh","lossless","hires","jyeffect","sky","vivid","dolby","jymaster"};
    boolean dark(){
        if(theme!=2)return theme==1;
        int hour=java.time.LocalTime.now().getHour();
        return (day<=night?hour<day||hour>=night:hour<day&&hour>=night);
    }
    static double unit(double v){return Double.isFinite(v)?Math.max(0,Math.min(1,v)):.5;}
    private static int clamp(int v,int lo,int hi){return Math.max(lo,Math.min(hi,v));}
    void validate(){
        bass=clamp(bass,-6,6);treble=clamp(treble,-6,6);
        space=clamp(space,0,100);room=clamp(room,0,100);
        direction=clamp(direction,0,3);overlay=clamp(overlay,0,3);order=clamp(order,0,3);
        fps=clamp(fps,0,FPS.length-1);preset=clamp(preset,0,5);
        islandSize=clamp(islandSize,0,2);islandStyle=clamp(islandStyle,0,4);
        islandParts=parts();
        day=clamp(day,0,23);night=clamp(night,0,23);
        theme=clamp(theme,0,2);effects=clamp(effects,0,100);
        language=clamp(language,0,1);uiScale=clamp(uiScale,60,160);scale=clamp(scale,60,160);
        scheme=clamp(scheme,0,Palette.CUSTOM);flow=clamp(flow,FLOW_MIN,FLOW_MAX);
        hueA=clamp(hueA,0,360);satA=clamp(satA,0,100);lightA=clamp(lightA,0,100);
        hueB=clamp(hueB,0,360);satB=clamp(satB,0,100);lightB=clamp(lightB,0,100);
        quality=clamp(quality,0,QUALITY_IDS.length-1);
        lyricMix=clamp(lyricMix,0,3);volume=clamp(volume,0,100);
        x=unit(x);y=unit(y);
    }
    static Settings load(Path file){
        if(file!=null&&Files.isRegularFile(file))try{
            if(Files.size(file)>4096)return new Settings();
            Settings p=GSON.fromJson(new String(Files.readAllBytes(file),StandardCharsets.UTF_8),Settings.class);
            if(p!=null){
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
