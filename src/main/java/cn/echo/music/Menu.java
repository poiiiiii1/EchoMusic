package cn.echo.music;

import java.util.*;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;

final class Menu implements Listener {
    private final EchoMusic plugin;
    private final Set<UUID> viewing=new HashSet<>();
    Menu(EchoMusic plugin){this.plugin=plugin;}
    @EventHandler public void quit(PlayerQuitEvent e){viewing.remove(e.getPlayer().getUniqueId());}
    @EventHandler public void close(InventoryCloseEvent e){
        if(e.getInventory().getHolder() instanceof Screen)viewing.remove(e.getPlayer().getUniqueId());
    }
    void closeAll(){
        for(UUID id:new HashSet<>(viewing)){
            Player p=Bukkit.getPlayer(id);if(p!=null)p.closeInventory();
        }
    }
    @EventHandler public void click(InventoryClickEvent e){
        InventoryHolder holder=e.getInventory().getHolder();
        if(!(holder instanceof Screen))return;
        e.setCancelled(true);
        Screen s=(Screen)holder;
        int slot=e.getRawSlot();
        if(slot<0||slot>=54||s.actions[slot]==null||s.clicked||!s.player.equals(e.getWhoClicked()))return;
        s.clicked=true;
        Bukkit.getScheduler().runTask(plugin,()->{
            if(s.player.isOnline()&&s.inv.getViewers().contains(s.player)&&s.player.hasPermission("echomusic.use")){
                s.player.closeInventory();
                s.actions[slot].run();
            }
        });
    }
    @EventHandler public void drag(InventoryDragEvent e){if(e.getInventory().getHolder() instanceof Screen)e.setCancelled(true);}

    private final class Screen implements InventoryHolder {
        final Player player;
        final Inventory inv;
        final Runnable[] actions=new Runnable[54];
        boolean clicked;
        Screen(Player p,String title){
            player=p;
            inv=Bukkit.createInventory(this,54,title);
        }
        @Override public Inventory getInventory(){return inv;}
        void put(int slot,Material material,String name,List<String> lore,Runnable action){
            ItemStack stack=new ItemStack(material);
            ItemMeta meta=stack.getItemMeta();
            meta.setDisplayName(name);meta.setLore(lore);meta.addItemFlags(ItemFlag.values());
            stack.setItemMeta(meta);inv.setItem(slot,stack);actions[slot]=action;
        }
        void button(int slot,Material material,String name,String detail,Runnable action){
            put(slot,material,name,Collections.singletonList("§7"+detail),action);
        }
        void show(){
            player.openInventory(inv);viewing.add(player.getUniqueId());
        }
    }
    void home(Player p){
        Screen s=new Screen(p,"§5♫ 回声  §8·  网易云音乐");
        Track now=plugin.current;
        String title=now==null?"§f等待点歌":"§f"+now.name+now.label();
        String detail=now==null?"搜索一首歌，开始一起听":now.artist+" · "+Track.time(plugin.elapsed())+" / "+Track.time(now.ms)+" · "+now.by;
        s.button(10,Material.JUKEBOX,title,detail,()->plugin.link(p,false));
        s.button(4,Material.COMPASS,"§b搜索点歌","点击后在聊天栏输入歌名或歌手",()->plugin.prompt(p));
        s.button(7,Material.BOOK,"§d待播队列 §f"+plugin.queue.size(),"查看歌曲或撤回自己的点歌",()->list(p,plugin.queue,true));
        s.button(24,Material.MUSIC_DISC_CAT,"§f▶ 一起听","使用回声 Fabric 模组同步收听",()->plugin.link(p,false));
        s.button(28,Material.NAME_TAG,"§d扫码登录","在回声 Fabric 模组中扫码并管理登录",()->plugin.link(p,true));
        s.button(31,Material.WRITABLE_BOOK,"§b滚动歌词 §7· "+plugin.mode(p),"切换显示，/music lyrics mini 可精简显示",()->plugin.changeMode(p,""));
        s.button(34,Material.SPECTRAL_ARROW,"§f下一首","点歌人直接切歌，其他玩家投票",()->plugin.act(p,"skip"));
        s.button(46,Material.CLOCK,plugin.paused?"§a继续播放":"§e暂停播放","控制全服播放进度，仅点歌人或管理员",()->plugin.act(p,"pause"));
        s.button(49,Material.PAPER,"§f命令帮助","查看点歌与听歌指令",()->p.performCommand("music help"));
        s.button(52,Material.BARRIER,"§c关闭","收听不中断",()->{});
        s.show();
    }
    void list(Player p,List<Track> tracks,boolean waiting){
        Screen s=new Screen(p,waiting?"§5♫ 待播队列":"§5♫ 搜索结果  §8·  点击点播");
        for(int i=0;i<Math.min(21,tracks.size());i++){
            Track t=tracks.get(i);
            List<String> lore=new ArrayList<>(Arrays.asList("§7"+t.artist,"§8ID "+t.id+"   §7"+Track.time(t.ms)));
            if(waiting)lore.add("§b点歌人 §f"+t.by);
            lore.add("");lore.add(waiting?"§e点击撤回自己点的歌曲":"§a点击加入共享队列");
            s.put(10+i%7+(i/7)*9,Material.MUSIC_DISC_CAT,"§f"+(i+1)+". "+t.name+t.label(),lore,
                ()->plugin.bridge.ask(p,waiting?"remove":"add",t.id,null));
        }
        if(tracks.isEmpty())s.put(22,Material.PAPER,"§7暂无待播歌曲",Arrays.asList("§f点击搜索歌曲"),()->plugin.prompt(p));
        s.button(46,Material.ARROW,"§f返回","回声主页",()->home(p));
        s.button(49,Material.COMPASS,"§b搜索","按歌名或歌手搜索",()->plugin.prompt(p));
        s.button(52,Material.JUKEBOX,"§d一起听","打开收听页",()->plugin.link(p,false));
        s.show();
    }
}
