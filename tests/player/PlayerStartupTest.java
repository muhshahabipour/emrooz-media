package com.personal.rozplaytv;

public final class PlayerStartupTest {
    private static int checks;
    private static void check(boolean value,String label){checks++;if(!value)throw new AssertionError(label);}
    public static void main(String[] args){
        PlayerStartupState state=new PlayerStartupState();
        check(!state.takePlayFocus(false,true,true,false),"No handoff before play is ready");
        check(state.takePlayFocus(true,true,true,false),"Initial fallback Back focus moves to primary Play once ready");
        check(!state.takePlayFocus(true,true,true,false),"Later polls never steal focus");
        state.loading();state.navigated();
        check(!state.takePlayFocus(true,true,true,false),"User arrow navigation preserves chosen focus");
        state.loading();check(!state.takePlayFocus(true,true,false,false),"Hidden controls do not steal focus");
        state.loading();check(!state.takePlayFocus(true,true,true,true),"Open menu keeps its focus");
        state.loading();check(!state.takePlayFocus(true,false,true,false),"Existing non-default focus stays where user put it");
        state.loading();check(!state.shouldAutoStart(false),"Loading cannot auto-start");
        state.playbackCommand();check(!state.shouldAutoStart(true),"Explicit Pause before readiness suppresses autoplay");
        state.loading();check(state.shouldAutoStart(true),"New navigation can auto-start once");
        check(!state.shouldAutoStart(true),"Readiness polling cannot start twice");
        System.out.println("Player startup: "+checks+" checks passed");
    }
}
