package cn.echo.fabric;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

final class Library {
    static final int PAGE_SIZE=20;
    private static final Gson GSON=new Gson();
    static final class Playlist {
        String id,name,owner,cover;
        int count;boolean station,subscribed;
    }
    static final class Page<T> {
        List<T> rows=Collections.emptyList();
        int offset,request;
        boolean loaded,more;
        String error="";
        void reset(){
            rows=Collections.emptyList();offset=request=0;loaded=more=false;error="";
        }
        void accept(JsonObject reply,T[] data){
            offset=reply.get("offset").getAsInt();more=reply.get("more").getAsBoolean();
            rows=data==null?Collections.emptyList():Arrays.asList(data);
            loaded=true;
        }
    }
    final Page<Playlist> mine=new Page<>(), search=new Page<>(), recommended=new Page<>();
    final Page<PlayerModel.Song> tracks=new Page<>();
    static final String[] FEEDS={"picks","ranks","daily","fm","liked","recent","radio","subscriptions"};
    static final String[] LABELS={"精选歌单","排行榜","每日推荐","私人 FM","我喜欢","听歌记录","热门播客","订阅播客"};
    int feed;
    boolean extended;
    final Page<Playlist> collections=new Page<>();
    final Page<PlayerModel.Song> selections=new Page<>();
    boolean lists(){return feed<2||feed>=6;}
    Page<?> channel(){return lists()?collections:selections;}
    Playlist selected;
    String from="search",keywords="";
    boolean available,searchPlaylists;
    void clear(){
        collections.reset();selections.reset();mine.reset();search.reset();tracks.reset();recommended.reset();selected=null;keywords="";
    }
    boolean response(String op,int seq,JsonObject reply){
        switch(op){
            case "library": finish(mine,seq,reply,"playlists",Playlist[].class);return true;
            case "playlistSearch": finish(search,seq,reply,"playlists",Playlist[].class);return true;
            case "recommend": finish(recommended,seq,reply,"playlists",Playlist[].class);return true;
            case "explore":
                if(lists())finish(collections,seq,reply,"playlists",Playlist[].class);
                else finish(selections,seq,reply,"songs",PlayerModel.Song[].class);
                return true;
            case "radioTracks":
            case "playlistTracks": finish(tracks,seq,reply,"songs",PlayerModel.Song[].class);return true;
            default:return false;
        }
    }
    private <T> void finish(Page<T> page,int seq,JsonObject reply,String key,Class<T[]> type){
        if(page.request!=seq||seq<=0)return;
        page.request=0;
        if(reply.has("error"))page.error=reply.get("error").getAsString();
        else page.accept(reply,GSON.fromJson(reply.get(key),type));
    }
}
