package cn.echo.fabric;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/** Local preferences. Includes no session, QR code, music profile or server address. */
final class Settings {
    private static final Gson GSON=new Gson();
    int theme, style, scale=100, opacity=64, motion=1, quality=2, lyricMix=2, volume=54;
    boolean visible=true;
    volatile int bass,treble,space,room,direction;
    transient volatile double bearing;
    static final String[] DIRECTION={"立体声","宽声场","固定舞台","环绕移动"};
    int island=1,order;
    int layout,route=1,opening=1,islandStyle=4;
    int menuSpeed=100,pageSpeed=125,expandSpeed=100,collapseSpeed=100;
    boolean adaptive=true;
    static final String[] LAYOUTS={"回声","Muonium · SPlayer","Muonium · 经典"};
    static final String[] ROUTES={"直接切换","平移衔接","横向揭幕","淡入淡出"};
    static final String[] OPENINGS={"直接打开","平滑展开","淡入淡出"};
    static final String[] CAPSULES={"经典胶囊","紧凑状态","液态玻璃","回弹胶囊","音乐胶囊"};
    static final String[] ORDERS={"顺序","列表循环","单曲循环","随机"};
    static final String[] ISLANDS={"关闭","自动展开","紧凑","常驻展开"};
    double x=.5,y=1;
    static final String[] THEMES={"雾紫","薄荷","蜜桃","夜海","曜金","Windows 浅色","Windows 深色","Minecraft"};
    static final String[] STYLES={"滚动","单行","逐字","唱片"};
    static final String[] MOTION={"关闭","柔和","舒缓"};
    static final String[] MIX={"原文","译文","原文在上","译文在上"};
    static final int[] BITRATES={128000,192000,320000};
    static final String[] QUALITY_IDS={"standard","higher","exhigh","lossless","hires","jyeffect","sky","vivid","dolby","jymaster"};
    static final String[] QUALITY_LABELS={"标准","较高","极高","无损","Hi-Res","高清臻音","沉浸环绕声","臻音全景声","杜比全景声","超清母带"};
    // ink, muted, accent, surface, track, card, canvas start/middle/end, lyric, HUD background
    static final int[][] COLORS={
        {0x27213e,0x746d89,0x7652e4,0xffffff,0xebe6fb,0xffffff,0xffeee7,0xf2efff,0xe2e9ff,0xffdcf2,0x161228},
        {0x123833,0x4b756d,0x087b65,0xffffff,0xd7ede5,0xffffff,0xf3ffe5,0xdff5ee,0xbfe8e5,0x9effd3,0x092b29},
        {0x472329,0x925c62,0xbd425e,0xffffff,0xf9dce1,0xffffff,0xfff2df,0xffe0e7,0xf3deff,0xffcfaa,0x351927},
        {0xf1f5ff,0xb0beda,0x4872dc,0x27334d,0x19233d,0x202d46,0x101a2d,0x1c2942,0x292248,0x8cdaff,0x081020},
        {0xfff1d9,0xc6bcaa,0x98652b,0x392f28,0x27211e,0x302923,0x171618,0x241f1c,0x392a1e,0xffd78f,0x170f0c},
        {0x172838,0x4e637a,0x0067c0,0xffffff,0xdce9f4,0xf4f9ff,0xe9f5ff,0xe3edf8,0xd0e7fc,0xbce3ff,0x0c2136},
        {0xeaf5ff,0xafc5da,0x2366aa,0x223549,0x192b40,0x1d2e42,0x112336,0x172c43,0x203d59,0x99d6ff,0x0c1e31},
        {0xf3ffe6,0xb0cbbd,0x337750,0x253e39,0x142c29,0x305148,0x112a31,0x1b3536,0x112222,0xb5f879,0x0d201b}
    };
    int[] colors(){return COLORS[theme];}
    static final int[][] ACCENTS={
        {0x8462ff,0xff8373,0x53d5c8},{0x00bc95,0xf9d25e,0x79c7ff},{0xff6983,0xffbd64,0xb69aff},
        {0x6397ff,0x81f3da,0xe399ff},{0xeeb867,0xff927d,0x8ddede},{0x3585e9,0x4acdb9,0xb3a2ff},
        {0x61aaff,0x6ae5d4,0xd398ff},{0xa6ec78,0xffbe5c,0x5be4e3}
    };
    int hue(int index){return ACCENTS[theme][index];}
    boolean blocks(){return theme==7;}
    boolean dark(){return theme==3||theme==4||theme==6||blocks();}
    int height(){return (style==0?126:style==1?58:style==2?74:106)+(lyricMix>=2?25:0);}
    static double unit(double v){return Double.isFinite(v)?Math.max(0,Math.min(1,v)):.5;}
    private static int clamp(int v,int lo,int hi){return Math.max(lo,Math.min(hi,v));}
    void validate(){
        bass=clamp(bass,-6,6);treble=clamp(treble,-6,6);
        space=clamp(space,0,100);room=clamp(room,0,100);
        layout=clamp(layout,0,2);route=clamp(route,0,3);opening=clamp(opening,0,2);
        menuSpeed=clamp(menuSpeed,30,300);pageSpeed=clamp(pageSpeed,30,300);
        expandSpeed=clamp(expandSpeed,40,250);collapseSpeed=clamp(collapseSpeed,40,250);
        islandStyle=clamp(islandStyle,0,4);
        direction=clamp(direction,0,3);island=clamp(island,0,3);order=clamp(order,0,3);
        theme=clamp(theme,0,THEMES.length-1);style=clamp(style,0,STYLES.length-1);
        motion=clamp(motion,0,MOTION.length-1);scale=clamp(scale,60,160);
        quality=clamp(quality,0,QUALITY_IDS.length-1);
        lyricMix=clamp(lyricMix,0,MIX.length-1);volume=clamp(volume,0,100);
        opacity=clamp(opacity,0,100);x=unit(x);y=unit(y);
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
    /** Fractions describe the available free space around the HUD, independent of GUI scale. */
    int[] bounds(int sw,int sh,double zoom){
        int w=Math.min(Math.max(1,sw-12),(int)Math.round(Math.max(174,660/zoom)*scale/100.0));
        int h=Math.max(1,(int)Math.round(w*height()/620.0));
        int inset=Math.min(54,Math.max(5,sh/4));
        return new int[]{6+(int)Math.round(x*Math.max(0,sw-w-12)),6+(int)Math.round(y*Math.max(0,sh-h-inset-6)),w,h};
    }
    void move(int left,int top,int sw,int sh,double zoom){
        int[] b=bounds(sw,sh,zoom);
        x=unit((left-6.0)/Math.max(1,sw-b[2]-12));
        y=unit((top-6.0)/Math.max(1,sh-b[3]-Math.min(54,Math.max(5,sh/4))-6));
    }
}
