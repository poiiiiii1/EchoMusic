package cn.echo.fabric;
import java.awt.image.*;
import java.util.*;
public class ScaleBench {
    public static void main(String[] args)throws Exception{
        Deck.warm();
        var home=new PlayerModel(s->{},Runnable::run);
        home.prefs.sounds=false;home.page("home");
        Deck opening=new Deck(home);
        var large=new BufferedImage(1664,1075,BufferedImage.TYPE_INT_ARGB);
        opening.homeCache(large.getWidth(),large.getHeight()).run();
        opening.enter(false);
        int count=0,last=0;
        long start=System.nanoTime(),spent=0;
        for(int frame=0;frame<48;frame++){
            int key=opening.frameKey(-1,-1,false);
            if(count==0||key!=last){
                long t=System.nanoTime();
                opening.menu(large,-1,-1,true);
                spent+=System.nanoTime()-t;count++;last=key;
            }
            long remaining=(frame+1)*1_000_000_000L/120-(System.nanoTime()-start);
            if(remaining>0)Thread.sleep(remaining/1_000_000L,(int)(remaining%1_000_000L));
        }
        System.out.printf("160%% opening 400ms: %d repaints / 48 samples, %.2f ms paint time%n",count,spent/1e6);
        if(count!=1)throw new AssertionError("opening invalidates static content");
        var m=new PlayerModel(s->{},Runnable::run);
        m.prefs.sounds=false;m.page("lyrics");m.prefs.style=2;
        m.track=new PlayerModel.Song();m.track.ms=180000;m.track.id="1";m.track.name="EchoMusic";m.track.artist="Test";
        m.lines=new ArrayList<>();
        for(int i=0;i<80;i++){
            var row=new PlayerModel.Lyric();row.text="在晚风吹来的时候  "+i;row.at=i*2000;m.lines.add(row);
        }
        m.audio.sync(35000,false);
        Deck d=new Deck(m);
        for(int scale:new int[]{100,160}){
            var image=new BufferedImage(1040*scale/100,672*scale/100,BufferedImage.TYPE_INT_ARGB);
            long[] ns=new long[100];
            for(int i=-20;i<100;i++){
                if(i%6==0)d.wheel(i<50?1:-1);
                long t=System.nanoTime();d.menu(image,524,274,true);
                if(i>=0)ns[i]=System.nanoTime()-t;
            }
            Arrays.sort(ns);
            System.out.printf("Lyric wheel %d%% median %.2f ms p95 %.2f ms%n",scale,ns[50]/1e6,ns[95]/1e6);
        }
    }
}
