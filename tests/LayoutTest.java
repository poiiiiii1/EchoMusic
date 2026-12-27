package cn.echo.fabric;

import java.awt.image.BufferedImage;
import java.util.*;
import com.google.gson.JsonObject;

public class LayoutTest {
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    static PlayerModel.Song track(String id){
        var row=new PlayerModel.Song();
        row.id=id;row.owner="dj";row.name="很长的歌名 🎵".repeat(12);
        row.artist="Echo";row.by="DJ";row.ms=180000;return row;
    }
    private static void activeLine(){
        var m=new PlayerModel(x->{},Runnable::run);m.track=track("short");
        var line=new PlayerModel.Lyric();line.text="歌词";line.at=0;
        m.lines=List.of(line);m.audio.sync(250,true);
        var im=new BufferedImage(500,100,BufferedImage.TYPE_INT_ARGB);
        var g=im.createGraphics();
        Karaoke.paint(g,m,0,250,50,460,25,java.awt.Color.GRAY,java.awt.Color.WHITE,null,true);
        g.dispose();
        int first=im.getWidth();
        for(int x=0;x<im.getWidth();x++)for(int y=0;y<im.getHeight();y++)
            if(im.getRGB(x,y)!=0)first=Math.min(first,x);
        check(first>=20&&first<35,"short timed line must align with the other lyrics");
    }
    public static void main(String[] args){
        activeLine();
        var clock=new PlayerModel(x->{},Runnable::run);
        clock.track=track("clock");clock.prefs.reduced=true;
        clock.page("lyrics");var clockDeck=new Deck(clock);
        clock.audio.sync(0,true);int noWords=clockDeck.frameKey(0,0,false);
        clock.audio.sync(80,true);
        check(noWords==clockDeck.frameKey(0,0,false),"empty lyrics wait for the next timeline pixel");
        clock.audio.sync(120,true);
        check(noWords!=clockDeck.frameKey(0,0,false),"timeline changes inside one second");
        var packets=new ArrayList<JsonObject>();
        var m=new PlayerModel(packets::add,Runnable::run);
        m.connected=m.playback=true;m.me="listener";m.track=track("1");
        m.prefs.reduced=true;m.prefs.sounds=false;m.audio.sync(24000,true);
        var d=new Deck(m);
        var im=new BufferedImage(Deck.W,Deck.H,BufferedImage.TYPE_INT_ARGB);
        d.menu(im,0,0,true);
        check(!d.click(540,580),"shared timeline is read only");
        check(d.click(610,626)&&packets.getLast().get("op").getAsString().equals("skip"),"shared vote");
        check(d.click(520,626)&&m.muted,"listener control mutes locally");
        m.muted=false;m.me="dj";d.menu(im,0,0,true);
        check(d.click(520,626)&&packets.getLast().get("op").getAsString().equals("pause"),"owner pause");
        check(d.click(924,438)&&m.screen.equals("search"),"empty recommendations search");
        m.page("home");m.solo=true;m.soloTarget="1";d.menu(im,0,0,true);
        int before=packets.size();
        check(d.click(320,580),"start personal scrub");
        d.drag(780);d.menu(im,780,580,true);
        check(m.position()==24000&&packets.size()==before,"drag previews only");
        d.release();
        check(m.position()>130000&&m.position()<150000,"commit on release");
        d.menu(im,0,0,true);
        check(d.click(600,580),"second scrub");
        m.track=track("2");m.soloTarget="2";m.audio.sync(2000,true);d.release();
        check(m.position()==2000,"stale drag after track change");
        check(d.click(72,625)&&m.screen.equals("lyrics"),"mini cover");
        d.menu(im,0,0,true);
        check(d.click(954,44),"lyric display popover");d.menu(im,0,0,true);
        check(d.click(594,138)&&m.prefs.overlay==0,"disable HUD from lyrics");
        d.menu(im,0,0,true);
        check(d.click(520,626)&&m.audio.paused,"dismiss without clicking through");
        d.menu(im,0,0,true);
        check(d.click(46,44)&&m.screen.equals("home"),"collapse");
        m.page("settings");d.menu(im,0,0,true);
        check(!d.click(312,222)&&!d.click(360,490)&&!d.click(912,408),"hidden settings have no hits");
        check(d.click(526,410)&&!m.prefs.blur,"disable blur");
        d.menu(im,0,0,true);check(im.getRGB(198,48)>>>24==255,"opaque fallback");
        check(d.click(548,160)&&m.prefs.theme==2,"schedule");d.menu(im,0,0,true);
        check(d.click(326,222),"show day slider");d.release();
        check(d.click(854,332),"fixed lyrics");d.menu(im,0,0,true);
        check(d.click(710,498)&&m.screen.equals("position"),"move from settings");
        d.endPosition();check(m.screen.equals("settings"),"return to settings after moving");
        m.page("lyrics");d.menu(im,0,0,true);d.click(954,44);d.menu(im,0,0,true);
        check(d.click(632,350)&&m.screen.equals("position")&&!d.dismissDisplay(),"move closes display menu");
        d.endPosition();check(m.screen.equals("lyrics"),"return to lyrics after moving");
        for(int lang=0;lang<2;lang++)for(int scale:new int[]{60,100,160}){
            m.prefs.language=lang;m.page("lyrics");
            d.menu(new BufferedImage(Deck.W*scale/100,Deck.H*scale/100,2),0,0,true);
            check(d.click(570,44)&&m.screen.equals("comments"),"comments at "+scale);
        }
        System.out.println("LayoutTest PASS");
    }
}
