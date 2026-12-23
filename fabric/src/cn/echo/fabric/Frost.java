package cn.echo.fabric;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.*;

/** A single quarter-size, three-level Kawase pyramid per background revision. */
final class Frost {
    private final BufferedImage[] mip=new BufferedImage[4];
    private final BufferedImage scene;
    private long stamp;
    private boolean dark;
    private double phase;
    private static final int[][] DOWN={{0,0,4},{1,1,1},{-1,1,1},{1,-1,1},{-1,-1,1}};
    private static final int[][] UP={{2,0,1},{-2,0,1},{0,2,1},{0,-2,1},{1,1,2},{-1,1,2},{1,-1,2},{-1,-1,2}};
    Frost(int w,int h){
        scene=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
        for(int i=0;i<4;i++)mip[i]=new BufferedImage(w>>(2+i),h>>(2+i),BufferedImage.TYPE_INT_RGB);
    }
    private static int[] pixels(BufferedImage im){return ((DataBufferInt)im.getRaster().getDataBuffer()).getData();}
    private void filter(int src,int dst,int[][] kernel,int weight){
        int w=mip[dst].getWidth(),h=mip[dst].getHeight(),sw=mip[src].getWidth(),sh=mip[src].getHeight();
        int[] input=pixels(mip[src]),out=pixels(mip[dst]);
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            int u=x*sw/w,v=y*sh/h,r=0,g=0,b=0;
            for(int[] tap:kernel){
                int c=input[Math.min(sh-1,Math.max(0,v+tap[1]))*sw+Math.min(sw-1,Math.max(0,u+tap[0]))];
                r+=((c>>16)&255)*tap[2];g+=((c>>8)&255)*tap[2];b+=(c&255)*tap[2];
            }
            out[y*w+x]=r/weight<<16|g/weight<<8|b/weight;
        }
    }
    void background(Graphics2D output,Settings s,boolean focused){
        long now=PlayerModel.now();
        if(stamp==0||dark!=s.dark()||focused&&s.preset==2&&!s.reduced&&now-stamp>=240){
            phase+=Math.min(96,now-stamp)*.00035;stamp=now;dark=s.dark();
            int w=scene.getWidth(),h=scene.getHeight();
            Graphics2D g=scene.createGraphics();
            g.setPaint(new GradientPaint(0,0,new Color(dark?0x274642:0xc3dcd6),w*.72f,h,new Color(dark?0x0b1114:0xeaf0ef)));
            g.fillRect(0,0,w,h);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            for(int j=0;j<3;j++){
                double y=h*(.35+.23*j+Math.sin(phase+j)*.08);
                Path2D band=new Path2D.Double();
                band.moveTo(0,y);
                band.curveTo(w*.4,y-h*.55,w*.55,y+h*.55,w,y-h*.35);
                band.lineTo(w,h);band.lineTo(0,h);band.closePath();
                g.setPaint(new GradientPaint(0,(float)y,new Color(0x2480bfb2,true),w,h,new Color(0x0340bfb0,true)));
                g.fill(band);
            }
            g.dispose();
            g=mip[0].createGraphics();g.drawImage(scene,0,0,w/4,h/4,null);g.dispose();
            for(int i=0;i<3;i++)filter(i,i+1,DOWN,8);
            for(int i=3;i>0;i--)filter(i,i-1,UP,12);
        }
        if(output!=null)output.drawImage(scene,0,0,null);
    }
    private int sample(double x,double y){
        int w=mip[0].getWidth(),h=mip[0].getHeight();
        return pixels(mip[0])[Math.max(0,Math.min(h-1,(int)(y/4)))*w+Math.max(0,Math.min(w-1,(int)(x/4)))];
    }
    private static int channel(int a,int b,double k){return Math.min(255,(int)((a&255)*.4+(b&255)*.6+k));}
    // Reuse static panes between background refreshes. Moving surfaces stay uncached.
    private final BufferedImage[] controls=new BufferedImage[2];
    private final long[] versions=new long[2];
    private BufferedImage pane;
    void glass(Graphics2D g,int x,int y,int w,int h,int radius,int thickness,Settings.Glass p){
        if(p.edgeRefraction==0){
            g.setColor(new Color(dark?0x182326:0xf1f8f6));
            g.fillRoundRect(x,y,w,h,2*radius,2*radius);return;
        }
        int slot=w==192&&h==520?0:w==992&&h==88?1:-1;
        long version=stamp+Double.doubleToLongBits(p.edgeRefraction)*31+Double.doubleToLongBits(p.dispersion)*17+Double.doubleToLongBits(p.specular);
        if(slot>=0&&controls[slot]!=null&&versions[slot]==version){
            g.drawImage(controls[slot],x,y,null);return;
        }
        if(pane==null)pane=new BufferedImage(scene.getWidth(),scene.getHeight(),BufferedImage.TYPE_INT_ARGB);
        int[] buffer=pixels(pane);
        int tint=dark?0x131b20:0xf8fbfa;
        for(int j=0;j<h;j++)for(int i=0;i<w;i++){
            double a=i+.5-w*.5,b=j+.5-h*.5;
            double dx=Math.abs(a)-w*.5+radius,dy=Math.abs(b)-h*.5+radius;
            double u=Math.max(dx,0),v=Math.max(dy,0),norm=Math.sqrt(u*u+v*v);
            double d=radius-norm-Math.min(0,Math.max(dx,dy));
            int index=j*pane.getWidth()+i;
            if(d<=-.5){buffer[index]=0;continue;}
            double nx=Math.copySign(norm>0?u/norm:dx>dy?1:0,a),ny=Math.copySign(norm>0?v/norm:dy>=dx?1:0,b);
            double slope=1-Settings.unit(d/12),shift=thickness*slope*slope*p.edgeRefraction;
            double tx=x+i-a*.04-nx*shift,ty=y+j-b*.04-ny*shift;
            int c=sample(tx,ty),red=c,blue=c;
            if(d<6){
                double split=2.5*p.dispersion*Settings.unit(1-d/6)*.75;
                red=sample(tx-nx*split,ty-ny*split);blue=sample(tx+nx*split,ty+ny*split);
            }
            double light=Settings.unit(1.5-d)*Math.max(0,-.799*nx-.602*ny)*p.specular*156;
            buffer[index]=(int)(Settings.unit(d+.5)*240)<<24|channel(red>>16,tint>>16,light)<<16|
                channel(c>>8,tint>>8,light)<<8|channel(blue,tint,light);
        }
        if(slot<0)g.drawImage(pane,x,y,x+w,y+h,0,0,w,h,null);
        else{
            if(controls[slot]==null)controls[slot]=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
            int[] stored=pixels(controls[slot]);
            for(int j=0;j<h;j++)System.arraycopy(buffer,j*pane.getWidth(),stored,j*w,w);
            versions[slot]=version;
            g.drawImage(controls[slot],x,y,null);
        }
    }
}
