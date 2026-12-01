package com.personal.rozplaytv;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import android.view.Window;
import android.view.WindowManager;

public final class RoozApplication extends Application implements Application.ActivityLifecycleCallbacks {
    private int started;
    private volatile boolean unlocked;

    @Override public void onCreate(){
        super.onCreate();
        registerActivityLifecycleCallbacks(this);
    }

    boolean isUnlocked(){return unlocked;}
    void unlock(){unlocked=true;}

    static RoozApplication session(Activity activity){return (RoozApplication)activity.getApplication();}
    static void secure(Window window){window.addFlags(WindowManager.LayoutParams.FLAG_SECURE);}

    @Override public void onActivityCreated(Activity activity,Bundle state){}
    @Override public void onActivityStarted(Activity activity){started++;}
    @Override public void onActivityResumed(Activity activity){}
    @Override public void onActivityPaused(Activity activity){}
    @Override public void onActivityStopped(Activity activity){
        if(--started==0)unlocked=false;
    }
    @Override public void onActivitySaveInstanceState(Activity activity,Bundle state){}
    @Override public void onActivityDestroyed(Activity activity){}
}
