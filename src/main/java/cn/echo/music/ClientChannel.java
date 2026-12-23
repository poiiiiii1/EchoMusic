package cn.echo.music;

import com.google.gson.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.bukkit.entity.Player;
import org.bukkit.plugin.messaging.PluginMessageListener;

final class ClientChannel implements PluginMessageListener {
    private static final String CHANNEL="echo:music";
    private static final Set<String> OPS=new HashSet<>(Arrays.asList("move","clear","priority","rotation","playlistIds","hello","state","stream","solo","qr","check","member","remember","logout","cancel","add","remove","search","skip","pause",
        "explore","radioTracks","collect","uncollect","likeSong","unlikeSong","trending","playlistSearch","library","playlistTracks","suggest","comments","recommend","cover","coverImage"));
    private final Map<UUID,Counter> players=new HashMap<>();
    private final EchoMusic plugin;
    private static final class Counter { long second;int count;boolean connected; }
    ClientChannel(EchoMusic plugin){
        this.plugin=plugin;
        plugin.getServer().getMessenger().registerIncomingPluginChannel(plugin,CHANNEL,this);
        plugin.getServer().getMessenger().registerOutgoingPluginChannel(plugin,CHANNEL);
    }
    boolean active(Player p){
        Counter counter=players.get(p.getUniqueId());
        return counter!=null && counter.connected;
    }
    void quit(Player p){players.remove(p.getUniqueId());}
    void event(Player p,String op,String value){
        JsonObject data=new JsonObject();data.addProperty("op",op);data.addProperty("value",value);send(p,data);
    }
    void changed(){
        for(Player p:plugin.getServer().getOnlinePlayers())if(active(p))event(p,"changed","");
    }
    private void send(Player p,JsonObject o){
        if(!p.isOnline()||!p.hasPermission("echomusic.use"))return;
        byte[] src=o.toString().getBytes(StandardCharsets.UTF_8);
        for(int i=0;i<src.length;i+=24000){
            int len=Math.min(24000,src.length-i);
            byte[] packet=new byte[len+1];
            packet[0]=(byte)(i+len==src.length?1:0);
            System.arraycopy(src,i,packet,1,len);
            p.sendPluginMessage(plugin,CHANNEL,packet);
        }
    }
    @Override public void onPluginMessageReceived(String channel,Player p,byte[] bytes){
        if(!CHANNEL.equals(channel)||!p.hasPermission("echomusic.use")||bytes.length>1024||!plugin.bridge.ready)return;
        Counter c=players.computeIfAbsent(p.getUniqueId(),k->new Counter());
        long now=System.nanoTime()/1000000000L;
        if(c.second!=now){c.second=now;c.count=0;}
        if(++c.count>Math.max(4,Math.min(120,plugin.getConfig().getInt("service.requests-per-second",12))))return;
        try {
            JsonObject raw=new JsonParser().parse(new String(bytes,StandardCharsets.UTF_8)).getAsJsonObject();
            String op=raw.get("op").getAsString();
            if(!OPS.contains(op))return;
            if(op.equals("hello")){
                if(raw.get("protocol").getAsInt()!=2)return;
                c.connected=true;event(p,"ready","");return;
            }
            if(!c.connected)return;
            JsonObject d=new JsonObject();d.addProperty("op",op);
            if(op.equals("remember")){
                JsonPrimitive enabled=raw.getAsJsonPrimitive("enabled");
                if(enabled==null||!enabled.isBoolean())return;
                d.addProperty("enabled",enabled.getAsBoolean());
            }
            if(op.equals("state")&&raw.has("playing"))d.addProperty("playing",raw.get("playing").getAsBoolean());
            if(op.equals("move"))d.addProperty("position",raw.get("position").getAsInt());
            if(op.equals("state"))d.addProperty("rev",raw.get("rev").getAsInt());
            if(op.equals("stream"))d.addProperty("serial",raw.get("serial").getAsInt());
            if((op.equals("stream")||op.equals("solo"))&&raw.has("br"))d.addProperty("br",raw.get("br").getAsInt());
            if(op.equals("search")||op.equals("playlistSearch")||op.equals("suggest"))d.addProperty("q",raw.get("q").getAsString());
            if((op.equals("stream")||op.equals("solo"))&&raw.has("level"))d.addProperty("level",raw.get("level").getAsString());
            if(raw.has("offset"))d.addProperty("offset",raw.get("offset").getAsInt());
            if(op.equals("comments")&&raw.has("sort"))d.addProperty("sort",raw.get("sort").getAsString());
            if((op.equals("rotation")||op.equals("coverImage")||op.equals("explore")||op.equals("collect")||op.equals("uncollect"))&&raw.has("kind"))d.addProperty("kind",raw.get("kind").getAsString());
            if(raw.has("id"))d.addProperty("id",raw.get("id").getAsString());
            int seq=raw.get("seq").getAsInt();
            plugin.bridge.nativeCall(p,d,r->{
                r.remove("req");r.addProperty("op",op);r.addProperty("seq",seq);send(p,r);
            });
        }catch(RuntimeException ignored){}
    }
}
