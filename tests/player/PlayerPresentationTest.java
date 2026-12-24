package com.personal.rozplaytv;
import org.json.JSONObject;
public final class PlayerPresentationTest {
    private static int checks;
    private static void check(boolean value,String label){checks++;if(!value)throw new AssertionError(label);}
    public static void main(String[] args)throws Exception{
        JSONObject episode=new JSONObject().put("title","Nocturne (2026) سریال").put("label","قسمت ۰۱").put("quality","WEBRip 1080p زبان اصلی 1:02:26 1000 MB Master").put("language","زبان اصلی");
        check(PlayerPresentation.title(episode).equals("Nocturne (2026)"),"Player heading retains title without catalog type suffix");
        check(PlayerPresentation.subtitle(episode).equals("قسمت ۰۱ · WEBRip 1080p · زبان اصلی"),"Player shows selected episode, quality and language instead of episode alone");
        JSONObject movie=new JSONObject().put("title","Example").put("label","پخش آنلاین").put("quality","WEB-DL 720p زبان اصلی 01:40:20 700 MB Encoder").put("language","زبان اصلی");
        check(PlayerPresentation.subtitle(movie).equals("WEB-DL 720p · زبان اصلی"),"Film subtitle keeps quality without redundant play label or file metadata");
        check(PlayerPresentation.title(new JSONObject().put("title","").put("label","Own label")).equals("Own label"),"Empty title falls back to actual label");
        check(PlayerPresentation.title(new JSONObject().put("title","داستان فیلم")).equals("داستان فیلم"),"Real Persian title ending with film is not truncated");
        check(PlayerPresentation.title(new JSONObject().put("label","Own label")).equals("Own label"),"Missing title uses actual source label");
        check(PlayerPresentation.subtitle(new JSONObject().put("label","قسمت ۲۱ و ۲۲")).equals("قسمت ۲۱ و ۲۲"),"Combined episode stays exact without invented quality");
        System.out.println("Player presentation: "+checks+" checks passed");
    }
}
