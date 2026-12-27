package cn.echo.fabric;

import java.util.List;

/** Positions in lyric rows. Retarget without jumping when a wheel emits another tick. */
final class LyricMotion {
    private double from,to,slope,remainder;
    private long since,duration;
    static double ease(double x){
        double u=Settings.unit(x);
        return u*u*(3-2*u);
    }
    static double follow(List<PlayerModel.Lyric> lines,int index,long position,boolean still){
        if(index<=0)return 0;
        if(still)return index;
        int start=lines.get(index).at;
        long span=index+1<lines.size()?Math.min(320,Math.max(1,lines.get(index+1).at-start)):320;
        return index-1+ease((position+60-start)/(double)span);
    }
    int steps(double delta){
        if(Math.signum(delta)!=Math.signum(remainder))remainder=0;
        remainder+=delta;
        int whole=(int)(remainder+Math.copySign(1e-8,remainder));
        remainder-=whole;
        return whole;
    }
    void reset(){duration=0;slope=remainder=from=to=0;}
    boolean moving(long now){return now-since<duration;}
    double at(long now){
        if(!moving(now))return to;
        double u=Settings.unit((now-since)/(double)duration);
        return from+(to-from)*ease(u)+slope*u*(1-u)*(1-u);
    }
    void move(double position,int target,long now,boolean reduced){
        double velocity=0;
        if(moving(now)){
            double u=Settings.unit((now-since)/(double)duration);
            velocity=(1-u)*(6*u*(to-from)+(1-3*u)*slope)/duration;
        }
        since=now;from=position;to=target;
        duration=reduced?0:300+Math.min(140,(long)Math.max(0,(Math.abs(to-from)-1)*24));
        slope=Math.signum(velocity)==Math.signum(to-from)?
            Math.copySign(Math.min(3*Math.abs(to-from),Math.abs(velocity*duration)),velocity):0;
    }
}
