package cn.echo.music;

import com.google.gson.*;
import static cn.echo.music.Labels.t;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.*;
import org.bukkit.Bukkit;
import org.bukkit.boss.*;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import org.bukkit.plugin.java.JavaPlugin;

public final class EchoMusic extends JavaPlugin implements Listener {
    Bridge bridge;
    ClientChannel clients;
    private Menu menu;
    Track current;
    final List<Track> queue=new ArrayList<>();
    private final List<String> lyrics=new ArrayList<>();
    private final List<Integer> stamps=new ArrayList<>();
    private final Map<UUID,String> modes=new HashMap<>();
    private final Map<UUID,Long> searching=new ConcurrentHashMap<>();
    private BossBar progress;
    private long serial=-1,base,position;
    boolean paused;
    private static final List<String> COMMANDS=Arrays.asList("search","play","priority","queue","login","listen","lyrics","skip","pause","remove","status","help");
    static final String[] OPERATIONS={"search","suggest","playlistSearch","trending","add","priority","remove","skip","pause",
        "clear","move","rotation","qr","check","remember","solo","comments","explore","recommend","library","playlistTracks",
        "playlistIds","radioTracks","collect","uncollect","likeSong","unlikeSong"};
    String group(Player p){
        if(p.hasPermission("echomusic.admin"))return "admin";
        org.bukkit.configuration.ConfigurationSection groups=getConfig().getConfigurationSection("groups");
        String selected="regular";int priority=Integer.MIN_VALUE;
        if(groups!=null)for(String key:groups.getKeys(false)){
            if(key.equals("admin")||key.equals("regular"))continue;
            String node=getConfig().getString("groups."+key+".permission","echomusic.rank."+key);
            int value=getConfig().getInt("groups."+key+".priority",0);
            if(!node.isEmpty()&&p.hasPermission(node)&&value>priority){priority=value;selected=key;}
        }
        if(groups==null)for(String rank:new String[]{"dj","pro","plus","guest"})
            if(p.hasPermission("echomusic.rank."+rank))return rank;
        return selected;
    }
    boolean allowed(Player p,String op){
        String action;
        switch(op){
            case "suggest":case "playlistSearch":case "trending":action="search";break;
            case "check":case "remember":action="login";break;
            case "qr":action="login";break;
            case "explore":case "recommend":case "library":case "playlistTracks":case "playlistIds":case "radioTracks":action="browse";break;
            case "collect":case "uncollect":case "likeSong":case "unlikeSong":action="favorites";break;
            case "play":action="add";break;
            default:action=op;
        }
        String group=group(p);
        boolean fallback=!(group.equals("guest")&&Arrays.asList("priority","remove","skip","pause").contains(action));
        if(Arrays.asList("clear","move","rotation","restart").contains(action))fallback=p.hasPermission("echomusic.admin");
        return getConfig().getBoolean("groups."+group+".actions."+action,fallback);
    }
    @Override public void onEnable(){
        saveDefaultConfig();
        menu=new Menu(this);
        clients=new ClientChannel(this);
        progress=Bukkit.createBossBar("EchoMusic",BarColor.BLUE,BarStyle.SOLID);
        Bukkit.getPluginManager().registerEvents(this,this);
        Bukkit.getPluginManager().registerEvents(menu,this);
        bridge=new Bridge(this);bridge.start();
        Bukkit.getScheduler().runTaskTimer(this,this::display,5L,5L);
    }
    @Override public void onDisable(){
        if(bridge!=null)bridge.close();
        if(progress!=null)progress.removeAll();
        if(menu!=null)menu.closeAll();
    }
    void reset(){
        progress.removeAll();queue.clear();current=null;lyrics.clear();stamps.clear();serial=-1;
    }
    static void tell(CommandSender p,String msg){p.sendMessage(Component.text("EchoMusic   ",NamedTextColor.AQUA).append(Component.text(msg,NamedTextColor.WHITE)));}
    void state(JsonObject d){
        long next=d.get("serial").getAsLong();
        current=d.get("track").isJsonNull()?null:new Track(d.getAsJsonObject("track"));
        queue.clear();for(JsonElement e:d.getAsJsonArray("queue"))queue.add(new Track(e.getAsJsonObject()));
        lyrics.clear();stamps.clear();
        for(JsonElement e:d.getAsJsonArray("lines")){
            JsonObject l=e.getAsJsonObject();
            lyrics.add(l.get("text").getAsString());stamps.add(l.get("at").getAsInt());
        }
        paused=d.get("paused").getAsBoolean();
        position=d.get("position").getAsLong();base=System.nanoTime();
        clients.changed();
        if(serial!=next){
            serial=next;
            if(current==null){progress.removeAll();return;}
            for(Player p:Bukkit.getOnlinePlayers())if(p.hasPermission("echomusic.use")){
                if(clients.active(p))continue;
                tell(p,current.by+"   "+Track.clip(current.name,32)+"   "+Track.clip(current.artist,24));
                p.sendMessage(Component.text(t(p,"listen"),NamedTextColor.AQUA).clickEvent(ClickEvent.runCommand("/music listen"))
                    .append(Component.text("     "+t(p,"toggle"),NamedTextColor.WHITE).clickEvent(ClickEvent.runCommand("/music lyrics"))));
            }
        }
    }
    String mode(Player p){return modes.getOrDefault(p.getUniqueId(),getConfig().getString("lyrics-default","off"));}
    void changeMode(Player p,String m){
        if(clients.active(p)){clients.event(p,"lyrics",m);return;}
        if(m.isEmpty())m=mode(p).equals("off")?"full":"off";
        if(!Arrays.asList("off","mini","full").contains(m)){tell(p,"/music lyrics full | mini | off");return;}
        modes.put(p.getUniqueId(),m);
        if(!m.equals("full"))progress.removePlayer(p);
        if(m.equals("off"))p.sendActionBar(Component.empty());
        tell(p,t(p,"lyrics")+"  "+t(p,m.equals("off")?"off":"on"));
    }
    long elapsed(){return Math.min(current==null?0:current.ms,position+(paused?0:(System.nanoTime()-base)/1000000L));}
    private Component line(long ms){
        int idx=Collections.binarySearch(stamps,(int)ms);
        if(idx<0)idx=-idx-2;
        if(idx<0)return Component.text(Track.clip(current.name,28));
        String text=lyrics.get(idx);
        int duration=Math.max(1,(idx+1<stamps.size()?stamps.get(idx+1):current.ms)-stamps.get(idx));
        int len=text.codePointCount(0,text.length());
        int lit=Math.min(len,(int)((ms-stamps.get(idx))*len/duration));
        int cut=text.offsetByCodePoints(0,lit);
        return Component.text(text.substring(0,cut),NamedTextColor.AQUA).append(Component.text(text.substring(cut),NamedTextColor.WHITE));
    }
    private void display(){
        if(current==null)return;
        long ms=elapsed();
        Component bar=line(ms);
        progress.setTitle(Track.clip(current.name,22)+"    "+Track.time(ms)+" / "+Track.time(current.ms));
        progress.setProgress((double)ms/current.ms);
        for(Player p:Bukkit.getOnlinePlayers()){
            if(clients.active(p)){progress.removePlayer(p);continue;}
            String mode=mode(p);
            if(mode.equals("off")||!p.hasPermission("echomusic.use"))continue;
            if(mode.equals("full")&&!progress.getPlayers().contains(p))progress.addPlayer(p);
            p.sendActionBar(bar);
        }
    }
    @EventHandler public void onJoin(PlayerJoinEvent e){bridge.join(e.getPlayer());}
    @EventHandler public void onQuit(PlayerQuitEvent e){
        Player p=e.getPlayer();
        clients.quit(p);bridge.quit(p);progress.removePlayer(p);searching.remove(p.getUniqueId());modes.remove(p.getUniqueId());
    }
    void prompt(Player p){
        searching.put(p.getUniqueId(),System.currentTimeMillis()+45000);
        tell(p,t(p,"prompt"));
    }
    @EventHandler(priority=EventPriority.LOWEST) public void chat(AsyncPlayerChatEvent event){
        Player p=event.getPlayer();
        Long until=searching.remove(p.getUniqueId());
        if(until==null||until<System.currentTimeMillis())return;
        event.setCancelled(true);
        String q=event.getMessage().trim();
        Bukkit.getScheduler().runTask(this,()->{
            if(!p.isOnline()||!p.hasPermission("echomusic.use"))return;
            if(q.equals(t(p,"cancel"))||q.isEmpty())tell(p,t(p,"cancel"));else search(p,q);
        });
    }
    void search(Player p,String q){
        tell(p,t(p,"search")+"  "+Track.clip(q,50));
        bridge.ask(p,"search",q,d->{
            List<Track> results=new ArrayList<>();
            for(JsonElement e:d.getAsJsonArray("songs"))results.add(new Track(e.getAsJsonObject()));
            menu.list(p,results,false);
        });
    }
    void openPlayer(Player p,boolean login){
        if(clients.active(p)){clients.event(p,"open",login?"login":"home");return;}
        tell(p,t(p,"install"));
    }
    void act(Player p,String op){bridge.ask(p,op,current==null?"":current.id,null);}
    @Override public boolean onCommand(CommandSender sender,Command command,String alias,String[] args){
        String op=args.length>0?args[0].toLowerCase(Locale.ROOT):"";
        if(op.equals("status")){
            tell(sender,t(sender,bridge.ready?"connected":"disconnected")+"   "+(current==null?t(sender,"empty"):current.name)+"   "+t(sender,"queue")+"  "+queue.size());
            if(bridge.ready&&sender instanceof Player)bridge.ask((Player)sender,"status","",null);
            return true;
        }
        if(op.equals("reload")&&sender.hasPermission("echomusic.admin")&&(!(sender instanceof Player)||allowed((Player)sender,"restart"))){
            reloadConfig();bridge.close();reset();bridge=new Bridge(this);bridge.start();
            tell(sender,"配置已重新加载，听歌服务正在重启");return true;
        }
        if(op.equals("restart")&&sender.hasPermission("echomusic.admin")&&(!(sender instanceof Player)||allowed((Player)sender,"restart"))){
            bridge.close();reset();reloadConfig();bridge=new Bridge(this);bridge.start();
            tell(sender,t(sender,"restarted"));return true;
        }
        if(!(sender instanceof Player)){tell(sender,t(sender,"console"));return true;}
        Player p=(Player)sender;
        if(!p.hasPermission("echomusic.use")){tell(p,t(p,"denied"));return true;}
        if(!allowed(p,op)){tell(p,t(p,"denied"));return true;}
        String arg=String.join(" ",Arrays.copyOfRange(args,Math.min(args.length,1),args.length)).trim();
        if(clients.active(p)){
            if(op.isEmpty()||op.equals("queue")){clients.event(p,"open",op.isEmpty()?"home":"queue");return true;}
            if(op.equals("search")){clients.event(p,"searchBox",Track.clip(arg,60));return true;}
        }
        switch(op){
            case "":menu.home(p);break;
            case "listen":case "login":openPlayer(p,op.equals("login"));break;
            case "search":if(arg.isEmpty())prompt(p);else search(p,arg);break;
            case "priority":case "play":if(!arg.matches("[1-9][0-9]{0,14}"))tell(p,"/music "+op+" "+t(p,"id"));else bridge.ask(p,op.equals("play")?"add":"priority",arg,null);break;
            case "remove":bridge.ask(p,op,arg,null);break;
            case "queue":menu.list(p,queue,true);break;
            case "lyrics":changeMode(p,arg);break;
            case "skip":case "pause":case "clear":act(p,op);break;
            default:
                tell(p,"/music search | play | priority | queue | listen | login");
                tell(p,"/music lyrics [full|mini|off] | skip | pause | remove");
        }
        return true;
    }
    @Override public List<String> onTabComplete(CommandSender sender,Command cmd,String alias,String[] args){
        List<String> matches=new ArrayList<>();
        if(args.length==1){matches.addAll(COMMANDS);if(sender.hasPermission("echomusic.admin")){matches.add("clear");matches.add("restart");matches.add("reload");}}
        else if(args.length==2&&args[0].equalsIgnoreCase("lyrics"))matches.addAll(Arrays.asList("full","mini","off"));
        if(args.length>0)matches.removeIf(s->!s.startsWith(args[args.length-1].toLowerCase(Locale.ROOT)));
        return matches;
    }
}
