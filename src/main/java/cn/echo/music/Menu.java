package cn.echo.music;

import java.util.*;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import static cn.echo.music.Labels.t;

/** Vanilla inventory adapter. No resource pack or client font required. */
final class Menu implements Listener {
    private final EchoMusic server;
    Menu(EchoMusic server){this.server=server;}
    private static final class View implements InventoryHolder{
        final Inventory inv;
        final Map<Integer,Runnable> commands=new HashMap<>();
        final Player owner;
        boolean submitted;
        View(Player p,String title){owner=p;inv=Bukkit.createInventory(this,54,title);}
        public Inventory getInventory(){return inv;}
        void add(int slot,Material item,String title,String note,Runnable action){
            ItemStack stack=new ItemStack(item);
            ItemMeta meta=stack.getItemMeta();meta.setDisplayName(ChatColor.WHITE+title);
            if(!note.isEmpty())meta.setLore(Collections.singletonList(ChatColor.GRAY+note));
            stack.setItemMeta(meta);inv.setItem(slot,stack);commands.put(slot,action);
        }
        void command(int slot,Material item,String key,String op){
            add(slot,item,t(owner,key),"/music "+op,()->owner.performCommand("music "+op));
        }
        void show(){owner.openInventory(inv);}
    }
    @EventHandler public void click(InventoryClickEvent event){
        InventoryHolder holder=event.getInventory().getHolder();
        if(!(holder instanceof View))return;
        event.setCancelled(true);
        View view=(View)holder;
        Runnable run=view.commands.get(event.getRawSlot());
        if(run==null||view.submitted||!event.getWhoClicked().equals(view.owner))return;
        view.submitted=true;
        Bukkit.getScheduler().runTask(server,()->{
            Player p=view.owner;
            if(p.isOnline()&&p.hasPermission("echomusic.use")&&view.inv.getViewers().contains(p)){
                p.closeInventory();run.run();
            }
        });
    }
    @EventHandler public void drag(InventoryDragEvent e){if(e.getInventory().getHolder() instanceof View)e.setCancelled(true);}
    void closeAll(){
        for(Player p:Bukkit.getOnlinePlayers())if(p.getOpenInventory().getTopInventory().getHolder() instanceof View)p.closeInventory();
    }
    void home(Player player){
        View v=new View(player,"EchoMusic");
        Track song=server.current;
        v.add(10,Material.JUKEBOX,song==null?t(player,"empty"):song.name,
            song==null?t(player,"listen"):song.artist+"  "+Track.time(server.elapsed())+" / "+Track.time(song.ms),()->server.openPlayer(player,false));
        v.command(4,Material.COMPASS,"search","search");
        v.add(7,Material.BOOK,t(player,"queue")+"  "+server.queue.size(),"",()->list(player,server.queue,true));
        v.command(21,Material.CLOCK,server.paused?"resume":"pause","pause");
        v.command(23,Material.ARROW,"next","skip");
        v.command(25,Material.WRITABLE_BOOK,"toggle","lyrics");
        v.command(37,Material.NAME_TAG,"login","login");
        v.command(40,Material.MUSIC_DISC_CAT,"listen","listen");
        v.command(43,Material.PAPER,"help","help");
        v.add(49,Material.BARRIER,t(player,"close"),"",()->{});
        v.show();
    }
    void list(Player p,List<Track> tracks,boolean waiting){
        View v=new View(p,t(p,waiting?"queue":"search"));
        for(int i=0;i<Math.min(21,tracks.size());i++){
            Track row=tracks.get(i);
            String op=waiting?"remove":"add";
            v.add(10+i%7+i/7*9,Material.MUSIC_DISC_CAT,(i+1)+". "+row.name,
                row.artist+"  "+Track.time(row.ms)+"  "+row.by+"  "+t(p,op),()->server.bridge.ask(p,op,row.id,null));
        }
        v.command(46,Material.ARROW,"back","");
        v.command(49,Material.COMPASS,"search","search");
        v.command(52,Material.JUKEBOX,"listen","listen");
        v.show();
    }
}
