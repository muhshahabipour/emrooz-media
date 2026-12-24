import com.personal.rozplaytv.*;
import org.json.*;
import java.net.*;
import java.io.*;
import java.util.*;

public class IntegrationTest {
    static int checks;
    static final String O=SitePolicy.ORIGIN;
    static final Map<String,Deque<Reply>> routes=new HashMap<>();
    static final List<Fake> calls=new ArrayList<>();
    static class Reply {int code;String body,location,type="text/html";Reply(int c,String b,String l){code=c;body=b;location=l;if(c==206)type="video/mp4";}}
    static class Fake extends HttpURLConnection {
        Reply reply;Map<String,String> headers=new HashMap<>();ByteArrayOutputStream sent=new ByteArrayOutputStream();
        Fake(URL u){super(u);Deque<Reply> queue=routes.get(u.toString());if(queue==null||queue.isEmpty())throw new AssertionError("Unexpected fixture request");reply=queue.remove();calls.add(this);}
        public void disconnect(){} public boolean usingProxy(){return false;}public void connect(){}
        public void setRequestProperty(String k,String v){headers.put(k,v);}
        public OutputStream getOutputStream(){return sent;}
        public int getResponseCode(){return reply.code;}
        public String getContentType(){return reply.type;}
        public String getHeaderField(String k){return "Location".equals(k)?reply.location:null;}
        public Map<String,List<String>> getHeaderFields(){return Collections.singletonMap("Set-Cookie",Arrays.asList("fixture=updated; Secure"));}
        public InputStream getInputStream(){return new ByteArrayInputStream(reply.body.getBytes(java.nio.charset.StandardCharsets.UTF_8));}
        public InputStream getErrorStream(){return getInputStream();}
    }
    static void route(String path,int code,String body,String location){routes.computeIfAbsent(path.startsWith("https:")?path:O+path,k->new ArrayDeque<>()).add(new Reply(code,body,location));}
    static void check(boolean yes,String label){checks++;if(!yes)throw new AssertionError(label);}
    static void expect(Class<?> type,RunnableEx action,String label)throws Exception{try{action.run();throw new AssertionError(label);}catch(Exception e){check(type.isInstance(e),label);}}
    interface RunnableEx{void run()throws Exception;}
    public static void main(String[]args)throws Exception{
        URL.setURLStreamHandlerFactory(protocol->"https".equals(protocol)?new URLStreamHandler(){protected URLConnection openConnection(URL u){return new Fake(u);}}:null);
        List<String> scope=new ArrayList<>();List<String> saved=new ArrayList<>();
        SiteTransport transport=new SiteTransport(new SiteTransport.Cookies(){public String get(String u){scope.add(u);return u.startsWith(O+"/")?"site=fixture":"cdn=fixture";}public void set(String u,String v){saved.add(u);}},"fixture-agent");
        route("/start/",302,"","/final/");route("/final/",200,"ok",null);
        transport.get("/start/");check(scope.equals(Arrays.asList(O+"/start/",O+"/final/")),"Cookie looked up per redirect destination");check(saved.size()==2,"Set cookie response origin tracked");
        route("/external/",302,"","https://payments.example/checkout/");int before=calls.size();
        expect(SiteTransport.ExternalRedirect.class,()->transport.get("/external/"),"External official redirect handed off");check(calls.size()==before+1,"No external cookie or request forwarding");
        route("/post/",307,"","/keep/");route("/keep/",200,"ok",null);
        Map<String,String> values=new LinkedHashMap<>();values.put("content","a&ب");
        transport.request("POST","/post/",values,Collections.emptyMap(),false);Fake first=calls.get(calls.size()-2),last=calls.get(calls.size()-1);
        check("POST".equals(last.getRequestMethod())&&Arrays.equals(first.sent.toByteArray(),last.sent.toByteArray()),"307 preserves form body");check(last.sent.toString("UTF-8").contains("%26"),"Form encoded safely");
        route("/redirect-post/",302,"","/after-post/");route("/after-post/",200,"ok",null);transport.request("POST","/redirect-post/",values,Collections.emptyMap(),false);
        last=calls.get(calls.size()-1);check("GET".equals(last.getRequestMethod())&&last.sent.size()==0,"302 drops body on GET");
        String film="<title>Fixture</title><div class=content><div><div class=postMeta><h2>Fixture film</h2><button class='watchlist btn-warning' value=42 value2=favorite></button></div><div onclick=\"tmpURL = '/stream/11/42/?h=720';window.open(tmpURL)\">پخش آنلاین</div><form action='/user/email/' method=post><input type=hidden name=token value=fixture-only><input name=email><button name=op value=save>Save</button></form></div><div>sidebar</div></div>";
        SiteRepository repo=new SiteRepository(transport);route("/post/film/42/fixture/",200,film,null);JSONObject data=repo.page("/post/film/42/fixture/");
        JSONObject form=data.getJSONArray("forms").getJSONObject(0),source=data.getJSONArray("sources").getJSONObject(0);
        check(!form.has("hidden")&&!source.has("url"),"Hidden fields and media URL removed from bridge");check(!form.getString("id").isEmpty()&&!source.getString("ref").isEmpty(),"Opaque refs assigned");
        check(repo.source(source.getString("ref")).getString("url").contains("/stream/"),"Source retained only in process registry");
        route("/user/email/",200,"<div class=content><div><div class=alert>Saved by fixture server</div></div></div>",null);
        repo.submit(form.getString("id"),new JSONObject().put("email","test@example.invalid").put("evil","ignored"));last=calls.get(calls.size()-1);String body=last.sent.toString("UTF-8");
        check(body.contains("token=fixture-only")&&body.contains("email=test%40example.invalid")&&!body.contains("evil"),"Server hidden fields retained; unknown supplied fields dropped");
        route("/json/userWatchlist/42/favorite/",200,"1",null);route("/post/film/42/fixture/",200,film.replace("btn-warning",""),null);
        data=repo.toggle("42","favorite","/post/film/42/fixture/");check(!data.getJSONObject("detail").getJSONObject("watch").getBoolean("favorite"),"Mutation state comes from refetched page");
        before=calls.size();expect(IOException.class,()->repo.toggle("../42","favorite","/"),"Invalid mutation rejected");check(calls.size()==before,"Invalid mutation never reaches network");
        route("/user/panel/",200,"<form action='/user/login/'><input name=username><input name=password type=password></form>",null);
        expect(SiteRepository.LoginRequired.class,()->repo.page("/user/panel/"),"Expired session becomes auth required");
        route("/json/commentsLike/42/plike/",200,"7",null);
        expect(IOException.class,()->repo.vote("42","plike","/"),"VIP vote error stays visible without refetch");
        route("/json/commentsLike/42/plike/",200,"8",null);
        expect(IOException.class,()->repo.vote("42","plike","/"),"Self vote error stays visible without refetch");
        repo.clear();expect(IOException.class,()->repo.source(source.getString("ref")),"Session clear invalidates media refs");
        route("https://cdn.example/file.mp4",302,"","https://media.example/file.mp4");route("https://media.example/file.mp4",206,"x",null);
        transport.downloadTarget("https://cdn.example/file.mp4");last=calls.get(calls.size()-1);check(last.headers.get("Cookie").equals("cdn=fixture")&&last.headers.get("Range").equals("bytes=0-0"),"CDN scoped cookies and bounded download probe");
        route("https://cdn.example/login",200,"login",null);expect(IOException.class,()->transport.downloadTarget("https://cdn.example/login"),"HTML download rejected");
        route("https://cdn.example/full.mp4",302,"","https://media.example/full.mp4");
        route("https://media.example/full.mp4",200,"fixture media",null);routes.get("https://media.example/full.mp4").getLast().type="video/mp4";
        int prior=scope.size();ByteArrayOutputStream downloaded=new ByteArrayOutputStream();
        transport.copyDownload("https://cdn.example/full.mp4",downloaded,(bytes,total)->{});
        check(scope.subList(prior,scope.size()).equals(Arrays.asList("https://cdn.example/full.mp4","https://media.example/full.mp4")),"Actual download re-scopes cookies on every redirect");
        check(downloaded.toString("UTF-8").equals("fixture media"),"Actual media bytes streamed to destination");
        route("https://cdn.example/not-media",200,"login",null);
        expect(IOException.class,()->transport.copyDownload("https://cdn.example/not-media",new ByteArrayOutputStream(),(b,t)->{}),"Actual download rejects HTML login");
        route("/json/static/img/shots/sample.jpg",200,"fixture image",null);routes.get(O+"/json/static/img/shots/sample.jpg").getLast().type="image/jpeg";
        check(new String(transport.image(O+"/json/static/img/shots/sample.jpg"),"UTF-8").equals("fixture image"),"Quality sample travels through production image policy and transport");
        route("/session-fixture/",200,"<div class=content><div><div class=postMeta><div class=col-9><h3><a href='/post/film/88/own/'>Own title</a></h3><div>۱۰۵ دقیقه</div><div>کارگردان : Example Director</div></div><div class=text-justify>Own story</div></div></div><aside><a href='/user/logout/'>خروج</a></aside></div>",null);
        JSONObject signed=repo.page("/session-fixture/");check(signed.getString("authState").equals("authenticated"),"Repository retains actual sidebar session state in local UI payload");
        JSONObject own=signed.getJSONArray("cards").getJSONObject(0);check(own.getJSONArray("metadata").length()==2&&own.getString("summary").equals("Own story"),"Actual feed metadata and synopsis survive parser/repository boundary");
        route("/guest-fixture/",200,"<div class=content><div><p>Catalog</p></div><aside><a href='/user/login/'>ورود</a></aside></div>",null);
        check(repo.page("/guest-fixture/").getString("authState").equals("guest"),"Guest catalog response explicitly updates UI session state");
        route("/title-list/",200,"<a href='/post/series/123/real-title/'><img src='/poster.jpg'></a>",null);
        check(repo.page("/title-list/").getJSONArray("cards").getJSONObject(0).getBoolean("titleNeedsLookup"),"Missing title is marked for lookup");
        java.lang.reflect.Method resolve=SiteRepository.class.getDeclaredMethod("resolveTitles",JSONArray.class);resolve.setAccessible(true);
        route("/post/series/123/real-title/",200,"<h2><a href='/post/series/123/real-title/'>Real Title &amp; More (2026)</a></h2>",null);
        int cookieCount=saved.size();
        JSONObject resolved=(JSONObject)resolve.invoke(repo,new JSONArray().put(O+"/post/series/123/real-title/").put(O+"/user/logout/"));
        check(resolved.getJSONObject("titles").getString(O+"/post/series/123/real-title/").equals("Real Title & More (2026)"),"Canonical title resolved from exact post");
        check(saved.size()==cookieCount&&!resolved.getJSONObject("titles").has(O+"/user/logout/"),"Metadata lookup is read-only and rejects unregistered destinations");
        route("/title-list/",200,"<a href='/post/series/123/real-title/'><img src='/poster.jpg'></a>",null);
        check(repo.page("/title-list/").getJSONArray("cards").getJSONObject(0).getString("title").equals("Real Title & More (2026)"),"Canonical title cache reused on subsequent lists");
        System.out.println("Integration: "+checks+" checks passed");
    }
}
