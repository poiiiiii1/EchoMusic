package cn.echo.fabric;

/** Per-track stereo processor. Delay times stay constant when the sample rate changes. */
final class SoundStage {
    private final double[] left,right;
    private final int cross,room;
    private int pos;
    private double pan,shadowL,shadowR,orbit;
    private final double step;
    private double bassL,bassR,airL,airR,low,high,space,reverb;
    private final double a,b,ramp;
    SoundStage(int rate){
        step=2*Math.PI/(rate*18d);cross=Math.max(1,rate*6/10000);room=rate*31/1000;
        left=new double[room+cross+1];right=new double[left.length];
        a=1-Math.exp(-2*Math.PI*155/rate);b=1-Math.exp(-2*Math.PI*4500/rate);ramp=1-Math.exp(-65d/rate);
    }
    private static int sample(byte[] v,int i,int w){
        return w==3?(v[i]&255)|((v[i+1]&255)<<8)|(v[i+2]<<16):(v[i]&255)|(v[i+1]<<8);
    }
    private static void put(byte[] v,int i,int w,double value){
        int scale=w==3?8388608:32768;
        int n=(int)Math.max(-scale,Math.min(scale-1,value));
        v[i]=(byte)n;v[i+1]=(byte)(n>>8);
        if(w==3)v[i+2]=(byte)(n>>16);
    }
    void process(byte[] data,int n,int w,Settings prefs){
        double targetLow=Math.pow(10,prefs.bass/20d)-1,targetHigh=Math.pow(10,prefs.treble/20d)-1;
        int mode=prefs.direction;
        double targetSpace=mode==0?0:prefs.space*.01,targetRoom=prefs.room*.0035;
        double targetPan=mode==2?Math.sin(prefs.bearing):mode==3?Math.sin(orbit):0;
        if(mode==3)orbit=(orbit+step*n/(2*w))%(2*Math.PI);
        if(targetLow==0&&targetHigh==0&&targetSpace==0&&targetRoom==0&&
            Math.abs(low)+Math.abs(high)+space+reverb+Math.abs(pan)<.00001)return;
        for(int i=0;i+2*w<=n;i+=2*w){
            low+=ramp*(targetLow-low);high+=ramp*(targetHigh-high);
            space+=ramp*(targetSpace-space);reverb+=ramp*(targetRoom-reverb);
            double l=sample(data,i,w),r=sample(data,i+w,w);
            bassL+=a*(l-bassL);bassR+=a*(r-bassR);airL+=b*(l-airL);airR+=b*(r-airR);
            l+=low*bassL+high*(l-airL);r+=low*bassR+high*(r-airR);
            int x=(pos+left.length-cross)%left.length,h=(pos+left.length-room)%left.length;
            double side=(l-r)*.24*space;
            double u=l+side+space*.24*right[x]+reverb*right[h];
            double v=r-side+space*.24*left[x]+reverb*left[(h+cross)%left.length];
            // Interaural time difference up to 0.6 ms. Attenuate treble at the far ear.
            pan+=ramp*(targetPan*space-pan);
            shadowL+=b*.5*(l-shadowL);shadowR+=b*.5*(r-shadowR);
            if(Math.abs(pan)>.001){
                double distance=Math.abs(pan),delay=cross*distance;
                int past=(pos+left.length-(int)delay)%left.length;
                int older=(past+left.length-1)%left.length;
                double ratio=delay-(int)delay;
                double[] samples=pan>0?left:right;
                double delayed=(past==pos?(pan>0?l:r):samples[past])*(1-ratio)+samples[older]*ratio;
                double far=(delayed*.68+(pan>0?shadowL:shadowR)*.32)*.52;
                if(pan>0)u+=(far-u)*distance;else v+=(far-v)*distance;
            }
            left[pos]=l+reverb*.67*right[h];right[pos]=r+reverb*.67*left[h];
            pos=(pos+1)%left.length;
            double gain=1/(1+space*.28+reverb*.6+.48*(Math.max(0,low)+Math.max(0,high)));
            put(data,i,w,u*gain);put(data,i+w,w,v*gain);
        }
    }
}
