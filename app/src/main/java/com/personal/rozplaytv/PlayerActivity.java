package com.personal.rozplaytv;

import android.app.*;
import android.os.*;
import android.graphics.Color;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import org.json.*;
import java.util.Collections;

/** Isolated licensed site player, with native remote controls. Never receives RoozNative. */
public final class PlayerActivity extends Activity {
    private WebView web;private FrameLayout root;private PlayerChrome controls;private Dialog menuDialog;private RemoteCursorController remoteCursor;
    private final Handler handler=new Handler(Looper.getMainLooper());private boolean dead,paused,statusPending,nativeControls;private int generation,statusRequest;
    private String pageError,mediaUrl;
    private EpisodePlaylist.Playback episodePlayback;
    private boolean switchingEpisode;
    private RoozPalette palette;
    private final PlayerBufferState buffer=new PlayerBufferState();
    private boolean bufferStalled;
    private final PlayerStartupState startup=new PlayerStartupState();
    private final PlayerPointerState pointer=new PlayerPointerState();private JSONObject available=new JSONObject();
    private String controlScript;private View custom,confirmTarget;private int confirmKey=-1;private WebChromeClient.CustomViewCallback customCallback;
    private final Runnable hide=this::hideControls;
    private final Runnable tick=()->pollStatus();
    private void pollStatus(){
        if(dead||paused||web==null||statusPending||pageError!=null||switchingEpisode)return;
        statusPending=true;final int request=++statusRequest,epoch=generation;
        Runnable timeout=()->{if(!dead&&epoch==generation&&request==statusRequest&&statusPending){statusPending=false;statusRequest++;controls.capabilities(false,null);controls.message("پلیر پاسخ نداد؛ تازه‌سازی را امتحان کن.");scheduleStatus(1500);}};
        handler.postDelayed(timeout,6000);
        execute(with(request("status"),"keepSiteControls",bufferStalled),result->{
            if(request!=statusRequest)return;handler.removeCallbacks(timeout);statusPending=false;if(paused)return;
            boolean ready=result.optBoolean("ok")&&result.optBoolean("ready");
            nativeControls=ready&&result.optBoolean("nativeControls");
            web.setFocusable(!nativeControls);
            available=ready&&result.optJSONObject("capabilities")!=null?result.optJSONObject("capabilities"):new JSONObject();
            controls.capabilities(ready,available);
            if(ready){
                String state=result.optString("state");
                double position=result.optDouble("position",Double.NaN);
                bufferStalled=buffer.stalled(state,position,SystemClock.elapsedRealtime());
                if(bufferStalled&&buffer.takeStartupRetry()){
                    refreshPlayer();
                    controls.message("پخش شروع نشد؛ در حال تلاش دوباره…");
                    return;
                }
                controls.update(position,result.optDouble("duration",0),state);
                if(bufferStalled){
                    controls.showRetryPlayback();
                    showControls();
                    controls.message("پخش متوقف مانده. اتصال را بررسی کن یا پخش را برای تلاش دوباره بزن.");
                }
                boolean canPlay=result.optJSONObject("capabilities")!=null&&result.optJSONObject("capabilities").optBoolean("play");
                if(startup.takePlayFocus(canPlay,controls.isBackFocused(),controls.getVisibility()==View.VISIBLE,menuDialog!=null))controls.focusPlay();
                if(startup.shouldAutoStart(canPlay)&&("idle".equals(state)||"paused".equals(state)))command(request("play"));
            }else{
                buffer.suspend();bufferStalled=false;
                String code=result.optString("code");
                if(code.startsWith("media-")||"player-error".equals(code))showControls();
                controls.message(errorMessage(code));
            }
            scheduleStatus(1500);
        });
    }
    private void scheduleStatus(long delay){handler.removeCallbacks(tick);if(!dead&&!paused)handler.postDelayed(tick,delay);}
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        RoozApplication.secure(getWindow());
        palette=RoozPalette.current(this);
        if(!RoozApplication.session(this).isAuthorized()){finish();return;}
        // Both window input and the virtual remote pointer dispatch through this view.
        root=new FrameLayout(this){
            @Override public boolean dispatchTouchEvent(MotionEvent event){
                return handleVideoTouch(event)||super.dispatchTouchEvent(event);
            }
        };
        root.setBackgroundColor(Color.BLACK);setContentView(root);
        episodePlayback=RoozApplication.session(this).playback(getIntent().getStringExtra("episodePlayback"));
        try{mediaUrl=SitePolicy.mediaPage(episodePlayback==null?getIntent().getStringExtra("url"):episodePlayback.current.optString("url"));}
        catch(IllegalArgumentException e){finish();return;}
        try{java.io.InputStream in=getAssets().open("player-controls.js");try{java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();byte[] buffer=new byte[4096];int count;while((count=in.read(buffer))!=-1)out.write(buffer,0,count);controlScript=out.toString("UTF-8");}finally{in.close();}}catch(Exception e){Toast.makeText(this,"کنترل‌های پخش بارگذاری نشد.",Toast.LENGTH_LONG).show();finish();return;}
        try{web=new WebView(this);}catch(RuntimeException e){closeWithPlayerError();return;}
        web.setFocusable(true);web.setBackgroundColor(Color.BLACK);root.addView(web,new FrameLayout.LayoutParams(-1,-1));
        WebSettings s=web.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setMediaPlaybackRequiresUserGesture(false);s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web,false);
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){
                String target=r.getUrl().toString();
                if(!r.isForMainFrame())return !SitePolicy.publicHttps(target);
                return !playerRoute(target);
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v,String u){return !playerRoute(u);}
            @Override public void onPageStarted(WebView v,String u,android.graphics.Bitmap icon){if(dead||isFinishing())return;resetPlayer();scheduleStatus(300);}
            @Override public void onPageCommitVisible(WebView v,String u){
                if(switchingEpisode&&u.equals(v.getUrl())){switchingEpisode=false;scheduleStatus(0);}
            }
            @Override public void onPageFinished(WebView v,String u){
                if(dead||isFinishing()||switchingEpisode&&!mediaUrl.equals(u))return;
                switchingEpisode=false;
                // Preserve the licensed server player. No remote page data enters the application bridge.
                v.evaluateJavascript("(function(){var s=document.createElement('style');s.textContent='html,body{margin:0!important;background:#000!important;overflow:hidden!important} .jwplayer{position:fixed!important;top:0!important;left:0!important;right:0!important;bottom:0!important;width:100vw!important;height:100vh!important;z-index:2147483000!important}';(document.head||document.documentElement).appendChild(s)})()",null);
                scheduleStatus(0);
            }
            @Override public void onReceivedError(WebView v,WebResourceRequest r,WebResourceError e){
                if(r.isForMainFrame())showPageError("پخش بارگذاری نشد. اتصال را بررسی کن و از تنظیمات پلیر دوباره تلاش کن.");
            }
            @Override public void onReceivedHttpError(WebView v,WebResourceRequest r,WebResourceResponse response){
                if(r.isForMainFrame())showPageError("سرور پخش خطای "+response.getStatusCode()+" داد. دوباره تلاش کن.");
            }
            @Override public boolean onRenderProcessGone(WebView v,RenderProcessGoneDetail detail){
                if(v==web){web=null;root.removeView(v);v.destroy();closeWithPlayerError();}
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient(){
            @Override public void onShowCustomView(View view,CustomViewCallback callback){if(custom!=null){callback.onCustomViewHidden();return;}custom=view;view.setFocusable(false);if(view instanceof ViewGroup)((ViewGroup)view).setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);customCallback=callback;root.addView(view,new FrameLayout.LayoutParams(-1,-1));controls.bringToFront();controls.focusPlay();}
            @Override public void onHideCustomView(){hideCustomView();}
        });
        controls=new PlayerChrome(this,getIntent().getStringExtra("title"),getIntent().getStringExtra("subtitle"),palette,new PlayerChrome.Actions(){
            public void command(String action){startup.navigated();switch(action){
                case "cursor":if(remoteCursor!=null)remoteCursor.toggle();break;
                case "settings":settingsMenu();break;
                case "previous_episode":moveEpisode(false);break;
                case "next_episode":moveEpisode(true);break;
                case "back":finish();break;case "rewind":PlayerActivity.this.seek(-10);break;case "forward":PlayerActivity.this.seek(10);break;
                case "play":PlayerActivity.this.command(request("toggle"));break;
                case "captions":menu("زیرنویس","captions");break;
                case "audio":menu("زبان صدا","audio");break;
                case "quality":menu("کیفیت پخش","quality");break;
                case "speed":sheet("سرعت پخش",new String[]{"0.75×","1×","1.25×","1.5×","2×"},-1,index->PlayerActivity.this.command(with(request("rate"),"rate",new double[]{.75,1,1.25,1.5,2}[index])));break;
                case "reload":reloadPlayer();break;
            }}
            public void seek(double seconds){PlayerActivity.this.command(with(request("seekTo"),"seconds",seconds));showControls();}
            public void touched(){showControls();}
        });
        root.addView(controls,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));controls.focusPlay();
        updateEpisodeControls();
        remoteCursor=new RemoteCursorController(this,root,new RemoteCursorController.Listener(){
            public void changed(boolean enabled){showControls();}
            public void interacted(){if(!pointer.captured())showControls();}
        });
        loadPlaybackPage();handler.postDelayed(tick,1500);showControls();immersive();
    }
    private void hideCustomView(){
        if(custom==null)return;
        root.removeView(custom);
        custom=null;
        WebChromeClient.CustomViewCallback callback=customCallback;
        customCallback=null;
        callback.onCustomViewHidden();
    }

    private void updateEpisodeControls(){
        if(episodePlayback==null)return;
        JSONObject current=episodePlayback.current;
        controls.setSource(PlayerPresentation.title(current),PlayerPresentation.episodeSubtitle(current));
        controls.episodes(episodePlayback.playlist.neighbor(current,false)!=null,episodePlayback.playlist.neighbor(current,true)!=null);
    }

    private void loadPlaybackPage(){
        if(episodePlayback==null){web.loadUrl(mediaUrl);return;}
        switchingEpisode=true;
        web.loadUrl(mediaUrl,Collections.singletonMap("Referer",episodePlayback.pageUrl));
    }

    private void moveEpisode(boolean next){
        if(episodePlayback==null||web==null||dead||paused||isFinishing())return;
        if(switchingEpisode&&pageError==null)return;
        JSONObject source=episodePlayback.playlist.neighbor(episodePlayback.current,next);
        if(source==null)return;
        mediaUrl=source.optString("url");
        episodePlayback.current=source;
        hideCustomView();
        web.stopLoading();
        buffer.resetRetry();
        resetPlayer();
        updateEpisodeControls();
        loadPlaybackPage();
        showControls();
    }

    private void closeWithPlayerError(){
        Toast.makeText(this,"پلیر باز نشد. اگر مشکل تکرار شد، Android System WebView را به‌روز کن.",Toast.LENGTH_LONG).show();
        finish();
    }
    private void showPageError(String message){
        if(dead||isFinishing())return;
        switchingEpisode=false;
        pageError=message;nativeControls=false;statusRequest++;statusPending=false;
        available=new JSONObject();
        controls.capabilities(false,null);
        showControls();
        controls.message(message);
    }
    private void resetPlayer(){
        pageError=null;nativeControls=false;generation++;statusRequest++;statusPending=false;
        buffer.pageLoaded();bufferStalled=false;
        available=new JSONObject();pointer.cancel();startup.loading();confirmTarget=null;confirmKey=-1;
        controls.capabilities(false,null);controls.message("در حال اتصال…");
    }
    private boolean playerRoute(String u){
        try{SitePolicy.mediaPage(u);return true;}catch(Exception e){
            try{if(java.net.URI.create(SitePolicy.siteUrl(u)).getPath().startsWith("/user/login")){setResult(RESULT_FIRST_USER);Toast.makeText(this,"نشست پخش منقضی شده؛ دوباره وارد حساب شو.",Toast.LENGTH_LONG).show();finish();}}catch(Exception ignored){}
            return false;
        }
    }
    private void hideControls(){
        handler.removeCallbacks(hide);
        if(menuDialog!=null||pageError!=null||bufferStalled)return;
        if(controls!=null)controls.setVisibility(View.GONE);
        if(remoteCursor!=null)remoteCursor.setOverlayVisible(false);
    }
    private void showControls(){if(controls==null)return;if(remoteCursor!=null)remoteCursor.setOverlayVisible(true);boolean hidden=controls.getVisibility()!=View.VISIBLE;controls.setVisibility(View.VISIBLE);controls.bringToFront();handler.removeCallbacks(hide);if(menuDialog==null)handler.postDelayed(hide,8000);if(hidden)controls.focusPlay();}
    private interface Result {void receive(JSONObject result);}
    private JSONObject request(String action){return with(new JSONObject(),"action",action);}
    private JSONObject with(JSONObject object,String key,Object value){try{object.put(key,value);}catch(JSONException e){throw new IllegalArgumentException(e);}return object;}
    private void execute(JSONObject request,Result callback){
        if(dead||web==null||isFinishing())return;final int epoch=generation;
        String script="(function(){try{if(!window.RoozPlayerControl||typeof window.RoozPlayerControl.execute!=='function'){"+controlScript+"\n}return JSON.stringify(window.RoozPlayerControl.execute(window,"+request.toString()+"));}catch(e){return JSON.stringify({ok:false,code:'command-failed'});}})()";
        web.evaluateJavascript(script,value->{
            if(dead||epoch!=generation||isFinishing())return;
            JSONObject result;
            try{Object decoded=new JSONTokener(value==null?"null":value).nextValue();if(!(decoded instanceof String))throw new JSONException("Invalid result");result=new JSONObject((String)decoded);}
            catch(Exception e){result=with(with(new JSONObject(),"ok",false),"code","command-failed");}
            callback.receive(result);
        });
    }
    private String errorMessage(String code){
        switch(code){case "not-ready":return "پلیر هنوز آماده نیست؛ کمی صبر کن یا تازه‌سازی کن.";case "player-error":return "پخش خطا دارد؛ اتصال یا نشست حساب را بررسی کن.";case "media-network":return "دریافت ویدیو قطع شد. اتصال را بررسی کن و دوباره تلاش کن.";case "media-format":return "این ویدیو باز نشد. اگر نسخهٔ دیگری موجود است، آن را امتحان کن.";case "unavailable":return "این گزینه برای این پخش در دسترس نیست.";case "invalid-selection":return "گزینه تغییر کرده؛ فهرست را دوباره باز کن.";default:return "فرمان پخش اجرا نشد؛ دوباره امتحان کن یا تازه‌سازی کن.";}
    }
    private void command(JSONObject request){if(switchingEpisode)return;String action=request.optString("action");
        if(bufferStalled&&("play".equals(action)||"toggle".equals(action))){reloadPlayer();return;}
        if("play".equals(action)||"pause".equals(action)||"toggle".equals(action))startup.playbackCommand();
        execute(request,result->{if(!result.optBoolean("ok")){String message=errorMessage(result.optString("code"));controls.message(message);Toast.makeText(this,message,Toast.LENGTH_SHORT).show();showControls();}scheduleStatus(250);});
    }
    private void reloadPlayer(){buffer.resetRetry();refreshPlayer();}
    private void refreshPlayer(){if(web==null)return;resetPlayer();if(episodePlayback==null)web.reload();else loadPlaybackPage();showControls();scheduleStatus(500);}
    private void seek(int seconds){command(with(request("seekBy"),"seconds",seconds));}
    private void menu(String title,String kind){
        handler.removeCallbacks(hide);
        execute(with(request("menu"),"kind",kind),result->{
            JSONArray items=result.optJSONArray("items");
            if(!result.optBoolean("ok")||items==null||items.length()==0){String message=errorMessage(result.optString("code","unavailable"));controls.message(message);Toast.makeText(this,message,Toast.LENGTH_SHORT).show();showControls();return;}
            String[] labels=new String[items.length()];int[] indices=new int[items.length()];
            for(int i=0;i<labels.length;i++){JSONObject item=items.optJSONObject(i);labels[i]=item==null?"گزینهٔ "+(i+1):item.optString("label","گزینهٔ "+(i+1));indices[i]=item==null?i:item.optInt("index",i);}
            sheet(title,labels,result.optInt("selected",-1),index->command(with(with(request("select"),"kind",kind),"index",indices[index])));
        });
    }
    private void settingsMenu(){
        java.util.ArrayList<String> commands=new java.util.ArrayList<>(),labels=new java.util.ArrayList<>();
        for(String[] option:new String[][]{{"audio","زبان صدا"},{"quality","کیفیت پخش"},{"speed","سرعت پخش"}})if(available.optBoolean(option[0])){commands.add(option[0]);labels.add(option[1]);}
        commands.add("cursor");labels.add(remoteCursor!=null&&remoteCursor.enabled()?"حرکت با فوکوس":"نشانگر مجازی با کنترل");
        commands.add("reload");labels.add("تازه‌سازی پخش");
        sheet("تنظیمات پخش",labels.toArray(new String[0]),-1,index->handler.post(()->controls.invoke(commands.get(index))));
    }
    @Override public boolean dispatchGenericMotionEvent(MotionEvent event){
        if(!dead&&controls!=null&&menuDialog==null&&!pointer.captured()&&(event.getSource()&InputDevice.SOURCE_CLASS_POINTER)!=0&&(event.getActionMasked()==MotionEvent.ACTION_HOVER_MOVE||event.getActionMasked()==MotionEvent.ACTION_HOVER_ENTER||event.getActionMasked()==MotionEvent.ACTION_SCROLL))showControls();
        return super.dispatchGenericMotionEvent(event);
    }
    private boolean handleVideoTouch(MotionEvent event){
        if(dead||controls==null||menuDialog!=null)return false;
        int action=event.getActionMasked();
        float x=event.getX(),y=event.getY();
        boolean visible=controls.getVisibility()==View.VISIBLE;
        if(!nativeControls&&!pointer.captured())return false;
        if(action==MotionEvent.ACTION_DOWN){
            android.graphics.Rect bounds=new android.graphics.Rect();
            controls.getHitRect(bounds);
            if(!pointer.down(visible,bounds.contains((int)x,(int)y),x,y))return false;
            handler.removeCallbacks(hide);
            return true;
        }
        if(!pointer.captured())return false;
        if(action==MotionEvent.ACTION_MOVE){
            pointer.move(x,y,controls.u(20));
        }else if(action==MotionEvent.ACTION_UP){
            if(pointer.up(x,y,controls.u(20))){
                if(visible)hideControls();else showControls();
            }else if(visible)showControls();
        }else if(action==MotionEvent.ACTION_CANCEL||action==MotionEvent.ACTION_POINTER_DOWN){
            // Keep consuming the gesture until it ends, but reject multi-touch as a click.
            if(action==MotionEvent.ACTION_POINTER_DOWN)pointer.rejectClick();
            else{pointer.cancel();if(visible)showControls();}
        }
        return true;
    }
    private interface Choice{void choose(int index);}
    private void sheet(String title,String[] labels,int selected,Choice choice){
        if(dead||isFinishing())return;handler.removeCallbacks(hide);if(menuDialog!=null)menuDialog.dismiss();
        Dialog dialog=new Dialog(this);menuDialog=dialog;
        RoozApplication.secure(dialog.getWindow());
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(controls.u(22),controls.u(20),controls.u(22),controls.u(16));
        android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();bg.setColor(palette.surface);bg.setCornerRadius(controls.u(20));bg.setStroke(controls.u(1),palette.edge);panel.setBackground(bg);
        TextView heading=controls.text(title,20,palette.ink);heading.setGravity(Gravity.RIGHT);heading.setPadding(0,0,0,controls.u(16));panel.addView(heading);
        ScrollView scroll=new ScrollView(this);LinearLayout options=new LinearLayout(this);options.setOrientation(LinearLayout.VERTICAL);scroll.addView(options);panel.addView(scroll,new LinearLayout.LayoutParams(-1,controls.u(Math.min(300,labels.length*48))));
        TextView focus=null;
        for(int i=0;i<labels.length;i++){
            final int index=i;TextView item=controls.text(labels[i],15,i==selected?palette.accent:palette.ink);item.setGravity(Gravity.CENTER_VERTICAL|Gravity.RIGHT);item.setPadding(controls.u(16),0,controls.u(16),0);item.setFocusable(true);item.setClickable(true);item.setPointerIcon(PointerIcon.getSystemIcon(this,PointerIcon.TYPE_HAND));
            android.graphics.drawable.StateListDrawable states=new android.graphics.drawable.StateListDrawable();android.graphics.drawable.GradientDrawable active=new android.graphics.drawable.GradientDrawable();active.setColor(palette.accent);active.setCornerRadius(controls.u(10));states.addState(new int[]{android.R.attr.state_focused},active);states.addState(new int[]{android.R.attr.state_hovered},new android.graphics.drawable.ColorDrawable(palette.hover));states.addState(new int[]{},new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));item.setBackground(states);
            final android.graphics.drawable.Drawable marker=i==selected?getDrawable(getResources().getIdentifier("player_check","drawable",getPackageName())).mutate():null;
            if(marker!=null){marker.setBounds(0,0,controls.u(20),controls.u(20));marker.setTint(palette.accent);item.setCompoundDrawables(marker,null,null,null);item.setCompoundDrawablePadding(controls.u(12));}
            item.setOnFocusChangeListener((v,f)->{item.setTextColor(f?palette.onAccent:index==selected?palette.accent:palette.ink);if(marker!=null)marker.setTint(f?palette.onAccent:palette.accent);});
            item.setOnClickListener(v->{choice.choose(index);dialog.dismiss();});options.addView(item,new LinearLayout.LayoutParams(-1,controls.u(48)));if(i==selected||focus==null)focus=item;
        }
        TextView close=controls.text("بستن",14,palette.accent);close.setGravity(Gravity.CENTER);close.setPadding(0,controls.u(12),0,controls.u(8));close.setFocusable(true);close.setClickable(true);close.setOnClickListener(v->dialog.dismiss());close.setOnFocusChangeListener((v,f)->close.setBackgroundColor(f?palette.hover:Color.TRANSPARENT));panel.addView(close);
        dialog.setContentView(panel);dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));dialog.getWindow().setLayout(controls.u(480),-2);dialog.setOnDismissListener(d->{menuDialog=null;if(remoteCursor!=null)remoteCursor.bindRoot();showControls();});dialog.show();dialog.getWindow().setLayout(controls.u(480),-2);if(focus!=null)focus.requestFocus();if(remoteCursor!=null)remoteCursor.bindDialog(dialog);
    }
    @Override public boolean dispatchKeyEvent(KeyEvent e){
        if(remoteCursor!=null&&remoteCursor.handle(e))return true;
        if(menuDialog!=null&&menuDialog.isShowing())return super.dispatchKeyEvent(e);
        int mediaKey=e.getKeyCode();
        if(episodePlayback!=null&&(mediaKey==KeyEvent.KEYCODE_MEDIA_NEXT||mediaKey==KeyEvent.KEYCODE_MEDIA_PREVIOUS)){
            if(e.getAction()==KeyEvent.ACTION_DOWN&&e.getRepeatCount()==0)moveEpisode(mediaKey==KeyEvent.KEYCODE_MEDIA_NEXT);
            return true;
        }
        if(!nativeControls&&web!=null&&web.hasFocus())return super.dispatchKeyEvent(e);
        int k=e.getKeyCode();boolean down=e.getAction()==KeyEvent.ACTION_DOWN,up=e.getAction()==KeyEvent.ACTION_UP;
        if(k==KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE||k==KeyEvent.KEYCODE_MEDIA_PLAY||k==KeyEvent.KEYCODE_MEDIA_PAUSE||k==KeyEvent.KEYCODE_MEDIA_REWIND||k==KeyEvent.KEYCODE_MEDIA_FAST_FORWARD){
            if(down&&e.getRepeatCount()==0){if(k==KeyEvent.KEYCODE_MEDIA_REWIND||k==KeyEvent.KEYCODE_MEDIA_FAST_FORWARD)seek(k==KeyEvent.KEYCODE_MEDIA_REWIND?-10:10);else command(request(k==KeyEvent.KEYCODE_MEDIA_PLAY?"play":k==KeyEvent.KEYCODE_MEDIA_PAUSE?"pause":"toggle"));showControls();}return true;
        }
        boolean confirm=k==KeyEvent.KEYCODE_DPAD_CENTER||k==KeyEvent.KEYCODE_ENTER||k==KeyEvent.KEYCODE_NUMPAD_ENTER;
        if(confirm){
            if(confirmKey==-1&&getCurrentFocus() instanceof SeekBar)return super.dispatchKeyEvent(e);
            if(down){if(e.getRepeatCount()==0){boolean hidden=controls.getVisibility()!=View.VISIBLE;showControls();View focused=getCurrentFocus();if(focused==null||!focused.isEnabled()){controls.focusPlay();focused=getCurrentFocus();}if(focused instanceof SeekBar)return super.dispatchKeyEvent(e);if(!hidden)startup.navigated();confirmKey=k;confirmTarget=hidden?null:focused;}return true;}
            if(up&&confirmKey==k){View target=confirmTarget;confirmTarget=null;confirmKey=-1;if(!e.isCanceled()&&target!=null&&target==getCurrentFocus()&&controls.getVisibility()==View.VISIBLE&&target.isEnabled()&&target.isClickable())target.performClick();return true;}
            return super.dispatchKeyEvent(e);
        }
        if(down&&(k==KeyEvent.KEYCODE_DPAD_LEFT||k==KeyEvent.KEYCODE_DPAD_RIGHT||k==KeyEvent.KEYCODE_DPAD_UP||k==KeyEvent.KEYCODE_DPAD_DOWN)){
            boolean hidden=controls.getVisibility()!=View.VISIBLE;showControls();if(hidden){if(k==KeyEvent.KEYCODE_DPAD_LEFT||k==KeyEvent.KEYCODE_DPAD_RIGHT)seek(k==KeyEvent.KEYCODE_DPAD_LEFT?-10:10);return true;}
            startup.navigated();if(getCurrentFocus()==null||getCurrentFocus()==web)controls.focusPlay();
        }
        return super.dispatchKeyEvent(e);
    }
    @Override public void onBackPressed(){finish();}
    @SuppressWarnings("deprecation") private void immersive(){getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);}
    @Override public void onWindowFocusChanged(boolean f){super.onWindowFocusChanged(f);if(f){immersive();if(controls!=null&&controls.getVisibility()==View.VISIBLE&&menuDialog==null&&(getCurrentFocus()==null||getCurrentFocus()==web))controls.focusPlay();}}
    @Override protected void onPause(){if(remoteCursor!=null)remoteCursor.pause();paused=true;buffer.suspend();statusRequest++;statusPending=false;confirmKey=-1;confirmTarget=null;pointer.cancel();handler.removeCallbacks(tick);handler.removeCallbacks(hide);if(web!=null){execute(request("pause"),result->{});web.onPause();}super.onPause();}
    @Override protected void onResume(){super.onResume();if(!RoozApplication.session(this).isAuthorized()){finish();return;}paused=false;if(web!=null){web.onResume();scheduleStatus(0);}if(remoteCursor!=null)remoteCursor.resume();}
    @Override protected void onDestroy(){if(remoteCursor!=null)remoteCursor.destroy();dead=true;handler.removeCallbacksAndMessages(null);if(menuDialog!=null){menuDialog.setOnDismissListener(null);menuDialog.dismiss();menuDialog=null;}if(web!=null){root.removeView(web);web.destroy();web=null;}super.onDestroy();}
}
