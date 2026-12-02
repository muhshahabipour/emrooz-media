package com.personal.rozplaytv;

import org.json.*;
import java.io.*;
import java.net.URLEncoder;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Forms and private media addresses remain process-local; the UI gets opaque refs. */
public final class SiteRepository {
    public static final class LoginRequired extends IOException{private static final long serialVersionUID=1L;LoginRequired(){super("برای دریافت اطلاعات حساب وارد شو.");}}
    private final SiteTransport transport;
    private final Map<String,JSONObject> forms=new ConcurrentHashMap<>();
    private final Map<String,Source> sources=new ConcurrentHashMap<>();
    private static final class Source {
        final JSONObject data;
        final EpisodePlaylist playlist;
        final String pageUrl;
        Source(JSONObject data,EpisodePlaylist playlist,String pageUrl){
            this.data=data;this.playlist=playlist;this.pageUrl=pageUrl;
        }
    }
    private final Map<String,SiteTransport.Upload> uploads=new ConcurrentHashMap<>();
    public SiteRepository(SiteTransport transport){this.transport=transport;}
    public JSONObject page(String url)throws Exception{return consume(transport.get(SitePolicy.siteUrl(url)));}
    public JSONObject search(String query)throws Exception{
        if(query==null||query.trim().isEmpty())throw new IOException("عبارت جستجو را بنویس.");
        if(query.length()>500)throw new IOException("عبارت جستجو طولانی است.");
        return page("/search/?s="+URLEncoder.encode(query.trim(),"UTF-8"));
    }
    public JSONObject toggle(String id,String state,String page)throws Exception{
        if(!SitePolicy.numericId(id)||!SitePolicy.watchState(state))throw new IOException("عملیات لیست معتبر نیست.");
        SiteTransport.Response result=transport.get("/json/userWatchlist/"+id+"/"+state+"/");
        ensureStatus(result);if(result.url.contains("/user/login")||result.body.contains("name=\"username\""))throw new LoginRequired();
        return page(page);
    }
    public JSONObject vote(String id,String action,String page)throws Exception{
        if(!SitePolicy.numericId(id)||!SitePolicy.vote(action))throw new IOException("رأی معتبر نیست.");
        SiteTransport.Response result=transport.get("/json/commentsLike/"+id+"/"+action+"/");
        ensureStatus(result);String reply=result.body.trim();
        if("9".equals(reply))throw new IOException("این مورد در سایت پیدا نشد.");
        if("8".equals(reply))throw new IOException("امکان رأی‌دادن به نظر خودت وجود ندارد.");
        if("7".equals(reply))throw new IOException("برای رأی‌دادن اشتراک فعال لازم است.");
        if(result.url.contains("/user/login"))throw new LoginRequired();
        return page(page);
    }
    public JSONObject submit(String formId,JSONObject supplied)throws Exception{
        JSONObject spec=forms.get(formId);if(spec==null)throw new IOException("فرم منقضی شده؛ صفحه را تازه کن.");
        Map<String,String> values=new LinkedHashMap<>();Map<String,SiteTransport.Upload> files=new LinkedHashMap<>();
        JSONObject hidden=spec.optJSONObject("hidden");if(hidden!=null)for(Iterator<String> it=hidden.keys();it.hasNext();){String k=it.next();values.put(k,hidden.optString(k));}
        JSONArray fields=spec.optJSONArray("fields");if(fields!=null)for(int i=0;i<fields.length();i++){
            JSONObject f=fields.getJSONObject(i);String name=f.optString("name"),type=f.optString("type");
            if(name.isEmpty()||!supplied.has(name))continue;
            String value=supplied.optString(name);if(value.length()>100000)throw new IOException("متن واردشده طولانی است.");
            if("file".equals(type)){
                SiteTransport.Upload file=uploads.get(value);if(file==null)throw new IOException("فایل انتخابی در دسترس نیست.");files.put(name,file);
            }else values.put(name,value);
        }
        String method="get".equalsIgnoreCase(spec.optString("method"))?"GET":"POST";
        try{
            SiteTransport.Response response=transport.request(method,SitePolicy.siteUrl(spec.getString("action")),values,files,spec.optString("enctype").contains("multipart"));
            return consume(response);
        }finally{
            for(SiteTransport.Upload f:files.values())if(f.file.exists())f.file.delete();
            for(Iterator<String> it=supplied.keys();it.hasNext();){String k=it.next();uploads.remove(supplied.optString(k));}
        }
    }
    public JSONObject source(String ref)throws IOException{
        return findSource(ref).data;
    }
    EpisodePlaylist.Playback episodePlayback(String ref)throws IOException{
        Source source=findSource(ref);
        if(!source.playlist.contains(source.data))return null;
        return new EpisodePlaylist.Playback(source.playlist,source.data,source.pageUrl);
    }
    private Source findSource(String ref)throws IOException{
        Source source=sources.get(ref);
        if(source==null)throw new IOException("نسخهٔ انتخابی منقضی شده؛ جزئیات اثر را دوباره باز کن.");
        return source;
    }
    public boolean fileField(String formId,String name){
        JSONObject form=forms.get(formId);if(form==null)return false;JSONArray fields=form.optJSONArray("fields");
        if(fields!=null)for(int i=0;i<fields.length();i++){JSONObject f=fields.optJSONObject(i);if(f!=null&&name.equals(f.optString("name"))&&"file".equals(f.optString("type")))return true;}return false;
    }
    public String registerFile(SiteTransport.Upload upload){String ref="file:"+UUID.randomUUID();uploads.put(ref,upload);return ref;}
    public void clear(){forms.clear();sources.clear();for(SiteTransport.Upload file:uploads.values())file.file.delete();uploads.clear();}
    private JSONObject consume(SiteTransport.Response response)throws Exception{
        ensureStatus(response);
        JSONObject data=SiteParser.parse(response.body,response.url);
        if(data.optBoolean("requiresLogin"))throw new LoginRequired();
        if(forms.size()>256)forms.clear();if(sources.size()>4096)sources.clear();
        JSONArray f=data.optJSONArray("forms");if(f!=null)for(int i=0;i<f.length();i++){
            JSONObject form=f.getJSONObject(i);String ref=UUID.randomUUID().toString();
            forms.put(ref,new JSONObject(form.toString()));form.put("id",ref);form.remove("hidden");
        }
        EpisodePlaylist episodes=new EpisodePlaylist();
        JSONObject detail=data.optJSONObject("detail");
        boolean series=detail!=null&&"series".equals(detail.optString("kind"));
        JSONArray s=data.optJSONArray("sources");if(s!=null)for(int i=0;i<s.length();i++){
            JSONObject source=s.getJSONObject(i);if(detail!=null)source.put("title",detail.optString("title"));String ref=UUID.randomUUID().toString();
            JSONObject nativeSource=new JSONObject(source.toString());
            if(series)episodes.add(nativeSource);
            sources.put(ref,new Source(nativeSource,episodes,response.url));source.remove("url");source.put("ref",ref);
        }
        return data;
    }
    private static void ensureStatus(SiteTransport.Response r)throws IOException{
        if(r.status<200||r.status>=300)throw new IOException("سرور سایت پاسخ "+r.status+" داد. دوباره تلاش کن.");
    }
}
