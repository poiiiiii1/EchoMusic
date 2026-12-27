package cn.echo.fabric;

/** Keep hit areas fixed during a reversible lift and a single light sweep. */
final class CardMotion {
    private Object item;
    private double from;
    private long start;
    private boolean hot;
    double focus;
    double scan=-1;
    boolean update(Object next,boolean over,long now,boolean reduced){
        if(next!=item){item=next;hot=false;from=focus=0;start=now;}
        double t=LyricMotion.ease((now-start)/(hot?210.:185.));
        focus=from+((hot?1:0)-from)*t;
        if(over!=hot){from=focus;hot=over;start=now;}
        if(reduced)focus=hot?1:0;
        scan=!reduced&&hot&&now-start<700?LyricMotion.ease((now-start)/700.):-1;
        return !reduced&&(scan>=0||focus!=(hot?1:0));
    }
}
