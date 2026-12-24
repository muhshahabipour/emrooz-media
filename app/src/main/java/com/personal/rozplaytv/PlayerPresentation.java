package com.personal.rozplaytv;
import org.json.JSONObject;

/** Labels derived from the selected source, shared by the native player header. */
final class PlayerPresentation {
    static String title(JSONObject source){
        String title=source.optString("title").trim();
        if(title.isEmpty())title=source.optString("label","پخش").trim();
        if(title.isEmpty())title="پخش";
        return title.replaceFirst("(?<=\\))\\s+(?:سریال|فیلم سینمایی|فیلم)$","").trim();
    }
    static String episodeSubtitle(JSONObject source){
        String details=subtitle(source);
        String label=source.optString("label").trim();
        if(label.contains("قسمت")&&details.startsWith(label)){
            details=details.substring(label.length()).replaceFirst("^ · ","");
        }
        String episode="فصل "+source.optString("season")+" · قسمت "+source.optString("episode");
        return details.isEmpty()?episode:episode+" · "+details;
    }

    static String subtitle(JSONObject source){
        String label=source.optString("label").trim(),quality=source.optString("quality").trim(),language=source.optString("language").trim();
        quality=quality.replaceFirst("\\b\\d{1,2}:\\d{2}(?::\\d{2})?\\b.*$","").replaceFirst("\\b\\d+(?:\\.\\d+)?\\s*(?:GiB|MiB|GB|MB)\\b.*$","");
        if(!language.isEmpty())quality=quality.replace(language,"");
        quality=quality.replaceAll("\\s+"," ").trim();
        String result=label.contains("قسمت")?label:"";
        for(String part:new String[]{quality,language})if(!part.isEmpty())result+=(result.isEmpty()?"":" · ")+part;
        return result;
    }
}
