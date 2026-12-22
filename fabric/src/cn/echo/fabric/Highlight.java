package cn.echo.fabric;

import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;

/** Draws the small overlay textures independently from the main player. */
final class Highlight {
    static void paint(BufferedImage image,int width,int height,int argb){
        paint(image,width,height,argb,false);
    }
    static void paint(BufferedImage image,int width,int height,int argb,boolean block){
        Graphics2D g=image.createGraphics();
        try{
            g.setComposite(AlphaComposite.Clear);
            g.fillRect(0,0,image.getWidth(),image.getHeight());
            g.setComposite(AlphaComposite.SrcOver);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g.scale(image.getWidth()/(double)width,image.getHeight()/(double)height);
            double corner=block?0:width==height?width:Math.min(19,Math.min(width,height));
            g.setColor(new Color(argb,true));
            g.fill(new RoundRectangle2D.Double(0,0,width,height,corner,corner));
        }finally{
            g.dispose();
        }
    }
}
