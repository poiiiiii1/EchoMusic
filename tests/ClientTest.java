package cn.echo.fabric;

import com.google.gson.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.io.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

public class ClientTest {
    static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
    public static void main(String[] args)throws Exception{
        var m=new PlayerModel(msg->{},Runnable::run);m.connected=true;m.me="test";
        var state=JsonParser.parseString("""
        {"op":"state","seq":1,"serial":11,"rev":7,"logged":false,"admin":false,"me":"test","paused":true,"position":33800,
          "track":{"id":"11","name":"晚风与星光","artist":"Echo Music","cover":"","owner":"test","by":"EchoTester","ms":219000,"fee":0},
          "queue":[],"lines":[{"at":0,"text":"落日靠在山的那边"},{"at":17500,"text":"在晚风吹来的时候"},{"at":28500,"text":"我收集了一整片星空"},{"at":39000,"text":"沿着月光走到你身旁"},{"at":47000,"text":"等下一次天亮"}],
          "translated":[{"at":28540,"text":"I gathered a sky full of stars"}]}
        """).getAsJsonObject();
        m.response(state);
        check(m.index()==2&&m.audio.paused,"timeline");
        check(m.paired(m.displayedLines().get(2)).contains("stars"),"original plus translation");
        m.prefs.lyricMix=3;
        check(m.index()==0&&m.paired(m.displayedLines().get(0)).contains("星空"),"translation plus original");
        m.prefs.lyricMix=1;
        check(m.paired(m.displayedLines().get(0)).isEmpty(),"translation only");
        m.prefs.lyricMix=2;
        var motionSignatures=new HashSet<String>();
        for(String page:new String[]{"home","search","library","playlist","queue","lyrics","history","playback","settings","comments","detail","login"}){
            var pose=PageMotion.enter(page,42,1);
            check(motionSignatures.add(pose.dx+"/"+pose.dy+"/"+pose.scale),"unique motion "+page);
            check(PageMotion.enter(page,420,1)==PageMotion.STILL&&PageMotion.enter(page,0,0)==PageMotion.STILL,"settle and disable "+page);
            check(Math.abs(pose.inverseX(pose.x(884))-884)<=1&&Math.abs(pose.inverseY(pose.y(315))-315)<=1,"animated hit region "+page);
        }
        var art=new Art(m);
        var im=new BufferedImage(1440,891,BufferedImage.TYPE_INT_ARGB);
        for(int zoom:new int[]{1,2,3}){
            var mask=new BufferedImage(48*zoom,24*zoom,BufferedImage.TYPE_INT_ARGB);
            Highlight.paint(mask,48,24,0x732275cc);
            boolean partial=false;
            for(int y=0;y<10*zoom;y++)for(int x=0;x<10*zoom;x++){
                int opacity=mask.getRGB(x,y)>>>24;
                if(opacity>0&&opacity<0x73)partial=true;
            }
            check(partial&&mask.getRGB(0,0)==0,"anti-aliased button at GUI scale "+zoom);
        }
        art.menu(im,0,0);ImageIO.write(im,"png",new File("build/fabric/menu.png"));
        check(art.click(170,553)&&m.screen.equals("lyrics"),"selected song in playback bar opens lyrics");
        m.page("search");m.results=List.of(m.track,m.track);
        art.menu(im,0,0);
        var first=art.hoverAt(340,232);var second=art.hoverAt(340,279);
        check(first!=null&&second!=null&&!first.equals(second),"hover covers song rows without clicking the button");
        m.page("home");art.menu(im,0,0);
        var hud=new BufferedImage(930,189,BufferedImage.TYPE_INT_ARGB);
        art.hud(hud);ImageIO.write(hud,"png",new File("build/fabric/lyrics.png"));
        check(art.click(57,480)&&m.screen.equals("login")&&m.qrSeq>0,"login button");
        m.response(JsonParser.parseString("{\"op\":\"check\",\"seq\":0,\"code\":803}").getAsJsonObject());
        state.addProperty("logged",true);state.addProperty("seq",3);
        state.add("member",JsonParser.parseString("{\"nick\":\"测试\",\"tier\":\"SVIP\"}"));
        m.response(state);check(m.tier.equals("SVIP")&&m.logged,"member");
        state.addProperty("paused",false);state.addProperty("seq",4);m.response(state);
        check(!m.audio.paused,"resume status");
        var logins=new ArrayList<JsonObject>();
        var profile=new PlayerModel(logins::add,Runnable::run);
        profile.connected=true;profile.prefs.theme=7;
        var profileArt=new Art(profile);
        var status=state.deepCopy();status.addProperty("rememberLogin",true);
        status.addProperty("rememberEnabled",false);status.addProperty("savedLogin",false);status.addProperty("logged",false);
        status.addProperty("paused",true);status.addProperty("seq",0);profile.response(status);
        profile.page("login");profileArt.menu(im,0,0);
        check(profileArt.click(919,323)&&profile.rememberSeq>0,"remember before scan");
        JsonObject toggle=logins.get(logins.size()-1);
        check(toggle.get("enabled").getAsBoolean()&&toggle.get("op").getAsString().equals("remember"),"opt-in packet");
        toggle.addProperty("rememberEnabled",true);toggle.addProperty("savedLogin",false);
        profile.response(toggle);check(profile.rememberEnabled&&!profile.savedLogin,"opt in without saved data");
        profile.response(status);check(profile.rememberEnabled,"ignore stale state");
        status.addProperty("logged",true);status.addProperty("rememberEnabled",true);status.addProperty("savedLogin",true);
        status.addProperty("seq",profile.request+1);profile.response(status);
        profileArt.menu(im,0,0);ImageIO.write(im,"png",new File("build/fabric/account34.png"));
        check(profileArt.click(579,324)&&profile.rememberSeq>0,"remember after login");
        toggle=logins.get(logins.size()-1);check(!toggle.get("enabled").getAsBoolean(),"opt-out packet");
        toggle.addProperty("rememberEnabled",false);toggle.addProperty("savedLogin",false);
        profile.response(toggle);check(profile.logged&&!profile.rememberEnabled&&!profile.savedLogin,"opt out keeps session");
        status.addProperty("rememberLogin",false);status.addProperty("rememberEnabled",false);status.addProperty("savedLogin",false);
        status.addProperty("seq",profile.request+2);profile.response(status);profileArt.menu(im,0,0);
        check(!profileArt.click(919,323),"unavailable when server disallows persistence");
        for(int theme=0;theme<Settings.THEMES.length;theme++){
            profile.prefs.theme=theme;profile.page("settings");profileArt.menu(im,0,0);
            check(profileArt.hoverAt(923,128)!=null,"theme chooser "+theme);
        }
        var packets=new ArrayList<JsonObject>();
        var fallback=new PlayerModel(packets::add,Runnable::run);
        fallback.connected=true;fallback.prefs.quality=4;
        state.addProperty("qualityLevels",1);fallback.response(state);
        int attempt=fallback.streamSeq;
        String preferred=packets.get(packets.size()-1).get("level").getAsString();
        check(preferred.equals(Audio.externalDecoder()?"hires":"exhigh"),"request preferred playable quality");
        fallback.response(JsonParser.parseString("{\"op\":\"stream\",\"seq\":"+attempt+",\"error\":\"不可用\"}").getAsJsonObject());
        fallback.qualityDue=PlayerModel.now()-1;fallback.tick();
        String lowered=packets.get(packets.size()-1).get("level").getAsString();
        check(lowered.equals(Audio.externalDecoder()?"lossless":"higher")&&fallback.prefs.quality==4,"fallback preserves quality preference");
        var images=new ArrayList<JsonObject>();
        var updates=new java.util.concurrent.ConcurrentLinkedQueue<Runnable>();
        var gallery=new PlayerModel(images::add,updates::add);
        gallery.connected=true;
        state.addProperty("artwork",1);gallery.response(state);
        var imageRequest=images.stream().filter(packet->packet.get("op").getAsString().equals("coverImage")).findFirst().orElseThrow();
        var imageReply=new JsonObject();imageReply.addProperty("op","coverImage");imageReply.add("seq",imageRequest.get("seq"));
        var tiny=new BufferedImage(8,8,BufferedImage.TYPE_INT_RGB);
        try(var bytes=new ByteArrayOutputStream()){
            ImageIO.write(tiny,"jpg",bytes);imageReply.addProperty("image",Base64.getEncoder().encodeToString(bytes.toByteArray()));
        }
        gallery.response(imageReply);
        for(int i=0;i<50&&gallery.cover==null;i++){
            Runnable update=updates.poll();
            if(update!=null)update.run();
            else Thread.sleep(20);
        }
        check(gallery.cover!=null&&gallery.cover.getWidth()==8,"decode relayed cover");
        var sound=new Audio();
        var frames=new AtomicInteger();var last=new AtomicInteger();
        sound.sync(1500,false);
        Thread test=new Thread(()->{
            try(InputStream in=new FileInputStream("build/fabric/tone.mp3")){
                sound.decode(in,0,(ms,n)->{frames.incrementAndGet();last.set((int)ms);Thread.sleep(26);});
            }catch(Exception e){throw new RuntimeException(e);}
        });
        test.start();
        Thread.sleep(650);
        check(sound.playing&&last.get()>1600,"early join");
        for(int i=0;i<3;i++){
            sound.sync(sound.target(),true);
            Thread.sleep(120);int mark=frames.get();Thread.sleep(130);
            check(frames.get()==mark&&!sound.playing,"pause");
            sound.sync(sound.target(),false);Thread.sleep(260);
            check(frames.get()>mark+4&&sound.playing,"resume");
        }
        sound.sync(5750,false);
        Thread.sleep(300);check(last.get()>5600,"late join");
        sound.stop();test.join(2000);
        check(!test.isAlive(),"stop");
        if(Audio.externalDecoder()&&new File("build/fabric/tone.flac").isFile()){
            var extended=new Audio();
            var samples=new AtomicInteger();
            extended.sync(0,false);
            try(InputStream in=new FileInputStream("build/fabric/tone.flac")){
                extended.decodeExternal(in,0,(pos,count)->{samples.addAndGet(count);if(pos>850)extended.stop();});
            }
            check(samples.get()>50000,"24-bit FLAC decoding");
            System.out.println("PASS FFmpeg FLAC to 24-bit PCM");
        }
        if(Audio.externalDecoder()&&new File("build/fabric/tone.m4a").isFile()){
            var external=new Audio();var samples=new AtomicInteger();external.sync(0,false);
            try(InputStream in=new FileInputStream("build/fabric/tone.m4a")){
                external.decodeExternal(in,0,(pos,count)->{samples.addAndGet(count);if(pos>500)external.stop();},true);
            }
            check(samples.get()>30000,"seekable MP4 audio from the container tail");
        }
        System.out.println("PASS native menu, login, member, timed lyrics, MP3 frames "+frames.get()+", 3 pauses/resumes, seek and stop");
    }
}
