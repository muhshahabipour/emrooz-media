package com.personal.rozplaytv;
public final class AuthFlowTest {
    static int checks;
    static void check(boolean value,String text){checks++;if(!value)throw new AssertionError(text);}
    public static void main(String[] args){
        AuthFlowState flow=new AuthFlowState();int form=flow.start(false);
        check(flow.resolve(form,false)==AuthFlowState.FORM,"Unauthenticated login form stays open for user input");
        int callback=flow.start(true);
        check(flow.resolve(callback,false)==AuthFlowState.WAIT,"Callback allows a bounded wait for session DOM");
        check(flow.resolve(callback,false)==AuthFlowState.WAIT,"Second callback observation stays in verification");
        check(flow.resolve(callback,false)==AuthFlowState.RETRY,"Unverified callback shows retry instead of a login redirect loop");
        check(flow.resolve(callback,true)==AuthFlowState.STALE,"A failed navigation cannot later auto-complete");
        int next=flow.start(false);check(flow.resolve(callback,true)==AuthFlowState.STALE,"Late previous-page verification cannot complete new navigation");
        check(flow.resolve(next,true)==AuthFlowState.SUCCESS,"Verified session completes login");
        check(flow.resolve(next,true)==AuthFlowState.STALE,"Success is delivered only once");
        flow=new AuthFlowState();int ticket=flow.start(true);flow.cancel();check(flow.resolve(ticket,true)==AuthFlowState.STALE,"Cancellation cannot turn into late login success");
        flow=new AuthFlowState();ticket=flow.start(false);check(flow.fail(ticket),"Current network failure becomes a visible error");check(flow.resolve(ticket,true)==AuthFlowState.STALE,"Page-finished after a network error cannot hide the error");
        check(!flow.fail(ticket-1),"Old failures cannot replace a newer page");
        System.out.println("Auth flow: "+checks+" checks passed");
    }
}
