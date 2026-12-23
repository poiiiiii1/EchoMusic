package cn.echo.fabric;

import javax.sound.sampled.*;

final class Chime {
    private static final int[] NOTES={400,460,520,600,640,720,360,300,240,800,420,560,480,320,860,960,680,540,280,200,160,880,980,1120,1280};
    private boolean armed;
    void arm(){armed=true;}
    void play(Settings p,int id){
        if(!armed||!p.sounds||p.effects==0)return;
        double gain=p.effects*.01;
        Compat.background(()->{
            int n=1200+(id%5)*360;
            byte[] samples=new byte[n*2];
            double filter=0;
            for(int i=0;i<n;i++){
                double t=i/24000.,env=Math.min(1,t/.004)*Math.exp(-7.*i/n);
                filter+=.3*((Math.random()-.5)-filter);
                int v=(int)((Math.sin(2*Math.PI*NOTES[id]*t)+.24*filter)*gain*env*8000);
                samples[i*2]=(byte)v;samples[i*2+1]=(byte)(v>>8);
            }
            try{
                Clip clip=AudioSystem.getClip();
                clip.addLineListener(e->{if(e.getType()==LineEvent.Type.STOP)clip.close();});
                clip.open(new AudioFormat(24000,16,1,true,false),samples,0,samples.length);clip.start();
            }catch(Exception ignored){}
        });
    }
}
