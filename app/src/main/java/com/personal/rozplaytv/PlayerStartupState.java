package com.personal.rozplaytv;

/** Startup intent and one-time focus handoff; independent of Android rendering. */
final class PlayerStartupState {
    private boolean waitingFocus=true,userNavigated,autoStarted,manualPlayback;
    void loading(){waitingFocus=true;userNavigated=false;autoStarted=false;manualPlayback=false;}
    void navigated(){userNavigated=true;}
    void playbackCommand(){manualPlayback=true;}
    boolean shouldAutoStart(boolean canPlay){
        if(!canPlay||autoStarted||manualPlayback)return false;
        autoStarted=true;return true;
    }
    boolean takePlayFocus(boolean canPlay,boolean fallbackFocused,boolean visible,boolean menuOpen){
        if(!waitingFocus||!canPlay)return false;
        waitingFocus=false;
        return !userNavigated&&fallbackFocused&&visible&&!menuOpen;
    }
}
