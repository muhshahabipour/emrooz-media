package com.personal.rozplaytv;

import java.util.ArrayList;
import java.util.List;
import java.util.NavigableMap;
import java.util.TreeMap;
import org.json.JSONObject;

/** Routes between episodes using the site's playable sources for one title. */
final class EpisodePlaylist {
    private final NavigableMap<Long,List<JSONObject>> episodes=new TreeMap<>();

    void add(JSONObject source){
        long order=order(source);
        if(order<0||!"stream".equals(source.optString("kind")))return;
        try{SitePolicy.mediaPage(source.optString("url"));}
        catch(IllegalArgumentException unavailable){return;}
        episodes.computeIfAbsent(order,key->new ArrayList<>()).add(source);
    }

    boolean contains(JSONObject source){
        List<JSONObject> sources=episodes.get(order(source));
        return sources!=null&&sources.contains(source);
    }

    JSONObject neighbor(JSONObject source,boolean next){
        if(!contains(source))return null;
        long current=order(source);
        Long target=next?episodes.higherKey(current):episodes.lowerKey(current);
        if(target==null)return null;
        JSONObject best=null;
        int bestScore=-1;
        String language=source.optString("language");
        String quality=source.optString("quality");
        for(JSONObject candidate:episodes.get(target)){
            int score=0;
            if(!language.isEmpty()&&language.equals(candidate.optString("language")))score+=2;
            if(!quality.isEmpty()&&quality.equals(candidate.optString("quality")))score++;
            if(score>bestScore){best=candidate;bestScore=score;}
        }
        return best;
    }

    private static long order(JSONObject source){
        String season=source.optString("season"),episode=source.optString("episode");
        if(!season.matches("[0-9]{1,9}")||!episode.matches("[0-9]{1,9}"))return -1;
        return Long.parseLong(season)*1000000000L+Long.parseLong(episode);
    }

    static final class Playback {
        final String id=java.util.UUID.randomUUID().toString();
        final String pageUrl;
        final EpisodePlaylist playlist;
        JSONObject current;

        Playback(EpisodePlaylist playlist,JSONObject current,String pageUrl){
            this.playlist=playlist;
            this.current=current;
            this.pageUrl=pageUrl;
        }
    }
}
