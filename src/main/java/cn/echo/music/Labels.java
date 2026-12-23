package cn.echo.music;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

final class Labels {
    private static final Map<String,String[]> words=new HashMap<>();
    static {
        try(BufferedReader reader=new BufferedReader(new InputStreamReader(Labels.class.getResourceAsStream("/ui.txt"),StandardCharsets.UTF_8))){
            for(String row;(row=reader.readLine())!=null;){
                String[] item=row.split("\\|");
                if(item.length==3)words.put(item[0],item);
            }
        }catch(IOException ex){throw new ExceptionInInitializerError(ex);}
    }
    static String t(CommandSender p,String key){
        boolean en=p instanceof Player&&!((Player)p).getLocale().toLowerCase(Locale.ROOT).startsWith("zh");
        return words.get(key)[en?2:1];
    }
}
