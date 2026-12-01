package com.personal.rozplaytv;

public final class PlayerPointerTest {
    static int checks;
    static void check(boolean value,String message){checks++;if(!value)throw new AssertionError(message);}
    public static void main(String[] args){
        PlayerPointerState pointer=new PlayerPointerState();
        check(pointer.down(false,false,100,100),"Hidden controls capture first click to reveal");
        check(pointer.up(100,100,20),"A click with controls hidden requests a visibility change on release");
        check(pointer.down(true,false,100,100),"Visible video click is captured by the controls visibility handler");
        check(pointer.up(100,100,20),"A click with controls visible also requests a visibility change");
        check(!pointer.up(100,100,20),"Duplicate release cannot toggle twice");
        check(!pointer.down(true,true,100,100),"Buttons and timeline retain normal Android touch handling");
        check(!pointer.up(100,100,20),"Timeline click never toggles control visibility");
        pointer.down(true,false,100,100);pointer.move(150,100,20);
        check(!pointer.up(100,100,20),"Dragging off and back is not a click");
        pointer.down(false,false,100,100);pointer.move(150,100,20);
        check(!pointer.up(150,100,20),"Dragging with controls hidden does not show them");
        pointer.down(true,false,100,100);pointer.cancel();
        check(!pointer.up(100,100,20),"Cancelled gesture cannot change visibility");
        System.out.println("Player pointer: "+checks+" checks passed");
    }
}
