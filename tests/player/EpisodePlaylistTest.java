package com.personal.rozplaytv;

import org.json.JSONArray;
import org.json.JSONObject;

public final class EpisodePlaylistTest {
    public static void main(String[] args)throws Exception{
        String html="<div class=content><div><div class=postMeta><h2>Fixture series</h2></div>"
            +"<div class=cseason id=cseason_2><div><div class=dlbox-color>720p</div><div class=eSbox>"
            +link(2,1,720)+"</div></div></div>"
            +"<div class=cseason id=cseason_1><div><div class=dlbox-color>1080p</div><div class=eSbox>"
            +link(1,10,1080)+"</div></div><div><div class=dlbox-color>720p</div><div class=eSbox>"
            +link(1,10,720)+link(1,2,720)+"</div></div></div></div><div>sidebar</div></div>";
        JSONArray sources=SiteParser.parse(html,SitePolicy.ORIGIN+"/post/series/42/fixture/").getJSONArray("sources");
        check(sources.length()==4,"Fixture exposes four site sources");
        EpisodePlaylist playlist=new EpisodePlaylist();
        JSONObject first=null,match=null,last=null;
        for(int i=0;i<sources.length();i++){
            JSONObject source=sources.getJSONObject(i);
            playlist.add(source);
            String url=source.getString("url");
            if(url.endsWith("/1/2/?h=720"))first=source;
            if(url.endsWith("/1/10/?h=720"))match=source;
            if(url.endsWith("/2/1/?h=720"))last=source;
        }
        check(first!=null&&match!=null&&last!=null,"Season and episode metadata survived parsing");
        check(playlist.neighbor(first,false)==null,"No previous episode at the beginning");
        check(playlist.neighbor(first,true)==match,"Numeric order and matching quality");
        check(playlist.neighbor(match,true)==last,"Next crosses into the next available season");
        check(playlist.neighbor(last,false)==match,"Previous crosses back to the previous season");
        check(playlist.neighbor(last,true)==null,"No next episode at the end");
        JSONObject invalid=new JSONObject(match.toString()).put("url","https://other.invalid/stream/1/11/");
        playlist.add(invalid);
        check(!playlist.contains(invalid)&&playlist.neighbor(match,true)==last,"Invalid player URL stays outside the sequence");
        JSONObject film=new JSONObject(match.toString()).put("season","").put("episode","");
        playlist.add(film);
        check(!playlist.contains(film),"Film sources stay outside episode navigation");
        check(PlayerPresentation.episodeSubtitle(last).contains("فصل 2 · قسمت 1"),"Player header displays the new episode");
        System.out.println("Episode navigation: 10 checks passed");
    }

    private static String link(int season,int episode,int quality){
        return "<div onclick=\"tmpURL='/stream/42/"+season+"/"+episode+"/?h="+quality+"';\">قسمت "+episode+"</div>";
    }

    private static void check(boolean value,String label){
        if(!value)throw new AssertionError(label);
    }
}
