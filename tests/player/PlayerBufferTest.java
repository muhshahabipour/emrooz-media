package com.personal.rozplaytv;

public final class PlayerBufferTest {
    public static void main(String[] args){
        PlayerBufferState state=new PlayerBufferState();
        check(!state.stalled("buffering",0,100),"Startup buffering gets time to load");
        check(state.stalled("buffering",0,18100),"Stationary startup reaches the stall limit");
        check(state.takeStartupRetry(),"One automatic reload is available");
        state.pageLoaded();
        check(!state.stalled("buffering",Double.NaN,20000),"Reload starts a new timer");
        check(state.stalled("buffering",Double.NaN,38000),"Missing position cannot wait forever");
        check(!state.takeStartupRetry(),"Reload does not lead to an automatic retry loop");
        state.pageLoaded();
        state.resetRetry();
        check(!state.stalled("playing",0,40000),"A new play attempt starts a new timer");
        check(!state.stalled("playing",1.5,41500),"Progress resets the stall timer");
        check(state.stalled("playing",1.5,59500),"A playing state can stall too");
        check(!state.takeStartupRetry(),"An in-progress movie is not restarted");
        check(!state.stalled("paused",1.5,60000),"Explicit pause clears the timer");
        check(!state.stalled("buffering",1.5,90000),"Resuming starts timing again");
        state.suspend();
        check(!state.stalled("buffering",1.5,120000),"Background time cannot trigger a stall");
        System.out.println("Player buffering: 13 checks passed");
    }

    private static void check(boolean condition,String message){
        if(!condition)throw new AssertionError(message);
    }
}
