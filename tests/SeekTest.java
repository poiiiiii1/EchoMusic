package cn.echo.fabric;

import com.google.gson.*;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** Standalone JVM. Intercept only HTTPS transport, keep the request and decoder paths real. */
public class SeekTest {
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    static final BlockingQueue<String> opened=new LinkedBlockingQueue<>();
    static void mediaFixture(){
        Set<String> consumed=ConcurrentHashMap.newKeySet();
        URL.setURLStreamHandlerFactory(scheme->!"https".equals(scheme)?null:new URLStreamHandler(){
            @Override protected URLConnection openConnection(URL url){
                return new HttpURLConnection(url){
                    public void connect(){}
                    public void disconnect(){}
                    public boolean usingProxy(){return false;}
                    public int getResponseCode(){
                        boolean denied=url.getPath().startsWith("/once")&&!consumed.add(url.getPath());
                        opened.add(url.getPath());
                        return denied||url.getPath().equals("/expired")?403:200;
                    }
                    public InputStream getInputStream()throws IOException{
                        return Files.newInputStream(Path.of("build/fabric/tone.mp3"));
                    }
                };
            }
        });
    }
    static void expectOpen(String path)throws Exception{
        String value=opened.poll(2,TimeUnit.SECONDS);
        check(path.equals(value),"expected open "+path+", got "+value);
    }
    final List<JsonObject> sent=new ArrayList<>();
    final PlayerModel m=new PlayerModel(sent::add,Runnable::run);
    SeekTest(){
        m.connected=m.playback=m.qualityLevels=true;m.nextState=Long.MAX_VALUE;
        m.mode(true);m.track=song("11");m.audio.sync(20000,true);
    }
    static PlayerModel.Song song(String id){
        var song=new PlayerModel.Song();song.id=id;song.ms=100050;song.name="Tone";song.artist="Test";song.cover="";
        return song;
    }
    int request(int index,String id){
        check(sent.size()==index+1,"expected "+(index+1)+" packets, got "+sent);
        JsonObject packet=sent.get(index);
        check(packet.get("op").getAsString().equals("solo")&&packet.get("id").getAsString().equals(id),"wrong request "+packet);
        return packet.get("seq").getAsInt();
    }
    static JsonObject source(int seq,String id,String path,long lifetime){
        var d=JsonParser.parseString("""
            {"op":"solo","format":"mp3","level":"exhigh","br":320000,"requested":320000,"requestedLevel":"exhigh",
             "lines":[],"translated":[]}
            """).getAsJsonObject();
        d.addProperty("seq",seq);d.add("track",new Gson().toJsonTree(song(id)));
        d.addProperty("url","https://fixture.music.126.net/"+path);
        d.addProperty("expires",System.currentTimeMillis()+lifetime);return d;
    }
    void waitForRequest(int count)throws Exception{
        long deadline=PlayerModel.now()+1500;
        while(sent.size()<count&&PlayerModel.now()<deadline){Thread.sleep(10);m.tick();}
    }
    void coldSeekAndSwitch()throws Exception{
        long start=PlayerModel.now();
        m.seek(.25);
        int first=request(0,"11");
        m.seek(.8);
        check(m.audio.paused&&m.position()==80000,"last paused seek wins");
        check(request(0,"11")==first&&m.soloSeq==first,"pending source must survive repeated seeks");
        m.response(source(first,"33","wrong-track",90000));
        check(m.track.id().equals("11")&&m.soloSeq==first,"source must match requested track");
        m.pick(song("22"));m.seek(.1);
        m.response(source(first,"11","stale",90000));
        check(m.actualBitrate==0&&m.soloTarget.equals("22"),"old seek must not replace new selection");
        check(sent.size()==1,"new track must respect personal cooldown");
        waitForRequest(2);
        int second=request(1,"22");
        check(PlayerModel.now()-start>=700,"personal cooldown too short");
        m.response(source(first,"11","stale",90000));
        check(m.soloSeq==second&&m.actualBitrate==0,"old response must not consume new request");
        m.mode(false);m.response(source(second,"22","stale",90000));
        check(m.track==null&&m.actualBitrate==0,"exit must discard pending source");
        m.seek(.5);check(sent.size()==2,"shared mode must never seek");
    }
    void reuse()throws Exception{
        m.seek(.6);int first=request(0,"11");
        m.response(source(first,"11","tone",90000));expectOpen("/tone");
        m.seek(.85);
        check(m.audio.paused&&m.position()==85000,"forward seek preserves pause");
        m.seek(.15);expectOpen("/tone");
        check(m.audio.paused&&m.position()==15000,"backward seek preserves pause");
        Thread.sleep(800);m.tick();
        check(sent.size()==1&&opened.isEmpty(),"valid audio must not re-request or reopen on forward seek");
        m.audio.stop();
    }
    void staleUrl()throws Exception{
        m.seek(.6);int first=request(0,"11");
        m.response(source(first,"11","old",100));expectOpen("/old");
        Thread.sleep(800);m.seek(.8);
        check(m.audio.paused&&m.position()==80000&&sent.size()==1&&opened.isEmpty(),
            "URL expiry must not interrupt a forward seek in the open stream");
        m.seek(.25);int second=request(1,"11");
        check(opened.isEmpty(),"expired URL must not be reused");
        m.response(source(second,"11","expired",90000));expectOpen("/expired");
        waitForRequest(3);
        int third=request(2,"11");
        check(sent.get(2).get("level").getAsString().equals("higher"),"failed fresh source must lower quality");
        JsonObject fallback=source(third,"11","once",90000);
        fallback.addProperty("level","higher");fallback.addProperty("br",192000);
        fallback.addProperty("requestedLevel","higher");fallback.addProperty("requested",192000);
        m.response(fallback);expectOpen("/once");
        m.seek(.1);expectOpen("/once"); // URL expired earlier than advertised
        waitForRequest(4);request(3,"11");
        check(sent.get(3).get("level").getAsString().equals("higher"),"refresh must retry last working quality");
        check(m.position()==10000&&m.audio.paused,"retry changed paused target");
        fallback.addProperty("seq",m.soloSeq);fallback.addProperty("expires",System.currentTimeMillis()+300);
        fallback.addProperty("url","https://fixture.music.126.net/short");
        m.response(fallback);expectOpen("/short");
        Thread.sleep(800);m.seek(.05);request(4,"11");
        check(sent.get(4).get("level").getAsString().equals("higher"),"expired source must refresh at working quality");
    }
    void changedSession()throws Exception{
        m.logged=true;m.me="alice";
        m.seek(.75);int first=request(0,"11");
        m.response(source(first,"11","alice",90000));expectOpen("/alice");
        m.response(JsonParser.parseString("""
            {"op":"state","seq":2,"rev":-1,"serial":-1,"me":"bob","logged":true,
             "admin":false,"playback":1,"qualityLevels":1}
            """).getAsJsonObject());
        m.seek(.25);waitForRequest(2);request(1,"11");
        check(opened.isEmpty(),"another player must not reuse the previous player's URL");
        check(m.position()==25000&&m.audio.paused,"retry changed paused target");
    }
    void lostSession(){
        m.logged=true;m.seek(.5);int first=request(0,"11");
        m.logout();
        m.response(JsonParser.parseString("{\"op\":\"logout\",\"seq\":"+m.accountSeq+",\"logged\":false}").getAsJsonObject());
        m.response(source(first,"11","private",90000));
        check(m.actualBitrate==0&&m.soloSeq!=first,"discard private request immediately on logout");
    }
    void activeAndDisconnected(){
        m.audio.sync(5000,false);m.seek(.35);int first=request(0,"11");
        check(!m.audio.paused&&m.position()>=35000&&m.position()<36000,"running seek changed transport state");
        m.playPause();m.seek(.2);
        check(m.audio.paused&&m.position()==20000&&m.soloSeq==first,"pause while obtaining source");
        m.connected=false;m.response(source(first,"11","offline",90000));m.seek(.8);
        check(m.actualBitrate==0&&m.position()==20000,"disconnected playback ignored");
    }
    void lostPacket()throws Exception{
        m.seek(.4);int dropped=request(0,"11");
        m.soloDeadline=PlayerModel.now()-1;m.tick();waitForRequest(2);
        int retry=request(1,"11");
        check(retry!=dropped,"timeout must change sequence");
        m.response(source(dropped,"11","stale",90000));
        check(m.soloSeq==retry&&m.actualBitrate==0,"late packet must not consume retry");
        m.seek(.7);
        check(m.position()==70000&&m.audio.paused,"retry must keep latest seek");
        m.soloDeadline=PlayerModel.now()-1;m.tick();
        check(m.soloSeq==0&&m.qualityDue==0&&!m.error.isEmpty(),"second timeout must stop and report failure");
        m.seek(.9);waitForRequest(3);request(2,"11");
        check(m.position()==90000&&m.error.isEmpty(),"new seek must recover after timeout");
    }
    void lostDuringPlayback()throws Exception{
        m.audio.sync(5000,false);m.seek(.35);request(0,"11");
        m.soloDeadline=PlayerModel.now()-1;m.tick();waitForRequest(2);request(1,"11");
        m.soloDeadline=PlayerModel.now()-1;m.tick();
        long stopped=m.position();
        check(m.audio.paused&&stopped>=35000&&!m.error.isEmpty(),"timeout must pause silent playback");
        m.playPause();
        check(!m.audio.paused&&m.position()>=stopped,"one click must resume after a timeout");
        waitForRequest(3);request(2,"11");
        check(m.error.isEmpty(),"one click must retry the failed request");
    }
    void serverReturnsFailedUrl()throws Exception{
        m.prefs.quality=1;
        m.seek(.7);int first=request(0,"11");
        JsonObject cached=source(first,"11","once-cached",90000);
        cached.addProperty("requestedLevel","higher");cached.addProperty("requested",192000);
        cached.addProperty("level","higher");cached.addProperty("br",192000);
        m.response(cached);expectOpen("/once-cached");
        m.seek(.3);expectOpen("/once-cached");
        waitForRequest(2);int refresh=request(1,"11");
        check(sent.get(1).get("level").getAsString().equals("higher"),"refresh last working level once");
        cached.addProperty("seq",refresh);
        m.response(cached);expectOpen("/once-cached");
        waitForRequest(3);int lower=request(2,"11");
        check(sent.get(2).get("level").getAsString().equals("standard"),"cached URL failed twice, must lower quality");
        JsonObject lowest=source(lower,"11","expired",90000);
        lowest.addProperty("requestedLevel","standard");lowest.addProperty("requested",128000);
        lowest.addProperty("level","standard");lowest.addProperty("br",128000);
        m.response(lowest);expectOpen("/expired");
        waitForRequest(4);
        check(sent.size()==3&&!m.error.isEmpty()&&m.soloSeq==0&&m.qualityDue==0,"no further retries at lowest quality");
    }
    void endWhileLoading(boolean queued)throws Exception{
        m.results=List.of(m.track,song("22"));m.pick(m.track);
        int old=request(0,"11");
        if(queued){
            m.requestAudio();
            check(m.qualityDue!=0&&m.soloSeq==0,"same-track refresh must wait for cooldown");
        }
        m.audio.sync(5000,false);m.seek(1);
        Thread.sleep(80);m.tick();
        m.response(source(old,"11","stale",90000));
        waitForRequest(2);request(1,"22");
        check(m.actualBitrate==0,"stale end-of-track reply must not restart old song");
    }
    void endWhileSwitching(){
        m.results=List.of(m.track,song("22"),song("33"));m.pick(m.results.get(2));
        int chosen=request(0,"33");
        m.audio.sync(m.track.ms,false);m.tick();
        check(m.soloSeq==chosen&&m.soloTarget.equals("33"),"track end must respect explicit song choice");
    }
    public static void main(String[] args)throws Exception{
        mediaFixture();
        new SeekTest().serverReturnsFailedUrl();
        new SeekTest().endWhileLoading(false);
        new SeekTest().endWhileLoading(true);
        new SeekTest().endWhileSwitching();
        new SeekTest().lostPacket();
        new SeekTest().lostDuringPlayback();
        new SeekTest().coldSeekAndSwitch();
        new SeekTest().reuse();
        new SeekTest().staleUrl();
        new SeekTest().changedSession();
        new SeekTest().lostSession();
        new SeekTest().activeAndDisconnected();
        System.out.println("PASS personal seek, cooldown, timeout, track end, stale replies, pause, URL reuse, expiry, retry and logout");
    }
}
