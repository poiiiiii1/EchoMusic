package cn.echo.fabric;

/** Values in design pixels, evaluated from the render clock, independent of ticks and FPS. */
final class PageMotion {
    static final PageMotion STILL=new PageMotion(0,0,1,1);
    final double dx,dy,scale,alpha;
    private PageMotion(double dx,double dy,double scale,double alpha){
        this.dx=dx;this.dy=dy;this.scale=scale;this.alpha=alpha;
    }
    int x(int value){return (int)Math.round(603+dx+(value-603)*scale);}
    int y(int value){return (int)Math.round(265+dy+(value-265)*scale);}
    int inverseX(int value){return (int)Math.round(603+(value-603-dx)/scale);}
    int inverseY(int value){return (int)Math.round(265+(value-265-dy)/scale);}
    static PageMotion enter(String page,long elapsed,int mode){
        if(mode==0)return STILL;
        double f=Settings.unit(elapsed/("lyrics".equals(page)?350d:280d));
        if(f>=1)return STILL;
        double k=1-f,drift=k*k*k,scale=1,dx=0,dy=0;
        switch(page){
            case "search":dx=62;dy=-5;break;
            case "library":dx=-18;dy=36;scale=.966;break;
            case "playlist":dx=86;scale=.985;break;
            case "queue":dy=-29;dx=14;break;
            case "history":dx=-38;dy=-9;break;
            case "lyrics":dy=44;scale=1.036;break;
            case "comments":dx=32;dy=27;break;
            case "detail":scale=.93;dy=12;break;
            case "playback":dx=32;scale=.969;break;
            case "settings":dy=-17;scale=.948;break;
            case "login":dx=-22;dy=18;scale=.932;break;
            default:dy=19;scale=.955;
        }
        double spring=mode==1?drift-1.1*f*k*k:drift;
        return new PageMotion(dx*drift,dy*spring,1+(scale-1)*spring,1-Math.pow(Math.max(0,1-f*1.38),3));
    }
    static PageMotion leave(long elapsed){
        double f=Settings.unit(elapsed/138d);
        return new PageMotion(-9*f,-5*f,1-.018*f,(1-f)*(1-f));
    }
}
