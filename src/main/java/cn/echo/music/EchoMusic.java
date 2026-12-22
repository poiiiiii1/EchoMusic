package cn.echo.music;

import com.google.gson.*;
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
    private static final List<String> COMMANDS=Arrays.asList("search","play","queue","login","listen","lyrics","skip","pause","remove","status","help");
    @Override public void onEnable(){
        saveDefaultConfig();
        menu=new Menu(this);
        clients=new ClientChannel(this);
        progress=Bukkit.createBossBar("回声",BarColor.PURPLE,BarStyle.SOLID);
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
    static void tell(CommandSender p,String msg){p.sendMessage("§d♫ §f回声 §8· §f"+msg);}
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
                tell(p,"§b"+current.by+" §7点播了 §f"+Track.clip(current.name,32)+" §8· §7"+Track.clip(current.artist,24));
                p.sendMessage(Component.text("  ▶ 打开播放器",NamedTextColor.LIGHT_PURPLE).clickEvent(ClickEvent.runCommand("/music listen"))
                    .append(Component.text("     ≡ 切换歌词",NamedTextColor.AQUA).clickEvent(ClickEvent.runCommand("/music lyrics"))));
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
        tell(p,m.equals("off")?"歌词已关闭":m.equals("mini")?"精简歌词已开启":"滚动歌词与歌曲进度已开启");
    }
    long elapsed(){return Math.min(current==null?0:current.ms,position+(paused?0:(System.nanoTime()-base)/1000000L));}
    private Component line(long ms){
        int idx=Collections.binarySearch(stamps,(int)ms);
        if(idx<0)idx=-idx-2;
        if(idx<0)return Component.text("♫  "+Track.clip(current.name,24)+"  ·  "+Track.clip(current.artist,16),TextColor.color(0xffc5e3));
        String s=lyrics.get(idx);
        int duration=Math.max(1,(idx+1<stamps.size()?stamps.get(idx+1):current.ms)-stamps.get(idx));
        int n=s.codePointCount(0,s.length());
        int lit=Math.min(n,(int)((ms-stamps.get(idx)+120)*n/Math.min(duration,10000))+1);
        int left=Math.max(0,Math.min(n-26,lit-14)),right=Math.min(n,left+26);
        int split=s.offsetByCodePoints(0,lit);
        Component c=Component.empty();
        if(idx>0 && n<=16)c=c.append(Component.text(Track.clip(lyrics.get(idx-1),6)+"   ·   ",TextColor.color(0xaaa5bd)));
        c=c.append(Component.text((left>0?"…":"")+s.substring(s.offsetByCodePoints(0,left),split),TextColor.color(0xff91ce)))
            .append(Component.text(s.substring(split,s.offsetByCodePoints(0,right))+(right<n?"…":""),NamedTextColor.WHITE));
        if(idx+1<lyrics.size() && n<=16)c=c.append(Component.text("   ·   "+Track.clip(lyrics.get(idx+1),6),TextColor.color(0xc3b9f4)));
        return c;
    }
    private void display(){
        if(current==null)return;
        long ms=elapsed();
        Component bar=line(ms);
        progress.setTitle((paused?"§dⅡ":"§d♫")+" §f"+Track.clip(current.name,22)+"  §7"+Track.time(ms)+" §8/ §7"+Track.time(current.ms));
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
        tell(p,"§b45 秒内§f在聊天栏输入歌名或歌手，输入 §7取消 §f退出。");
    }
    @EventHandler(priority=EventPriority.LOWEST) public void chat(AsyncPlayerChatEvent event){
        Player p=event.getPlayer();
        Long until=searching.remove(p.getUniqueId());
        if(until==null||until<System.currentTimeMillis())return;
        event.setCancelled(true);
        String q=event.getMessage().trim();
        Bukkit.getScheduler().runTask(this,()->{
            if(!p.isOnline()||!p.hasPermission("echomusic.use"))return;
            if(q.equals("取消")||q.isEmpty())tell(p,"已取消搜索");else search(p,q);
        });
    }
    void search(Player p,String q){
        tell(p,"正在搜索 §b"+Track.clip(q,50));
        bridge.ask(p,"search",q,d->{
            List<Track> results=new ArrayList<>();
            for(JsonElement e:d.getAsJsonArray("songs"))results.add(new Track(e.getAsJsonObject()));
            menu.list(p,results,false);
        });
    }
    void link(Player p,boolean login){
        if(clients.active(p)){clients.event(p,"open",login?"login":"home");return;}
        if(!getConfig().getBoolean("web.enabled",false)){
            tell(p,"请安装与游戏版本匹配的 EchoMusic Fabric 模组和 Fabric API，重启客户端后进服自动同步收听。");return;
        }
        bridge.ask(p,"ticket",login?"login":"listen",d->{
            p.sendMessage(Component.text(login?"  ♫ 点击打开网易云扫码登录":"  ▶ 点击打开回声听歌页",NamedTextColor.LIGHT_PURPLE)
                .decorate(TextDecoration.UNDERLINED).clickEvent(ClickEvent.openUrl(d.get("link").getAsString())));
            tell(p,"§7专属链接 2 分钟内有效，请勿转发。打开后点播放，保留网页即可同步听歌。");
        });
    }
    void act(Player p,String op){bridge.ask(p,op,current==null?"":current.id,null);}
    @Override public boolean onCommand(CommandSender sender,Command command,String alias,String[] args){
        String op=args.length>0?args[0].toLowerCase(Locale.ROOT):"";
        if(op.equals("status")){
            tell(sender,(bridge.ready?"§a服务在线":"§c服务未连接")+" §7· "+(current==null?"等待点歌":current.name)+" · "+queue.size()+" 首待播");
            if(bridge.ready&&sender instanceof Player)bridge.ask((Player)sender,"status","",null);
            return true;
        }
        if(op.equals("restart")&&sender.hasPermission("echomusic.admin")){
            bridge.close();reset();reloadConfig();bridge=new Bridge(this);bridge.start();
            tell(sender,"已重启听歌服务，队列与登录状态已重置");return true;
        }
        if(!(sender instanceof Player)){tell(sender,"控制台可使用 music status 或 music restart");return true;}
        Player p=(Player)sender;
        if(!p.hasPermission("echomusic.use")){tell(p,"当前没有点歌权限");return true;}
        String arg=String.join(" ",Arrays.copyOfRange(args,Math.min(args.length,1),args.length)).trim();
        if(clients.active(p)){
            if(op.isEmpty()||op.equals("queue")){clients.event(p,"open",op.isEmpty()?"home":"queue");return true;}
            if(op.equals("search")){clients.event(p,"searchBox",Track.clip(arg,60));return true;}
        }
        switch(op){
            case "":menu.home(p);break;
            case "listen":case "login":link(p,op.equals("login"));break;
            case "search":if(arg.isEmpty())prompt(p);else search(p,arg);break;
            case "play":if(!arg.matches("[1-9][0-9]{0,14}"))tell(p,"/music play 歌曲ID");else bridge.ask(p,"add",arg,null);break;
            case "remove":bridge.ask(p,op,arg,null);break;
            case "queue":menu.list(p,queue,true);break;
            case "lyrics":changeMode(p,arg);break;
            case "skip":case "pause":case "clear":act(p,op);break;
            default:
                tell(p,"/music search 歌名 §7搜索点歌 §f· /music play 歌曲ID");
                tell(p,"/music listen §7收听 §f· /music login §7扫码 §f· /music queue §7队列");
                tell(p,"/music lyrics [full|mini|off] §7歌词 §f· /music skip §7切歌 §f· /music pause §7暂停或继续");
        }
        return true;
    }
    @Override public List<String> onTabComplete(CommandSender sender,Command cmd,String alias,String[] args){
        List<String> matches=new ArrayList<>();
        if(args.length==1){matches.addAll(COMMANDS);if(sender.hasPermission("echomusic.admin")){matches.add("clear");matches.add("restart");}}
        else if(args.length==2&&args[0].equalsIgnoreCase("lyrics"))matches.addAll(Arrays.asList("full","mini","off"));
        if(args.length>0)matches.removeIf(s->!s.startsWith(args[args.length-1].toLowerCase(Locale.ROOT)));
        return matches;
    }
}
