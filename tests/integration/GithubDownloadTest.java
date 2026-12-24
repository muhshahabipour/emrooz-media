package com.personal.rozplaytv;

import org.json.*;
import java.io.*;
import java.net.*;
import java.security.*;
import java.security.cert.Certificate;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;

/** Exercises the actual binary downloader with deterministic HTTP responses. */
public final class GithubDownloadTest {
    private static final String REPO="example/rooz-tv";
    private static final String DIRECT="https://github.com/"+REPO+"/releases/download/v0.5.19/Download-Rooz-0.5.19.apk";
    private static final String API="https://api.github.com/repos/"+REPO+"/releases/assets/42";
    private static final String CDN="https://release-assets.githubusercontent.com/asset";
    private static final byte[] PAYLOAD={1,2,3,4};
    private static class Fake extends HttpsURLConnection {
        final int status;final String location,type;final byte[] body;final boolean timeout;
        Fake(URL url,int status,String location,String type,byte[] body,boolean timeout){super(url);this.status=status;this.location=location;this.type=type;this.body=body;this.timeout=timeout;}
        public int getResponseCode()throws IOException{if(timeout)throw new SocketTimeoutException();return status;}
        public String getHeaderField(String name){return "Location".equals(name)?location:null;}
        public String getContentType(){return type;}
        public InputStream getInputStream(){return new ByteArrayInputStream(body);}
        public void disconnect(){}public boolean usingProxy(){return false;}public void connect(){}
        public String getCipherSuite(){return "fixture";}
        public Certificate[] getLocalCertificates(){return null;}
        public Certificate[] getServerCertificates(){return null;}
    }
    private static void check(boolean value,String label){if(!value)throw new AssertionError(label);}
    private static GithubRelease release()throws Exception{
        byte[] digest=MessageDigest.getInstance("SHA-256").digest(PAYLOAD);StringBuilder hex=new StringBuilder("sha256:");
        for(byte b:digest)hex.append(String.format(Locale.ROOT,"%02x",b&255));
        JSONObject asset=new JSONObject().put("id",42).put("url",API).put("name","Download-Rooz-0.5.19.apk").put("state","uploaded").put("size",PAYLOAD.length).put("digest",hex.toString()).put("browser_download_url",DIRECT);
        return GithubRelease.newer(new JSONObject().put("tag_name","v0.5.19").put("assets",new JSONArray().put(asset)),REPO,"0.5.18");
    }
    public static void main(String[] args)throws Exception{
        GithubRelease release=release();check(release!=null&&API.equals(release.apiUrl),"API fallback bound to exact repo and asset");
        File file=File.createTempFile("download-test",".apk");
        try{
            List<String> calls=new ArrayList<>();
            GithubDownload transfer=new GithubDownload(url->{
                String value=url.toString();calls.add(value);
                if(value.equals(DIRECT))return new Fake(url,0,null,null,PAYLOAD,true);
                if(value.equals(API))return new Fake(url,302,CDN,null,PAYLOAD,false);
                return new Fake(url,200,null,"application/octet-stream",PAYLOAD,false);
            },()->0);
            transfer.download(release,file);
            check(calls.equals(Arrays.asList(DIRECT,API,CDN)),"Timeout retries with exact asset API and CDN");
            GithubDownload.verifyBytes(file,release);
            calls.clear();
            new GithubDownload(url->{calls.add(url.toString());return new Fake(url,200,null,"application/octet-stream",calls.size()==1?new byte[]{1,2,3}:PAYLOAD,false);},()->0).download(release,file);
            check(calls.equals(Arrays.asList(DIRECT,API)),"Truncated download is retried");
            calls.clear();
            new GithubDownload(url->{calls.add(url.toString());return new Fake(url,200,null,"application/octet-stream",calls.size()==1?new byte[]{1,2,3,9}:PAYLOAD,false);},()->0).download(release,file);
            check(calls.equals(Arrays.asList(DIRECT,API)),"Wrong digest is retried, never accepted");
            calls.clear();
            try{new GithubDownload(url->{calls.add(url.toString());return new Fake(url,302,"https://wrong.example/file",null,PAYLOAD,false);},()->0).download(release,file);throw new AssertionError("Unsafe redirect accepted");}
            catch(GithubDownload.Failure e){check("REDIRECT".equals(e.code)&&calls.size()==1,"No request to unsafe redirect host");}
            try{new GithubDownload(url->new Fake(url,200,null,"application/json",PAYLOAD,false),()->0).download(release,file);throw new AssertionError("JSON response accepted");}
            catch(GithubDownload.Failure e){check("CONTENT".equals(e.code),"JSON not interpreted as APK");}
            check(!GithubDownload.allowed(new URL("http://github.com/file"),false),"TLS required");
            check(!GithubDownload.allowed(new URL("https://github.com.evil.example/file"),false),"Exact host check");
            check(!GithubDownload.allowed(new URL(API),false),"API requires verified asset route");
            System.out.println("GitHub downloader: 9 checks passed");
        }finally{file.delete();}
    }
}
