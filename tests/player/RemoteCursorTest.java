package com.personal.rozplaytv;

public final class RemoteCursorTest {
    static int checks;
    static void check(boolean value,String label){checks++;if(!value)throw new AssertionError(label);}
    public static void main(String[] args){
        RemoteCursorState cursor=new RemoteCursorState();cursor.setBounds(1280,720);
        float initial=cursor.x();cursor.key(RemoteCursorState.RIGHT,true);cursor.step(40);
        check(cursor.x()>initial&&cursor.press(),"Fresh cursor moves and clicks by default without opt-in");cursor.release();cursor.cancel();cursor.setEnabled(false);
        check(!cursor.press(),"Explicitly disabled cursor cannot click");cursor.setEnabled(true);cursor.setPosition(300,300);
        cursor.key(RemoteCursorState.RIGHT,true);cursor.step(40);float first=cursor.x()-300;
        check(first>0&&first<30,"Short taps make precise cursor movement");
        for(int i=0;i<20;i++)cursor.step(40);float before=cursor.x();cursor.step(40);
        check(cursor.x()-before>first,"Held direction accelerates");cursor.key(RemoteCursorState.RIGHT,false);before=cursor.x();cursor.step(40);
        check(cursor.x()==before&&!cursor.moving(),"Key release stops movement");
        check(cursor.press(),"First OK starts press");check(!cursor.press(),"Held OK cannot start duplicate press");
        cursor.key(RemoteCursorState.DOWN,true);float y=cursor.y();cursor.step(40);check(cursor.pressed()&&cursor.y()>y,"Held OK permits drag movement");
        check(cursor.release()&&!cursor.release(),"Only one up per press");cursor.cancel();check(!cursor.moving(),"Pause cancels motion");
        cursor.setPosition(1270,700);cursor.key(RemoteCursorState.DOWN,true);RemoteCursorState.Step edge=cursor.step(50);
        check(edge.y<=708&&edge.scrollY>0,"Bottom boundary emits vertical scroll without leaving screen");
        cursor.cancel();cursor.setPosition(12,12);cursor.key(RemoteCursorState.LEFT,true);edge=cursor.step(50);
        check(edge.x>=12&&edge.scrollX<0,"Left boundary emits horizontal scroll");
        cursor.setBounds(480,300);check(cursor.x()>=0&&cursor.x()<=480&&cursor.y()<=300,"Dialog resize clamps cursor");
        cursor.press();cursor.setEnabled(false);check(!cursor.pressed()&&!cursor.moving(),"Disabling clears held keys and drag");
        cursor.setEnabled(true);cursor.setPosition(200,150);cursor.key(RemoteCursorState.RIGHT,true);before=cursor.x();cursor.step(10000);
        check(cursor.x()-before<60,"Delayed frame cannot jump across screen");
        cursor.cancel();cursor.key(RemoteCursorState.LEFT,true);cursor.key(RemoteCursorState.RIGHT,true);before=cursor.x();cursor.step(40);
        check(cursor.x()==before,"Opposing keys cancel horizontal movement");
        cursor.cancel();cursor.setBounds(1280,720);cursor.setPosition(300,300);cursor.key(RemoteCursorState.UP,true);cursor.step(40);
        check(cursor.y()<300,"Up key moves the pointer upward before reaching the edge");
        cursor.setPosition(300,12);edge=cursor.step(40);check(edge.y==12&&edge.scrollY<0,"Top boundary emits upward scrolling");
        cursor.cancel();cursor.setEnabled(true);cursor.setOverlayVisible(false);
        check(!cursor.visible()&&cursor.enabled(),"Auto-hiding the pointer preserves enabled input mode");
        cursor.setPosition(300,300);cursor.key(RemoteCursorState.RIGHT,true);cursor.step(40);
        check(cursor.x()>300,"Hidden overlay does not disable remote movement used to reveal controls");cursor.cancel();
        cursor.setOverlayVisible(true);check(cursor.visible(),"Showing controls can restore the pointer");
        cursor.setEnabled(false);cursor.setOverlayVisible(false);cursor.setOverlayVisible(true);
        check(!cursor.visible()&&!cursor.enabled(),"Showing the overlay never enables a manually disabled pointer");
        System.out.println("Remote cursor: "+checks+" checks passed");
    }
}
