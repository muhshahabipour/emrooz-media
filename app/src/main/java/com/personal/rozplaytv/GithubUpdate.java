package com.personal.rozplaytv;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import javax.net.ssl.HttpsURLConnection;

@SuppressWarnings("deprecation")
final class GithubUpdate {
    private static final long MIN_CHECK_INTERVAL=60000;
    private static final long PERIODIC_DELAY=5*MIN_CHECK_INTERVAL;
    private static final int APK_FLAGS=Build.VERSION.SDK_INT>=28
        ?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;
    private final MainActivity activity;
    private final PackageManager packages;
    private final String repo;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable periodic=this::check;
    private boolean foreground,closed,checking,downloading;
    private long nextCheck;
    private GithubRelease requiredRelease;
    private AlertDialog prompt;
    private AlertDialog optionalPrompt;
    private GithubRelease optionalRelease;
    private String deferredVersion;

    GithubUpdate(MainActivity activity){
        this.activity=activity;
        packages=activity.getPackageManager();
        repo=configuredRepo();
    }

    void resume(){foreground=true;check();}
    void pause(){foreground=false;handler.removeCallbacks(periodic);}
    void close(){
        pause();closed=true;
        if(prompt!=null)prompt.dismiss();
        if(optionalPrompt!=null)optionalPrompt.dismiss();
    }

    private void check(){
        handler.removeCallbacks(periodic);
        if(closed||!foreground||repo==null)return;
        if(requiredRelease!=null){requireInstall();return;}
        offerInstall();
        if(checking)return;
        long remaining=nextCheck-SystemClock.elapsedRealtime();
        if(remaining>0){handler.postDelayed(periodic,remaining);return;}
        checking=true;
        nextCheck=SystemClock.elapsedRealtime()+MIN_CHECK_INTERVAL;
        new Thread(this::checkInBackground,"Emrooz update check").start();
    }

    private String configuredRepo(){
        try(InputStream config=activity.getAssets().open("github-update-repository.txt")){
            String value=readText(config,256).trim();
            return value.matches("[A-Za-z0-9-]+/[A-Za-z0-9_.-]+")&&!value.endsWith("/.")&&!value.endsWith("/..")?value:null;
        }catch(IOException unavailable){return null;}
    }

    private void checkInBackground(){
        try{
            PackageInfo installed=packages.getPackageInfo(activity.getPackageName(),APK_FLAGS);
            HttpsURLConnection request=open(new URL("https://api.github.com/repos/"+repo+"/releases/latest"),"application/vnd.github+json");
            GithubRelease release;
            try{
                if(request.getResponseCode()!=200)return;
                try(InputStream body=request.getInputStream()){
                    release=GithubRelease.newer(new JSONObject(readText(body,1024*1024)),repo,installed.versionName);
                }
            }finally{request.disconnect();}
            if(release==null)return;
            if(release.required||!AccessGate.isPublicInstall(activity))stage(release,installed);
            if(!release.required){
                handler.post(()->{
                    if(closed)return;
                    optionalRelease=release;
                    if(foreground)offerInstall();
                });
                return;
            }
            handler.post(()->{
                if(closed)return;
                requiredRelease=release;
                if(foreground)requireInstall();
            });
        }catch(Exception checkFailed){
            Log.w("RoozUpdate","Could not verify a GitHub update",checkFailed);
        }finally{
            handler.post(()->{
                checking=false;
                if(!closed&&foreground&&requiredRelease==null){
                    handler.removeCallbacks(periodic);
                    handler.postDelayed(periodic,PERIODIC_DELAY);
                }
            });
        }
    }

    private synchronized File stage(GithubRelease release,PackageInfo installed)throws Exception{
        File directory=UpdateApkProvider.directory(activity);
        if(!directory.isDirectory()&&!directory.mkdirs()&&!directory.isDirectory())throw new IOException("Update cache unavailable");
        File apk=new File(directory,"Download-Rooz-"+release.version+".apk");
        if(matches(apk,release,installed))return apk;
        File pending=File.createTempFile("update-",".apk",directory);
        try{
            download(release,pending);
            if(!matches(pending,release,installed))throw new IOException("Incompatible APK or signature");
            if(apk.exists()&&!apk.delete())throw new IOException("Could not replace invalid cache");
            if(!pending.renameTo(apk))throw new IOException("Could not stage APK");
            return apk;
        }finally{pending.delete();}
    }

    private boolean matches(File file,GithubRelease release,PackageInfo installed)throws Exception{
        if(!file.isFile()||file.length()!=release.size)return false;
        if(!release.digest.isEmpty()){
            MessageDigest sha256=MessageDigest.getInstance("SHA-256");
            try(InputStream input=new FileInputStream(file)){
                byte[] buffer=new byte[8192];
                int n;
                while((n=input.read(buffer))!=-1)sha256.update(buffer,0,n);
            }
            byte[] actual=sha256.digest();
            byte[] expected=new byte[actual.length];
            for(int i=0;i<expected.length;i++)expected[i]=(byte)Integer.parseInt(release.digest.substring(7+i*2,9+i*2),16);
            if(!MessageDigest.isEqual(expected,actual))return false;
        }
        PackageInfo candidate=packages.getPackageArchiveInfo(file.getAbsolutePath(),APK_FLAGS);
        if(candidate==null||candidate.applicationInfo==null||!installed.packageName.equals(candidate.packageName)||
                !release.version.equals(candidate.versionName)||versionCode(candidate)<=versionCode(installed)||
                candidate.applicationInfo.minSdkVersion>Build.VERSION.SDK_INT)return false;
        Signature[] current=signers(installed);
        return current!=null&&current.length>0&&Arrays.equals(current,signers(candidate))&&AccessGate.matchesUpdate(activity,file);
    }

    private static long versionCode(PackageInfo info){
        return Build.VERSION.SDK_INT>=28?info.getLongVersionCode():info.versionCode;
    }

    private static Signature[] signers(PackageInfo info){
        if(Build.VERSION.SDK_INT<28)return info.signatures;
        return info.signingInfo==null?null:info.signingInfo.getApkContentsSigners();
    }

    private static void download(GithubRelease release,File destination)throws IOException{
        URL url=new URL(release.url);
        long deadline=SystemClock.elapsedRealtime()+60000;
        for(int attempt=0;attempt<5;attempt++){
            String host=url.getHost();
            if(!"https".equals(url.getProtocol())||url.getUserInfo()!=null||url.getPort()!=-1||
                    !(host.equals("github.com")||host.equals("release-assets.githubusercontent.com")||host.equals("objects.githubusercontent.com")))
                throw new IOException("Unexpected GitHub download host");
            HttpsURLConnection request=open(url,"application/octet-stream");
            try{
                int status=request.getResponseCode();
                if(status==301||status==302||status==303||status==307||status==308){
                    String location=request.getHeaderField("Location");
                    if(location==null)throw new IOException("Missing release redirect");
                    url=new URL(url,location);
                    continue;
                }
                if(status!=200)throw new IOException("APK download returned HTTP "+status);
                try(InputStream input=request.getInputStream();OutputStream output=new FileOutputStream(destination)){
                    copy(input,output,release.size,deadline);
                }
                return;
            }finally{request.disconnect();}
        }
        throw new IOException("Too many GitHub download redirects");
    }

    private static HttpsURLConnection open(URL url,String accept)throws IOException{
        HttpsURLConnection request=(HttpsURLConnection)url.openConnection();
        request.setConnectTimeout(5000);
        request.setReadTimeout(7000);
        request.setInstanceFollowRedirects(false);
        request.setRequestProperty("Accept",accept);
        request.setRequestProperty("User-Agent","Rooz-Android-TV");
        return request;
    }

    private static String readText(InputStream input,int limit)throws IOException{
        ByteArrayOutputStream output=new ByteArrayOutputStream();
        copy(input,output,limit,SystemClock.elapsedRealtime()+10000);
        return new String(output.toByteArray(),StandardCharsets.UTF_8);
    }

    private static void copy(InputStream input,OutputStream output,long limit,long deadline)throws IOException{
        byte[] buffer=new byte[8192];
        int n;
        while((n=input.read(buffer))!=-1){
            limit-=n;
            if(limit<0||SystemClock.elapsedRealtime()>deadline)throw new IOException("Update transfer exceeded its limits");
            output.write(buffer,0,n);
        }
    }

    private void requireInstall(){
        if(prompt!=null||activity.isFinishing()||activity.isDestroyed())return;
        if(optionalPrompt!=null)optionalPrompt.dismiss();
        GithubRelease release=requiredRelease;
        AlertDialog dialog=RoozPalette.current(activity).dialog(activity)
            .setTitle("به‌روزرسانی لازم است")
            .setMessage("نسخهٔ "+release.version+" بررسی شد. برای ادامه، نسخهٔ جدید را نصب کن.")
            .setPositiveButton("به‌روزرسانی",null)
            .setNegativeButton("خروج",(d,w)->activity.finish())
            .setCancelable(false).create();
        prompt=dialog;
        RoozApplication.secure(dialog.getWindow());
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view->installUpdate(release,dialog));
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).requestFocus();
    }

    private void offerInstall(){
        GithubRelease release=optionalRelease;
        if(release==null||release.version.equals(deferredVersion)||optionalPrompt!=null||
                activity.isFinishing()||activity.isDestroyed())return;
        AlertDialog dialog=RoozPalette.current(activity).dialog(activity)
            .setTitle("نسخهٔ جدید موجود است")
            .setMessage("نسخهٔ "+release.version+" در GitHub موجود است. می‌توانی بعداً به‌روزرسانی کنی.")
            .setPositiveButton("به‌روزرسانی",null)
            .setNegativeButton("بعداً",(d,w)->deferredVersion=release.version)
            .setOnCancelListener(d->deferredVersion=release.version)
            .create();
        optionalPrompt=dialog;
        dialog.setOnDismissListener(d->optionalPrompt=null);
        RoozApplication.secure(dialog.getWindow());
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view->installUpdate(release,dialog));
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).requestFocus();
    }

    private void installUpdate(GithubRelease release,AlertDialog dialog){
        if(downloading||closed)return;
        downloading=true;
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        dialog.setMessage("در حال دریافت و بررسی نسخهٔ "+release.version+"…");
        new Thread(()->{
            File apk=null;
            try{
                PackageInfo installed=packages.getPackageInfo(activity.getPackageName(),APK_FLAGS);
                apk=stage(release,installed);
            }catch(Exception failed){Log.w("RoozUpdate","Update download or verification failed",failed);}
            final File ready=apk;
            handler.post(()->{
                downloading=false;
                if(closed||!dialog.isShowing()||activity.isFinishing()||activity.isDestroyed())return;
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                if(ready==null){
                    dialog.setMessage("دریافت یا بررسی امنیتی نسخه موفق نبود. دوباره تلاش کن.");
                    return;
                }
                dialog.setMessage("نسخهٔ "+release.version+" دریافت و امضای آن تأیید شد. نصب را در پنجرهٔ رسمی اندروید تأیید کن.");
                if(foreground)launchInstaller(ready,dialog);
            });
        },"Emrooz update download").start();
    }

    private void launchInstaller(File apk,AlertDialog dialog){
        try{
            if(!packages.canRequestPackageInstalls()){
                dialog.setMessage("اندروید برای نصب از این برنامه اجازه می‌خواهد. پس از تأیید مجوز، برگرد و دوباره به‌روزرسانی را بزن.");
                activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+activity.getPackageName())));
                return;
            }
            Uri uri=Uri.parse("content://"+activity.getPackageName()+".update/"+apk.getName());
            activity.startActivity(new Intent(Intent.ACTION_INSTALL_PACKAGE,uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        }catch(RuntimeException unavailable){
            dialog.setMessage("نصب‌کنندهٔ اندروید در دسترس نیست یا نصب توسط دستگاه مجاز نیست.");
        }
    }
}
