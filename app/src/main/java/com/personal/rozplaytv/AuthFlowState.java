package com.personal.rozplaytv;

/** Bounded, generation-aware login verification. No URLs or credentials are retained. */
final class AuthFlowState {
    static final int STALE=0,WAIT=1,FORM=2,RETRY=3,SUCCESS=4;
    private int generation,observations;
    private boolean callback,finished,error;
    int start(boolean callback){if(finished)return -1;this.callback=callback;observations=0;error=false;return ++generation;}
    int generation(){return generation;}
    boolean current(int ticket){return ticket==generation&&!finished&&!error;}
    int resolve(int ticket,boolean authenticated){
        if(!current(ticket))return STALE;
        if(authenticated){finished=true;return SUCCESS;}
        if(!callback)return FORM;
        if(++observations<3)return WAIT;
        error=true;return RETRY;
    }
    boolean fail(int ticket){if(!current(ticket))return false;error=true;return true;}
    void cancel(){finished=true;++generation;}
}
