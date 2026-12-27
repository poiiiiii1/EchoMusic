package cn.echo.fabric;

import com.google.gson.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Consumer;
import javax.imageio.ImageIO;

final class PlayerModel {
    static final class Song {
        String id,name,artist,cover,by,owner; int ms,fee;
        String id(){return id;} String name(){return name;} String artist(){return artist;}
        String by(){return by;} String owner(){return owner;} int ms(){return ms;} int fee(){return fee;}
    }
    static final class Lyric { int at; int[] words; String text; int at(){return at;} String text(){return text;} }
    static final class Comment { String author,text; long likes,time; }
    private static final Gson gson=new Gson();
    private final Consumer<JsonObject> sender;
    private final Consumer<Runnable> main;
    final Audio audio=new Audio();
    final Library library=new Library();
    final List<Song> history=new ArrayList<>();
    String screen="home",query="",note="",nick="",tier="",me="",loginStatus="",error="";
    boolean connected,admin,logged,muted,pending,solo,playback,rememberLogin,savedLogin;
    boolean rememberEnabled,rememberAvailable;
    int rememberSeq;
    long rememberDeadline,rememberReply;
    int revision=-1,serial=-1,scroll,dirty;
    long nextState,noticeUntil,nextCheck,transition,latestReply;
    int request,streamSeq,qrSeq,checkSeq,searchSeq,accountSeq,soloSeq,actualBitrate,coverVersion;
    long qualityDue,suggestDue,soloDeadline;
    int suggestSeq;
    boolean qualityLevels;
    boolean discovery,hotComments=true;
    static final int COMMENT_ROWS=4;
    private final Library.Page<Comment> hot=new Library.Page<>(),recent=new Library.Page<>();
    Library.Page<Comment> comments=hot;
    private int hotPosition,recentPosition;
    int detailScroll,detailMax,requestedOffset;
    private long nextCommentRequest;
    private boolean commentDue;
    boolean loadingComments(){return commentDue||comments.request!=0;}
    String commentTrack="";
    long commentTotal;
    Comment expandedComment;
    private int attempted=-1, nextQuality=-1,coverSeq;
    private String qualityFailure="",coverUrl="";
    private boolean readingMedia;
    private long nextSoloRequest,soloExpires;
    private String soloUrl="",soloFormat="";
    private boolean reopenedSolo,soloRetried;
    String actualLevel="",qualityReason="";
    private int hotSeq,mutationSeq;
    List<String> trending=Collections.emptyList();
    private List<Song> personalList=Collections.emptyList();
    static class Listener {
        String name,avatar;
        @Override public boolean equals(Object o){
            if(!(o instanceof Listener))return false;
            Listener other=(Listener)o;
            return Objects.equals(name,other.name)&&Objects.equals(avatar,other.avatar);
        }
        @Override public int hashCode(){return Objects.hash(name,avatar);}
    }
    List<Listener> listeners=Collections.emptyList();
    String avatar="",rank="regular",rotation="off",rotationName="";
    int capacity=3,remaining,listenerCount,listSeq;
    private long nextAuto;
    private int failures;
    private String startId="";
    String t(String key){return Words.get(key,prefs.language);}
    void sort(String id,int position){send("move","id",id,"position",String.valueOf(position));}
    void rotate(String kind){send("rotation","id",kind.equals("off")?"":library.selected.id,"kind",kind);}
    void whole(String first){
        if(listSeq!=0)return;
        if(!solo||library.selected==null||library.selected.station)return;
        startId=first;listSeq=send("playlistIds","id",library.selected.id);notice(t("loading"));
    }
    private String pendingMutation="";
    private Library.Playlist pendingList;
    private String pendingId="";
    final Set<String> liked=new HashSet<>();
    private void clearAccount(){
        library.clear();nextAuto=0;failures=0;listSeq=0;avatar="";history.clear();personalList=Collections.emptyList();liked.clear();
        mutationSeq=0;pendingList=null;pendingId=pendingMutation="";
    }
    List<String> suggestions=Collections.emptyList();
    String soloTarget="";
    Settings prefs=new Settings();
    private Path preferenceFile;
    void loadSettings(Path file){preferenceFile=file;prefs=Settings.load(file);audio.volume=prefs.volume/100f;changed();}
    void changed(){audio.settings=prefs;dirty++;}
    void saveSettings(){
        changed();
        try{prefs.save(preferenceFile);}catch(IOException e){notice(t("settingsFailed"));}
    }
    BufferedImage cover,code;
    private final Map<String,BufferedImage> playlistCovers=new LinkedHashMap<>(24,.75f,true);
    private final Set<String> loadingCovers=new HashSet<>();
    private final Map<Integer,Library.Playlist> coverRequests=new HashMap<>();
    private boolean artworkRelay;
    private int trackImageRequest;
    Song track;
    List<Song> queue=Collections.emptyList(),results=Collections.emptyList();
    List<Lyric> lines=Collections.emptyList(),translated=Collections.emptyList();
    PlayerModel(Consumer<JsonObject> sender,Consumer<Runnable> main){this.sender=sender;this.main=main;}
    static long now(){return System.nanoTime()/1000000;}
    void notice(String s){note=s;noticeUntil=now()+3400;dirty++;}
    private static String str(JsonObject obj,String key){
        return obj.has(key)&&!obj.get(key).isJsonNull()?obj.get(key).getAsString():"";
    }
    private int send(String op,String... args){
        JsonObject d=new JsonObject();d.addProperty("op",op);d.addProperty("seq",++request);
        for(int i=0;i<args.length;i+=2)d.addProperty(args[i],args[i+1]);
        sender.accept(d);return request;
    }
    private String lastSignal="";
    void tick(){
        if(!lastSignal.equals(audio.signal)){lastSignal=audio.signal;dirty++;}
        long ms=now();
        if(connected){
            if(nextAuto>0&&ms>=nextAuto){nextAuto=0;advance(1,true);}
            if(commentDue&&ms>=nextCommentRequest)sendComments();
            if(rememberSeq!=0&&ms>rememberDeadline){
                rememberSeq=0;nextState=0;notice(t("checking"));
            }
            if(ms>=nextState){JsonObject poll=new JsonObject();poll.addProperty("op","state");poll.addProperty("seq",++request);
                poll.addProperty("rev",revision);poll.addProperty("playing",!solo&&!muted&&audio.playing&&!audio.paused&&track!=null);
                sender.accept(poll);nextState=ms+1450;}
            if(nextCheck>0 && ms>=nextCheck){nextCheck=0;checkSeq=send("check");}
            if(suggestDue!=0&&ms>=suggestDue){
                suggestDue=0;
                if(screen.equals("search")&&library.available&&!query.trim().isEmpty())
                    suggestSeq=send("suggest","q",query.trim());
            }
            if(solo&&track!=null&&!audio.paused&&audio.target()>=track.ms){
                audio.stop();audio.sync(track.ms,true);dirty++;
                // An outstanding refresh of the finished song must not block the next one.
                if((soloSeq!=0||qualityDue!=0)&&track.id().equals(soloTarget))resetQuality();
                if(soloSeq==0&&qualityDue==0)advance(1,true);
            }
            checkSoloDeadline(ms);
            if(qualityDue!=0&&ms>=qualityDue){
                qualityDue=0;
                if(solo&&!soloTarget.isEmpty())sendSolo(soloTarget);
                else sendStream();
            }
            if(readingMedia&&!audio.error.isEmpty()&&streamSeq==0&&soloSeq==0){
                String failure=audio.error;
                readingMedia=false;
                if(reopenedSolo){
                    // A signed URL can stop working before its advertised expiry.
                    refreshSoloSource();
                }else{
                    if(canLower())audio.stop();
                    qualityFailed(failure);
                }
            }
            if(readingMedia&&audio.playing)failures=0;
            if(readingMedia&&audio.playing&&!qualityFailure.isEmpty()){
                notice(t("fallback")+"   "+qualityLabel());
                qualityFailure="";
            }
        }
    }
    String pageId(){
        if(screen.equals("explore"))return screen+library.feed;
        if(!screen.equals("comments"))return screen;
        if(expandedComment!=null)return "detail-"+comments.rows.indexOf(expandedComment);
        return (hotComments?"hot-":"latest-")+comments.offset;
    }
    void page(String value){
        if(screen.equals("comments")){
            saveCommentsPosition();expandedComment=null;
        }
        if(screen.equals("login")&&!value.equals("login"))cancelQr();
        screen=value;scroll=0;dirty++;
        if(screen.equals("search")&&library.extended&&trending.isEmpty()&&hotSeq==0)hotSeq=send("trending");
        if(screen.equals("login")&&!logged&&qrSeq==0)qr();
        if(screen.equals("library")&&library.available&&logged&&!library.mine.loaded)browsePage(0);
        if(screen.equals("home")&&discovery&&!library.recommended.loaded&&library.recommended.error.isEmpty())recommend();
        if(screen.equals("comments")&&track!=null){
            scroll=hotComments?hotPosition:recentPosition;
            if(!track.id().equals(commentTrack)||(!comments.loaded&&!loadingComments()))readComments(0);
        }
    }
    void cancelQr(){
        if(qrSeq!=0||checkSeq!=0)send("cancel");
        qrSeq=0;checkSeq=0;nextCheck=0;code=null;
    }
    void toggleRemember(){
        if(!rememberAvailable||rememberSeq!=0)return;
        JsonObject d=new JsonObject();
        rememberSeq=++request;rememberDeadline=now()+4500;
        d.addProperty("op","remember");d.addProperty("seq",rememberSeq);
        d.addProperty("enabled",!rememberEnabled);
        sender.accept(d);dirty++;
    }
    void qr(){
        nextCheck=0;checkSeq=0;code=null;loginStatus=t("loading");qrSeq=send("qr");dirty++;
    }
    void search(){
        if(query.trim().isEmpty()){notice(t("searchHint"));return;}
        if(library.searchPlaylists){
            if(library.search.request!=0)return;
            library.keywords=query.trim();library.search.reset();browsePage(0);return;
        }
        pending=true;scroll=0;results=Collections.emptyList();searchSeq=send("search","q",query.trim());dirty++;
    }
    void searchType(boolean playlists){
        if(!library.available||library.searchPlaylists==playlists)return;
        library.searchPlaylists=playlists;scroll=0;dirty++;
    }
    void explore(int feed){
        if(!library.extended){notice(t("update"));return;}
        library.feed=feed;library.channel().reset();page("explore");browsePage(0);
    }
    void like(){
        if(!library.extended){notice(t("update"));return;}
        if(!logged){page("login");return;}
        if(track==null||mutationSeq!=0)return;
        pendingId=track.id();pendingMutation=liked.contains(pendingId)?"unlikeSong":"likeSong";
        mutationSeq=send(pendingMutation,"id",pendingId);
    }
    void collect(){
        if(!logged){page("login");return;}
        if(library.selected==null||mutationSeq!=0)return;
        pendingList=library.selected;pendingMutation=pendingList.subscribed?"uncollect":"collect";
        mutationSeq=send(pendingMutation,"kind",pendingList.station?"radio":"playlist","id",pendingList.id);
    }
    void openPlaylist(Library.Playlist list){
        library.selected=list;library.from=screen;library.tracks.reset();
        page("playlist");browsePage(0);
    }
    void editQuery(String text){
        query=text;suggestions=Collections.emptyList();suggestSeq=0;
        suggestDue=text.trim().isEmpty()?0:now()+700;dirty++;
    }
    void useSuggestion(String text){editQuery(text);suggestDue=0;search();}
    void back(){
        if(screen.equals("comments")&&expandedComment!=null){expandedComment=null;dirty++;return;}
        page(screen.equals("comments")?"lyrics":screen.equals("playlist")?library.from:screen.equals("playback")||screen.equals("colors")||screen.equals("login")?"settings":"home");
    }
    void recommend(){
        if(!discovery||library.recommended.request!=0)return;
        library.recommended.error="";
        library.recommended.request=send("recommend");dirty++;
    }
    private void clearComments(){
        hot.reset();recent.reset();hotPosition=recentPosition=0;
        commentDue=false;expandedComment=null;commentTrack="";commentTotal=0;
        if(screen.equals("comments"))scroll=0;
    }
    private void saveCommentsPosition(){
        if(hotComments)hotPosition=scroll;else recentPosition=scroll;
    }
    void readComments(int offset){
        if(!discovery||track==null||offset<0||offset>2000)return;
        if(!track.id().equals(commentTrack)){clearComments();commentTrack=track.id();}
        if(loadingComments())return;
        expandedComment=null;comments.error="";requestedOffset=offset;
        if(now()<nextCommentRequest)commentDue=true;else sendComments();
        dirty++;
    }
    private void sendComments(){
        commentDue=false;nextCommentRequest=now()+680;
        comments.request=send("comments","id",commentTrack,"offset",Integer.toString(requestedOffset),"sort",hotComments?"hot":"recent");
    }
    void commentSort(boolean popular){
        if(hotComments==popular)return;
        saveCommentsPosition();
        // Ignore a late response for the previous tab, retaining its last loaded rows.
        comments.request=0;commentDue=false;expandedComment=null;
        hotComments=popular;comments=popular?hot:recent;
        scroll=popular?hotPosition:recentPosition;
        requestedOffset=comments.offset;
        if(!comments.loaded)readComments(0);
        dirty++;
    }
    void openComment(Comment row){
        if(loadingComments())return;
        expandedComment=row;detailScroll=detailMax=0;dirty++;
    }
    void adjacentComment(int direction){
        if(expandedComment==null)return;
        int next=comments.rows.indexOf(expandedComment)+direction;
        if(next<0||next>=comments.rows.size())return;
        scroll=Math.max(next-COMMENT_ROWS+1,Math.min(next,scroll));
        openComment(comments.rows.get(next));
    }
    void scrollComments(int amount){
        int before=expandedComment==null?scroll:detailScroll;
        if(expandedComment!=null){
            detailScroll=Math.max(0,Math.min(detailMax,detailScroll+amount));
        }else if(!loadingComments()){
            int last=Math.max(0,comments.rows.size()-COMMENT_ROWS);
            scroll=Math.max(0,Math.min(last,scroll+amount));
        }
        if((expandedComment==null?scroll:detailScroll)!=before)dirty++;
    }
    boolean turnAvailable(int direction){
        if(loadingComments())return false;
        if(expandedComment!=null)return direction<0?detailScroll>0:detailScroll<detailMax;
        if(direction<0)return scroll>0||(!hotComments&&comments.offset>0);
        return scroll+COMMENT_ROWS<comments.rows.size()||(!hotComments&&comments.more&&comments.offset<2000);
    }
    void turnComments(int direction){
        if(!turnAvailable(direction))return;
        if(expandedComment!=null){scrollComments(8*direction);return;}
        if(direction<0?scroll>0:scroll+COMMENT_ROWS<comments.rows.size()){
            scrollComments(direction*COMMENT_ROWS);
        }else readComments(comments.offset+10*direction);
    }
    Library.Page<?> browsePage(){
        if(screen.equals("explore"))return library.channel();
        if(screen.equals("library"))return library.mine;
        if(screen.equals("playlist"))return library.tracks;
        return library.search;
    }
    void browsePage(int offset){
        if(!library.available){notice(t("update"));return;}
        Library.Page<?> page=browsePage();
        if(page.request!=0||offset<0)return;
        String at=Integer.toString(offset);
        if(screen.equals("explore"))page.request=send("explore","kind",Library.FEEDS[library.feed],"offset",at);
        else if(screen.equals("library")&&logged)page.request=send("library","offset",at);
        else if(screen.equals("playlist")&&library.selected!=null)
            page.request=send(library.selected.station?"radioTracks":"playlistTracks","id",library.selected.id,"offset",at);
        else if(screen.equals("search")&&library.searchPlaylists&&!library.keywords.isEmpty())
            page.request=send("playlistSearch","q",library.keywords,"offset",at);
        page.error="";scroll=0;dirty++;
    }
    void action(String op,String id){send(op,"id",id);}
    void logout(){accountSeq=send("logout");}
    void member(){accountSeq=send("member");notice(t("pendingPlan"));}
    void toggleSound(){
        if(solo){playPause();return;}
        muted=!muted;
        if(muted){audio.stop();resetQuality();notice(t("mute"));}
        else {requestAudio();notice(t("shared"));}
    }
    void requestAudio(){
        if(solo){if(track!=null)selectSolo(track.id());return;}
        if(track==null||muted||streamSeq!=0)return;
        resetQuality();sendStream();
    }
    private void forgetSoloSource(){
        soloUrl=soloFormat="";soloExpires=0;reopenedSolo=false;
    }
    private void refreshSoloSource(){
        audio.stop();forgetSoloSource();readingMedia=false;
        nextQuality=attempted;sendSolo(soloTarget);
    }
    private void resetSoloSession(){
        if(!solo)return;
        audio.stop();resetQuality();nextAuto=0;listSeq=0;
    }
    private void resetQuality(){
        forgetSoloSource();soloRetried=false;
        qualityReason="";
        qualityDue=0;streamSeq=soloSeq=0;attempted=nextQuality=-1;readingMedia=false;qualityFailure="";
    }
    private String bitrate(){return Integer.toString(Settings.BITRATES[Math.min(attempted,Settings.BITRATES.length-1)]);}
    private String requestedQuality(){return qualityLevels&&attempted>=0?Settings.QUALITY_IDS[attempted]:"";}
    private void beginAttempt(){
        attempted=nextQuality>=0?nextQuality:prefs.quality;
        nextQuality=-1;readingMedia=false;audio.error="";error="";
    }
    private void sendStream(){
        if(track==null||muted)return;
        beginAttempt();
        streamSeq=send("stream","serial",Integer.toString(serial),"br",bitrate(),"level",requestedQuality());
        dirty++;
    }
    private boolean canLower(){return qualityLevels&&attempted>0;}
    private void qualityFailed(String failure){
        forgetSoloSource();soloRetried=false;
        if(canLower()){
            nextQuality=attempted>2&&failure.contains("-460")?2:attempted==9?4:attempted>4?3:attempted-1;
            if(qualityReason.isEmpty())qualityReason=t("quality"+attempted)+"   "+failure;
            qualityFailure=failure;qualityDue=now()+760;dirty++;
        }else{
            if(!audio.playing)error=failure;
            qualityFailure="";notice(failure);
            if(solo&&personalList.size()>1&&prefs.order!=2&&!failure.contains("-460")&&++failures<Math.min(4,personalList.size()))nextAuto=now()+2000;
        }
    }
    void quality(int level){
        if(!playback)return;
        if(prefs.quality==level){
            if(track!=null&&streamSeq==0&&soloSeq==0&&qualityDue==0&&!Settings.QUALITY_IDS[level].equals(actualLevel))requestAudio();
            return;
        }
        if(!qualityLevels&&level>=Settings.BITRATES.length){notice(t("update"));return;}
        prefs.quality=level;saveSettings();
        resetQuality();qualityDue=now()+700;
    }
    void mode(boolean personal){
        if(!playback||solo==personal)return;
        nextAuto=0;failures=0;listSeq=0;solo=personal;personalList=Collections.emptyList();resetQuality();soloTarget="";muted=false;
        resetTrack(null,Collections.emptyList());
        audio.sync(0,true);
        if(!solo){revision=-1;serial=-1;nextState=0;}
        dirty++;
    }
    void pick(Song song){
        if(solo){
            nextAuto=0;failures=0;
            if(screen.equals("playlist")&&library.selected!=null&&!library.selected.station){whole(song.id());return;}
            listSeq=0;
            List<Song> rows=screen.equals("playlist")?library.tracks.rows:screen.equals("explore")?library.selections.rows:
                screen.equals("history")?history:results;
            personalList=rows.contains(song)?new ArrayList<>(rows):Collections.singletonList(song);
            selectSolo(song.id());
        }
        else action("add",song.id());
    }
    void skip(){
        if(!solo){if(track!=null)action("skip",track.id());return;}
        advance(1,false);
    }
    void advance(int direction,boolean auto){
        if(!solo)return;
        nextAuto=0;
        int n=personalList.size(),index=-1;
        String cursor=failures>0?soloTarget:track==null?"":track.id();
        for(int i=0;i<n;i++)if(personalList.get(i).id().equals(cursor))index=i;
        if(index<0){if(!auto)page(history.isEmpty()?"search":"history");return;}
        int next=index+direction;
        if(prefs.order==2&&auto)next=index;
        else if(prefs.order==3&&n>1)next=(index+1+java.util.concurrent.ThreadLocalRandom.current().nextInt(n-1))%n;
        else if(next<0||next>=n){
            if(auto&&prefs.order==0)return;
            next=(next+n)%n;
        }
        if(index==next)audio.sync(0,false);
        selectSolo(personalList.get(next).id());
    }
    void seek(double fraction){
        if(!connected||!solo||!playback||track==null||track.ms<=0)return;
        checkSoloDeadline(now());
        boolean waiting=soloSeq!=0||qualityDue!=0;
        if(waiting&&!track.id().equals(soloTarget))return;
        nextAuto=0;dirty++;
        long at=(long)(Settings.unit(fraction)*Math.max(0,track.ms-50));
        boolean forward=at>=audio.target();
        audio.seek(at,audio.paused);
        if(!waiting&&readingMedia&&track.id().equals(soloTarget)){
            // Expiry limits opening a URL. The active decoder can still skip ahead in its own stream.
            if(forward&&audio.error.isEmpty())return;
            if(!audio.error.isEmpty()||soloUrl.isEmpty()||System.currentTimeMillis()>=soloExpires)
                refreshSoloSource();
            else {reopenedSolo=true;audio.play(soloUrl,soloFormat);}
            return;
        }
        audio.stop();
        if(!waiting)selectSolo(track.id());
    }
    private void remember(Song song){
        if(song==null)return;
        history.removeIf(item->item.id().equals(song.id()));
        history.add(0,song);
        if(history.size()>24)history.remove(history.size()-1);
    }
    private void selectSolo(String id){
        if(!solo||!playback||id.isEmpty())return;
        nextAuto=0;
        resetQuality();soloTarget=id;sendSolo(id);
    }
    private void checkSoloDeadline(long ms){
        if(soloSeq==0||ms<soloDeadline)return;
        soloSeq=0;
        if(soloRetried){
            // Keep the displayed Play button and the clock in sync after a failed cold seek.
            if(!audio.playing&&!audio.paused)audio.sync(position(),true);
            error=t("timeout");notice(error);
        }else{
            // The server's packet limit can silently discard a request before it reaches the bridge.
            soloRetried=true;nextQuality=attempted;sendSolo(soloTarget);
        }
    }
    private void sendSolo(String id){
        if(!connected||!solo||!playback)return;
        long ms=now();
        if(ms<nextSoloRequest){qualityDue=nextSoloRequest;dirty++;return;}
        nextSoloRequest=ms+720;soloDeadline=ms+16000;
        beginAttempt();
        soloSeq=send("solo","id",id,"br",bitrate(),"level",requestedQuality());dirty++;
    }
    void playPause(){
        if(track==null){page("search");return;}
        if(solo){
            if(audio.paused&&position()>=track.ms){
                audio.sync(0,false);requestAudio();
            }else{
                audio.sync(position(),!audio.paused);
                if(!audio.paused&&!audio.playing&&(!audio.error.isEmpty()||!error.isEmpty()))requestAudio();
            }
            dirty++;return;
        }
        if(muted){toggleSound();return;}
        if(owner()&&(audio.paused||audio.playing))action("pause",track.id());
        else if(!audio.playing)requestAudio();
        else toggleSound();
    }
    private void resetTrack(Song next,List<Lyric> lyrics){
        track=next;lines=lyrics;translated=Collections.emptyList();audio.stop();actualBitrate=0;actualLevel="";error="";cover=null;transition=now();
        remember(next);
        coverSeq=trackImageRequest=0;coverUrl="";int version=++coverVersion;
        if(track!=null&&artworkRelay)trackImageRequest=send("coverImage","id",track.id(),"kind","track");
        else directTrackCover(version);
        clearComments();
        if(screen.equals("comments")&&track!=null)readComments(0);
    }
    void lyrics(String value){
        if("mini".equals(value)||"full".equals(value))prefs.overlay=2;
        else if("off".equals(value))prefs.overlay=0;
        else prefs.overlay=prefs.overlay==2?1:2;
        saveSettings();
    }
    boolean owner(){return !solo&&track!=null&&(admin||(!rank.equals("guest")&&me.equals(track.owner)));}
    long position(){return track==null?0:Math.min(track.ms,Math.max(0,audio.target()));}
    List<Lyric> displayedLines(){
        if(prefs.lyricMix==0)return lines;
        if(prefs.lyricMix==1)return translated;
        boolean translationFirst=prefs.lyricMix==3;
        if(translationFirst&&!translated.isEmpty())return translated;
        if(!lines.isEmpty())return lines;
        return translated;
    }
    int index(){return index(position());}
    int index(long position){
        List<Lyric> display=displayedLines();
        long pos=position+60;
        int lo=0,hi=display.size();
        while(lo<hi){int mid=(lo+hi)>>>1;if(display.get(mid).at<=pos)lo=mid+1;else hi=mid;}
        return lo-1;
    }
    String paired(Lyric main){
        if(prefs.lyricMix<2||lines.isEmpty()||translated.isEmpty())return "";
        List<Lyric> other=displayedLines()==lines?translated:lines;
        int lo=0,hi=other.size();
        while(lo<hi){int mid=(lo+hi)>>>1;if(other.get(mid).at<main.at)lo=mid+1;else hi=mid;}
        Lyric best=lo<other.size()?other.get(lo):null;
        if(lo>0&&(best==null||Math.abs(other.get(lo-1).at-main.at)<Math.abs(best.at-main.at)))best=other.get(lo-1);
        return best==null||Math.abs(best.at-main.at)>420||main.text.equals(best.text)?"":best.text;
    }
    private void memberData(JsonObject data){
        if(!data.has("member")||!data.get("member").isJsonObject())return;
        JsonObject obj=data.getAsJsonObject("member");
        avatar=str(obj,"avatar");nick=str(obj,"nick");tier=str(obj,"tier");
    }
    void response(JsonObject d){
        if(prefs.language==1){
            for(String field:new String[]{"error","message"})if(d.has(field))d.addProperty(field,Words.translate(str(d,field)));
        }
        String op=str(d,"op");int seq=d.has("seq")?d.get("seq").getAsInt():0;
        if(op.equals("playlistIds")){
            if(seq!=listSeq||seq==0||!solo)return;
            listSeq=0;
            if(d.has("error")){notice(str(d,"error"));return;}
            List<Song> all=new ArrayList<>();
            for(JsonElement id:d.getAsJsonArray("ids")){Song row=new Song();row.id=id.getAsString();all.add(row);}
            if(!all.isEmpty()){
                personalList=all;failures=0;
                if(track!=null&&track.id.equals(startId.isEmpty()?all.get(0).id:startId))audio.sync(0,false);
                selectSolo(startId.isEmpty()?all.get(0).id:startId);
                notice(t("all")+"   "+all.size());
            }
            return;
        }
        if(op.equals("coverImage")){coverResponse(seq,str(d,"image"));return;}
        if(op.equals("cover")){
            if(seq==coverSeq&&track!=null&&track.id().equals(str(d,"id")))loadCover(str(d,"cover"),coverVersion);
            return;
        }
        if(op.equals("trending")){
            if(seq==hotSeq&&seq>0){
                hotSeq=0;
                if(d.has("keywords"))trending=Arrays.asList(gson.fromJson(d.get("keywords"),String[].class));
                dirty++;
            }
            return;
        }
        if(op.equals("likeSong")||op.equals("unlikeSong")||op.equals("collect")||op.equals("uncollect")){
            if(seq!=mutationSeq||seq<=0||!pendingMutation.equals(op))return;
            mutationSeq=0;
            if(d.has("error"))notice(str(d,"error"));
            else{
                if(op.equals("likeSong"))liked.add(pendingId);
                else if(op.equals("unlikeSong"))liked.remove(pendingId);
                else if(pendingList!=null)pendingList.subscribed=op.equals("collect");
                library.mine.reset();notice(str(d,"message"));
            }
            pendingList=null;return;
        }
        if(op.equals("comments")){
            if(seq!=comments.request||seq<=0)return;
            comments.request=0;
            comments.error=str(d,"error");
            if(comments.error.isEmpty()){
                boolean backward=requestedOffset<comments.offset;
                comments.accept(d,gson.fromJson(d.get("comments"),Comment[].class));
                int start=backward?Math.max(0,comments.rows.size()-COMMENT_ROWS):0;
                if(screen.equals("comments"))scroll=start;
                if(hotComments)hotPosition=start;else recentPosition=start;
                commentTotal=d.get("total").getAsLong();
            }
            dirty++;return;
        }
        if(op.equals("suggest")){
            if(seq==suggestSeq&&seq>0&&d.has("keywords")){
                suggestions=Arrays.asList(gson.fromJson(d.get("keywords"),String[].class));dirty++;
            }
            return;
        }
        if(op.equals("remember")){
            if(seq!=rememberSeq||seq<=0)return;
            rememberSeq=0;rememberReply=seq;nextState=0;dirty++;
            if(d.has("error")){notice(str(d,"error"));return;}
            rememberEnabled=d.get("rememberEnabled").getAsBoolean();
            savedLogin=d.get("savedLogin").getAsBoolean();
            return;
        }
        boolean likeRows=op.equals("explore")&&library.feed==4&&seq==library.selections.request;
        if(library.response(op,seq,d)){
            if(likeRows)for(Song row:library.selections.rows)liked.add(row.id());
            dirty++;return;
        }
        if(op.equals("solo")&&(seq<=0||seq!=soloSeq||!connected||!solo||!playback))return;
        if((op.equals("stream")&&seq!=streamSeq)||(op.equals("qr")&&seq!=qrSeq)||
           (op.equals("check")&&seq!=checkSeq)||(op.equals("search")&&seq!=searchSeq))return;
        if(!op.equals("state")&&!op.equals("changed"))dirty++;
        if(d.has("error")){
            String msg=str(d,"error");
            if(op.equals("stream")||op.equals("solo")){
                streamSeq=soloSeq=0;qualityFailed(msg);return;
            }
            if(op.equals("search"))pending=false;
            if(op.equals("check")||op.equals("qr")){loginStatus=msg;nextCheck=0;}
            notice(msg);return;
        }
        switch(op){
            case "ready": {
                rememberSeq=0;rememberReply=0;rememberAvailable=false;
                connected=true;revision=-1;serial=-1;nextState=0;latestReply=0;
                solo=false;resetQuality();resetTrack(null,Collections.emptyList());
                clearAccount();
            }
            break;
            case "changed": nextState=0;
            break;
            case "state": {
                if(seq<latestReply)return;
                latestReply=seq;
                if(d.has("listeners")){
                    List<Listener> audience=Arrays.asList(gson.fromJson(d.get("listeners"),Listener[].class));
                    String role=str(d,"rank"),mode=str(d,"rotation"),name=str(d,"rotationName");
                    int left=d.get("remaining").getAsInt(),limit=d.get("capacity").getAsInt(),count=d.get("listenerCount").getAsInt();
                    if(!listeners.equals(audience)||!rank.equals(role)||remaining!=left||capacity!=limit||
                        !rotation.equals(mode)||!rotationName.equals(name)||listenerCount!=count)dirty++;
                    listeners=audience;rank=role;remaining=left;capacity=limit;
                    rotation=mode;rotationName=name;listenerCount=count;
                }
                int r=d.get("rev").getAsInt(),next=d.get("serial").getAsInt();
                boolean switched=serial!=next,wasLogged=logged;
                boolean wasRemembering=rememberLogin,wasSaved=savedLogin,wasEnabled=rememberEnabled,wasAvailable=rememberAvailable;
                String previousTier=tier,previousNick=nick,previousMe=me;
                boolean wasAdmin=admin,hadPlayback=playback;
                logged=d.get("logged").getAsBoolean();admin=d.get("admin").getAsBoolean();me=str(d,"me");
                rememberLogin=d.has("rememberLogin")&&d.get("rememberLogin").getAsBoolean();
                if(seq>=rememberReply){
                    rememberAvailable=rememberLogin&&d.has("rememberEnabled");
                    savedLogin=d.has("savedLogin")&&d.get("savedLogin").getAsBoolean();
                    rememberEnabled=rememberAvailable?d.get("rememberEnabled").getAsBoolean():rememberLogin;
                }
                playback=d.has("playback")&&d.get("playback").getAsInt()>=1;
                qualityLevels=d.has("qualityLevels")&&d.get("qualityLevels").getAsInt()>=1;
                library.extended=d.has("discover")&&d.get("discover").getAsInt()>=2;
                discovery=d.has("discover")&&d.get("discover").getAsInt()>=1;
                artworkRelay=d.has("artwork")&&d.get("artwork").getAsInt()>=1;
                if(discovery&&screen.equals("home")&&!library.recommended.loaded&&library.recommended.error.isEmpty())recommend();
                boolean albums=d.has("library")&&d.get("library").getAsInt()>=1;
                if(albums!=library.available){library.available=albums;dirty++;}
                if(wasLogged&&!logged){clearAccount();}
                if(solo&&(wasLogged!=logged||!previousMe.equals(me)||hadPlayback!=playback)){
                    resetSoloSession();
                    if(playback&&track!=null)selectSolo(track.id());
                }
                if(wasLogged&&!logged&&screen.equals("login")&&qrSeq==0)qr();
                if(!wasLogged&&logged&&screen.equals("library"))browsePage(0);
                if(!logged){tier="";nick="";}else memberData(d);
                if(wasLogged!=logged||wasAdmin!=admin||hadPlayback!=playback||wasRemembering!=rememberLogin||
                   wasEnabled!=rememberEnabled||wasAvailable!=rememberAvailable||wasSaved!=savedLogin||!previousTier.equals(tier)||!previousNick.equals(nick))dirty++;
                if(d.has("track")){
                    dirty++;
                    queue=Arrays.asList(gson.fromJson(d.get("queue"),Song[].class));
                    if(!solo){
                        List<Lyric> updated=Arrays.asList(gson.fromJson(d.get("lines"),Lyric[].class));
                        if(switched)resetTrack(gson.fromJson(d.get("track"),Song.class),updated);
                        else lines=updated;
                        translated=readTranslated(d);
                    }
                    revision=r;serial=next;
                }else if(r!=revision){nextState=0;return;}
                if(solo)return;
                boolean paused=d.get("paused").getAsBoolean();
                if(audio.paused!=paused)dirty++;
                audio.sync(d.get("position").getAsLong(),paused);
                if(switched||wasLogged!=logged)resetQuality();
                if(wasLogged&&!logged)audio.stop();
                if(switched || wasLogged!=logged)requestAudio();
            }
            break;
            case "stream": {
                streamSeq=0;
                if(!solo&&!muted&&d.get("serial").getAsInt()==serial)playSource(d);
            }
            break;
            case "solo": {
                Song next=gson.fromJson(d.get("track"),Song.class);
                if(next==null||!soloTarget.equals(next.id()))return;
                soloSeq=0;soloRetried=false;nextAuto=0;
                if(track==null||!track.id().equals(next.id())){
                    resetTrack(next,Arrays.asList(gson.fromJson(d.get("lines"),Lyric[].class)));
                    audio.sync(0,false);
                }
                translated=readTranslated(d);
                playSource(d);
            }
            break;
            case "search": {pending=false;results=Arrays.asList(gson.fromJson(d.get("songs"),Song[].class));}
            break;
            case "qr": {
                try {
                    String img=str(d,"img");
                    byte[] data=Base64.getDecoder().decode(img.substring(img.indexOf(',')+1));
                    code=readImage(new ByteArrayInputStream(data),768);
                    loginStatus=t("scan");nextCheck=now()+2400;
                }catch(Exception e){loginStatus=t("qrFailed");}
            }
            break;
            case "check": {
                int status=d.get("code").getAsInt();
                if(status==803){
                    resetSoloSession();
                    qrSeq=checkSeq=0;nextCheck=0;code=null;nextState=0;
                    savedLogin=d.has("savedLogin")&&d.get("savedLogin").getAsBoolean();
                    page("home");notice(savedLogin?t("savedLogin"):rememberEnabled?t("saveFailed"):t("sessionLogin"));
                }else if(status==801||status==802){
                    if(status==802)loginStatus=t("confirmPhone");
                    nextCheck=now()+2400;
                }else{code=null;loginStatus=t("qrExpired");}
            }
            break;
            case "member": {memberData(d);notice(tier.isEmpty()?t("pendingPlan"):tier);nextState=0;}
            break;
            case "logout": {rememberEnabled=savedLogin=false;resetSoloSession();clearAccount();page("home");nextState=0;notice(t("signedOut"));}
            break;
            default: {if(d.has("message"))notice(str(d,"message"));nextState=0;}
        }
    }
    private List<Lyric> readTranslated(JsonObject d){
        Lyric[] data=gson.fromJson(d.get("translated"),Lyric[].class);
        return data==null?Collections.emptyList():Arrays.asList(data);
    }
    private void playSource(JsonObject data){
        String format=str(data,"format"),url=str(data,"url");
        if(solo&&data.has("expires")&&!data.get("expires").isJsonNull()){
            soloExpires=data.get("expires").getAsLong();
            soloUrl=url;soloFormat=format;
        }
        audio.duration=track==null?0:track.ms;
        actualBitrate=data.has("br")?data.get("br").getAsInt():0;
        actualLevel=str(data,"level");
        if("dolby".equals(requestedQuality())&&!"dolby".equals(actualLevel))qualityReason=t("noDolby");
        if(qualityReason.isEmpty()&&!requestedQuality().isEmpty()&&!requestedQuality().equals(actualLevel))
            qualityReason=actualLevel.isEmpty()?t("unspecified"):t("different");
        error="";
        audio.play(url,format);
        readingMedia=true;
    }
    String qualityLabel(){
        for(int i=0;i<Settings.QUALITY_IDS.length;i++)if(Settings.QUALITY_IDS[i].equals(actualLevel))
            return (i==prefs.quality?"":t("quality"+prefs.quality)+" / ")+t("quality"+i)+(actualBitrate>0?"     "+Math.round(actualBitrate/1000f)+" kbps":"");
        return actualBitrate>0?Math.round(actualBitrate/1000f)+" kbps":"";
    }
    String actualLabel(){
        for(int i=0;i<Settings.QUALITY_IDS.length;i++)
            if(Settings.QUALITY_IDS[i].equals(actualLevel))return t("quality"+i);
        return actualBitrate>0?Math.round(actualBitrate/1000f)+" kbps":t("quality");
    }
    String decoderHint(){
        return !audio.signal.isEmpty()?t("output")+"   "+audio.signal:t("decoders");
    }
    private static BufferedImage readImage(InputStream in,int max)throws IOException{
        try(javax.imageio.stream.ImageInputStream img=ImageIO.createImageInputStream(in)){
            Iterator<javax.imageio.ImageReader> it=ImageIO.getImageReaders(img);
            if(!it.hasNext())throw new IOException();
            javax.imageio.ImageReader reader=it.next();
            try{
                reader.setInput(img);
                if(reader.getWidth(0)>max||reader.getHeight(0)>max)throw new IOException();
                return reader.read(0);
            }finally{reader.dispose();}
        }
    }
    private void requestCover(){
        if(discovery&&track!=null&&coverSeq==0)coverSeq=send("cover","id",track.id());
    }
    private void directTrackCover(int version){
        if(track==null)return;
        if(track.cover!=null&&!track.cover.isEmpty())loadCover(track.cover,version);
        else requestCover();
    }
    private void coverResponse(int seq,String encoded){
        if(trackImageRequest==seq&&seq>0){
            int version=coverVersion;trackImageRequest=0;
            decodeCover(encoded,image->{
                if(version!=coverVersion)return;
                if(image==null)directTrackCover(version);
                else{cover=image;dirty++;}
            });
            return;
        }
        Library.Playlist list=coverRequests.remove(seq);
        if(list!=null)decodeCover(encoded,image->{
            if(image==null)downloadPlaylistCover(list);
            else cachePlaylistCover(list.id,image);
        });
    }
    private void decodeCover(String encoded,Consumer<BufferedImage> complete){
        if(encoded.isEmpty()){complete.accept(null);return;}
        Compat.background(()->{
            BufferedImage decoded=null;
            try{
                byte[] raw=Base64.getDecoder().decode(encoded);
                if(raw.length<=180000)decoded=readImage(new ByteArrayInputStream(raw),2048);
            }catch(IOException|RuntimeException ignored){}
            BufferedImage image=decoded;
            main.accept(()->complete.accept(image));
        });
    }
    private void loadCover(String url,int version){
        if(url.isEmpty()||url.equals(coverUrl))return;
        coverUrl=url;
        Compat.background(()->{
            BufferedImage image=downloadCover(url,512);
            main.accept(()->{
                if(version!=coverVersion)return;
                if(image==null)requestCover();
                else{cover=image;dirty++;}
            });
        });
    }
    BufferedImage portrait(String url){
        if(url==null||url.isEmpty())return null;
        if(!playlistCovers.containsKey(url)&&loadingCovers.size()<3&&loadingCovers.add(url)){
            Compat.background(()->{
                BufferedImage image=downloadCover(url,96);
                main.accept(()->cachePlaylistCover(url,image));
            });
        }
        return playlistCovers.get(url);
    }
    BufferedImage playlistCover(Library.Playlist list){
        if(list==null||list.cover==null||list.cover.isEmpty())return null;
        if(playlistCovers.containsKey(list.id))return playlistCovers.get(list.id);
        if(loadingCovers.size()<3&&loadingCovers.add(list.id)){
            if(artworkRelay){
                int seq=send("coverImage","id",list.id,"kind","playlist");
                coverRequests.put(seq,list);
            }else downloadPlaylistCover(list);
        }
        return null;
    }
    private void downloadPlaylistCover(Library.Playlist list){
        Compat.background(()->{
            BufferedImage image=downloadCover(list.cover,128);
            main.accept(()->cachePlaylistCover(list.id,image));
        });
    }
    private void cachePlaylistCover(String id,BufferedImage image){
        loadingCovers.remove(id);
        playlistCovers.put(id,image);
        if(playlistCovers.size()>32)playlistCovers.remove(playlistCovers.keySet().iterator().next());
        dirty++;
    }
    private static BufferedImage downloadCover(String url,int size){
        String resized=url.contains("?")?url:url+"?param="+size+"y"+size;
        for(String address:new LinkedHashSet<>(Arrays.asList(resized,url))){
            try(InputStream in=Audio.open(address,5*1024*1024)){
                BufferedImage image=readImage(new ByteArrayInputStream(Compat.bytes(in,5*1024*1024)),4096);
                if(image!=null){
                    BufferedImage thumb=new BufferedImage(size,size,BufferedImage.TYPE_INT_RGB);
                    java.awt.Graphics2D paint=thumb.createGraphics();
                    paint.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                    int edge=Math.min(image.getWidth(),image.getHeight());
                    int left=(image.getWidth()-edge)/2,top=(image.getHeight()-edge)/2;
                    paint.drawImage(image,0,0,size,size,left,top,left+edge,top+edge,null);
                    paint.dispose();return thumb;
                }
            }catch(Exception ignored){}
        }
        return null;
    }
    String hint(){
        if(!connected)return t("disconnected");
        if(!error.isEmpty())return error;
        if(!audio.error.isEmpty())return audio.error;
        if(track==null)return t(soloSeq!=0?"loading":"empty");
        if(audio.paused||muted)return t(muted?"mute":"pause");
        if(!audio.playing)return t("loadingAudio");
        return solo?t("solo"):t("by")+"   "+track.by;
    }
}
