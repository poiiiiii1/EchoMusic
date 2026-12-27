package cn.echo.fabric;

import java.awt.image.BufferedImage;
import java.util.*;

public final class MotionTest {
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    static void close(double a,double b,String why){check(Math.abs(a-b)<.001,why+" "+a+" vs "+b);}
    static void scroll(){
        var scroll=new LyricMotion();
        scroll.move(10,11,1000,false);
        close(scroll.at(1000),10,"wheel starts from displayed position");
        check(scroll.at(1033)>10&&scroll.at(1033)<10.12,"no initial jump at 30 Hz");
        double value=scroll.at(1090),speed=value-scroll.at(1089);
        scroll.move(value,12,1090,false);
        close(value,scroll.at(1090),"successive ticks are continuous");
        close(speed,scroll.at(1091)-value,"wheel velocity");
        value=scroll.at(1180);
        scroll.move(value,10,1180,false);
        close(value,scroll.at(1180),"reverse stays continuous");
        for(int ms=1181;ms<1599;ms++)
            check(Math.abs(scroll.at(ms)-scroll.at(ms-1))<.017,"reverse speed");
        close(scroll.at(1600),10,"lands on target");
        scroll.move(10,14,1700,true);close(scroll.at(1700),14,"reduced motion snaps");
        check(scroll.steps(.1)==0&&scroll.steps(.25)==0&&scroll.steps(.65)==1,"trackpad accumulates");
        check(scroll.steps(.75)==0&&scroll.steps(-.95)==0&&scroll.steps(-.05)==-1,"reverse cancels remainder");
        check(scroll.steps(3)==3,"multi-notch");
        var m=new PlayerModel(p->{},Runnable::run);
        m.track=LayoutTest.track("one");m.prefs.sounds=false;
        m.lines=new ArrayList<>();
        for(int i=0;i<14;i++){
            var row=new PlayerModel.Lyric();row.at=i*1000;row.text="第 "+i+" 行歌词";
            m.lines.add(row);
        }
        close(LyricMotion.follow(m.lines,5,4940,false),4,"lead in");
        close(LyricMotion.follow(m.lines,5,5100,false),4.5,"fractional center");
        close(LyricMotion.follow(m.lines,5,5400,false),5,"line settled");
        close(LyricMotion.follow(m.lines,5,5000,true),5,"paused at line start");
        m.page("lyrics");m.audio.sync(5000,true);m.prefs.reduced=true;
        var d=new Deck(m);var image=new BufferedImage(1040,672,2);
        d.menu(image,-1,-1,true);
        d.wheel(.125);d.menu(image,-1,-1,true);
        check(!d.click(710,42),"fractional motion cannot detach follow");
        d.wheel(.875);d.menu(image,-1,-1,true);
        check(d.click(710,42),"manual follow visible after full notch");
    }
    static void icons(){
        var state=new IconMotion();
        state.update("play",false,1000,false);
        check(state.level()==0,"idle icon");
        state.update("play",true,1020,false);
        state.update("play",true,1090,false);
        int mid=state.level();
        check(mid>0&&mid<Words.ICON_STEPS,"hover interpolates");
        state.update("play",false,1090,false);
        check(state.level()==mid,"reversal starts from current shape");
        state.update("play",false,1290,false);check(state.level()==0,"settled icon");
        state.update("pause",true,1300,false);state.update("pause",true,1390,false);
        check(state.change()>0&&state.change()<Words.ICON_STEPS,"play morphs to pause");
        state.update("play",false,1390,true);
        check(state.level()==0&&!state.moving(1390),"reduced icon");
    }
    static void selection(){
        var pill=new SelectionMotion();
        check(!pill.update(544,28,116,32,1000,false),"first selection appears in place");
        pill.update(660,28,116,32,1100,false);
        pill.update(660,28,116,32,1165,false);
        check(pill.x()<548&&pill.width()>130,"leading end stretches before trailing end");
        pill.update(660,28,116,32,1240,false);
        check(pill.x()>560&&pill.x()<595&&pill.width()>140,"follow through");
        pill.update(660,28,116,32,1390,false);
        check(pill.width()<114&&pill.width()>105,"gentle compression on arrival");
        close(pill.x()+pill.width(),776,"leading end stays on the rail");
        check(!pill.update(660,28,116,32,1540,false),"motion should stop requesting frames");
        close(pill.x(),660,"settled left");close(pill.width(),116,"settled width");
        pill.update(544,28,116,32,1600,false);
        pill.update(544,28,116,32,1710,false);
        double x=pill.x(),w=pill.width();
        check(x<630&&w>130,"leftward stretch");
        pill.update(892,28,116,32,1710,false);
        close(pill.x(),x,"reversal position");close(pill.width(),w,"reversal width");
        for(int t=1710;t<2180;t++){
            pill.update(892,28,116,32,t,false);
            check(pill.x()>=544&&pill.x()+pill.width()<=1008.001&&pill.width()<185,"stretch bounded on long jumps");
        }
        pill.update(20,80,144,36,2200,true);
        pill.update(20,448,104,36,2300,false);
        pill.update(20,448,104,36,2375,false);
        check(pill.height()>40&&pill.width()<=144,"navigation stretches vertically");
        pill.update(20,448,104,36,2380,true);
        close(pill.x(),20,"aligned navigation");close(pill.y(),448,"reduced motion");
        close(pill.width(),104,"settings excludes palette shortcut");
        pill.update(408,28,112,32,2400,true);
        pill.track(408,224);
        pill.track(688,320);
        pill.update(848,28,160,32,2410,false);
        close(pill.x(),688,"lyrics and comments share selection in local coordinates");
        close(pill.width(),160,"comments rail width");
        pill.update(848,28,160,32,2500,false);
        x=pill.x();w=pill.width();
        pill.track(408,224);
        pill.update(408,28,112,32,2500,false);
        close(pill.x(),408+(x-688)*.7,"reverse across layouts");
        close(pill.width(),w*.7,"retain stretch across layouts");
    }
    public static void main(String[] args){
        scroll();icons();selection();System.out.println("PASS elastic selection, icons, reduced motion, continuous scroll, trackpad and follow");
    }
}
