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
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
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
    private String preflightFailure="";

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
            boolean installedPublic=AccessGate.isPublicInstall(activity);
            String failedPreflight="";
            if(release.required||!installedPublic){
                try{stage(release,installed);}
                catch(Exception failed){
                    // Private builds must not be offered a public or unverified update.
                    if(!installedPublic)throw failed;
                    failedPreflight=diagnostic(failed);
                }
            }
            final String failure=failedPreflight;
            if(!release.required||!failure.isEmpty()){
                handler.post(()->{
                    if(closed)return;
                    optionalRelease=release;preflightFailure=failure;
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
            Log.w("RoozUpdate","Update check: "+diagnostic(checkFailed));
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
        if(!directory.isDirectory()&&!directory.mkdirs()&&!directory.isDirectory())throw new GithubDownload.Failure("CACHE");
        File apk=new File(directory,"Download-Rooz-"+release.version+".apk");
        if(apk.isFile()){
            try{verifyApk(apk,release,installed);return apk;}
            catch(Exception invalid){if(!apk.delete())throw new GithubDownload.Failure("CACHE",invalid);}
        }
        File pending;
        try{pending=File.createTempFile("update-",".apk",directory);}catch(IOException failed){throw new GithubDownload.Failure("CACHE",failed);}
        try{
            new GithubDownload(url->(HttpsURLConnection)url.openConnection(),SystemClock::elapsedRealtime).download(release,pending);
            verifyApk(pending,release,installed);
            if(!pending.renameTo(apk))throw new GithubDownload.Failure("CACHE");
            return apk;
        }finally{pending.delete();}
    }

    private void verifyApk(File file,GithubRelease release,PackageInfo installed)throws Exception{
        GithubDownload.verifyBytes(file,release);
        PackageInfo candidate=packages.getPackageArchiveInfo(file.getAbsolutePath(),APK_FLAGS);
        // Some TV firmware does not return signingInfo for archives; request the legacy
        // certificate view too. Never accept an absent certificate or signature mismatch.
        if(candidate==null||signers(candidate)==null||signers(candidate).length==0){
            candidate=packages.getPackageArchiveInfo(file.getAbsolutePath(),PackageManager.GET_SIGNATURES);
        }
        if(candidate==null||candidate.applicationInfo==null)throw new GithubDownload.Failure("APK");
        if(!installed.packageName.equals(candidate.packageName))throw new GithubDownload.Failure("PACKAGE");
        if(!release.version.equals(candidate.versionName)||versionCode(candidate)<=versionCode(installed))throw new GithubDownload.Failure("VERSION");
        if(candidate.applicationInfo.minSdkVersion>Build.VERSION.SDK_INT)throw new GithubDownload.Failure("SDK");
        Signature[] current=signers(installed);
        if(current==null||current.length==0)current=signers(packages.getPackageInfo(activity.getPackageName(),PackageManager.GET_SIGNATURES));
        Signature[] next=signers(candidate);
        if(current==null||current.length==0||next==null||next.length==0)throw new GithubDownload.Failure("CERT-MISSING");
        if(!Arrays.equals(current,next))throw new GithubDownload.Failure("SIGNATURE");
        if(!AccessGate.matchesUpdate(activity,file))throw new GithubDownload.Failure("ACCESS");
    }

    private static String diagnostic(Exception e){
        if(e instanceof GithubDownload.Failure)return ((GithubDownload.Failure)e).code;
        if(e instanceof java.net.SocketTimeoutException)return "TIMEOUT";
        if(e instanceof javax.net.ssl.SSLException)return "TLS";
        if(e instanceof IOException)return "NET";
        return "APP-"+e.getClass().getSimpleName();
    }

    private static String failureMessage(String code){
        String reason;
        if(code.equals("TIMEOUT"))reason="زمان دریافت فایل به پایان رسید.";
        else if(code.equals("TLS"))reason="اتصال امن به GitHub برقرار نشد.";
        else if(code.startsWith("HTTP-")||code.equals("NET")||code.equals("REDIRECT")||code.equals("CONTENT"))reason="دریافت فایل از GitHub موفق نبود.";
        else if(code.equals("SIZE")||code.equals("HASH"))reason="فایل دریافت‌شده کامل نیست یا اثر انگشت آن یکسان نیست.";
        else if(code.equals("CACHE"))reason="ذخیرهٔ فایل در حافظهٔ دستگاه ممکن نبود.";
        else if(code.equals("CERT-MISSING"))reason="اندروید نتوانست گواهی امضای APK را بخواند.";
        else if(code.equals("SIGNATURE"))reason="امضای نسخه با برنامهٔ نصب‌شده مطابقت ندارد.";
        else if(code.equals("APK")||code.equals("PACKAGE")||code.equals("VERSION")||code.equals("SDK")||code.equals("ACCESS"))reason="سازگاری نسخه با این دستگاه تأیید نشد.";
        else reason="بررسی نسخه کامل نشد.";
        return reason+" دوباره تلاش کن.\nکد خطا: "+code;
    }

    private static long versionCode(PackageInfo info){
        return Build.VERSION.SDK_INT>=28?info.getLongVersionCode():info.versionCode;
    }

    private static Signature[] signers(PackageInfo info){
        if(info==null)return null;
        if(Build.VERSION.SDK_INT>=28&&info.signingInfo!=null){
            Signature[] values=info.signingInfo.getApkContentsSigners();
            if(values!=null&&values.length>0)return values;
        }
        return info.signatures;
    }

    private static HttpsURLConnection open(URL url,String accept)throws IOException{
        HttpsURLConnection request=(HttpsURLConnection)url.openConnection();
        request.setConnectTimeout(15000);
        request.setReadTimeout(30000);
        request.setInstanceFollowRedirects(false);
        request.setUseCaches(false);
        request.setRequestProperty("Cache-Control","no-cache");
        request.setRequestProperty("Accept",accept);
        request.setRequestProperty("User-Agent","Rooz-Android-TV");
        return request;
    }

    private static String readText(InputStream input,int limit)throws IOException{
        ByteArrayOutputStream output=new ByteArrayOutputStream();
        copy(input,output,limit,SystemClock.elapsedRealtime()+30000);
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
            .setMessage(preflightFailure.isEmpty()?"نسخهٔ "+release.version+" در GitHub موجود است. می‌توانی بعداً به‌روزرسانی کنی.":failureMessage(preflightFailure))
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
            File apk=null;String error="";
            try{
                PackageInfo installed=packages.getPackageInfo(activity.getPackageName(),APK_FLAGS);
                apk=stage(release,installed);
            }catch(Exception failed){error=diagnostic(failed);Log.w("RoozUpdate","Update failed: "+error);}
            final File ready=apk;
            final String failure=error;
            handler.post(()->{
                downloading=false;
                if(closed||!dialog.isShowing()||activity.isFinishing()||activity.isDestroyed())return;
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                if(ready==null){
                    dialog.setMessage(failureMessage(failure));
                    return;
                }
                if(release.required){requiredRelease=release;preflightFailure="";}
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
