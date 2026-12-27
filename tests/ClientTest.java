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
        check(Deck.spring(0,280,16)==0&&Deck.spring(220,280,16)>1,"spring overshoot");
        var art=new Deck(m);
        var im=new BufferedImage(1040,672,BufferedImage.TYPE_INT_ARGB);
        m.prefs.sounds=false;
        art.menu(im,0,0,true);ImageIO.write(im,"png",new File("build/fabric/menu.png"));
        check(art.click(270,620)&&m.screen.equals("lyrics"),"open lyrics");
        art.menu(im,0,0,true);art.wheel(1);
        check(art.click(528,276),"select lyric");
        m.discovery=true;
        check(art.click(574,44)&&m.screen.equals("comments"),"comments nested in lyrics");
        check(!Arrays.asList(Deck.NAV).contains("comments"),"removed from sidebar");
        var timed=new PlayerModel.Lyric();timed.text="你好";timed.at=510;
        timed.words=new int[]{510,300,1,1050,500,2};
        check(Karaoke.boundary(timed,660,2100)==.5,"first character");
        check(Karaoke.boundary(timed,950,2100)==1,"pause between characters");
        check(Karaoke.boundary(timed,1300,2100)==1.5,"second character");
        check(Karaoke.boundary(timed,2000,2100)==2,"finished line");
        var ui=new PlayerModel(msg->{},Runnable::run);ui.playback=true;ui.prefs.sounds=false;
        var view=new Deck(ui);view.menu(im,0,0,true);
        check(view.click(936,44)&&ui.solo&&ui.screen.equals("home"),"headphone stays at home");
        ui.page("settings");view.menu(im,0,0,true);
        check(view.click(850,148)&&Settings.FPS[ui.prefs.fps]==60,"change UI cap");
        check(view.click(660,224)&&ui.prefs.preset==0,"fast preset");
        for(int i=0;i<3;i++)
            check(view.click(698+i*116,408)&&ui.prefs.islandScale()==120+i*25,"island size "+i);
        for(int i=0;i<6;i++){
            check(view.click(686+(i%3)*120,220+(i/3)*38)&&ui.prefs.preset==i,"glass preset "+i);
        }
        int mask=Settings.COVER;
        int[] parts={Settings.COVER,Settings.WORDS,Settings.VINYL,Settings.TIME};
        for(int i=0;i<parts.length;i++){
            mask^=parts[i];
            check(view.click(683+87*i,504)&&ui.prefs.parts()==mask,"island layout "+i);
        }
        check(view.click(946,332)&&ui.prefs.overlay==3,"song card HUD");
        check(view.click(854,332)&&ui.prefs.overlay==2,"fixed HUD");
        check(view.click(840,44)&&ui.screen.equals("colors"),"color settings");
        view.menu(im,0,0,true);
        for(int i=0;i<=Palette.CUSTOM;i++){
            check(view.click(320+176*(i%2),180+92*(i/2))&&ui.prefs.scheme==i,"color preset "+i);
        }
        check(view.click(749,420),"start hue");view.release();
        check(ui.prefs.hueA==120&&ui.prefs.hueB==190,"independent start color");
        check(view.click(912,164)&&view.click(700,422),"end hue");view.drag(808,420);view.release();
        check(view.click(800,247),"color saturation and value");view.drag(896,296);view.release();
        check(ui.prefs.satB==75&&ui.prefs.lightB==50&&ui.prefs.hueB==180&&ui.prefs.hueA==120,"two-axis picker");
        check(view.click(476,464),"start speed slider");view.drag(605,464);view.release();
        check(ui.prefs.flow==500,"maximum gradient speed");
        var settingsPath=java.nio.file.Files.createTempFile("echo-colors",".json");
        try{
            ui.prefs.save(settingsPath);
            Settings loaded=Settings.load(settingsPath);
            check(loaded.scheme==Palette.CUSTOM&&loaded.hueA==120&&loaded.satB==75&&loaded.lightB==50,"save custom colors");
            java.nio.file.Files.writeString(settingsPath,"{\"style\":1,\"scheme\":999,\"hueA\":-4,\"flow\":500}");
            loaded=Settings.load(settingsPath);
            check(loaded.hueA==0&&loaded.flow==500&&loaded.scheme==Palette.CUSTOM,"load old settings and clamp color ranges");
        }finally{java.nio.file.Files.deleteIfExists(settingsPath);}
        check(view.click(926,114)&&ui.prefs.scheme==0&&ui.prefs.flow==100&&ui.prefs.hueB==190&&ui.prefs.parts()==mask,"reset only colors");
        ui.back();check(ui.screen.equals("settings"),"back from color picker");
        ui.lyrics("mini");check(ui.prefs.overlay==2,"legacy mini command uses karaoke");
        ui.lyrics("full");check(ui.prefs.overlay==2,"legacy full command uses karaoke");
        ui.page("playback");view.menu(im,0,0,true);
        ui.prefs.bass=4;ui.prefs.treble=-2;ui.prefs.direction=2;ui.prefs.room=50;ui.prefs.space=15;
        check(view.click(520,116)&&ui.prefs.bass==0&&ui.prefs.treble==0&&ui.prefs.direction==0&&ui.prefs.room==0&&ui.prefs.space==64&&ui.prefs.parts()==mask,"reset sound");
        Settings legacy=new Settings();legacy.islandStyle=3;
        check(legacy.parts()==Settings.VINYL,"legacy vinyl");
        legacy.islandStyle=4;
        check(legacy.parts()==(Settings.COVER|Settings.TIME),"legacy progress");
        var combined=new BufferedImage(640,160,BufferedImage.TYPE_INT_ARGB);
        m.cover=new BufferedImage(64,64,BufferedImage.TYPE_INT_ARGB);
        var paint=m.cover.createGraphics();paint.setColor(java.awt.Color.MAGENTA);paint.fillRect(0,0,64,64);paint.dispose();
        for(int bits=0;bits<32;bits++){
            m.prefs.islandParts=bits;
            art.hud(combined,false,-1,0);
            if(m.prefs.has(Settings.COVER)&&m.prefs.has(Settings.VINYL)){
                int start=art.pane.x;
                check(combined.getRGB(start+52,56)==0xffff00ff,"combined cover");
                for(int x=84;x<148;x++)check(combined.getRGB(start+x,56)!=0xffff00ff,"no second cover");
                check(combined.getRGB(start+90,56)==combined.getRGB(start+154,56),"cover and disc gutter");
            }
        }
        m.cover=null;m.prefs.islandParts=-1;
        ui.track=m.track;ui.lines=m.lines;ui.audio.sync(33800,true);ui.page("lyrics");
        var preview=new BufferedImage(1664,1075,BufferedImage.TYPE_INT_ARGB);
        new Deck(ui).menu(preview,0,0,true);
        ImageIO.write(preview,"png",new File("build/fabric/lyrics401.png"));
        int seq=m.comments.request;
        var batch=new JsonObject();batch.addProperty("op","comments");batch.addProperty("seq",seq);
        batch.addProperty("total",32145);batch.addProperty("more",false);batch.addProperty("offset",0);
        var rows=new JsonArray();
        for(int i=0;i<10;i++){
            var row=new JsonObject();row.addProperty("author","听众 "+i);
            row.addProperty("text",i==3?"很长的评论".repeat(168):"今夜站在海边听同一首歌。");
            row.addProperty("likes",100000-i);row.addProperty("time",1720022557000L);rows.add(row);
        }
        batch.add("comments",rows);m.response(batch);
        m.scrollComments(3);art.menu(im,0,0,true);
        check(art.click(467,178)&&m.expandedComment==m.comments.rows.get(3),"open comment at scrolled position");
        art.menu(im,0,0,true);m.scrollComments(999);art.menu(im,0,0,true);
        check(m.detailScroll>0&&m.detailScroll==m.detailMax&&m.scroll==3,"long comment independent scrolling");
        ImageIO.write(im,"png",new File("build/fabric/long-comment.png"));
        m.adjacentComment(1);art.menu(im,0,0,true);
        check(m.expandedComment==m.comments.rows.get(4)&&m.detailScroll==0&&m.detailMax==0,"switch to short comment");
        check(art.click(960,120)&&m.expandedComment==m.comments.rows.get(5),"adjacent comment button");
        m.back();check(m.expandedComment==null&&m.scroll==3,"return preserves list");
        m.commentSort(false);check(!m.hotComments&&m.scroll==0,"sort resets position");
        m.commentSort(true);check(m.comments.rows.size()==10&&m.scroll==3,"switching back restores loaded comments");
        m.page("home");art.menu(im,0,0,true);
        var hud=new BufferedImage(960,240,BufferedImage.TYPE_INT_ARGB);
        m.prefs.overlay=2;art.hud(hud,false,-1,0);ImageIO.write(hud,"png",new File("build/fabric/lyrics.png"));
        art.menu(im,0,0,true);check(art.click(98,470)&&m.screen.equals("settings"),"settings gear");art.menu(im,0,0,true);check(art.click(944,44)&&m.screen.equals("login")&&m.qrSeq>0,"login button");
        m.response(JsonParser.parseString("{\"op\":\"check\",\"seq\":0,\"code\":803}").getAsJsonObject());
        state.addProperty("logged",true);state.addProperty("seq",3);
        state.add("member",JsonParser.parseString("{\"nick\":\"测试\",\"tier\":\"SVIP\"}"));
        m.response(state);check(m.tier.equals("SVIP")&&m.logged,"member");
        state.addProperty("paused",false);state.addProperty("seq",4);m.response(state);
        check(!m.audio.paused,"resume status");
        var logins=new ArrayList<JsonObject>();
        var profile=new PlayerModel(logins::add,Runnable::run);
        profile.connected=true;profile.prefs.sounds=false;
        var profileArt=new Deck(profile);
        var status=state.deepCopy();status.addProperty("rememberLogin",true);
        status.addProperty("rememberEnabled",false);status.addProperty("savedLogin",false);status.addProperty("logged",false);
        status.addProperty("paused",true);status.addProperty("seq",0);profile.response(status);
        profile.page("login");profileArt.menu(im,0,0,true);
        check(profileArt.click(876,228)&&profile.rememberSeq>0,"remember before scan");
        JsonObject toggle=logins.get(logins.size()-1);
        check(toggle.get("enabled").getAsBoolean()&&toggle.get("op").getAsString().equals("remember"),"opt-in packet");
        toggle.addProperty("rememberEnabled",true);toggle.addProperty("savedLogin",false);
        profile.response(toggle);check(profile.rememberEnabled&&!profile.savedLogin,"opt in without saved data");
        profile.response(status);check(profile.rememberEnabled,"ignore stale state");
        status.addProperty("logged",true);status.addProperty("rememberEnabled",true);status.addProperty("savedLogin",true);
        status.addProperty("seq",profile.request+1);profile.response(status);
        profileArt.menu(im,0,0,true);ImageIO.write(im,"png",new File("build/fabric/account34.png"));
        check(profileArt.click(876,228)&&profile.rememberSeq>0,"remember after login");
        toggle=logins.get(logins.size()-1);check(!toggle.get("enabled").getAsBoolean(),"opt-out packet");
        toggle.addProperty("rememberEnabled",false);toggle.addProperty("savedLogin",false);
        profile.response(toggle);check(profile.logged&&!profile.rememberEnabled&&!profile.savedLogin,"opt out keeps session");
        status.addProperty("rememberLogin",false);status.addProperty("rememberEnabled",false);status.addProperty("savedLogin",false);
        status.addProperty("seq",profile.request+2);profile.response(status);profileArt.menu(im,0,0,true);
        check(!profileArt.click(876,228),"unavailable when server disallows persistence");
        for(int theme=0;theme<2;theme++){
            profile.prefs.theme=theme;profile.prefs.language=theme;
            for(String id:Deck.NAV){
                profile.page(id);var page=new Deck(profile);
                page.menu(im,0,0,true);ImageIO.write(im,"png",new File("build/fabric/"+id+theme+".png"));
            }
        }
        var packets=new ArrayList<JsonObject>();
        var fallback=new PlayerModel(packets::add,Runnable::run);
        fallback.connected=true;fallback.prefs.quality=4;
        state.addProperty("qualityLevels",1);fallback.response(state);
        int attempt=fallback.streamSeq;
        String preferred=packets.get(packets.size()-1).get("level").getAsString();
        check(preferred.equals("hires"),"request preferred playable quality");
        fallback.response(JsonParser.parseString("{\"op\":\"stream\",\"seq\":"+attempt+",\"error\":\"不可用\"}").getAsJsonObject());
        fallback.qualityDue=PlayerModel.now()-1;fallback.tick();
        String lowered=packets.get(packets.size()-1).get("level").getAsString();
        check(lowered.equals("lossless")&&fallback.prefs.quality==4,"fallback preserves quality preference");
        var rejected=new JsonObject();rejected.addProperty("op","stream");rejected.addProperty("seq",fallback.streamSeq);
        rejected.addProperty("error","网易云限制请求（-460）");fallback.response(rejected);
        fallback.qualityDue=PlayerModel.now()-1;fallback.tick();
        check(packets.get(packets.size()-1).get("level").getAsString().equals("exhigh"),"avoid retrying a restricted high quality endpoint");
        check(fallback.prefs.quality==4,"provider restriction preserves the chosen quality");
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
        var reference=java.nio.file.Path.of("build/fabric/reference.pcm");
        if(java.nio.file.Files.exists(reference)){
            try(var in=FlacStream.open(new FileInputStream("build/fabric/reference.flac"))){
                check(in.getFormat().getSampleRate()==192000&&in.getFormat().getSampleSizeInBits()==24,"studio format");
                check(Arrays.equals(in.readAllBytes(),java.nio.file.Files.readAllBytes(reference)),"lossless reference comparison");
                System.out.println("PASS 192 kHz / 24-bit stereo FLAC PCM byte comparison");
            }
        }
        for(String type:new String[]{"flac","m4a"}){
            var builtin=new Audio();var samples=new AtomicInteger();builtin.sync(0,false);
            try(InputStream in=new FileInputStream("build/fabric/tone."+type)){
                builtin.decodeMedia(in,0,(pos,count)->{
                    check(builtin.signal.startsWith(type.equals("flac")?"FLAC":"AAC"),"internal "+type);
                    samples.addAndGet(count);
                    if(pos>650){System.out.println("PASS built-in "+builtin.signal);builtin.stop();}
                },type);
            }
            check(samples.get()>30000,"PCM from built-in "+type);
        }
        var dsp=new SoundStage(48000);var flat=new Settings();
        byte[] pulse=new byte[48000];pulse[24001]=100;
        var shaped=pulse.clone();dsp.process(shaped,shaped.length,2,flat);
        check(Arrays.equals(pulse,shaped),"bypass is transparent");
        flat.direction=1;flat.space=100;flat.room=50;dsp.process(shaped,shaped.length,2,flat);
        check(shaped[24003]!=0&&shaped[24115]!=0,"stereo widening and delayed crossfeed");
        var player=new PlayerModel(msg->{},Runnable::run);
        player.response(state);player.prefs.direction=2;player.prefs.space=80;player.prefs.room=30;
        player.prefs.bearing=Math.PI/2;
        var stage=new SoundStage(48000);
        var pan=new byte[96000];for(int i=1;i<pan.length;i+=2)pan[i]=22;
        stage.process(pan,pan.length,2,player.prefs);
        check(pan[95999]>pan[95997],"fixed stage attenuates the far ear");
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
