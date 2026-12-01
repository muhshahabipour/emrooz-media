package com.personal.rozplaytv;

/** Tracks stalled startup separately from a stall during playback. */
final class PlayerBufferState {
    private static final long STALL_AFTER=18000;
    private double position=Double.NaN;
    private long stalledSince=-1;
    private boolean progressed,retried;

    void pageLoaded(){
        position=Double.NaN;
        stalledSince=-1;
        progressed=false;
    }

    void resetRetry(){retried=false;}
    void suspend(){stalledSince=-1;}

    boolean stalled(String state,double current,long now){
        if(!"playing".equals(state)&&!"buffering".equals(state)){
            stalledSince=-1;
            position=current;
            return false;
        }
        if(Double.isFinite(current)&&(!Double.isFinite(position)||Math.abs(current-position)>=0.25)){
            if(Double.isFinite(position)&&"playing".equals(state)&&current>position)progressed=true;
            position=current;
            stalledSince=now;
        }else if(stalledSince<0)stalledSince=now;
        return now-stalledSince>=STALL_AFTER;
    }

    boolean takeStartupRetry(){
        if(progressed||retried)return false;
        retried=true;
        return true;
    }
}
