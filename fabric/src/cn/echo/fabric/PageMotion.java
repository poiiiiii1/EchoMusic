package cn.echo.fabric;

import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.function.Consumer;

/** One clock for the outgoing and incoming panels. */
final class PageMotion {
    static double progress(long elapsed,int mode){
        if(mode==0)return 1;
        double t=Settings.unit(elapsed/(mode==2?320d:215d));
        return t*t*(3-2*t);
    }

    static void captureRoute(BufferedImage snapshot,double progress,int route,Consumer<Graphics2D> draw){
        if(progress>=1||route==3){capture(snapshot,progress,draw);return;}
        int width=snapshot.getWidth(),height=snapshot.getHeight();
        int boundary=(int)Math.round(width*(1-progress));
        Graphics2D g=snapshot.createGraphics();
        try{
            if(route==1&&boundary>0)g.copyArea(width-boundary,0,boundary,height,boundary-width,0);
            g.clipRect(boundary,0,width-boundary,height);
            if(route==1)g.translate(boundary,0);
            draw.accept(g);
        }finally{g.dispose();}
    }
    /** Only called at navigation time. If a fade was interrupted, keep the visible mix. */
    static void capture(BufferedImage snapshot,double progress,Consumer<Graphics2D> draw){
        if(progress<=0)return;
        BufferedImage layer=progress>=1?snapshot:new BufferedImage(snapshot.getWidth(),snapshot.getHeight(),BufferedImage.TYPE_INT_ARGB);
        Graphics2D g=layer.createGraphics();
        try{
            g.setComposite(AlphaComposite.Clear);
            g.fillRect(0,0,layer.getWidth(),layer.getHeight());
            g.setComposite(AlphaComposite.SrcOver);
            draw.accept(g);
        }finally{g.dispose();}
        if(layer==snapshot)return;
        g=snapshot.createGraphics();
        try{
            g.setComposite(AlphaComposite.SrcOver.derive((float)progress));
            g.drawImage(layer,0,0,null);
        }finally{g.dispose();}
    }
}
