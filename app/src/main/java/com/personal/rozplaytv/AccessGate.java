package com.personal.rozplaytv;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.security.KeyPairGenerator;
import java.security.KeyStore;

final class AccessGate {
    private static final String DEVICE_KEY="rooz-device-v1";

    private final MainActivity activity;
    private final RoozPalette palette;
    private final ScrollView scroll;
    private final LinearLayout panel;
    private final TextView status;
    private final Runnable open;
    private String deviceCode;

    AccessGate(MainActivity activity,Runnable open){
        this.activity=activity;
        this.open=open;
        palette=RoozPalette.current(activity);
        scroll=new ScrollView(activity);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(palette.background);
        panel=new LinearLayout(activity);
        panel.setGravity(Gravity.CENTER);
        panel.setOrientation(LinearLayout.VERTICAL);
        int pad=(int)(activity.getResources().getDisplayMetrics().density*18);
        panel.setPadding(pad,pad,pad,pad);
        scroll.addView(panel);
        status=new TextView(activity);
        status.setTextSize(19);
        status.setTextColor(palette.ink);
        status.setGravity(Gravity.CENTER);
        panel.addView(status);
    }

    void show(){
        activity.setContentView(scroll);
        status.setText("در حال بررسی دسترسی دستگاه…");
        new Thread(this::checkDevice,"Emrooz device access").start();
    }

    private void checkDevice(){
        try{
            if(isPublicInstall(activity)){
                onUi(this::openAuthorized);
                return;
            }
            deviceCode=localDeviceCode();
            String allowed;
            try(InputStream input=activity.getAssets().open(AccessPolicy.DEVICE_BINDING)){
                allowed=AccessPolicy.readBinding(input);
            }catch(FileNotFoundException absent){allowed="";}
            final boolean authorized=AccessPolicy.authorized(deviceCode,allowed);
            onUi(()->{if(authorized)openAuthorized();else showDeviceCode();});
        }catch(Exception unavailable){
            onUi(()->status.setText("حافظهٔ امن دستگاه در دسترس نیست. برنامه را دوباره باز کن."));
        }
    }

    private static KeyStore keyStore()throws Exception{
        KeyStore store=KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        return store;
    }

    private static synchronized String localDeviceCode()throws Exception{
        KeyStore store=keyStore();
        if(!store.isKeyEntry(DEVICE_KEY)){
            KeyPairGenerator generator=KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC,"AndroidKeyStore");
            generator.initialize(new KeyGenParameterSpec.Builder(DEVICE_KEY,KeyProperties.PURPOSE_SIGN)
                .setDigests(KeyProperties.DIGEST_SHA256).setKeySize(256).build());
            generator.generateKeyPair();
        }
        return AccessPolicy.deviceCode(store.getCertificate(DEVICE_KEY).getPublicKey().getEncoded());
    }

    static boolean matchesUpdate(Context context,java.io.File apk)throws Exception{
        boolean installedPublic=isPublicInstall(context);
        return AccessPolicy.matchesUpdate(apk,installedPublic,installedPublic?null:localDeviceCode());
    }

    private static boolean isPublicInstall(Context context)throws IOException{
        try(InputStream input=context.getAssets().open(AccessPolicy.PUBLIC_INSTALL)){
            return AccessPolicy.isPublicMarker(input);
        }catch(FileNotFoundException absent){return false;}
    }

    private void showDeviceCode(){
        status.setText("این دستگاه هنوز فعال نشده است. برای دریافت نسخهٔ مخصوص تلویزیون، کد دستگاه را بفرست.");
        TextView code=new TextView(activity);
        code.setText(deviceCode);
        code.setTextDirection(View.TEXT_DIRECTION_LTR);
        code.setTextSize(24);
        code.setTextColor(palette.accent);
        code.setGravity(Gravity.CENTER);
        panel.addView(code);
        Button close=new Button(activity);
        close.setText("خروج");
        palette.apply(close);
        close.setOnClickListener(v->activity.finish());
        panel.addView(close);
        close.requestFocus();
    }

    private void openAuthorized(){
        RoozApplication.session(activity).authorize();
        open.run();
    }

    private void onUi(Runnable task){
        activity.runOnUiThread(()->{if(!activity.isDestroyed()&&!activity.isFinishing())task.run();});
    }
}
