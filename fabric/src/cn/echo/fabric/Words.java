package cn.echo.fabric;

import java.awt.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

final class Words {
    private static final Map<String,String[]> labels=new HashMap<>();
    static final int ICON_STEPS=16;
    private static final Map<String,IconShape> icons=new HashMap<>();
    static {
        try(BufferedReader reader=open("ui.txt");BufferedReader svg=open("icons.svg")){
            for(String line;(line=reader.readLine())!=null;){
                String[] item=line.split("\\|");
                if(item.length==3)labels.put(item[0],item);
            }
            Pattern path=Pattern.compile("id=\"(\\w+)\" d=\"([^\"]+)\" data-highlight=\"([^\"]+)\"");
            for(String line;(line=svg.readLine())!=null;){
                Matcher match=path.matcher(line);
                if(match.find())icons.put(match.group(1),new IconShape(match.group(2),match.group(3)));
                else if(line.contains("<path "))throw new IllegalArgumentException("Missing icon state: "+line);
            }
        }catch(IOException e){throw new ExceptionInInitializerError(e);}
    }
    private static BufferedReader open(String name){
        return new BufferedReader(new InputStreamReader(Words.class.getResourceAsStream("/echo/"+name),StandardCharsets.UTF_8));
    }
    static String get(String key,int language){
        String[] row=labels.get(key);return row==null?key:row[language+1];
    }
    static String translate(String message){
        if(message==null)return "";
        for(String[] pair:labels.values())if(pair[1].equals(message))return pair[2];
        for(String key:new String[]{"retry","long","queued","requested","vote","unsupported"}){
            String[] pair=labels.get(key);
            String template=pair[1];
            int i=template.indexOf("{0}");
            if(!message.startsWith(template.substring(0,i)))continue;
            String pattern=Pattern.quote(template).replace("{0}","\\E(.+)\\Q").replace("{1}","\\E([0-9]+)\\Q");
            Matcher match=Pattern.compile(pattern).matcher(message);
            if(match.matches())return pair[2].replace("{0}",match.group(1)).replace("{1}",match.groupCount()>1?match.group(2):"");
        }
        return message;
    }
    static void icon(Graphics2D g,String key,int x,int y,int size,Color ink){
        icon(g,key,x,y,size,ink,0);
    }
    static void icon(Graphics2D g,String key,int x,int y,int size,Color ink,int step){
        IconShape shape=icons.get(key);
        shape.draw(g,shape,x,y,size,ink,0,step);
    }
    static void transition(Graphics2D g,String from,String to,int x,int y,int size,Color ink,int step){
        transition(g,from,to,x,y,size,ink,step,0);
    }
    static void transition(Graphics2D g,String from,String to,int x,int y,int size,Color ink,int step,int highlight){
        icons.get(from).draw(g,icons.get(to),x,y,size,ink,step,highlight);
    }
}
