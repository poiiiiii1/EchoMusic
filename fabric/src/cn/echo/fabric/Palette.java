package cn.echo.fabric;

import java.awt.Color;

/** Gradient endpoints are shared by the editor, active controls and live glass. */
final class Palette {
    static final int RAINBOW=4,CUSTOM=5;
    static final int LINEAR=1,HUE=2,SV=3;
    // Each material has independent transmission, panel density and specular strength.
    private static final int[] NIGHT={148,118,173,227,194,144};
    private static final int[] DAY={178,146,190,232,214,172};
    private static final int[] PANEL={182,159,186,233,207,171};
    private static final float[] GLOSS={.82f,1f,.58f,.32f,.22f,.68f};
    static int opacity(int preset,boolean night){return (night?NIGHT:DAY)[preset];}
    static int density(int preset){return PANEL[preset];}
    static float gloss(int preset){return GLOSS[preset];}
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
        return night?mix(c,Color.WHITE,end?.63f:.55f):mix(c,new Color(0x111318),end?.57f:.62f);
    }
    static Color selection(Color hue,boolean night){
        // Constrain the text background even if the user chooses pure white or black.
        float luminance=(213*hue.getRed()+715*hue.getGreen()+72*hue.getBlue())*.001f;
        float chroma=night?.56f:.34f;
        float offset=(night?72:186)-chroma*luminance;
        return new Color(channel(offset+chroma*hue.getRed()),channel(offset+chroma*hue.getGreen()),
            channel(offset+chroma*hue.getBlue()));
    }
    private static int channel(float value){return Math.min(255,Math.max(0,Math.round(value)));}
    static int animated(Settings s,boolean end,float phase){
        if(s.scheme==RAINBOW)return Color.HSBtoRGB(phase/(float)(Math.PI*2)+(end?.73f:.93f),.80f,1f);
        if(s.scheme==CUSTOM)return Color.HSBtoRGB((end?s.hueB:s.hueA)/360f,
            (end?s.satB:s.satA)/100f,(end?s.lightB:s.lightA)/100f);
        return (end?END:START)[s.scheme];
    }
    private Palette(){}
}
