package cn.echo.fabric;

import com.google.gson.*;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.*;
import java.util.concurrent.*;
import javax.imageio.ImageIO;

/** Exercise the artwork relay, asynchronous decode and the visible Java2D cover slots. */
public final class ArtworkTest {
    private final List<JsonObject> sent=new ArrayList<>();
    private final BlockingQueue<Runnable> main=new LinkedBlockingQueue<>();
    private final PlayerModel model=new PlayerModel(sent::add,main::add);
    private final Deck deck=new Deck(model);
    private final BufferedImage frame=new BufferedImage(Deck.W,Deck.H,BufferedImage.TYPE_INT_ARGB);
    // Playlist and song IDs intentionally overlap. All colours are distinct.
    private static final int FIRST=11;
    private static final int[] LISTS={0xff7411d3,0xff12af5c,0xfff82149,0xff1584f6,0xffa68444,
        0xff5adabc,0xff5e66ad,0xffe732b1,0xff4b11ed,0xfffba442,0xff660044,0xff00dd99};
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private void paint(){deck.menu(frame,-1,-1,true);}
    private void click(int x,int y){
        check(deck.click(x,y),"missed control at "+x+","+y);
        deck.release();paint();
    }
    private void pixel(int x,int y,int color,String slot){
        int actual=frame.getRGB(x,y);
        check(actual==color,String.format("%s expected %08x got %08x",slot,color,actual));
    }
    private int changeSong(int id){
        JsonObject state=JsonParser.parseString("""
            {"op":"state","admin":false,"logged":false,"me":"tester","paused":true,"position":1000,
             "artwork":1,"discover":2,"library":1,"playback":1,"queue":[],"lines":[{"at":0,"text":"词"}],
             "track":{"name":"Song","artist":"Echo","ms":180000,"cover":"","by":"DJ","owner":"tester"}}
            """).getAsJsonObject();
        state.addProperty("seq",++model.request);state.addProperty("serial",id);state.addProperty("rev",id);
        state.getAsJsonObject("track").addProperty("id",String.valueOf(id));
        model.response(state);
        check(model.cover==null,"previous song's artwork survived switch");
        var request=sent.removeLast();
        check(request.get("op").getAsString().equals("coverImage")&&request.get("kind").getAsString().equals("track")
            &&request.get("id").getAsInt()==id,"wrong track request "+request);
        return request.get("seq").getAsInt();
    }
    private void reply(int seq,int color)throws Exception{
        var image=new BufferedImage(16,16,BufferedImage.TYPE_INT_RGB);
        var g=image.createGraphics();g.setColor(new Color(color));g.fillRect(0,0,16,16);g.dispose();
        var bytes=new ByteArrayOutputStream();
        check(ImageIO.write(image,"png",bytes),"PNG writer");
        JsonObject packet=new JsonObject();
        packet.addProperty("op","coverImage");packet.addProperty("seq",seq);
        packet.addProperty("image",Base64.getEncoder().encodeToString(bytes.toByteArray()));
        model.response(packet);
    }
    private Runnable decoded()throws Exception{
        Runnable apply=main.poll(3,TimeUnit.SECONDS);
        check(apply!=null,"missing decoded image callback");
        return apply;
    }
    private void recommendations(){
        var request=sent.removeFirst();
        check(request.get("op").getAsString().equals("recommend"),"recommendation request");
        JsonObject page=new JsonObject();page.addProperty("op","recommend");page.add("seq",request.get("seq"));
        page.addProperty("offset",0);page.addProperty("more",false);
        JsonArray rows=new JsonArray();
        for(int i=0;i<LISTS.length;i++){
            var item=new JsonObject();
            item.addProperty("id",String.valueOf(FIRST+i));item.addProperty("name","Playlist "+i);
            item.addProperty("cover","fixture-"+i);rows.add(item);
        }
        page.add("playlists",rows);model.response(page);
    }
    private void page(int start,int song)throws Exception{
        // A page can finish loading after the user leaves it. Deliver each batch in reverse.
        for(int batch=0;!sent.isEmpty()&&batch<LISTS.length;batch++){
            while(!sent.isEmpty()){
                var request=sent.removeLast();
                check(request.get("op").getAsString().equals("coverImage")
                    &&request.get("kind").getAsString().equals("playlist"),"unexpected request "+request);
                int index=request.get("id").getAsInt()-FIRST;
                reply(request.get("seq").getAsInt(),LISTS[index]);
                decoded().run();
            }
            paint();
        }
        check(sent.isEmpty(),"repeated requests for cached artwork");
        for(int j=0;j<5;j++){
            int x=280+j*164;
            if(start+j<LISTS.length)pixel(x,434,LISTS[start+j],"playlist "+(FIRST+start+j));
            else check(frame.getRGB(x,434)!=LISTS[start+j-5],"stale tile on partial page");
        }
        pixel(308,188,song,"home");pixel(54,626,song,"player bar");
    }
    private void lyrics(int color){
        var original=model.cover;
        click(54,626);
        check(model.screen.equals("lyrics")&&model.cover==original,"lyrics changed cover");
        pixel(238,252,color,"lyrics");
        click(44,44);
        check(model.screen.equals("home")&&model.cover==original,"home changed cover");
        pixel(308,188,color,"home after lyrics");pixel(54,626,color,"player bar after lyrics");
    }
    private void run()throws Exception{
        model.connected=model.muted=model.prefs.reduced=true;model.prefs.sounds=false;
        int first=0xffcc55ff,last=0xff36acdf;
        reply(changeSong(11),first);decoded().run();
        recommendations();paint();
        check((deck.coverGlow()&0xffffff)==(first&0xffffff),"background sample must follow original");
        check(frame.getRGB(240,118)!=first,"do not stretch tiny images to fit the hero");
        check(!sent.isEmpty(),"expected pending first-page images");
        click(893,334);page(5,first);
        click(893,334);page(10,first);
        click(854,334);page(5,first);
        click(854,334);page(0,first);
        lyrics(first);

        reply(changeSong(12),0xffe38547);
        Runnable staleDecode=decoded();
        int staleRequest=changeSong(13),current=changeSong(14);
        paint();
        check(frame.getRGB(308,188)!=first&&frame.getRGB(54,626)!=first,"old cover during loading");
        reply(staleRequest,0xff22fc45);
        reply(current,last);decoded().run();
        var original=model.cover;
        staleDecode.run();
        check(model.cover==original&&original!=null&&original.getRGB(8,8)==last,"late song cover");
        paint();page(0,last);lyrics(last);
        check((deck.coverGlow()&0xffffff)==(last&0xffffff),"background retained an old sample");
        click(893,334);page(5,last);
        check(main.isEmpty(),"unhandled image callback");
        System.out.println("PASS artwork relay, delayed track replies, 12 playlist covers, home, lyrics and player bar");
    }
    public static void main(String[] args)throws Exception{new ArtworkTest().run();}
}
