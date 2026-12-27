package cn.echo.fabric;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.Shape;
import java.awt.geom.RoundRectangle2D;

/** Local reflections for a panel (4), a selected control (5) or a soft light (6). */
final class GlassSkin {
    private GlassSkin(){}

    // Coordinates are in framebuffer pixels. The caller applies the rounded mask once.
    static final String GLSL=
        "vec4 glassSkin(vec2 local,vec2 halfSize,float radius,vec4 base,vec3 light,int mode,out float specular){\n"+
        "    specular=0.;\n"+
        "    vec2 p=local/max(halfSize,vec2(.001));\n"+
        "    if(mode==6){\n"+
        "        float f=max(0.,1.-dot(p,p));\n"+
        "        return base*(f*f*(.34+.66*f*f*f*f));\n"+
        "    }\n"+
        "    bool pill=mode==5;\n"+
        "    vec2 uv=.5+.5*p;\n"+
        "    vec3 body=base.rgb/max(base.a,.001);\n"+
        "    float day=smoothstep(.48,.84,dot(body,vec3(.213,.715,.072)));\n"+
        "    float slope=clamp(dot(uv,vec2(.58,.42)),0.,1.);\n"+
        "    float sheen=1.-smoothstep(0.,.82,slope);\n"+
        "    body*=1.-slope*mix(.105,.042,day);\n"+
        "    body=mix(body,vec3(1.),sheen*mix(pill?.075:.055,pill?.12:.37,day));\n"+
        "    vec2 spot=(uv-vec2(pill?.61:.72,1.04))*vec2(pill?1.45:1.9,pill?1.25:2.35);\n"+
        "    float pool=max(0.,1.-dot(spot,spot));\n"+
        "    float core=1.-smoothstep(0.,pill?.30:.20,abs(uv.x-(pill?.61:.72)));\n"+
        "    float under=exp2(-max(0.,halfSize.y-local.y)/clamp(halfSize.y*.18,2.,10.));\n"+
        "    float glow=pool*pool*(pill?.12:.075)+core*under*(pill?.19:.12);\n"+
        "    body=mix(body,light,glow*mix(1.,.57,day));\n"+
        "    vec2 q=abs(local)-halfSize+radius;\n"+
        "    float d=length(max(q,0.))+min(max(q.x,q.y),0.)-radius;\n"+
        "    float rim=smoothstep(-1.45,-.18,d);\n"+
        "    float bevel=exp2(min(0.,d)/clamp(halfSize.y*.26,3.,11.));\n"+
        "    specular=.095+.51*bevel+.395*rim;\n"+
        "    float lower=core*under;\n"+
        "    vec3 edge=mix(vec3(1.),light,max(lower,.35*day*slope));\n"+
        "    float reflection=rim*clamp(.065+.42*sheen+.57*lower,0.,1.);\n"+
        "    body=mix(body,edge,reflection);\n"+
        "    float a=base.a+(1.-base.a)*reflection*min(1.,base.a*3.);\n"+
        "    return vec4(body*a,a);\n"+
        "}\n";

    private static final BasicStroke EDGE=new BasicStroke(1f);
    private static final float[] STOPS={0,.48f,1};

    private static Color alpha(Color c,int a){
        return new Color(c.getRed(),c.getGreen(),c.getBlue(),a);
    }
    private static Color mix(Color a,Color b,float t){
        return new Color(Math.round(a.getRed()*(1-t)+b.getRed()*t),
            Math.round(a.getGreen()*(1-t)+b.getGreen()*t),
            Math.round(a.getBlue()*(1-t)+b.getBlue()*t),a.getAlpha());
    }
    // Draw in an ellipse's own coordinate system to avoid creating a blurred bitmap.
    private static void glow(Graphics2D g,float cx,float cy,float rx,float ry,Color color){
        Graphics2D a=(Graphics2D)g.create();
        try{
            a.translate(cx,cy);a.scale(rx,ry);
            a.setPaint(new RadialGradientPaint(0,0,1,STOPS,new Color[]{
                color,alpha(color,color.getAlpha()/3),alpha(color,0)}));
            a.fillRect(-1,-1,2,2);
        }finally{a.dispose();}
    }
    static void paint(Graphics2D g,int x,int y,int w,int h,int radius,Color base,Color light,int mode){
        if(w<=0||h<=0||base.getAlpha()==0||!g.hitClip(x,y,w,h))return;
        if(mode==6){
            glow(g,x+w*.5f,y+h*.5f,w*.5f,h*.5f,base);
            return;
        }
        boolean pill=mode==5;
        boolean day=base.getRed()*213+base.getGreen()*715+base.getBlue()*72>168000;
        float r=Math.max(0,Math.min(radius,Math.min(w,h)*.5f));
        Graphics2D a=(Graphics2D)g.create();
        try{
            Shape rect=new RoundRectangle2D.Float(x,y,w,h,2*r,2*r);
            a.setPaint(new GradientPaint(x,y,mix(base,Color.WHITE,day?(pill?.12f:.37f):pill?.075f:.055f),
                x+w,y+h,mix(base,Color.BLACK,day?.042f:.105f)));
            a.fill(rect);
            if(w<3||h<3)return;
            a.clip(rect);
            float cx=x+w*(pill?.61f:.72f);
            int strength=Math.round(base.getAlpha()*(day?.57f:1f));
            glow(a,cx,y+1.04f*h,w*(pill?.69f:.53f),h*(pill?.8f:.43f),
                alpha(light,Math.round(strength*(pill?.14f:.09f))));
            glow(a,cx,y+h,w*(pill?.30f:.20f),Math.min(34,Math.max(6,h*.30f)),
                alpha(light,Math.round(strength*(pill?.30f:.23f))));
            a.setStroke(EDGE);
            a.setPaint(new LinearGradientPaint(x,y,x+w,y+h,STOPS,new Color[]{
                alpha(Color.WHITE,Math.round(base.getAlpha()*.52f)),
                alpha(Color.WHITE,base.getAlpha()/12),alpha(light,strength/3)}));
            a.draw(new RoundRectangle2D.Float(x+.5f,y+.5f,w-1,h-1,Math.max(0,2*r-1),Math.max(0,2*r-1)));
        }finally{a.dispose();}
    }
}
