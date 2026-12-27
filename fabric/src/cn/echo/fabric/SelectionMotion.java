package cn.echo.fabric;

import java.awt.Rectangle;

/** One continuous glass highlight per mutually exclusive group of buttons. */
final class SelectionMotion {
    private static final int DURATION=425;
    private final Axis horizontal=new Axis(),vertical=new Axis();
    private boolean ready,moving;
    private int trackX,trackWidth;
    private long since;

    // Lyrics and comments share a selector but use different header layouts.
    // Preserve the relative position of both ends when the track moves or resizes.
    void track(int x,int width){
        if(ready&&trackWidth>0&&(x!=trackX||width!=trackWidth)){
            Axis a=horizontal;
            double scale=(double)width/trackWidth;
            a.lo=x+(a.lo-trackX)*scale;a.hi=x+(a.hi-trackX)*scale;
            a.fromLo=x+(a.fromLo-trackX)*scale;a.fromHi=x+(a.fromHi-trackX)*scale;
            a.toLo=x+(int)Math.round((a.toLo-trackX)*scale);
            a.toHi=x+(int)Math.round((a.toHi-trackX)*scale);
            a.stretch*=scale;
        }
        trackX=x;trackWidth=width;
    }

    private static final class Axis {
        double lo,hi,fromLo,fromHi,stretch;
        int toLo,toHi;
        void aim(int start,int end){
            fromLo=lo;fromHi=hi;toLo=start;toHi=end;
            // Only stretch the distance shared by both edges. A pure resize stays anchored.
            double a=start-lo,b=end-hi;
            double limit=Math.min(98,(end-start)*.8);
            stretch=a*b<=0?0:Math.copySign(Math.min(limit,Math.min(Math.abs(a),Math.abs(b))),a);
        }
        void sample(double travel,double lead,double trail,double rebound){
            double kick=Math.copySign(Math.min(6,Math.abs(stretch)*.08)*rebound,stretch);
            lo=fromLo+(toLo-fromLo-stretch)*travel;
            hi=fromHi+(toHi-fromHi-stretch)*travel;
            if(stretch>0){lo+=stretch*trail+kick;hi+=stretch*lead;}
            else{lo+=stretch*lead;hi+=stretch*trail+kick;}
        }
        void finish(){lo=toLo;hi=toHi;}
    }
    boolean update(int x,int y,int w,int h,long now,boolean reduced){
        if(moving)sample(now);
        if(!ready||horizontal.toLo!=x||horizontal.toHi!=x+w||vertical.toLo!=y||vertical.toHi!=y+h){
            horizontal.aim(x,x+w);vertical.aim(y,y+h);
            since=now;moving=ready;ready=true;
        }
        if(reduced||!moving){
            horizontal.finish();vertical.finish();moving=false;
        }
        return moving;
    }
    private void sample(long now){
        long ms=now-since;
        if(ms>=DURATION){horizontal.finish();vertical.finish();moving=false;return;}
        // The front starts first. The back catches up, squeezes inward and releases
        // without pushing the front beyond the last button.
        double lead=LyricMotion.ease(ms/225.);
        double trail=LyricMotion.ease((ms-58)/222.);
        double travel=LyricMotion.ease((ms-40)/217.);
        double rebound=ms<285?LyricMotion.ease((ms-215)/70.):1-LyricMotion.ease((ms-285)/(DURATION-285.));
        horizontal.sample(travel,lead,trail,rebound);
        vertical.sample(travel,lead,trail,rebound);
    }
    double x(){return horizontal.lo;}
    double y(){return vertical.lo;}
    double width(){return horizontal.hi-horizontal.lo;}
    double height(){return vertical.hi-vertical.lo;}
    Rectangle damage(){
        int left=(int)Math.floor(Math.min(horizontal.fromLo,horizontal.toLo))-2;
        int top=(int)Math.floor(Math.min(vertical.fromLo,vertical.toLo))-2;
        int right=(int)Math.ceil(Math.max(horizontal.fromHi,horizontal.toHi))+2;
        int bottom=(int)Math.ceil(Math.max(vertical.fromHi,vertical.toHi))+2;
        return new Rectangle(left,top,right-left,bottom-top);
    }
}
