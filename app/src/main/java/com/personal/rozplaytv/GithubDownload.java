package com.personal.rozplaytv;

import java.io.*;
import java.net.*;
import java.security.*;
import java.util.Locale;
import javax.net.ssl.HttpsURLConnection;

/** Bounded, credential-free HTTPS downloads from the release's official GitHub URLs. */
final class GithubDownload {
    static final class Failure extends IOException {
        final String code;
        Failure(String code){super(code);this.code=code;}
        Failure(String code,Throwable cause){super(code,cause);this.code=code;}
    }
    interface Connector { HttpsURLConnection connect(URL url)throws IOException; }
    interface Clock { long now(); }
    private final Connector connector;
    private final Clock clock;
    GithubDownload(Connector connector,Clock clock){this.connector=connector;this.clock=clock;}
    static boolean allowed(URL url,boolean api){
        String host=url.getHost().toLowerCase(Locale.ROOT);
        if(!"https".equals(url.getProtocol())||url.getUserInfo()!=null||(url.getPort()!=-1&&url.getPort()!=443))return false;
        return host.equals("github.com")||host.equals("release-assets.githubusercontent.com")||
            host.equals("objects.githubusercontent.com")||host.equals("github-releases.githubusercontent.com")||
            api&&host.equals("api.github.com");
    }
    void download(GithubRelease release,File destination)throws IOException{
        Failure failure=new Failure("NET");
        // Fresh redirect per attempt; API fallback uses the same release asset ID.
        String[] routes=release.apiUrl.isEmpty()?new String[]{release.url,release.url}:new String[]{release.url,release.apiUrl,release.url};
        for(String route:routes){
            try{
                transfer(route,release,destination);
                verifyBytes(destination,release);
                return;
            }catch(Failure failed){
                failure=failed;
                if("CACHE".equals(failed.code)||"REDIRECT".equals(failed.code))break;
            }catch(SocketTimeoutException timeout){failure=new Failure("TIMEOUT",timeout);}
            catch(javax.net.ssl.SSLException tls){failure=new Failure("TLS",tls);}
            catch(IOException io){failure=new Failure("NET",io);}
        }
        throw failure;
    }
    private void transfer(String endpoint,GithubRelease release,File destination)throws IOException{
        URL url=new URL(endpoint);
        boolean api=endpoint.equals(release.apiUrl)&&!release.apiUrl.isEmpty();
        long deadline=clock.now()+90000;
        for(int attempt=0;attempt<6;attempt++){
            if(!allowed(url,api)||clock.now()>deadline)throw new Failure("REDIRECT");
            HttpsURLConnection c=connector.connect(url);
            try{
                c.setConnectTimeout(15000);c.setReadTimeout(30000);c.setInstanceFollowRedirects(false);
                c.setUseCaches(false);
                c.setRequestProperty("User-Agent","Emrooz-Media-Android-TV");
                c.setRequestProperty("Accept","application/octet-stream");
                c.setRequestProperty("Accept-Encoding","identity");
                c.setRequestProperty("Cache-Control","no-cache");
                int status=c.getResponseCode();
                if(status==301||status==302||status==303||status==307||status==308){
                    String location=c.getHeaderField("Location");
                    if(location==null)throw new Failure("REDIRECT");
                    URL next=new URL(url,location);
                    // Never revisit an arbitrary API path after leaving the exact asset endpoint.
                    if("api.github.com".equalsIgnoreCase(next.getHost())&&!next.toString().equals(release.apiUrl))throw new Failure("REDIRECT");
                    url=next;continue;
                }
                if(status!=200)throw new Failure("HTTP-"+status);
                String type=c.getContentType();
                if(type!=null&&(type.toLowerCase(Locale.ROOT).contains("text/html")||type.toLowerCase(Locale.ROOT).contains("json")))throw new Failure("CONTENT");
                InputStream source=c.getInputStream();
                try(InputStream input=source){
                    FileOutputStream stream;
                    try{stream=new FileOutputStream(destination);}catch(IOException e){throw new Failure("CACHE",e);}
                    try(OutputStream output=stream){
                        byte[] buffer=new byte[16384];
                        long remaining=release.size;
                        int n;
                        while((n=input.read(buffer))!=-1){
                            remaining-=n;
                            if(remaining<0)throw new Failure("SIZE");
                            if(clock.now()>deadline)throw new Failure("TIMEOUT");
                            try{output.write(buffer,0,n);}catch(IOException e){throw new Failure("CACHE",e);}
                        }
                        if(remaining!=0)throw new Failure("SIZE");
                    }
                }
                return;
            }finally{c.disconnect();}
        }
        throw new Failure("REDIRECT");
    }
    static void verifyBytes(File file,GithubRelease release)throws IOException{
        if(!file.isFile()||file.length()!=release.size)throw new Failure("SIZE");
        if(release.digest.isEmpty())return;
        try{
            MessageDigest sha256=MessageDigest.getInstance("SHA-256");
            try(InputStream in=new FileInputStream(file)){
                byte[] buffer=new byte[16384];int n;
                while((n=in.read(buffer))!=-1)sha256.update(buffer,0,n);
            }
            byte[] expected=new byte[32];for(int i=0;i<expected.length;i++)expected[i]=(byte)Integer.parseInt(release.digest.substring(7+i*2,9+i*2),16);
            if(!MessageDigest.isEqual(expected,sha256.digest()))throw new Failure("HASH");
        }catch(NoSuchAlgorithmException e){throw new Failure("HASH",e);}
    }
}
