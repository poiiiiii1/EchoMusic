package cn.echo.fabric;

import java.awt.*;
import java.awt.image.*;
import java.io.File;
import java.util.*;
import javax.imageio.ImageIO;

public final class IconShapeTest {
    private static final String[] IDS=("wave home search explore library queue history lyrics comments playback settings "+
        "music palette refresh ranks login play pause prev next like solo shared close up down back add priority volume mute check blocks").split(" ");
    private static final int STEPS=Words.ICON_STEPS;
    private static final Color ACTIVE=new Color(0xc6acff),IDLE=new Color(0xd8d5e2);
    private static void check(boolean ok,String reason){if(!ok)throw new AssertionError(reason);}
    private static Graphics2D graphics(BufferedImage target){
        Graphics2D g=target.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
        return g;
    }
    private static int[] pixels(String from,String to,int step,int highlight){
        BufferedImage image=new BufferedImage(112,112,BufferedImage.TYPE_INT_ARGB);
        Graphics2D g=graphics(image);
        if(to==null)Words.icon(g,from,8,8,96,Color.WHITE,highlight);
        else Words.transition(g,from,to,8,8,96,Color.WHITE,step,highlight);
        g.dispose();
        int[] pixels=((DataBufferInt)image.getRaster().getDataBuffer()).getData();
        int count=0;
        for(int i=0;i<pixels.length;i++)if((pixels[i]>>>24)>1){
            int x=i%112,y=i/112;
            check(x>=8&&y>=8&&x<104&&y<104,from+" would clip");
            count++;
        }
        check(count>300,from+" shape disappeared");
        return pixels;
    }
    private static void verify(String from,String to,int highlight){
        int[] previous=null;Set<Integer> shapes=new HashSet<>();
        for(int i=0;i<=STEPS;i++){
            int[] image=pixels(from,to,i,to==null?i:highlight);
            shapes.add(Arrays.hashCode(image));
            if(to!=null){
                check(Arrays.equals(image,pixels(to,from,STEPS-i,highlight)),from+" reverse differs");
                if(i==0||i==STEPS)check(Arrays.equals(image,pixels(i==0?from:to,null,0,highlight)),from+" endpoint differs");
            }
            if(previous!=null){
                long difference=0;
                for(int p=0;p<image.length;p++)difference+=Math.abs((previous[p]>>>24)-(image[p]>>>24));
                check(difference<1100*255,from+" abrupt jump at "+i);
            }
            previous=image;
        }
        check(shapes.size()==STEPS+1,from+" stationary steps "+shapes.size());
    }
    public static void main(String[] args)throws Exception{
        check(STEPS==16,"atlas precision");
        for(String id:IDS)verify(id,null,0);
        for(int active:new int[]{0,8,16}){
            verify("play","pause",active);verify("volume","mute",active);
        }
        System.out.println("PASS "+IDS.length+" vector icons, "+(STEPS+1)+" frames and reversible playback transitions");
        if(args.length==0)return;
        BufferedImage image=new BufferedImage(1140,862,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=graphics(image);
        g.setColor(new Color(0x191925));g.fillRect(0,0,image.getWidth(),image.getHeight());
        g.setFont(new Font("SansSerif",Font.PLAIN,15));
        for(int i=0;i<IDS.length+2;i++){
            int x=380*(i/12),y=18+70*(i%12);
            String id=i<IDS.length?IDS[i]:i==IDS.length?"play":"volume";
            g.setColor(IDLE);g.drawString(i<IDS.length?id:id+" /",x+12,y+23);
            for(int j=0;j<=4;j++){
                int left=x+100+j*54;
                if(i<IDS.length)Words.icon(g,id,left,y,34,j==0?IDLE:ACTIVE,j*4);
                else Words.transition(g,id,id.equals("play")?"pause":"mute",left,y,34,ACTIVE,j*4,12);
            }
        }
        g.dispose();
        ImageIO.write(image,"png",new File(args[0]));
    }
}
