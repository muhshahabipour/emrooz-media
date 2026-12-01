package com.personal.rozplaytv;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.text.InputFilter;
import android.text.InputType;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.crypto.KeyGenerator;
import javax.crypto.Mac;
import javax.crypto.SecretKey;

final class AccessGate {
    private static final Object PIN_LOCK=new Object();
    private static final String DEVICE_KEY="rooz-device-v1";
    private static final String PIN_KEY="rooz-pin-v1";

    private final MainActivity activity;
    private final SharedPreferences preferences;
    private final RoozPalette palette;
    private final AtomicBoolean checking=new AtomicBoolean();
    private final ScrollView scroll;
    private final LinearLayout panel;
    private final TextView status;
    private final Runnable open;
    private String deviceCode;

    AccessGate(MainActivity activity,Runnable open){
        this.activity=activity;
        this.open=open;
        palette=RoozPalette.current(activity);
        preferences=activity.getSharedPreferences("rooz-access",Context.MODE_PRIVATE);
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
        new Thread(this::checkDevice,"Rooz device access").start();
    }

    private void checkDevice(){
        try{
            if(isPublicInstall(activity)){
                onUi(this::showPin);
                return;
            }
            deviceCode=localDeviceCode();
            String allowed;
            try(InputStream input=activity.getAssets().open(AccessPolicy.DEVICE_BINDING)){
                allowed=AccessPolicy.readBinding(input);
            }catch(FileNotFoundException absent){allowed="";}
            final boolean authorized=AccessPolicy.authorized(deviceCode,allowed);
            onUi(()->{if(authorized)showPin();else showDeviceCode();});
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

    private void showPin(){
        panel.removeViews(1,panel.getChildCount()-1);
        boolean setup=!preferences.contains("pin");
        status.setText(setup?"برای برنامه یک PIN شش تا دوازده رقمی تعیین کن.":"PIN برنامه را وارد کن.");
        EditText pin=pinField("PIN");
        EditText confirm=setup?pinField("تکرار PIN"):null;
        Button submit=new Button(activity);
        submit.setText(setup?"ثبت و ورود":"باز کردن");
        palette.apply(submit);
        submit.setFilterTouchesWhenObscured(true);
        panel.addView(submit);
        View.OnClickListener attempt=v->{
            String digits=pin.getText().toString();
            if(!AccessPolicy.validPin(digits)){
                status.setText("PIN باید شش تا دوازده رقم باشد.");
                return;
            }
            if(setup&&!digits.equals(confirm.getText().toString())){
                status.setText("دو PIN یکسان نیستند.");
                return;
            }
            if(!checking.compareAndSet(false,true))return;
            pin.setText("");
            if(confirm!=null)confirm.setText("");
            submit.setEnabled(false);
            new Thread(()->verifyPin(digits,submit),"Rooz PIN").start();
        };
        submit.setOnClickListener(attempt);
        EditText last=setup?confirm:pin;
        last.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI|EditorInfo.IME_ACTION_DONE);
        last.setOnEditorActionListener((v,action,event)->{
            if(action!=EditorInfo.IME_ACTION_DONE)return false;
            submit.performClick();
            return true;
        });
        pin.requestFocus();
    }

    private EditText pinField(String label){
        EditText field=new EditText(activity);
        field.setHint(label);
        field.setTextColor(palette.ink);
        field.setHintTextColor(palette.muted);
        field.setBackgroundTintList(android.content.res.ColorStateList.valueOf(palette.accent));
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        field.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        field.setFilterTouchesWhenObscured(true);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(12)});
        panel.addView(field,new LinearLayout.LayoutParams((int)(activity.getResources().getDisplayMetrics().density*245),-2));
        return field;
    }

    private String checkPin(String digits)throws Exception{
        boolean setup=!preferences.contains("pin");
        long now=System.currentTimeMillis();
        long remaining=preferences.getLong("retryAt",0)-now;
        if(remaining>0)return "برای تلاش دوباره "+((remaining+999)/1000)+" ثانیه صبر کن.";
        KeyStore store=keyStore();
        if(setup&&!store.isKeyEntry(PIN_KEY)){
            KeyGenerator generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256,"AndroidKeyStore");
            generator.init(new KeyGenParameterSpec.Builder(PIN_KEY,KeyProperties.PURPOSE_SIGN).build());
            generator.generateKey();
        }
        SecretKey key=(SecretKey)store.getKey(PIN_KEY,null);
        Mac mac=Mac.getInstance("HmacSHA256");
        mac.init(key);
        byte[] actual=mac.doFinal(digits.getBytes(StandardCharsets.US_ASCII));
        SharedPreferences.Editor edit=preferences.edit();
        if(setup)edit.putString("pin",Base64.encodeToString(actual,Base64.NO_WRAP));
        if(setup||MessageDigest.isEqual(actual,Base64.decode(preferences.getString("pin",""),Base64.NO_WRAP))){
            if(!edit.remove("failures").remove("retryAt").commit())throw new IOException("PIN state");
            return null;
        }
        int failures=Math.min(12,preferences.getInt("failures",0)+1);
        long wait=AccessPolicy.cooldownMillis(failures);
        if(!edit.putInt("failures",failures).putLong("retryAt",now+wait).commit())throw new IOException("PIN state");
        return wait==0?"PIN اشتباه است.":"PIN اشتباه است. "+(wait/1000)+" ثانیه صبر کن.";
    }

    private void verifyPin(String digits,Button submit){
        String result;
        try{synchronized(PIN_LOCK){result=checkPin(digits);}}
        catch(Exception unavailable){result="بررسی PIN انجام نشد. برنامه را دوباره باز کن.";}
        final String error=result;
        onUi(()->{
            checking.set(false);
            submit.setEnabled(true);
            if(error!=null){status.setText(error);return;}
            if(!activity.isAccessForeground()){
                showPin();
                return;
            }
            InputMethodManager keyboard=(InputMethodManager)activity.getSystemService(Context.INPUT_METHOD_SERVICE);
            keyboard.hideSoftInputFromWindow(submit.getWindowToken(),0);
            RoozApplication.session(activity).unlock();
            open.run();
        });
    }

    private void onUi(Runnable task){
        activity.runOnUiThread(()->{if(!activity.isDestroyed()&&!activity.isFinishing())task.run();});
    }
}
