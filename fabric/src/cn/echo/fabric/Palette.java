package cn.echo.fabric;

import java.awt.Color;

/** Gradient endpoints are shared by the editor, active controls and live glass. */
final class Palette {
    static final int RAINBOW=4,CUSTOM=5;
    static final int LINEAR=1,HUE=2,SV=3;
    private static final int[] START={0xa37aff,0x03d69e,0xff598c,0x4058ff,0xd460ff};
    private static final int[] END={0xe8f4ff,0x7becff,0xffc471,0x30d9ff,0x46efff};
    static Color tone(Settings s,int index,boolean end){
        if(index==CUSTOM)return Color.getHSBColor((end?s.hueB:s.hueA)/360f,
            (end?s.satB:s.satA)/100f,(end?s.lightB:s.lightA)/100f);
        return new Color((end?END:START)[index]);
    }
    static Color mix(Color a,Color b,float k){
        return new Color(Math.round(a.getRed()+(b.getRed()-a.getRed())*k),
            Math.round(a.getGreen()+(b.getGreen()-a.getGreen())*k),
            Math.round(a.getBlue()+(b.getBlue()-a.getBlue())*k));
    }
    static Color accent(Settings s,boolean night,boolean end){
        Color c=tone(s,s.scheme,end);
        if(s.scheme==0)return new Color(night?(end?0xeaf7ff:0xb59aff):(end?0x803aba:0x5029b6));
        // Keep selected text legible even for black-to-white custom gradients.
        return night?mix(c,Color.WHITE,end?.58f:.47f):mix(c,new Color(0x120928),end?.54f:.60f);
    }
    static int animated(Settings s,boolean end,float phase){
        if(s.scheme==RAINBOW)return Color.HSBtoRGB(phase/(float)(Math.PI*2)+(end?.73f:.93f),.80f,1f);
        if(s.scheme==CUSTOM)return Color.HSBtoRGB((end?s.hueB:s.hueA)/360f,
            (end?s.satB:s.satA)/100f,(end?s.lightB:s.lightA)/100f);
        return (end?END:START)[s.scheme];
    }
    private Palette(){}
}
