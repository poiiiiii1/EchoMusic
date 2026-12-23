package cn.echo.fabric;

import java.awt.*;
import java.awt.geom.Path2D;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

final class Words {
    private static final Map<String,String[]> labels=new HashMap<>();
    private static final Map<String,Shape> icons=new HashMap<>();
    static {
        try(BufferedReader reader=open("ui.txt");BufferedReader svg=open("icons.svg")){
            for(String line;(line=reader.readLine())!=null;){
                String[] item=line.split("\\|");
                if(item.length==3)labels.put(item[0],item);
            }
            Pattern path=Pattern.compile("id=\"(\\w+)\" d=\"([^\"]+)\"");
            for(String line;(line=svg.readLine())!=null;){
                Matcher match=path.matcher(line);
                if(!match.find())continue;
                Path2D.Float p=new Path2D.Float();
                try(Scanner a=new Scanner(match.group(2).replaceAll("([MLQCZ])"," $1 ")).useLocale(Locale.ROOT)){
                    while(a.hasNext())switch(a.next()){
                        case "M":p.moveTo(a.nextFloat(),a.nextFloat());break;
                        case "L":p.lineTo(a.nextFloat(),a.nextFloat());break;
                        case "Q":p.quadTo(a.nextFloat(),a.nextFloat(),a.nextFloat(),a.nextFloat());break;
                        case "C":p.curveTo(a.nextFloat(),a.nextFloat(),a.nextFloat(),a.nextFloat(),a.nextFloat(),a.nextFloat());break;
                        case "Z":p.closePath();break;
                    }
                }
                icons.put(match.group(1),p);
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
        Graphics2D pen=(Graphics2D)g.create();
        pen.translate(x,y);pen.scale(size/24.,size/24.);
        pen.setStroke(new BasicStroke(1.75f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        pen.setColor(ink);pen.draw(icons.get(key));pen.dispose();
    }
}
