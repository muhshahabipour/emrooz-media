package com.personal.rozplaytv;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.webkit.CookieManager;
import android.webkit.WebSettings;
import java.io.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.*;

/** Foreground queue: every redirect obtains cookies for its own destination. */
public final class DownloadService extends Service {
    private static final AtomicInteger ids=new AtomicInteger();
    private static final ConcurrentSkipListMap<Integer,JSONObject> jobs=new ConcurrentSkipListMap<>();
    public static JSONObject snapshot()throws JSONException{JSONArray list=new JSONArray();for(JSONObject job:jobs.descendingMap().values())list.put(new JSONObject(job.toString()));return new JSONObject().put("jobs",list);}
    private static void record(int id,String name,String state,long bytes,long total){try{jobs.put(id,new JSONObject().put("id",id).put("name",name).put("state",state).put("bytes",bytes).put("total",total));while(jobs.size()>80)jobs.pollFirstEntry();}catch(JSONException ignored){}}
    private static void canceledJobs(){for(java.util.Map.Entry<Integer,JSONObject> e:jobs.entrySet()){JSONObject j=e.getValue();if("queued".equals(j.optString("state"))||"downloading".equals(j.optString("state")))record(e.getKey(),j.optString("name"),"canceled",j.optLong("bytes"),j.optLong("total"));}}
    private final ExecutorService queue=Executors.newSingleThreadExecutor();
    private final AtomicInteger pending=new AtomicInteger();private volatile boolean canceled;private final Handler main=new Handler(Looper.getMainLooper());private int lastStart;
    private String agent;private NotificationManager notifications;private PowerManager.WakeLock wake;private static final int NOTICE=41;
    @Override public void onCreate(){super.onCreate();agent=WebSettings.getDefaultUserAgent(this);notifications=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);notifications.createNotificationChannel(new NotificationChannel("downloads","دریافت‌های دانلود روز",NotificationManager.IMPORTANCE_LOW));wake=((PowerManager)getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"ROOZTV:download");wake.setReferenceCounted(false);}
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent==null){stopSelf();return START_NOT_STICKY;}
        if("cancel".equals(intent.getAction())){canceled=true;canceledJobs();queue.shutdownNow();stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();return START_NOT_STICKY;}
        String url=intent.getStringExtra("url"),name=intent.getStringExtra("name"),mime=intent.getStringExtra("mime");
        if(!SitePolicy.publicHttps(url)||name==null){stopSelf();return START_NOT_STICKY;}
        int job=ids.incrementAndGet();record(job,name,"queued",0,0);
        if(canceled||queue.isShutdown()){record(job,name,"error",0,0);stopSelf(startId);return START_NOT_STICKY;}
        try{lastStart=startId;startForeground(NOTICE,notice("در صف دانلود",0,0,true));}
        catch(RuntimeException denied){record(job,name,"error",0,0);stopSelf(startId);return START_NOT_STICKY;}
        pending.incrementAndGet();queue.execute(()->save(job,url,name,mime));return START_NOT_STICKY;
    }
    private void save(int job,String url,String filename,String mime){
        Uri entry=null;File legacy=null;boolean complete=false;long[] last={0};
        String name=filename.replaceAll("[\\\\/\\r\\n]","_");if(name.isEmpty())name="rooz-download";
        try{
            if(canceled)throw new IOException();record(job,name,"downloading",0,0);wake.acquire(6*60*60*1000L);
            OutputStream out;
            if(Build.VERSION.SDK_INT>=29){
                ContentValues values=new ContentValues();values.put(MediaStore.MediaColumns.DISPLAY_NAME,name);values.put(MediaStore.MediaColumns.MIME_TYPE,mime==null?"application/octet-stream":mime);values.put(MediaStore.MediaColumns.RELATIVE_PATH,Environment.DIRECTORY_DOWNLOADS+"/ROOZ TV");values.put(MediaStore.MediaColumns.IS_PENDING,1);
                entry=getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,values);if(entry==null)throw new IOException();out=getContentResolver().openOutputStream(entry);
            }else{
                File folder=new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),"ROOZ TV");if(!folder.isDirectory()&&!folder.mkdirs())throw new IOException();
                legacy=new File(folder,name);int suffix=1;while(legacy.exists())legacy=new File(folder,(suffix++)+"-"+name);out=new FileOutputStream(legacy);
            }
            if(out==null)throw new IOException();
            SiteTransport transport=new SiteTransport(new SiteTransport.Cookies(){public String get(String u){return CookieManager.getInstance().getCookie(u);}public void set(String u,String v){CookieManager.getInstance().setCookie(u,v);}},agent);
            final String label=name;
            try(OutputStream target=out){transport.copyDownload(url,target,(bytes,total)->{if(canceled||Thread.currentThread().isInterrupted())throw new IOException();long now=System.currentTimeMillis();if(now-last[0]>1000){last[0]=now;record(job,label,"downloading",bytes,total);notifications.notify(NOTICE,notice(label,bytes,total,true));}});}
            if(entry!=null&&Build.VERSION.SDK_INT>=29){ContentValues done=new ContentValues();done.put(MediaStore.MediaColumns.IS_PENDING,0);getContentResolver().update(entry,done,null,null);}
            complete=true;record(job,name,"done",0,0);notifications.notify(100+name.hashCode()&0x7fffffff,notice("دانلود کامل شد: "+name,0,0,false));
        }catch(Exception e){record(job,name,canceled?"canceled":"error",0,0);if(!canceled)notifications.notify(100+name.hashCode()&0x7fffffff,notice("دانلود انجام نشد؛ دوباره تلاش کن",0,0,false));}
        finally{
            if(!complete){try{if(entry!=null)getContentResolver().delete(entry,null,null);}catch(Exception ignored){}if(legacy!=null)legacy.delete();}
            if(wake.isHeld())wake.release();if(pending.decrementAndGet()==0)main.post(()->{if(pending.get()==0){stopForeground(STOP_FOREGROUND_REMOVE);stopSelf(lastStart);}});
        }
    }
    private Notification notice(String label,long bytes,long total,boolean active){
        Notification.Builder b=new Notification.Builder(this,"downloads").setSmallIcon(getResources().getIdentifier("player_download","drawable",getPackageName())).setContentTitle("دانلود روز").setContentText(label).setOngoing(active).setOnlyAlertOnce(true);
        if(active){b.setProgress(100,total>0?(int)Math.min(100,bytes*100/total):0,total<=0);Intent cancel=new Intent(this,DownloadService.class).setAction("cancel");b.addAction(new Notification.Action.Builder(null,"لغو",PendingIntent.getService(this,1,cancel,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE)).build());}
        return b.build();
    }
    @Override public void onTimeout(int startId,int fgsType){canceled=true;canceledJobs();queue.shutdownNow();stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();}
    @Override public IBinder onBind(Intent intent){return null;}
    @Override public void onDestroy(){canceled=true;queue.shutdownNow();if(wake!=null&&wake.isHeld())wake.release();super.onDestroy();}
}
