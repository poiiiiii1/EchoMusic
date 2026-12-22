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
        for(int mode:new int[]{1,2}){
            double prior=0;
            for(long t=0;t<=420;t++){
                double blend=PageMotion.progress(t,mode);
                check(blend>=prior&&blend<=1,"transition never reverses or overshoots");
                prior=blend;
            }
            check(prior==1&&PageMotion.progress(0,mode)==0,"transition endpoints");
        }
        check(PageMotion.progress(0,0)==1,"disabled motion");
        var snapshot=new BufferedImage(8,8,BufferedImage.TYPE_INT_ARGB);
        PageMotion.capture(snapshot,1,g->{g.setColor(java.awt.Color.BLUE);g.fillRect(0,0,8,8);});
        PageMotion.capture(snapshot,.25,g->{g.setColor(java.awt.Color.RED);g.fillRect(0,0,8,8);});
        int mixed=snapshot.getRGB(2,2);
        check(Math.abs((mixed&255)-191)<=1&&Math.abs(((mixed>>16)&255)-64)<=1,"rapid click uses visible mix");
        PageMotion.capture(snapshot,0,g->{throw new AssertionError("zero blend must retain old frame");});
        check(snapshot.getRGB(2,2)==mixed,"no flash on instant repeat");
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
        m.discovery=true;m.page("comments");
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
        m.scrollComments(3);art.menu(im,0,0);
        check(art.click(467,178)&&m.expandedComment==m.comments.rows.get(3),"open comment at scrolled position");
        art.menu(im,0,0);m.scrollComments(999);art.menu(im,0,0);
        check(m.detailScroll>0&&m.detailScroll==m.detailMax&&m.scroll==3,"long comment independent scrolling");
        ImageIO.write(im,"png",new File("build/fabric/long-comment.png"));
        m.adjacentComment(1);art.menu(im,0,0);
        check(m.expandedComment==m.comments.rows.get(4)&&m.detailScroll==0&&m.detailMax==0,"switch to short comment");
        check(art.click(920,490)&&m.expandedComment==m.comments.rows.get(5),"adjacent comment button");
        m.back();check(m.expandedComment==null&&m.scroll==3,"return preserves list");
        m.commentSort(false);check(!m.hotComments&&m.scroll==0,"sort resets position");
        m.commentSort(true);check(m.comments.rows.size()==10&&m.scroll==3,"switching back restores loaded comments");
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
        var layout=new Art(player);
        var capsule=new BufferedImage(490,108,BufferedImage.TYPE_INT_ARGB);
        layout.island(capsule,1);ImageIO.write(capsule,"png",new File("build/fabric/island.png"));
        player.page("studio");layout.menu(im,0,0);ImageIO.write(im,"png",new File("build/fabric/studio.png"));
        player.prefs.bearing=Math.PI/2;
        var stage=new SoundStage(48000);
        var pan=new byte[96000];for(int i=1;i<pan.length;i+=2)pan[i]=22;
        stage.process(pan,pan.length,2,player.prefs);
        check(pan[95999]>pan[95997],"fixed stage attenuates the far ear");
        for(int style=0;style<5;style++){
            player.prefs.islandStyle=style;
            layout.island(capsule,0);layout.island(capsule,.42);layout.island(capsule,1);
        }
        player.page("appearance");layout.menu(im,0,0);layout.click(635,104);
        check(player.prefs.layout==1,"SPlayer layout selector");
        player.page("home");layout.menu(im,0,0);
        check(layout.click(143,427)&&player.screen.equals("settings"),"SPlayer settings target");
        layout.menu(im,0,0);check(layout.click(815,38)&&player.screen.equals("appearance"),"appearance entry");
        for(int i=0;i<4;i++){layout.speed(i,999);layout.speed(i,20);}
        check(player.prefs.pageSpeed==30&&player.prefs.expandSpeed==40,"independent speed ranges");
        PageMotion.captureRoute(snapshot,.5,1,g->{g.setColor(java.awt.Color.GREEN);g.fillRect(0,0,8,8);});
        check(snapshot.getRGB(6,2)==java.awt.Color.GREEN.getRGB()&&snapshot.getRGB(1,2)!=snapshot.getRGB(6,2),"interrupted slide retains both panes");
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
