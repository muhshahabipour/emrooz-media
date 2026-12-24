package com.personal.rozplaytv;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;

public final class SitePolicy {
    public static final String ORIGIN="https://jack.steve-mcqueen.com";
    private SitePolicy(){}
    public static String siteUrl(String value){
        if(value==null||value.length()>8192)throw new IllegalArgumentException("نشانی نامعتبر است.");
        try{
            URI uri=new URI(ORIGIN+"/").resolve(new URI(value));
            String raw=uri.getRawPath()==null?"/":uri.getRawPath();
            String lower=raw.toLowerCase(Locale.ROOT);
            if(!"https".equalsIgnoreCase(uri.getScheme())||!"jack.steve-mcqueen.com".equalsIgnoreCase(uri.getHost())||uri.getUserInfo()!=null||uri.getPort()!=-1||
               raw.indexOf('\\')>=0||lower.contains("%2e")||lower.contains("%2f")||lower.contains("%5c")||lower.contains("%00")||!uri.normalize().getRawPath().equals(raw))
                throw new IllegalArgumentException("فقط مسیرهای معتبر سایت پذیرفته می‌شوند.");
            return new URI("https",null,"jack.steve-mcqueen.com",-1,uri.getPath(),null,null).toASCIIString()
                +(uri.getRawQuery()==null?"":"?"+uri.getRawQuery());
        }catch(URISyntaxException e){throw new IllegalArgumentException("نشانی نامعتبر است.");}
    }
    public static boolean authLanding(String value){try{String p=URI.create(siteUrl(value)).getPath();return "/".equals(p)||"/user/panel/".equals(p);}catch(Exception e){return false;}}
    public static boolean authFlow(String value,boolean completionRedirect){
        try{String p=URI.create(siteUrl(value)).getPath();return p.matches("/user/(login|register|forgot|password-reset|verify|confirm|mobile|activation|activate)(/.*)?")||completionRedirect&&authLanding(value);}catch(Exception e){return false;}
    }
    public static String mediaPage(String value){
        String url=siteUrl(value);
        if(!URI.create(url).getPath().startsWith("/stream/")&&!URI.create(url).getPath().startsWith("/trailer/"))throw new IllegalArgumentException("مسیر پخش معتبر نیست.");
        return url;
    }
    public static boolean isImage(String value){
        try{URI image=URI.create(siteUrl(value));String p=image.getPath();return p.startsWith("/img/")||p.startsWith("/files/")
            ||image.getRawQuery()==null&&p.matches("(?i)^/(?:json/static/img|assets/images|static/images)/(?:[A-Za-z0-9_-]+/)*[A-Za-z0-9_.-]+\\.(jpg|jpeg|png|webp|gif|avif)$");}catch(IllegalArgumentException e){return false;}
    }
    public static boolean numericId(String value){return value!=null&&value.matches("[0-9]{1,12}");}
    public static boolean watchState(String value){return "watch".equals(value)||"favorite".equals(value)||"watched".equals(value);}
    public static boolean vote(String value){return "plike".equals(value)||"pdislike".equals(value)||"clike".equals(value)||"cdislike".equals(value)||"like".equals(value)||"dislike".equals(value);}
    public static boolean destructive(String value){
        try{String p=URI.create(siteUrl(value)).getPath().toLowerCase(Locale.ROOT);return p.contains("logout")||p.contains("delete")||p.contains("remove")||p.contains("clear");}catch(Exception e){return true;}
    }
    public static boolean publicHttps(String value){
        try{
            URI u=new URI(value);String host=u.getHost();
            if(!"https".equalsIgnoreCase(u.getScheme())||host==null||u.getUserInfo()!=null||u.getPort()!=-1&&u.getPort()!=443)return false;
            host=host.toLowerCase(Locale.ROOT);
            if(!host.contains(".")||host.endsWith(".local")||host.endsWith(".localhost")||host.contains(":"))return false;
            if(host.matches("[0-9.]+")){
                String[] n=host.split("\\.");if(n.length!=4)return false;
                int a=Integer.parseInt(n[0]),b=Integer.parseInt(n[1]);
                for(String s:n)if(Integer.parseInt(s)>255)return false;
                return !(a==0||a==10||a==127||a>=224||a==169&&b==254||a==192&&b==168||a==172&&b>=16&&b<=31||a==100&&b>=64&&b<=127);
            }
            return true;
        }catch(Exception e){return false;}
    }
}
