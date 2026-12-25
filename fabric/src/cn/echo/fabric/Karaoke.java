package cn.echo.fabric;

import java.awt.*;
import java.awt.geom.*;
import java.util.List;

/** Use the playback clock and measured glyph advances for timed lyric fills. */
final class Karaoke {
    static double boundary(PlayerModel.Lyric row,long position,long end){
        int[] a=row.words;
        int length=row.text.length();
        if(a==null||a.length<3)return length*Settings.unit((position-row.at)/(double)Math.max(1,Math.min(10000,end-row.at)));
        int prev=0;
        for(int i=0;i+2<a.length;i+=3){
            int last=Math.min(length,Math.max(prev,a[i+2]));
            if(position<a[i])return prev;
            if(position<a[i]+a[i+1])return prev+(last-prev)*Settings.unit((position-a[i])/(double)Math.max(1,a[i+1]));
            prev=last;
        }
        return prev;
    }
    static double offset(PlayerModel m,int index){
        if(m.prefs.reduced||index<=0)return 0;
        double t=Settings.unit((m.position()-m.displayedLines().get(index).at)/320.);
        return (1-t)*(1-t)*(1-t);
    }
    static void paint(Graphics2D g,PlayerModel m,int index,int cx,int cy,int width,int size,Color idle,Color sung){
        paint(g,m,index,cx,cy,width,size,idle,sung,null);
    }
    static void paint(Graphics2D g,PlayerModel m,int index,int cx,int cy,int width,int size,Color idle,Color sung,Deck.Painter painter){
        List<PlayerModel.Lyric> list=m.displayedLines();
        if(index<0||index>=list.size())return;
        PlayerModel.Lyric row=list.get(index);
        long end=index+1<list.size()?list.get(index+1).at:m.track==null?row.at+4000:m.track.ms;
        String str=row.text;
        double b=boundary(row,m.position(),end);
        int cut=(int)b;
        if(cut>0&&cut<str.length()&&Character.isLowSurrogate(str.charAt(cut)))cut--;
        int next=cut<str.length()?str.offsetByCodePoints(cut,1):cut;
        Font font=new Font(Deck.FONT,Font.BOLD,size);
        g.setFont(font);
        FontMetrics fm=g.getFontMetrics();
        int full=fm.stringWidth(str);
        int left=fm.stringWidth(str.substring(0,cut)),right=fm.stringWidth(str.substring(0,next));
        double edge=left+(right-left)*(b-cut)/Math.max(1,next-cut);
        int x=full<=width?cx-full/2:cx-width/2-(int)Math.min(full-width,Math.max(0,edge-width*.6));
        int y=cy+(fm.getAscent()-fm.getDescent())/2;
        if(painter!=null){
            Rectangle2D visible=new Rectangle2D.Double(cx-width/2,cy-size,width,2*size);
            painter.text(str,font,x,y,idle,visible);
            painter.text(str,font,x,y,sung,visible.createIntersection(new Rectangle2D.Double(x,cy-size,edge,2*size)));
            return;
        }
        Shape clip=g.getClip();
        g.clipRect(cx-width/2,cy-size,width,2*size);
        g.setColor(idle);g.drawString(str,x,y);
        g.clip(new Rectangle2D.Double(x,cy-size,edge,2*size));g.setColor(sung);g.drawString(str,x,y);
        g.setClip(clip);
    }
    static void rolling(Graphics2D g,PlayerModel m,Color sung){
        int current=m.index();
        if(current<0)return;
        int step=52;
        double shift=offset(m,current);
        List<PlayerModel.Lyric> rows=m.displayedLines();
        Shape clip=g.getClip();g.clipRect(16,8,608,144);
        for(int i=Math.max(0,current-2);i<=Math.min(current+1,rows.size()-1);i++){
            int y=76+(int)Math.round((i-current+shift)*step);
            if(y<0||y>160)continue;
            if(i==current){
                paint(g,m,i,320,y,592,26,new Color(0xffafbdbe,true),sung);
                String pair=m.paired(rows.get(i));
                if(!pair.isEmpty())caption(g,pair,y+26,14,208);
            }else caption(g,rows.get(i).text,y,16,Math.max(0,239-Math.abs(y-76)));
        }
        g.setClip(clip);
    }
    private static void caption(Graphics2D g,String str,int y,int size,int alpha){
        g.setFont(new Font(Deck.FONT,Font.PLAIN,size));FontMetrics metrics=g.getFontMetrics();
        g.setColor(new Color(255,255,255,alpha));
        g.drawString(str,320-metrics.stringWidth(str)/2,y+(metrics.getAscent()-metrics.getDescent())/2);
    }
}
