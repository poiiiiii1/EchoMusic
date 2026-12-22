package cn.echo.music;
import com.google.gson.JsonObject;
import java.util.*;

final class Track {
    final String id,name,artist,by;
    final int ms,fee;
    Track(JsonObject d){
        id=d.get("id").getAsString();name=d.get("name").getAsString();artist=d.get("artist").getAsString();
        ms=d.get("ms").getAsInt();fee=d.get("fee").getAsInt();by=d.has("by")?d.get("by").getAsString():"";
    }
    String label(){return fee==1?" §6会员":fee==4?" §6付费":"";}
    static String time(long ms){return String.format(Locale.ROOT,"%d:%02d",ms/60000,ms/1000%60);}
    static String clip(String v,int len){
        return v.codePointCount(0,v.length())<=len?v:v.substring(0,v.offsetByCodePoints(0,len))+"…";
    }
}
