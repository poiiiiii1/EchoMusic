package cn.echo.fabric;
import java.awt.image.*;
public class MenuBench {
 public static void main(String[] args){
  var m=new PlayerModel(s->{},Runnable::run);m.prefs.sounds=false;m.prefs.reduced=true;
  m.page("settings");var d=new Deck(m);
  for(int scale:new int[]{100,160}){
   BufferedImage im=new BufferedImage(1040*scale/100,672*scale/100,2);
   for(int i=0;i<45;i++)d.menu(im,50,72,true);
   long[] samples=new long[140];
   for(int i=0;i<samples.length;i++){
    long a=System.nanoTime();d.menu(im,686+(i%6)*56,148,true);samples[i]=System.nanoTime()-a;
   }
   java.util.Arrays.sort(samples);System.out.printf("scale %d%% median %.2fms p95 %.2fms%n",scale,samples[70]/1e6,samples[133]/1e6);
  }
 }
}