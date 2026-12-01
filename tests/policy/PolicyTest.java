package com.personal.rozplaytv;
public final class PolicyTest {
 static int checks; static void yes(boolean b){checks++;if(!b)throw new AssertionError("policy check "+checks);}
 public static void main(String[]args){
  yes(SitePolicy.siteUrl("/").equals(SitePolicy.ORIGIN+"/"));
  yes(SitePolicy.siteUrl("/search/?s=a%20b").endsWith("s=a%20b"));
  for(String bad:new String[]{"https://evil.example/user/panel/","//evil.example/","http://jack.steve-mcqueen.com/","https://x@jack.steve-mcqueen.com/","file:///etc/passwd","javascript:alert(1)","/a/../user/logout/","/img/%2e%2e/private"}){
   boolean rejected=false;try{SitePolicy.siteUrl(bad);}catch(IllegalArgumentException e){rejected=true;}yes(rejected);
  }
  yes(SitePolicy.isImage("/img/381-571/poster.jpg"));yes(!SitePolicy.isImage("/user/panel/"));
  yes(SitePolicy.mediaPage("/stream/film/123/?h=opaque").contains("/stream/"));
  boolean rejected=false;try{SitePolicy.mediaPage("/user/logout/");}catch(IllegalArgumentException e){rejected=true;}yes(rejected);
  yes(SitePolicy.numericId("5745277"));yes(!SitePolicy.numericId("1/../../"));
  yes(SitePolicy.watchState("favorite"));yes(!SitePolicy.watchState("admin"));
  yes(SitePolicy.publicHttps("https://cdn.example.com/video.mp4"));yes(!SitePolicy.publicHttps("https://127.0.0.1/file"));yes(!SitePolicy.publicHttps("https://192.168.1.1/file"));
  yes(SitePolicy.authFlow("/user/login/",false));yes(SitePolicy.authFlow("/user/confirm/mobile/",true));
  yes(SitePolicy.authFlow("/",true));yes(SitePolicy.authFlow("/user/panel/",true));
  yes(!SitePolicy.authFlow("/",false));yes(!SitePolicy.authFlow("/user/panel/",false));
  yes(!SitePolicy.authFlow("/post/film/42/a/",true));yes(!SitePolicy.authFlow("/user/email/",true));yes(!SitePolicy.authFlow("https://evil.example/user/login/",true));
  yes(SitePolicy.isImage("/json/static/img/shots/sample.jpg"));
  yes(!SitePolicy.isImage("https://evil.example/json/static/img/shots/sample.jpg"));
  yes(!SitePolicy.isImage("/json/static/img/shots/sample.jpg?token=fixture"));
  yes(!SitePolicy.isImage("/json/static/img/shots/sample.html"));
  yes(!SitePolicy.isImage("/json/static/img/shots/../private.jpg"));
  System.out.println("Policy: "+checks+" checks passed");
 }
}
