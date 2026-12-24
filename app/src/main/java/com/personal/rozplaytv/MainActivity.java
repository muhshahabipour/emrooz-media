package com.personal.rozplaytv;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.util.Log;
import android.util.LruCache;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.util.concurrent.*;

/** Local application UI only. Remote sign-in and player have no app JavaScript bridge. */
public final class MainActivity extends Activity {
    static final String APPEARANCE_PREFERENCES="rooz-appearance";
    static final String LIGHT_THEME="lightTheme";
    static final String LOCAL="https://appassets.androidplatform.net/";
    static final int AUTH=10,FILE=11,DOWNLOAD_PERMISSION=12,NOTIFICATION_PERMISSION=13,PLAYER=14;
    private static final long WEB_STARTUP_TIMEOUT=15000;
    private static final long EXIT_BACK_WINDOW_MS=2000;
    private final Handler startupHandler=new Handler(Looper.getMainLooper());
    private final Runnable startupTimeout=()->showWebViewError("WV-TIMEOUT");
    private final Runnable startupProbe=this::checkWorkspaceReady;
    private WebView ui;private FrameLayout contentRoot;private RemoteCursorController cursor;
    private SiteRepository repository;
    private SiteTransport transport;
    private String userAgent;
    private final ExecutorService work=Executors.newSingleThreadExecutor();
    private final ExecutorService titleWork=Executors.newSingleThreadExecutor();
    private final LruCache<String,byte[]> images=new LruCache<String,byte[]>(12*1024*1024){@Override protected int sizeOf(String k,byte[] v){return v.length;}};
    private String fileRequest,downloadRequest,downloadRef;
    private boolean authOpen,foreground,workspaceReady;
    private String webViewVersion;
    private GithubUpdate updates;
    private AlertDialog activeDialog;
    private Toast exitToast;
    private long lastExitBack=-1;
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        RoozApplication.secure(getWindow());
        if(RoozApplication.session(this).isAuthorized())openWorkspace();
        else new AccessGate(this,this::openWorkspace).show();
        immersive();
    }
    private void openWorkspace(){
        RoozPalette palette=RoozPalette.current(this);
        String stage="CREATE";
        try{
            ui=new WebView(this);ui.setBackgroundColor(palette.background);
            webViewVersion=webViewVersion();
            stage="SETTINGS";
            WebSettings s=ui.getSettings();
            userAgent=s.getUserAgentString();
            stage="COOKIES";
            CookieManager cookies=CookieManager.getInstance();cookies.setAcceptCookie(true);
            String siteCookies=cookies.getCookie(SitePolicy.ORIGIN);
            if(siteCookies==null||!siteCookies.contains("scr="))cookies.setCookie(SitePolicy.ORIGIN,"scr=1; Path=/; Secure");
            transport=new SiteTransport(new SiteTransport.Cookies(){
                public String get(String url){return cookies.getCookie(url);}
                public void set(String url,String value){cookies.setCookie(url,value);}
            },userAgent);
            repository=new SiteRepository(transport);
            stage="CONFIGURE";
            s.setUseWideViewPort(true);s.setLoadWithOverviewMode(true);s.setTextZoom(100);s.setJavaScriptEnabled(true);s.setDomStorageEnabled(false);s.setAllowFileAccess(false);s.setAllowContentAccess(false);
            s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);s.setSupportMultipleWindows(false);s.setJavaScriptCanOpenWindowsAutomatically(false);
            ui.setWebViewClient(new WebViewClient(){
                @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){return true;}
                @Override public boolean shouldOverrideUrlLoading(WebView v,String url){return true;}
                @Override public boolean onRenderProcessGone(WebView v,RenderProcessGoneDetail detail){
                    if(v==ui)showWebViewError(detail.didCrash()?"WV-CRASH":"WV-STOPPED");
                    return true;
                }
                @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest r){return resource(r.getUrl());}
            });
            ui.addJavascriptInterface(new Bridge(),"RoozNative");
            stage="ATTACH";
            contentRoot=new FrameLayout(this);contentRoot.addView(ui,new FrameLayout.LayoutParams(-1,-1));setContentView(contentRoot);
            cursor=new RemoteCursorController(this,contentRoot,new RemoteCursorController.Listener(){
                public void changed(boolean enabled){notifyInputMode();}
                public void interacted(){}
            });
            stage="ASSETS";
            String shell=asset("index.html");
            if(palette.light)shell=shell.replace("data-theme=\"dark\"","data-theme=\"light\"");
            stage="LOAD";
            ui.loadDataWithBaseURL(LOCAL,shell,"text/html","UTF-8",null);
            ui.requestFocus();
            watchWorkspaceStartup();
        }catch(RuntimeException|IOException|LinkageError e){
            Log.e("EmroozStartup","WebView initialization failed at "+stage,e);
            webViewVersion=webViewVersion();
            showWebViewError(ui==null&&webViewVersion==null?"WV-PROVIDER":"WV-INIT",stage,e);
        }finally{
            if(updates==null)updates=new GithubUpdate(this);
            if(foreground)updates.resume();
            immersive();
        }
    }
    private String webViewVersion(){
        try{
            android.content.pm.PackageInfo provider=WebView.getCurrentWebViewPackage();
            return provider==null?null:provider.packageName+" "+provider.versionName;
        }catch(RuntimeException|LinkageError unavailable){
            return null;
        }
    }
    private void watchWorkspaceStartup(){
        startupHandler.removeCallbacks(startupProbe);
        startupHandler.removeCallbacks(startupTimeout);
        if(!foreground||workspaceReady||ui==null)return;
        startupHandler.postDelayed(startupTimeout,WEB_STARTUP_TIMEOUT);
        startupHandler.post(startupProbe);
    }
    private void checkWorkspaceReady(){
        WebView current=ui;
        if(!foreground||workspaceReady||current==null||isFinishing()||isDestroyed())return;
        try{
            current.evaluateJavascript("Boolean(window.RoozApp && window.RoozApp.ready)",ready->{
                if(current!=ui||!foreground||workspaceReady||isFinishing()||isDestroyed())return;
                startupHandler.removeCallbacks(startupProbe);
                if("true".equals(ready)){
                    workspaceReady=true;
                    startupHandler.removeCallbacks(startupTimeout);
                    notifyInputMode();
                }else startupHandler.postDelayed(startupProbe,300);
            });
        }catch(RuntimeException|LinkageError e){
            Log.e("EmroozStartup","WebView readiness check failed",e);
            showWebViewError("WV-INIT","READY",e);
        }
    }
    private void showWebViewError(String reason){
        showWebViewError(reason,null,null);
    }
    private void showWebViewError(String reason,String stage,Throwable failure){
        if(isFinishing()||isDestroyed())return;
        try{
            releaseWebView();
        }catch(RuntimeException|LinkageError cleanupFailure){
            Log.w("EmroozStartup","Couldn't close the failed WebView",cleanupFailure);
        }
        Log.w("EmroozStartup",reason+"; WebView: "+webViewVersion);
        RoozPalette palette=RoozPalette.current(this);
        LinearLayout panel=new LinearLayout(this);
        panel.setBackgroundColor(palette.background);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(40,40,40,40);
        TextView error=new TextView(this);
        error.setTextColor(palette.ink);
        if("WV-PROVIDER".equals(reason)){
            error.setText("WebView فعال برای اجرای برنامه پیدا نشد. در تنظیمات دستگاه، Android System WebView را بررسی کن.");
        }else{
            error.setText("رابط برنامه بارگذاری نشد. دوباره تلاش کن و اگر مشکل تکرار شد، از این صفحه عکس بفرست.");
        }
        panel.addView(error);
        TextView detail=new TextView(this);
        detail.setTextColor(palette.ink);
        detail.setTextDirection(View.TEXT_DIRECTION_LTR);
        String diagnostic=reason+(stage==null?"":" / "+stage)+(webViewVersion==null?"":" · "+webViewVersion);
        if(failure!=null)diagnostic+="\n"+startupFailureDetail(failure);
        detail.setText(diagnostic);
        panel.addView(detail);
        Button retry=new Button(this);
        palette.apply(retry);
        retry.setText("تلاش دوباره");
        retry.setOnClickListener(v->recreate());
        panel.addView(retry);
        setContentView(panel);
        retry.requestFocus();
    }
    private static String startupFailureDetail(Throwable failure){
        StringBuilder detail=new StringBuilder(failure.getClass().getName());
        Throwable source=failure;
        // Show types and code locations only. Exception messages may contain paths or URLs.
        for(int depth=0;depth<4&&source.getCause()!=null&&source.getCause()!=source;depth++){
            source=source.getCause();
            detail.append('\n').append(source.getClass().getName());
        }
        StackTraceElement[] frames=source.getStackTrace();
        if(frames.length>0){
            StackTraceElement frame=frames[0];
            detail.append('\n').append(frame.getClassName()).append('.').append(frame.getMethodName());
            if(frame.getLineNumber()>0)detail.append(':').append(frame.getLineNumber());
        }
        return detail.toString();
    }
    private void releaseWebView(){
        startupHandler.removeCallbacks(startupProbe);
        startupHandler.removeCallbacks(startupTimeout);
        workspaceReady=false;
        if(cursor!=null){cursor.destroy();cursor=null;}
        WebView previous=ui;ui=null;
        if(previous==null)return;
        if(previous.getParent() instanceof ViewGroup)((ViewGroup)previous.getParent()).removeView(previous);
        previous.destroy();
    }
    private final class Bridge{
        @JavascriptInterface public void request(String raw){
            if(!RoozApplication.session(MainActivity.this).isAuthorized()||raw==null||raw.length()>262144)return;
            try{
                JSONObject req=new JSONObject(raw);String id=req.optString("id");
                if(id.isEmpty()||id.length()>100)return;
                String action=req.optString("action");
                if("titles".equals(action)){titleWork.execute(()->execute(req));return;}
                if("downloads".equals(action)){success(id,DownloadService.snapshot());return;}
                if("cancelDownloads".equals(action)){runOnUiThread(()->{startService(new Intent(MainActivity.this,DownloadService.class).setAction("cancel"));try{success(id,new JSONObject().put("canceled",true));}catch(JSONException ignored){}});return;}
                if("keyboard".equals(action)){
                    runOnUiThread(()->{ui.requestFocus();((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(ui,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);success(id,new JSONObject());});return;
                }
                if("theme".equals(action)){
                    runOnUiThread(()->{
                        boolean light=!getSharedPreferences(APPEARANCE_PREFERENCES,MODE_PRIVATE).getBoolean(LIGHT_THEME,false);
                        getSharedPreferences(APPEARANCE_PREFERENCES,MODE_PRIVATE).edit().putBoolean(LIGHT_THEME,light).apply();
                        if(ui!=null)ui.setBackgroundColor(RoozPalette.current(MainActivity.this).background);
                        if(cursor!=null)cursor.refreshAppearance();
                        try{success(id,new JSONObject().put("light",light));}catch(JSONException ignored){}
                    });return;
                }
                if("inputMode".equals(action)){
                    runOnUiThread(()->{if(cursor==null){failure(id,"نشانگر در دسترس نیست.",false);return;}cursor.toggle();try{success(id,new JSONObject().put("cursor",cursor.enabled()));}catch(JSONException ignored){}});return;
                }
                if("login".equals(action)){
                    runOnUiThread(()->{
                        if(!authOpen){authOpen=true;try{startActivityForResult(new Intent(MainActivity.this,AuthActivity.class),AUTH);}catch(RuntimeException unavailable){authOpen=false;failure(id,"صفحهٔ ورود باز نشد. دوباره تلاش کن.",false);return;}}
                        try{success(id,new JSONObject().put("opened",true));}catch(JSONException ignored){}
                    });return;
                }
                if("pickFile".equals(action)){runOnUiThread(()->pick(req));return;}
                if("external".equals(action)){runOnUiThread(()->external(req));return;}
                if("logout".equals(action)){runOnUiThread(()->logout(id));return;}
                if("download".equals(action)&&Build.VERSION.SDK_INT<=28&&checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)!=PackageManager.PERMISSION_GRANTED){
                    runOnUiThread(()->{downloadRequest=id;downloadRef=req.optString("ref");requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE},DOWNLOAD_PERMISSION);});return;
                }
                if("download".equals(action)&&Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED&&!getPreferences(MODE_PRIVATE).getBoolean("notificationAsked",false)){
                    runOnUiThread(()->{getPreferences(MODE_PRIVATE).edit().putBoolean("notificationAsked",true).apply();downloadRequest=id;downloadRef=req.optString("ref");requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},NOTIFICATION_PERMISSION);});return;
                }
                if("page".equals(action)&&SitePolicy.destructive(req.optString("url"))){
                    runOnUiThread(()->showCursorDialog(dialogBuilder().setMessage("این پیوند ممکن است اطلاعات حساب را تغییر دهد. ادامه می‌دهی؟").setNegativeButton("لغو",(d,w)->failure(id,"عملیات لغو شد.",false)).setPositiveButton("ادامه",(d,w)->work.execute(()->execute(req)))));return;
                }
                work.execute(()->execute(req));
            }catch(Exception ignored){}
        }
    }
    private void execute(JSONObject req){
        String id=req.optString("id"),action=req.optString("action");
        try{
            JSONObject data;
            switch(action){
                case "titles": data=repository.resolveTitles(req.optJSONArray("urls"));break;
                case "page": data=repository.page(req.getString("url"));break;
                case "search": data=repository.search(req.optString("query"));break;
                case "toggle": data=repository.toggle(req.optString("idValue",req.optString("itemId")),req.optString("state"),req.optString("pageUrl"));break;
                case "vote": data=repository.vote(req.optString("idValue",req.optString("itemId")),req.optString("vote"),req.optString("pageUrl"));break;
                case "submit": data=repository.submit(req.optString("formId"),req.optJSONObject("values")==null?new JSONObject():req.getJSONObject("values"));break;
                case "play":{
                    String ref=req.optString("ref");
                    JSONObject source=repository.source(ref);
                    String url=SitePolicy.mediaPage(source.getString("url"));
                    EpisodePlaylist.Playback playback=repository.episodePlayback(ref);
                    JSONObject opened=new JSONObject().put("opened",true);
                    runOnUiThread(()->{
                        if(ui==null||isFinishing()||isDestroyed())return;
                        Intent intent=new Intent(this,PlayerActivity.class).putExtra("url",url)
                            .putExtra("title",PlayerPresentation.title(source)).putExtra("subtitle",PlayerPresentation.subtitle(source));
                        if(playback!=null)intent.putExtra("episodePlayback",playback.id);
                        RoozApplication.session(this).preparePlayback(playback);
                        try{startActivityForResult(intent,PLAYER);success(id,opened);}
                        catch(RuntimeException e){failure(id,"صفحهٔ پخش باز نشد. دوباره تلاش کن.",false);}
                    });
                    return;
                }
                case "download": data=download(req.optString("ref"));break;
                case "downloads": data=DownloadService.snapshot();break;
                case "cancelDownloads": runOnUiThread(()->startService(new Intent(MainActivity.this,DownloadService.class).setAction("cancel")));data=new JSONObject().put("canceled",true);break;
                default:throw new IOException("این عملیات تعریف نشده است.");
            }
            success(id,data);
        }catch(SiteRepository.LoginRequired e){failure(id,e.getMessage(),true);}
        catch(SiteTransport.ExternalRedirect e){
            JSONObject message=new JSONObject();try{message.put("id",id).put("ok",false).put("error",e.getMessage()).put("externalUrl",e.target);}catch(JSONException ignored){}send(message);
        }
        catch(Exception e){
            String message=e instanceof IllegalArgumentException||e instanceof IOException?e.getMessage():"پاسخ سایت قابل پردازش نبود. صفحه را تازه کن.";
            if(message==null||message.contains("http")||message.length()>300)message="ارتباط با سایت برقرار نشد. اینترنت و دسترسی دستگاه به سایت را بررسی کن.";
            failure(id,message,false);
        }
    }
    private JSONObject download(String ref)throws Exception{
        JSONObject source=repository.source(ref);SiteTransport.Response target=transport.downloadTarget(source.getString("url"));
        String name=URLUtil.guessFileName(target.url,target.disposition,target.contentType).replaceAll("[\\\\/\\r\\n]","_");
        Intent job=new Intent(this,DownloadService.class).putExtra("url",target.url).putExtra("name",name).putExtra("mime",target.contentType);
        try{startForegroundService(job);}catch(RuntimeException blocked){throw new IOException("سیستم اجازهٔ شروع دانلود را نداد؛ دوباره از داخل برنامه تلاش کن.");}
        return new JSONObject().put("queued",true);
    }
    private void pick(JSONObject req){
        String id=req.optString("id"),form=req.optString("formId"),field=req.optString("fieldName");
        if(fileRequest!=null){failure(id,"انتخاب فایل دیگری در جریان است.",false);return;}
        if(!repository.fileField(form,field)){failure(id,"این فیلد انتخاب فایل ندارد.",false);return;}
        fileRequest=id;
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);intent.addCategory(Intent.CATEGORY_OPENABLE);intent.setType("*/*");
        try{startActivityForResult(intent,FILE);}catch(ActivityNotFoundException e){fileRequest=null;failure(id,"فایل‌منیجر سازگار روی دستگاه پیدا نشد.",false);}
    }
    private void external(JSONObject req){
        String id=req.optString("id"),url=req.optString("url");
        if(!SitePolicy.publicHttps(url)){failure(id,"نشانی خارجی امن نیست.",false);return;}
        showCursorDialog(dialogBuilder().setTitle("مسیر رسمی سرویس خارجی").setMessage("ادامه در "+Uri.parse(url).getHost()+"؟")
            .setNegativeButton("لغو",(d,w)->failure(id,"لغو شد.",false))
            .setPositiveButton("باز کردن",(d,w)->{
                try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));success(id,new JSONObject());}
                catch(ActivityNotFoundException e){failure(id,"مرورگر یا برنامهٔ سازگار روی دستگاه نیست.",false);}
            }));
    }
    private void logout(String id){
        showCursorDialog(dialogBuilder().setMessage("از حساب روی این دستگاه خارج می‌شوی؟").setNegativeButton("لغو",(d,w)->failure(id,"لغو شد.",false))
            .setPositiveButton("خروج",(d,w)->work.execute(()->{
                try{transport.get("/user/logout/");}catch(Exception ignored){}
                repository.clear();images.evictAll();
                runOnUiThread(()->CookieManager.getInstance().removeAllCookies(done->{CookieManager.getInstance().setCookie(SitePolicy.ORIGIN,"scr=1; Path=/; Secure");CookieManager.getInstance().flush();success(id,new JSONObject());}));
            })));
    }
    private AlertDialog.Builder dialogBuilder(){
        return RoozPalette.current(this).dialog(this);
    }

    private void showCursorDialog(AlertDialog.Builder builder){
        if(!RoozApplication.session(this).isAuthorized()||isFinishing()||isDestroyed())return;
        if(activeDialog!=null)activeDialog.dismiss();
        AlertDialog dialog=builder.create();
        activeDialog=dialog;
        RoozApplication.secure(dialog.getWindow());
        dialog.setOnDismissListener(d->{if(activeDialog==dialog){activeDialog=null;if(cursor!=null)cursor.bindRoot();}});
        dialog.show();if(cursor!=null)cursor.bindDialog(dialog);
    }

    private WebResourceResponse resource(Uri uri){
        try{
            if(!"https".equals(uri.getScheme())||!"appassets.androidplatform.net".equals(uri.getHost()))return empty();
            String path=uri.getPath();
            if("/image".equals(path)){
                String url=uri.getQueryParameter("url");if(!SitePolicy.isImage(url))return empty();
                byte[] data=images.get(url);if(data==null){data=transport.image(url);images.put(url,data);}
                String lower=url.toLowerCase(java.util.Locale.ROOT);String mime=lower.contains(".webp")?"image/webp":lower.contains(".png")?"image/png":lower.contains(".gif")?"image/gif":"image/jpeg";
                return new WebResourceResponse(mime,null,new ByteArrayInputStream(data));
            }
            if(path==null||!path.matches("/(index\\.html|ui\\.js|ui\\.css|lucide\\.min\\.js|brand-logo\\.png|vazirmatn-(regular|medium)\\.ttf)"))return empty();
            String mime=path.endsWith(".js")?"application/javascript":path.endsWith(".css")?"text/css":path.endsWith(".ttf")?"font/ttf":path.endsWith(".png")?"image/png":"text/html";
            return new WebResourceResponse(mime,"UTF-8",getAssets().open(path.substring(1)));
        }catch(Exception e){return empty();}
    }
    private static WebResourceResponse empty(){return new WebResourceResponse("text/plain","UTF-8",new ByteArrayInputStream(new byte[0]));}
    private String asset(String name)throws IOException{
        try(InputStream in=getAssets().open(name);ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)out.write(b,0,n);return out.toString("UTF-8");
        }
    }
    private void success(String id,JSONObject data){try{send(new JSONObject().put("id",id).put("ok",true).put("data",data));}catch(JSONException ignored){}}
    private void failure(String id,String error,boolean auth){try{send(new JSONObject().put("id",id).put("ok",false).put("error",error).put("authRequired",auth));}catch(JSONException ignored){}}
    private void send(JSONObject message){
        final String encoded=message.toString().replace("\u2028","\\u2028").replace("\u2029","\\u2029");
        runOnUiThread(()->{if(ui!=null&&!isFinishing()&&!isDestroyed())ui.evaluateJavascript("window.RoozApp&&window.RoozApp.receive("+encoded+")",null);});
    }
    @Override protected void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);
        if(code==PLAYER){if(ui!=null)ui.evaluateJavascript(result==RESULT_FIRST_USER?"window.RoozApp&&window.RoozApp.authChanged()":"window.RoozApp&&window.RoozApp.playbackReturned()",null);return;}
        if(code==AUTH){
            authOpen=false;boolean authenticated=result==RESULT_OK;
            if(authenticated){images.evictAll();repository.clear();CookieManager.getInstance().flush();}
            if(ui!=null)ui.evaluateJavascript("window.RoozApp&&window.RoozApp.authFinished({authenticated:"+authenticated+"})",null);
            return;
        }
        if(code==FILE&&fileRequest!=null){
            final String id=fileRequest;fileRequest=null;
            if(result!=RESULT_OK||data==null||data.getData()==null){failure(id,"انتخاب فایل لغو شد.",false);return;}
            final Uri uri=data.getData();
            work.execute(()->{
                File file=null;
                try{
                    String name="upload";try(Cursor cursor=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(cursor!=null&&cursor.moveToFirst())name=cursor.getString(0);}
                    String mime=getContentResolver().getType(uri);if(mime==null)mime="application/octet-stream";
                    file=File.createTempFile("rooz-upload-",".bin",getCacheDir());int total=0;
                    try(InputStream in=getContentResolver().openInputStream(uri);OutputStream out=new FileOutputStream(file)){
                        if(in==null)throw new IOException("فایل باز نشد.");byte[] b=new byte[8192];int n;
                        while((n=in.read(b))!=-1){total+=n;if(total>10*1024*1024)throw new IOException("حداکثر اندازهٔ فایل ۱۰ مگابایت است.");out.write(b,0,n);}
                    }
                    String ref=repository.registerFile(new SiteTransport.Upload(file,name,mime));success(id,new JSONObject().put("fileRef",ref).put("name",name));
                }catch(Exception e){if(file!=null)file.delete();failure(id,"فایل قابل دریافت نبود یا بیش از ۱۰ مگابایت بود.",false);}
            });
        }
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){
        super.onRequestPermissionsResult(request,permissions,results);
        if((request==DOWNLOAD_PERMISSION||request==NOTIFICATION_PERMISSION)&&downloadRequest!=null){
            String id=downloadRequest,ref=downloadRef;downloadRequest=null;downloadRef=null;
            if(request==DOWNLOAD_PERMISSION&&(results.length==0||results[0]!=PackageManager.PERMISSION_GRANTED)){failure(id,"اجازهٔ ذخیرهٔ دانلود داده نشد.",false);return;}
            try{JSONObject command=new JSONObject().put("id",id).put("action","download").put("ref",ref);work.execute(()->execute(command));}catch(JSONException ignored){}
        }
    }
    private void notifyInputMode(){if(ui!=null)ui.evaluateJavascript("window.RoozApp&&window.RoozApp.inputChanged({cursor:"+(cursor!=null&&cursor.enabled())+"})",null);}
    @Override public boolean dispatchKeyEvent(KeyEvent e){
        if(e.getAction()==KeyEvent.ACTION_DOWN&&e.getKeyCode()!=KeyEvent.KEYCODE_BACK)clearExitToast();
        if(cursor!=null&&cursor.handle(e))return true;
        if(ui!=null&&ui.hasFocus()&&e.getKeyCode()==KeyEvent.KEYCODE_DPAD_CENTER)return ui.dispatchKeyEvent(new KeyEvent(e.getDownTime(),e.getEventTime(),e.getAction(),KeyEvent.KEYCODE_ENTER,e.getRepeatCount()));
        return super.dispatchKeyEvent(e);
    }
    @Override public void onBackPressed(){
        if(ui==null){finish();return;}
        WebView current=ui;
        current.evaluateJavascript("window.RoozApp ? window.RoozApp.back() : false",handled -> {
            if(!foreground||current!=ui||isFinishing()||isDestroyed())return;
            if(!"false".equals(handled)){
                clearExitToast();
                return;
            }

            long now=SystemClock.elapsedRealtime();
            if(lastExitBack>=0&&now-lastExitBack<=EXIT_BACK_WINDOW_MS){
                clearExitToast();
                finish();
                return;
            }

            clearExitToast();
            lastExitBack=now;
            exitToast=Toast.makeText(this,"برای خروج، دوباره دکمهٔ بازگشت را بزنید.",Toast.LENGTH_SHORT);
            exitToast.show();
        });
    }

    private void clearExitToast(){
        lastExitBack=-1;
        if(exitToast!=null){
            exitToast.cancel();
            exitToast=null;
        }
    }
    @SuppressWarnings("deprecation") private void immersive(){getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);}
    @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);if(focus)immersive();}
    @Override protected void onPause(){
        foreground=false;
        clearExitToast();
        startupHandler.removeCallbacks(startupProbe);
        startupHandler.removeCallbacks(startupTimeout);
        if(updates!=null)updates.pause();
        if(cursor!=null)cursor.pause();
        if(ui!=null){ui.onPause();CookieManager.getInstance().flush();}
        super.onPause();
    }
    @Override protected void onResume(){
        super.onResume();foreground=true;
        if(updates!=null)updates.resume();
        if(ui!=null)ui.onResume();if(cursor!=null)cursor.resume();
        if(workspaceReady)notifyInputMode();else watchWorkspaceStartup();
    }
    @Override protected void onDestroy(){
        if(updates!=null)updates.close();
        work.shutdownNow();titleWork.shutdownNow();if(repository!=null)repository.clear();images.evictAll();releaseWebView();super.onDestroy();
    }
}
