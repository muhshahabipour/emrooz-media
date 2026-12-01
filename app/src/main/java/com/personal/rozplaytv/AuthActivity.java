package com.personal.rozplaytv;

import android.app.*;
import android.os.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.webkit.*;
import android.widget.*;

/** Official authentication only; no app bridge and no credential interception. */
public final class AuthActivity extends Activity {
    private static final String LOGIN=SitePolicy.ORIGIN+"/user/login/";
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final AuthFlowState flow=new AuthFlowState();
    private WebView web;private RemoteCursorController cursor;private Button cursorToggle,retry;
    private TextView status,heading,description;private LinearLayout skeleton;private FrameLayout overlay;
    private boolean lightTheme;private Typeface font;private float scale;private boolean finishing,formVisible,paused,pageFinished;
    private Runnable sessionPoll;private int verifyingTicket=-1;
    private int pageTicket;private String activeUrl="";
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        RoozApplication.secure(getWindow());
        if(!RoozApplication.session(this).isUnlocked()){finish();return;}
        scale=getResources().getDisplayMetrics().widthPixels/1280f;
        lightTheme=getSharedPreferences(MainActivity.APPEARANCE_PREFERENCES,MODE_PRIVATE).getBoolean(MainActivity.LIGHT_THEME,false);
        font=Typeface.createFromAsset(getAssets(),"vazirmatn-medium.ttf");
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(lightTheme?0xfff6f1e7:0xff111316);
        LinearLayout bar=new LinearLayout(this);bar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);bar.setGravity(Gravity.CENTER_VERTICAL);bar.setPadding(u(24),u(10),u(24),u(10));
        Button cancel=action("انصراف",v->cancelLogin());bar.addView(cancel,new LinearLayout.LayoutParams(u(120),u(48)));
        cursorToggle=action("نشانگر روشن",v->{if(cursor!=null)cursor.toggle();});LinearLayout.LayoutParams toggleSize=new LinearLayout.LayoutParams(u(160),u(48));toggleSize.leftMargin=u(10);bar.addView(cursorToggle,toggleSize);
        LinearLayout labels=new LinearLayout(this);labels.setOrientation(LinearLayout.VERTICAL);labels.setGravity(Gravity.RIGHT);
        labels.addView(text("ورود به دانلود روز",22,foreground()));status=text("در حال آماده‌سازی فرم ورود…",lightTheme?16:14,lightTheme?0xff53463c:0xffc6c1b6);status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);labels.addView(status);
        bar.addView(labels,new LinearLayout.LayoutParams(0,-2,1));root.addView(bar,new LinearLayout.LayoutParams(-1,u(86)));
        FrameLayout body=new FrameLayout(this);web=new WebView(this);web.setBackgroundColor(Color.WHITE);body.addView(web,new FrameLayout.LayoutParams(-1,-1));
        overlay=new FrameLayout(this);overlay.setBackgroundColor(lightTheme?0xfff6f1e7:0xff111316);
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setGravity(Gravity.RIGHT);panel.setPadding(u(24),u(24),u(24),u(24));panel.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        heading=text("در حال آماده‌سازی فرم ورود",24,foreground());panel.addView(heading,new LinearLayout.LayoutParams(-1,-2));
        description=text("پس از تأیید ورود، خودکار به همان صفحهٔ برنامه برمی‌گردی.",lightTheme?18:16,lightTheme?0xff53463c:0xffc6c1b6);description.setPadding(0,u(12),0,u(20));panel.addView(description,new LinearLayout.LayoutParams(-1,-2));
        skeleton=new LinearLayout(this);skeleton.setOrientation(LinearLayout.VERTICAL);skeleton.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        for(int i=0;i<3;i++){View placeholder=new View(this);placeholder.setBackground(surface(lightTheme?0xffecdfcf:(i==2?0xff3e2e21:0xff27282b)));LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(-1,u(52));size.bottomMargin=u(14);skeleton.addView(placeholder,size);}panel.addView(skeleton);
        retry=action("تلاش دوباره",v->loadLogin());retry.setVisibility(View.GONE);panel.addView(retry,new LinearLayout.LayoutParams(-1,u(50)));
        overlay.addView(panel,new FrameLayout.LayoutParams(u(650),-2,Gravity.CENTER));body.addView(overlay,new FrameLayout.LayoutParams(-1,-1));root.addView(body,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);
        cursor=new RemoteCursorController(this,root,new RemoteCursorController.Listener(){public void changed(boolean enabled){cursorToggle.setText(enabled?"نشانگر روشن":"نشانگر مجازی");}public void interacted(){}});
        cursorToggle.setText(cursor.enabled()?"نشانگر روشن":"نشانگر مجازی");
        WebSettings settings=web.getSettings();settings.setJavaScriptEnabled(true);settings.setDomStorageEnabled(true);settings.setAllowFileAccess(false);settings.setAllowContentAccess(false);settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        CookieManager.getInstance().setAcceptCookie(true);CookieManager.getInstance().setAcceptThirdPartyCookies(web,false);
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest request){return route(request.getUrl().toString(),!request.hasGesture());}
            @Override public boolean shouldOverrideUrlLoading(WebView v,String url){return route(url,true);}
            @Override public void onPageStarted(WebView v,String url,android.graphics.Bitmap icon){beginNavigation(url);}
            @Override public void onPageFinished(WebView v,String url){
                if(finishing||!flow.current(pageTicket)||!samePage(url,v.getUrl()))return;
                if(!SitePolicy.authFlow(url,true)){if(flow.fail(pageTicket))showFailure("مسیر برگشت ورود معتبر نیست. دوباره تلاش کن.");return;}
                // Android may report only the final redirect URL in onPageFinished.
                if(!samePage(url,activeUrl))beginNavigation(url);
                pageFinished=true;checkSession(pageTicket);
            }
            @Override public void onReceivedError(WebView v,WebResourceRequest request,WebResourceError error){if(request.isForMainFrame()&&(samePage(request.getUrl().toString(),activeUrl)||samePage(request.getUrl().toString(),v.getUrl()))&&flow.fail(pageTicket))showFailure("ارتباط با صفحهٔ ورود برقرار نشد. دوباره تلاش کن.");}
            @Override public void onReceivedHttpError(WebView v,WebResourceRequest request,WebResourceResponse response){if(request.isForMainFrame()&&(samePage(request.getUrl().toString(),activeUrl)||samePage(request.getUrl().toString(),v.getUrl()))&&flow.fail(pageTicket))showFailure("سایت نتوانست ورود را ادامه دهد. دوباره تلاش کن.");}
        });
        web.setWebChromeClient(new WebChromeClient());loadLogin();
    }
    private void beginNavigation(String url){
        activeUrl=url;pageFinished=false;pageTicket=flow.start(SitePolicy.authLanding(url));if(pageTicket<0)return;
        if(sessionPoll!=null)handler.removeCallbacks(sessionPoll);sessionPoll=null;
        showLoading(SitePolicy.authLanding(url));final int ticket=pageTicket;
        handler.postDelayed(()->{if(!formVisible&&flow.fail(ticket)){web.stopLoading();showFailure("پاسخ ورود دریافت نشد. اتصال را بررسی کن و دوباره تلاش کن.");}},20000);
    }
    private void scheduleCheck(int ticket,long delay){
        if(sessionPoll!=null)handler.removeCallbacks(sessionPoll);
        sessionPoll=()->{sessionPoll=null;checkSession(ticket);};handler.postDelayed(sessionPoll,delay);
    }

    private boolean route(String url,boolean redirect){
        if(SitePolicy.authFlow(url,redirect))return false;
        if(flow.fail(pageTicket))showFailure("این مسیرِ ادامهٔ ورود پشتیبانی نمی‌شود. به صفحهٔ ورود برگرد و دوباره تلاش کن.");
        return true;
    }
    private boolean samePage(String left,String right){try{return SitePolicy.siteUrl(left).equals(SitePolicy.siteUrl(right));}catch(Exception invalid){return false;}}
    private void loadLogin(){if(finishing)return;showLoading(false);web.loadUrl(LOGIN);}
    private void checkSession(final int ticket){
        if(finishing||paused||isDestroyed()||!flow.current(ticket)||verifyingTicket==ticket)return;
        if(sessionPoll!=null)handler.removeCallbacks(sessionPoll);sessionPoll=null;
        try{SitePolicy.siteUrl(web.getUrl());}catch(Exception invalid){if(flow.fail(ticket))showFailure("صفحهٔ ورود معتبر نیست. دوباره تلاش کن.");return;}
        // Only the official page's boolean session indicator leaves WebView.
        verifyingTicket=ticket;
        web.evaluateJavascript("!!document.querySelector('a[href*=\"/user/logout\"]')",value->{
            if(verifyingTicket==ticket)verifyingTicket=-1;
            int result=flow.resolve(ticket,"true".equals(value));
            if(result==AuthFlowState.SUCCESS){finishing=true;CookieManager.getInstance().flush();setResult(RESULT_OK);finish();}
            else if(result==AuthFlowState.WAIT){scheduleCheck(ticket,500);}
            else if(result==AuthFlowState.RETRY){showFailure("تأیید ورود کامل نشد. می‌توانی دوباره وارد شوی یا به برنامه برگردی.");}
            else if(result==AuthFlowState.FORM){formVisible=true;overlay.setVisibility(View.GONE);web.setVisibility(View.VISIBLE);status.setText("اطلاعات حساب را وارد کن؛ بازگشت به برنامه خودکار است.");scheduleCheck(ticket,1000);}
        });
    }
    private void showLoading(boolean callback){
        formVisible=false;web.setVisibility(View.INVISIBLE);overlay.setVisibility(View.VISIBLE);retry.setVisibility(View.GONE);skeleton.setVisibility(callback?View.GONE:View.VISIBLE);
        heading.setText(callback?"در حال تأیید ورود":"در حال آماده‌سازی فرم ورود");status.setText(callback?"تأیید ورود و بازگشت به برنامه…":"در حال دریافت فرم ورود…");description.setText(callback?"پس از تأیید حساب، به همان صفحهٔ قبلی برمی‌گردی.":"اطلاعات ورود را فقط در فرم رسمی سایت وارد کن.");
    }
    private void showFailure(String message){formVisible=false;web.setVisibility(View.INVISIBLE);overlay.setVisibility(View.VISIBLE);skeleton.setVisibility(View.GONE);retry.setVisibility(View.VISIBLE);heading.setText("ورود کامل نشد");status.setText("تلاش دوباره یا بازگشت به برنامه");description.setText(message);retry.requestFocus();}
    private void cancelLogin(){if(finishing)return;finishing=true;flow.cancel();setResult(RESULT_CANCELED);finish();}
    private int foreground(){return lightTheme?0xff24201d:0xfff6f1e7;}
    private int u(int value){return Math.max(1,Math.round(value*scale));}
    private TextView text(String value,int size,int color){TextView label=new TextView(this);label.setText(value);label.setTypeface(font);label.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,u(size));label.setTextColor(color);label.setGravity(Gravity.RIGHT);return label;}
    private GradientDrawable surface(int color){GradientDrawable background=new GradientDrawable();background.setColor(color);background.setCornerRadius(u(10));return background;}
    private Button action(String label,View.OnClickListener listener){Button button=new Button(this);button.setText(label);button.setAllCaps(false);button.setTypeface(font);button.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,u(lightTheme?17:15));button.setTextColor(foreground());android.graphics.drawable.StateListDrawable states=new android.graphics.drawable.StateListDrawable();states.addState(new int[]{android.R.attr.state_focused},surface(lightTheme?0xffe6c8ae:0xff64472f));states.addState(new int[]{android.R.attr.state_hovered},surface(lightTheme?0xffece0d2:0xff3a2f24));states.addState(new int[]{},surface(lightTheme?0xffede3d6:0xff27282b));button.setBackground(states);button.setOnClickListener(listener);return button;}
    @Override public boolean dispatchKeyEvent(KeyEvent event){if(cursor!=null&&cursor.handle(event))return true;return super.dispatchKeyEvent(event);}
    @Override public void onBackPressed(){boolean entry=true;try{entry=java.net.URI.create(SitePolicy.siteUrl(web.getUrl())).getPath().matches("/user/login/?");}catch(Exception ignored){}if(formVisible&&!entry&&web.canGoBack())web.goBack();else cancelLogin();}
    @Override protected void onPause(){paused=true;if(cursor!=null)cursor.pause();if(web!=null){web.onPause();CookieManager.getInstance().flush();}super.onPause();}
    @Override protected void onResume(){super.onResume();if(!RoozApplication.session(this).isUnlocked()){finish();return;}paused=false;if(web!=null)web.onResume();if(cursor!=null){cursor.resume();cursorToggle.setText(cursor.enabled()?"نشانگر روشن":"نشانگر مجازی");}if(pageFinished)checkSession(pageTicket);}
    @Override protected void onDestroy(){flow.cancel();handler.removeCallbacksAndMessages(null);if(cursor!=null)cursor.destroy();if(web!=null){((android.view.ViewGroup)web.getParent()).removeView(web);web.destroy();web=null;}super.onDestroy();}
}
