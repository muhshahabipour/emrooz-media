package com.personal.rozplaytv;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.GZIPInputStream;

/** No logging, global cookie handler or cross-origin credential forwarding. */
public final class SiteTransport {
    public interface Cookies{String get(String url);void set(String url,String value);}
    public static final class Response{
        public String url,body,contentType,disposition; public int status;
    }
    public static final class Upload{
        public final File file;public final String name,mime;
        public Upload(File file,String name,String mime){this.file=file;this.name=name;this.mime=mime;}
    }
    public static final class ExternalRedirect extends IOException{
        private static final long serialVersionUID=1L;
        public final String target;
        ExternalRedirect(String target){super("این مرحله باید در مسیر رسمی سرویس تأیید شود.");this.target=target;}
    }
    private final Cookies cookies;private final String agent;
    public SiteTransport(Cookies cookies,String agent){this.cookies=cookies;this.agent=agent;}
    public Response get(String url)throws IOException{return request("GET",url,new LinkedHashMap<String,String>(),Collections.<String,Upload>emptyMap(),false);}
    public Response request(String method,String destination,Map<String,String> values,Map<String,Upload> uploads,boolean multipart)throws IOException{
        String url=SitePolicy.siteUrl(destination);
        if("GET".equals(method)&&!values.isEmpty())url+=(url.contains("?")?"&":"?")+encode(values);
        byte[] body=null;String boundary="RoozTV"+UUID.randomUUID().toString().replace("-","");
        if(!"GET".equals(method)){
            if(multipart||!uploads.isEmpty())body=multi(values,uploads,boundary);
            else body=encode(values).getBytes(StandardCharsets.UTF_8);
        }
        for(int redirects=0;redirects<7;redirects++){
            HttpURLConnection conn=open(url,method);
            try{
                if(body!=null){
                    conn.setDoOutput(true);
                    conn.setRequestProperty("Content-Type",multipart||!uploads.isEmpty()?"multipart/form-data; boundary="+boundary:"application/x-www-form-urlencoded; charset=UTF-8");
                    conn.setRequestProperty("Origin",SitePolicy.ORIGIN);
                    conn.setFixedLengthStreamingMode(body.length);
                    try(OutputStream out=conn.getOutputStream()){out.write(body);}
                }
                int status=conn.getResponseCode();save(conn,url);
                if(status>=300&&status<=399&&conn.getHeaderField("Location")!=null){
                    String next=URI.create(url).resolve(conn.getHeaderField("Location")).toString();
                    try{url=SitePolicy.siteUrl(next);}catch(IllegalArgumentException e){if(SitePolicy.publicHttps(next))throw new ExternalRedirect(next);throw new IOException("تغییر مسیر ناامن رد شد.");}
                    if(status==303||status==302||status==301){method="GET";body=null;uploads=Collections.emptyMap();}
                    continue;
                }
                Response r=new Response();r.url=url;r.status=status;r.contentType=conn.getContentType();r.disposition=conn.getHeaderField("Content-Disposition");
                InputStream in=status>=400?conn.getErrorStream():conn.getInputStream();
                if(in==null)r.body="";else try(InputStream stream=decoded(in,conn)){r.body=new String(read(stream,8*1024*1024),StandardCharsets.UTF_8);}
                return r;
            }finally{conn.disconnect();}
        }
        throw new IOException("تعداد تغییر مسیر بیش از حد است.");
    }
    /** Metadata-only reads. Never update the session or follow a non-post redirect. */
    Response titlePage(String value)throws IOException{
        String url=SitePolicy.siteUrl(value),identity=postIdentity(url);
        if(identity.isEmpty())throw new IOException("Invalid title path");
        for(int i=0;i<3;i++){
            HttpURLConnection c=open(url,"GET");
            c.setConnectTimeout(5000);c.setReadTimeout(7000);
            try{
                int status=c.getResponseCode();
                if(status>=300&&status<400&&c.getHeaderField("Location")!=null){
                    String next=SitePolicy.siteUrl(URI.create(url).resolve(c.getHeaderField("Location")).toString());
                    if(!identity.equals(postIdentity(next)))throw new IOException("Title redirect rejected");
                    url=next;continue;
                }
                if(status!=200||c.getContentType()==null||!c.getContentType().toLowerCase(Locale.ROOT).contains("html"))throw new IOException("Title unavailable");
                Response r=new Response();r.status=status;r.url=url;
                try(InputStream in=decoded(c.getInputStream(),c)){r.body=new String(read(in,8*1024*1024),StandardCharsets.UTF_8);}
                return r;
            }finally{c.disconnect();}
        }
        throw new IOException("Title redirect limit");
    }
    static String postIdentity(String url){
        try{
            URI u=URI.create(SitePolicy.siteUrl(url));
            java.util.regex.Matcher m=java.util.regex.Pattern.compile("^/post/(?:(film|series)/)?([0-9]{1,12})(?:/[^/]+)?/?$").matcher(u.getPath());
            return u.getRawQuery()==null&&m.matches()?(m.group(1)==null?"post":m.group(1))+":"+m.group(2):"";
        }catch(Exception e){return "";}
    }
    public byte[] image(String value)throws IOException{
        if(!SitePolicy.isImage(value))throw new IOException("تصویر مجاز نیست.");
        String url=SitePolicy.siteUrl(value);
        for(int i=0;i<5;i++){
            HttpURLConnection c=open(url,"GET");
            try{
                int status=c.getResponseCode();save(c,url);
                if(status>=300&&status<400&&c.getHeaderField("Location")!=null){url=SitePolicy.siteUrl(URI.create(url).resolve(c.getHeaderField("Location")).toString());continue;}
                if(status!=200||c.getContentType()==null||!c.getContentType().toLowerCase(Locale.ROOT).startsWith("image/"))throw new IOException("تصویر دریافت نشد.");
                try(InputStream in=decoded(c.getInputStream(),c)){return read(in,5*1024*1024);}
            }finally{c.disconnect();}
        }
        throw new IOException("تصویر دریافت نشد.");
    }
    public Response downloadTarget(String value)throws IOException{
        if(!SitePolicy.publicHttps(value))throw new IOException("نشانی دانلود معتبر نیست.");
        String url=value;
        for(int i=0;i<7;i++){
            HttpURLConnection c=open(url,"GET");c.setRequestProperty("Range","bytes=0-0");
            try{
                int status=c.getResponseCode();save(c,url);
                if(status>=300&&status<400&&c.getHeaderField("Location")!=null){
                    url=URI.create(url).resolve(c.getHeaderField("Location")).toString();if(!SitePolicy.publicHttps(url))throw new IOException("تغییر مسیر دانلود مجاز نیست.");continue;
                }
                if(status!=200&&status!=206)throw new IOException("سرور دانلود پاسخ معتبر نداد.");
                String type=c.getContentType();if(type!=null&&type.toLowerCase(Locale.ROOT).contains("text/html"))throw new IOException("به‌جای فایل، صفحهٔ ورود یا خطا دریافت شد.");
                Response r=new Response();r.url=url;r.status=status;r.contentType=type;r.disposition=c.getHeaderField("Content-Disposition");return r;
            }finally{c.disconnect();}
        }
        throw new IOException("دانلود قابل آماده‌سازی نبود.");
    }
    public interface Progress{void update(long bytes,long total)throws IOException;}
    public void copyDownload(String destination,OutputStream out,Progress progress)throws IOException{
        String url=destination;
        for(int i=0;i<7;i++){
            if(!SitePolicy.publicHttps(url))throw new IOException("نشانی دانلود مجاز نیست.");
            HttpURLConnection c=open(url,"GET");c.setRequestProperty("Accept-Encoding","identity");
            try{
                int status=c.getResponseCode();save(c,url);
                if(status>=300&&status<400&&c.getHeaderField("Location")!=null){url=URI.create(url).resolve(c.getHeaderField("Location")).toString();continue;}
                String type=c.getContentType();
                if(status!=200||type!=null&&type.toLowerCase(Locale.ROOT).contains("text/html"))throw new IOException("فایل دانلود دریافت نشد.");
                long total=c.getContentLengthLong(),received=0;
                try(InputStream in=c.getInputStream()){byte[] data=new byte[64*1024];int n;while((n=in.read(data))!=-1){if(Thread.currentThread().isInterrupted())throw new IOException("دانلود لغو شد.");out.write(data,0,n);received+=n;progress.update(received,total);}}
                if(total>=0&&received!=total)throw new IOException("فایل کامل دریافت نشد.");return;
            }finally{c.disconnect();}
        }
        throw new IOException("تعداد تغییر مسیر دانلود زیاد است.");
    }
    private HttpURLConnection open(String url,String method)throws IOException{
        if(!SitePolicy.publicHttps(url))throw new IOException("نشانی امن نیست.");
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(15000);c.setReadTimeout(30000);c.setRequestMethod(method);
        c.setRequestProperty("User-Agent",agent);c.setRequestProperty("Accept","text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8");c.setRequestProperty("Accept-Encoding","gzip");c.setRequestProperty("Referer",SitePolicy.ORIGIN+"/");
        String cookie=cookies.get(url);if(cookie!=null&&!cookie.isEmpty())c.setRequestProperty("Cookie",cookie);
        return c;
    }
    private void save(HttpURLConnection c,String url){
        for(Map.Entry<String,List<String>> h:c.getHeaderFields().entrySet())if(h.getKey()!=null&&h.getKey().equalsIgnoreCase("Set-Cookie"))for(String cookie:h.getValue())cookies.set(url,cookie);
    }
    private static InputStream decoded(InputStream in,HttpURLConnection c)throws IOException{return "gzip".equalsIgnoreCase(c.getContentEncoding())?new GZIPInputStream(in):in;}
    private static byte[] read(InputStream in,int max)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[8192];int n;
        while((n=in.read(b))!=-1){if(out.size()+n>max)throw new IOException("پاسخ سرور بزرگ‌تر از حد مجاز است.");out.write(b,0,n);}return out.toByteArray();
    }
    private static String encode(Map<String,String> values)throws UnsupportedEncodingException{
        StringBuilder out=new StringBuilder();for(Map.Entry<String,String> e:values.entrySet()){
            if(out.length()>0)out.append('&');out.append(URLEncoder.encode(e.getKey(),"UTF-8")).append('=').append(URLEncoder.encode(e.getValue(),"UTF-8"));
        }return out.toString();
    }
    private static byte[] multi(Map<String,String> values,Map<String,Upload> files,String boundary)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        for(Map.Entry<String,String> e:values.entrySet()){
            write(out,"--"+boundary+"\r\nContent-Disposition: form-data; name=\""+safe(e.getKey())+"\"\r\n\r\n"+e.getValue()+"\r\n");
        }
        for(Map.Entry<String,Upload> e:files.entrySet()){
            Upload f=e.getValue();if(f.file.length()>10*1024*1024)throw new IOException("فایل انتخابی بیش از ۱۰ مگابایت است.");
            write(out,"--"+boundary+"\r\nContent-Disposition: form-data; name=\""+safe(e.getKey())+"\"; filename=\""+safe(f.name)+"\"\r\nContent-Type: "+f.mime.replaceAll("[\\r\\n]","")+"\r\n\r\n");
            try(InputStream in=new FileInputStream(f.file)){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)out.write(b,0,n);}write(out,"\r\n");
        }
        write(out,"--"+boundary+"--\r\n");return out.toByteArray();
    }
    private static String safe(String s){return s.replaceAll("[\\r\\n\"\\\\]","_");}
    private static void write(OutputStream out,String s)throws IOException{out.write(s.getBytes(StandardCharsets.UTF_8));}
}
