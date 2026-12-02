package com.personal.rozplaytv;

import android.app.Activity;
import android.app.Application;
import android.view.Window;
import android.view.WindowManager;

public final class RoozApplication extends Application {
    private volatile boolean authorized;
    private EpisodePlaylist.Playback playback;

    boolean isAuthorized(){return authorized;}
    void authorize(){authorized=true;}

    void preparePlayback(EpisodePlaylist.Playback selected){playback=selected;}
    EpisodePlaylist.Playback playback(String id){
        return playback!=null&&playback.id.equals(id)?playback:null;
    }

    static RoozApplication session(Activity activity){return (RoozApplication)activity.getApplication();}
    static void secure(Window window){window.addFlags(WindowManager.LayoutParams.FLAG_SECURE);}
}
