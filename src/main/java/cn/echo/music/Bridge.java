package cn.echo.music;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.util.zip.*;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;

// The child owns music sessions. Only the authenticated game channel can reach it.
final class Bridge implements AutoCloseable {
    private final EchoMusic plugin;
    private final ExecutorService io=Executors.newSingleThreadExecutor(r->{
        Thread t=new Thread(r,"EchoMusic-writer");t.setDaemon(true);return t;
    });
    private final Map<Integer,Consumer<JsonObject>> pending=new HashMap<>();
    private volatile Process process;
    private BufferedWriter writer;
    private volatile boolean closed;
    boolean ready;
    private int seq;

    Bridge(EchoMusic plugin){this.plugin=plugin;}
    private static int limit(int n,int min,int max){return Math.max(min,Math.min(n,max));}
    void start(){
        FileConfiguration c=plugin.getConfig();
        JsonObject options=new JsonObject();
        options.addProperty("maxQueue",limit(c.getInt("queue.max-songs",21),1,21));
        options.addProperty("perPlayer",limit(c.getInt("queue.per-player",3),1,21));
        options.addProperty("cooldown",limit(c.getInt("queue.cooldown-seconds",5),0,300));
        options.addProperty("maxMinutes",limit(c.getInt("queue.max-song-minutes",15),1,120));
        JsonObject groups=new JsonObject();
        org.bukkit.configuration.ConfigurationSection section=c.getConfigurationSection("groups");
        if(section!=null)for(String key:section.getKeys(false)){
            JsonObject group=new JsonObject();
            group.addProperty("capacity",limit(c.getInt("groups."+key+".max-songs",3),1,21));
            group.addProperty("daily",limit(c.getInt("groups."+key+".daily-priority",0),-1,10000));
            groups.add(key,group);
        }
        options.add("groups",groups);
        String node=c.getString("node","node");
        File root=plugin.getDataFolder();
        options.addProperty("usageFile",new File(root,"daily-priority.json").getAbsolutePath());
        if(c.getBoolean("accounts.remember-login",true)){
            options.addProperty("accountsDirectory",root.toPath().resolve("accounts-v1").toAbsolutePath().normalize().toString());
        }
        io.execute(()->{
            try {
                File dir=extract(root);
                if(closed)return;
                ProcessBuilder cmd=new ProcessBuilder(node,"server.cjs").directory(dir);
                cmd.environment().put("ECHOMUSIC_CONFIG",options.toString());
                cmd.redirectError(ProcessBuilder.Redirect.DISCARD);
                Process p=cmd.start();
                process=p;
                if(closed){p.destroy();return;}
                writer=new BufferedWriter(new OutputStreamWriter(p.getOutputStream(),StandardCharsets.UTF_8));
                Thread t=new Thread(()->read(p),"EchoMusic-reader");t.setDaemon(true);t.start();
            }catch(Exception e){if(!closed)plugin.getLogger().severe("听歌服务启动失败，请检查 Node.js 20+ 和安装路径。"+e.getMessage());}
        });
    }
    private File extract(File root) throws IOException {
        String version;
        try(InputStream in=plugin.getResource("engine.id")){
            version=new String(Objects.requireNonNull(in).readAllBytes(),StandardCharsets.UTF_8).trim();
        }
        if(!version.matches("[a-f0-9]{12}"))throw new IOException("组件版本号错误");
        Path target=root.toPath().resolve("runtime-"+version).toAbsolutePath().normalize();
        Path marker=target.resolve(".ready");
        if(!Files.exists(marker)){
            try(ZipInputStream zip=new ZipInputStream(Objects.requireNonNull(plugin.getResource("engine.zip")))){
                ZipEntry e;
                while((e=zip.getNextEntry())!=null){
                    if(closed)throw new InterruptedIOException();
                    Path file=target.resolve(e.getName()).normalize();
                    if(!file.startsWith(target))throw new IOException("组件路径错误");
                    if(e.isDirectory())Files.createDirectories(file);
                    else {Files.createDirectories(file.getParent());Files.copy(zip,file,StandardCopyOption.REPLACE_EXISTING);}
                }
            }
            Files.createFile(marker);
        }
        return target.toFile();
    }
    private void sync(Runnable task){
        if(!closed)try {Bukkit.getScheduler().runTask(plugin,task);}catch(IllegalStateException ignored){}
    }
    private void read(Process p){
        try(BufferedReader in=new BufferedReader(new InputStreamReader(p.getInputStream(),StandardCharsets.UTF_8))){
            String line;
            while(!closed && (line=in.readLine())!=null){
                try {
                    JsonObject data=new JsonParser().parse(line).getAsJsonObject();
                    sync(()->receive(data));
                }catch(RuntimeException ignored){}
            }
        }catch(IOException ignored){}finally{
            sync(()->{
                if(closed)return;
                ready=false;
                plugin.getLogger().severe("听歌进程已退出。检查 Node 版本 后执行 /music restart。");
                plugin.reset();
            });
        }
    }
    private void receive(JsonObject data){
        if(closed)return;
        if(data.has("event")){
            switch(data.get("event").getAsString()){
                case "ready":
                    ready=true;
                    plugin.getLogger().info("EchoMusic Fabric ready");
                    for(Player p:Bukkit.getOnlinePlayers()){
                        join(p);
                        if(plugin.clients.active(p))plugin.clients.event(p,"ready","");
                    }
                    break;
                case "fault":plugin.getLogger().severe("听歌服务异常 "+data.get("reason").getAsString());break;
                case "warning":plugin.getLogger().warning(data.get("reason").getAsString());break;
                case "state":plugin.state(data.getAsJsonObject("state"));break;
            }
        } else if(data.has("req")) {
            Consumer<JsonObject> cb=pending.remove(data.get("req").getAsInt());
            if(cb!=null)cb.accept(data);
        }
    }
    private void send(JsonObject d, Consumer<JsonObject> cb){
        if(!ready||closed)return;
        if(cb!=null){
            int id=++seq;
            pending.put(id,cb);d.addProperty("req",id);
            Bukkit.getScheduler().runTaskLater(plugin,()->{
                Consumer<JsonObject> waiting=pending.remove(id);
                if(waiting!=null){
                    JsonObject err=new JsonObject();err.addProperty("error","请求超时，请稍后再试");waiting.accept(err);
                }
            },Math.max(20L,plugin.getConfig().getLong("service.request-timeout-seconds",15)*20L));
        }
        String msg=d.toString();
        io.execute(()->{try{writer.write(msg);writer.newLine();writer.flush();}catch(IOException ignored){}});
    }
    private JsonObject base(Player p,String op){
        JsonObject d=new JsonObject();
        d.addProperty("op",op);
        d.addProperty("user",p.getUniqueId().toString());
        d.addProperty("admin",p.hasPermission("echomusic.admin"));
        d.addProperty("rank",plugin.group(p));
        JsonObject permissions=new JsonObject();
        for(String action:EchoMusic.OPERATIONS)permissions.addProperty(action,plugin.allowed(p,action));
        d.add("permissions",permissions);
        return d;
    }
    void join(Player p){
        if(!p.hasPermission("echomusic.use"))return;
        JsonObject d=base(p,"join");
        d.addProperty("name",p.getName());
        d.addProperty("remember",trustedIdentity(p));
        send(d,null);
    }
    private boolean trustedIdentity(Player player){
        if(Bukkit.getOnlineMode()||plugin.getConfig().getBoolean("accounts.trusted-proxy",false))return true;
        String bind=Bukkit.getIp();
        boolean localBind="127.0.0.1".equals(bind)||"::1".equals(bind)||"0:0:0:0:0:0:0:1".equals(bind);
        java.net.InetSocketAddress remote=player.getAddress();
        return plugin.getConfig().getBoolean("accounts.allow-loopback-offline",false)&&localBind&&
            remote!=null&&remote.getAddress()!=null&&remote.getAddress().isLoopbackAddress();
    }
    void quit(Player p){send(base(p,"quit"),null);}
    void nativeCall(Player p,JsonObject payload,Consumer<JsonObject> cb){
        JsonObject d=base(p,"native");d.add("payload",payload);
        send(d,res->{
            if(p.isOnline()&&Bukkit.getPlayer(p.getUniqueId())==p)cb.accept(res);
        });
    }
    void ask(Player p,String op,String arg,Consumer<JsonObject> cb){
        if(!ready){EchoMusic.tell(p,"听歌服务尚未就绪，请稍后重试");return;}
        JsonObject d=base(p,op);
        d.addProperty(op.equals("search")?"q":"id",arg);
        send(d,res->{
            if(!p.isOnline()||Bukkit.getPlayer(p.getUniqueId())!=p)return;
            if(res.has("error"))EchoMusic.tell(p,res.get("error").getAsString());
            else if(cb!=null)cb.accept(res);
            else if(res.has("message"))EchoMusic.tell(p,res.get("message").getAsString());
        });
    }
    public void close(){
        closed=true;ready=false;pending.clear();io.shutdownNow();
        Process p=process;
        if(p!=null)p.destroy();
    }
}
