package cn.echo.fabric;

import java.awt.*;
import java.awt.geom.*;
import java.util.Arrays;

/** Matching SVG command sequences let each vertex and curve move independently. */
final class IconShape {
    private static final int N=Words.ICON_STEPS;
    private static final BasicStroke[] STROKES=new BasicStroke[N+1];
    static {
        for(int i=0;i<=N;i++)STROKES[i]=new BasicStroke(1.7f+.55f*i/N,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND);
    }
    private static final class Path {
        final String commands;
        final float[] points;
        Path(String source){
            StringBuilder ops=new StringBuilder();
            String[] tokens=source.replaceAll("([MLQCZ])"," $1 ").trim().split("\\s+");
            int count=0;
            float[] coords=new float[tokens.length];
            for(String token:tokens){
                if(token.length()==1&&"MLQCZ".indexOf(token.charAt(0))>=0)ops.append(token);
                else coords[count++]=Float.parseFloat(token);
            }
            commands=ops.toString();points=Arrays.copyOf(coords,count);
        }
        void match(Path other){
            if(!commands.equals(other.commands)||points.length!=other.points.length)
                throw new IllegalArgumentException("Incompatible SVG paths: "+commands+" / "+other.commands);
        }
    }
    private static final class Frame {
        final Path2D.Float line=new Path2D.Float();
        Path2D.Float body;
        Frame(String commands,float[] p){
            int k=0;
            // Z marks the parts that fill on highlight. Even-odd keeps cutouts clear.
            Path2D.Float part=new Path2D.Float();
            for(int i=0;i<commands.length();i++){
                switch(commands.charAt(i)){
                    case 'M':
                        line.append(part,false);part.reset();
                        part.moveTo(p[k++],p[k++]);break;
                    case 'L':part.lineTo(p[k++],p[k++]);break;
                    case 'Q':part.quadTo(p[k++],p[k++],p[k++],p[k++]);break;
                    case 'C':part.curveTo(p[k++],p[k++],p[k++],p[k++],p[k++],p[k++]);break;
                    case 'Z':
                        part.closePath();
                        if(body==null)body=new Path2D.Float(Path2D.WIND_EVEN_ODD);
                        body.append(part,false);break;
                }
            }
            line.append(part,false);
            if(k!=p.length)throw new IllegalArgumentException("Wrong coordinate count");
        }
    }
    private final Path idle,active;
    private final Frame[] steps=new Frame[N+1];
    // Only paired transport controls allocate the second dimension.
    private IconShape peer;
    private Frame[][] transitions;
    IconShape(String idle,String active){
        this.idle=new Path(idle);this.active=new Path(active);this.idle.match(this.active);
    }
    private float point(int i,float amount){return idle.points[i]+(active.points[i]-idle.points[i])*amount;}
    // Deck.warm() can prepare normal states on the loader worker during the first render.
    private synchronized Frame frame(IconShape target,int move,int level){
        Frame[] cache=steps;
        if(move>0&&target!=this){
            if(peer!=target){
                idle.match(target.idle);peer=target;transitions=new Frame[N+1][];
            }
            if(transitions[move]==null)transitions[move]=new Frame[N+1];
            cache=transitions[move];
        }
        if(cache[level]==null){
            float[] p=new float[idle.points.length];
            float h=level/(float)N;
            for(int i=0;i<p.length;i++){
                float a=point(i,h),b=target.point(i,h);
                p[i]=(a*(N-move)+b*move)/N;
            }
            cache[level]=new Frame(idle.commands,p);
        }
        return cache[level];
    }
    void draw(Graphics2D g,IconShape target,int x,int y,int size,Color ink,int step,int highlight){
        int level=Math.max(0,Math.min(N,highlight));
        Frame f=step>=N?target.frame(target,0,level):frame(target,Math.max(0,step),level);
        Graphics2D pen=(Graphics2D)g.create();
        pen.translate(x,y);pen.scale(size/24.,size/24.);
        if(level!=0&&f.body!=null){
            pen.setColor(level==N?ink:new Color(ink.getRed(),ink.getGreen(),ink.getBlue(),ink.getAlpha()*level/N));
            pen.fill(f.body);
        }
        pen.setStroke(STROKES[level]);
        pen.setColor(ink);pen.draw(f.line);pen.dispose();
    }
}
