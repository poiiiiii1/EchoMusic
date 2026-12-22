package cn.echo.fabric;

import java.awt.*;
import java.awt.geom.*;
import java.util.Random;

/** Original scenery for the player, the login panel and missing playlist artwork. */
final class Landscape {
    private static Color c(int value){return new Color(value);}
    private static Color alpha(int rgb,int a){return new Color((a<<24)|rgb,true);}
    private static int blend(int a,int b,double t){
        int rgb=0;
        for(int s=0;s<24;s+=8)rgb|=(int)(((a>>s)&255)*(1-t)+((b>>s)&255)*t)<<s;
        return rgb;
    }
    static void paint(Graphics2D graphics,Settings p,int x,int y,int w,int h,int variant){
        Graphics2D g=(Graphics2D)graphics.create();
        try{
            g.translate(x,y);
            g.clip(new RoundRectangle2D.Float(0,0,w,h,p.blocks()?0:38,p.blocks()?0:38));
            // Small squares show a full-height crop around the sun.
            double scale=Math.max(w/768d,h/216d);
            g.scale(scale,scale);g.translate(Math.min(0,(w/scale-768)*.97),0);
            Random random=new Random(5401L+variant);
            int night=0x111738,blue=p.hue(variant%3),pink=p.hue((variant+1)%3),aqua=p.hue((variant+2)%3);
            boolean pixel=p.blocks();
            int top=pixel?0x125277:blend(blue,night,.47),low=pixel?0xffcd73:blend(pink,0xffba91,.38);
            g.setPaint(new GradientPaint(0,0,c(top),0,175,c(low)));g.fillRect(0,0,770,218);
            int sun=643+variant%3*8;
            if(pixel){
                g.setColor(alpha(0xffe18d,66));g.fillRect(sun-43,25,86,86);
                g.setColor(alpha(0xffe18d,128));g.fillRect(sun-34,34,68,68);
                g.setColor(c(0xfff4bf));g.fillRect(sun-24,44,48,48);
                for(int i=0;i<9;i++){
                    int left=315+random.nextInt(449),y0=12+random.nextInt(90);
                    g.setColor(alpha(0xc6fbff,86));g.fillRect(left,y0,50,6);g.fillRect(left+12,y0-7,19,7);
                }
            }else{
                g.setPaint(new RadialGradientPaint(sun,91,186,new float[]{0,.5f,1},
                    new Color[]{alpha(0xffdfa6,244),alpha(pink,140),alpha(pink,0)}));
                g.fillRect(sun-190,0,382,216);
                for(int i=0;i<70;i++){
                    int xx=200+random.nextInt(570),yy=random.nextInt(87),s=i%11==0?3:1;
                    g.setColor(alpha(0xffffff,70+random.nextInt(149)));g.fillOval(xx,yy,s,s);
                    if(s==3){g.fillRect(xx+1,yy-3,1,9);g.fillRect(xx-3,yy+1,9,1);}
                }
                g.setPaint(new GradientPaint(0,35,c(0xfff9dc),0,132,c(0xffca83)));g.fillOval(sun-50,37,100,100);
                g.setStroke(new BasicStroke(1));
                for(int i=0;i<3;i++){
                    int r=64+19*i;g.setColor(alpha(0xfff8dc,101-i*25));g.drawOval(sun-r,87-r,r*2,r*2);
                }
                for(int i=0;i<4;i++){
                    int x0=275+random.nextInt(470),y0=30+random.nextInt(52);
                    g.setPaint(new GradientPaint(x0,y0,alpha(0xffffff,205),x0+51,y0-25,alpha(0xffffff,0)));
                    g.drawLine(x0,y0,x0+51,y0-25);
                }
            }
            int[] slopes=pixel?new int[]{0x539999,0x216462,0x133e44,0x0e2936}:
                new int[]{blend(blue,pink,.42),blend(blue,night,.42),blend(aqua,night,.65),blend(blue,night,.84)};
            for(int layer=0;layer<4;layer++){
                int step=pixel?8:4;
                Path2D path=new Path2D.Double();path.moveTo(0,218);
                for(int i=0;i<=768;i+=step){
                    double peak=Math.sin(i*.026+layer*2.2+variant*.4)*16+Math.sin(i*.053+layer)*6;
                    double height=99+layer*23+peak+Math.cos((i-sun)*.019)*22;
                    int row=pixel?((int)height/8)*8:(int)height;
                    if(pixel){
                        g.setColor(c(slopes[layer]));g.fillRect(i,row,step,218-row);
                        if(layer==3){
                            g.setColor(c(0x8ec456));g.fillRect(i,row,step,4);
                            if(i>386&&i%48==0&&i!=624)tree(g,i,row,random.nextInt(3)+3);
                            if(i%40==0){g.setColor(c(0xffc368));g.fillRect(i,row-5,3,5);}
                        }
                    }else path.lineTo(i,row);
                }
                if(!pixel){
                    path.lineTo(768,218);path.closePath();
                    g.setPaint(new GradientPaint(0,90,c(slopes[layer]),0,221,c(blend(slopes[layer],night,.43))));
                    g.fill(path);
                }
            }
            if(variant==0&&w>h*2){
                int shade=pixel?0x102c32:blend(blue,night,.87);
                g.setPaint(new LinearGradientPaint(0,0,591,0,new float[]{0,.39f,.78f,1},
                        new Color[]{c(shade),alpha(shade,231),alpha(shade,159),alpha(shade,0)}));
                g.fillRect(0,0,592,216);
            }
        }finally{g.dispose();}
    }
    private static void tree(Graphics2D g,int x,int y,int d){
        g.setColor(c(0x482d29));g.fillRect(x-d,y-10*d,d*2,10*d);
        for(int i=0;i<4;i++){
            g.setColor(c(i%2==0?0x146253:0x29805b));
            int r=(4-i)*d;g.fillRect(x-r,y-(5+i*2)*d,2*r,3*d);
            g.setColor(c(0x5da253));g.fillRect(x-r,y-(5+i*2)*d,r,d);
        }
    }
    static void cube(Graphics2D g,int x,int y,int d,int top,int side){
        g.setColor(c(top));g.fillPolygon(new int[]{x,x+d,x,x-d},new int[]{y-d,y-d/2,y,y-d/2},4);
        g.setColor(c(side));g.fillPolygon(new int[]{x-d,x,x,x-d},new int[]{y-d/2,y,y+d,y+d/2},4);
        g.setColor(c(blend(side,0x082533,.38)));g.fillPolygon(new int[]{x,x+d,x+d,x},new int[]{y,y-d/2,y+d/2,y+d},4);
    }
}
