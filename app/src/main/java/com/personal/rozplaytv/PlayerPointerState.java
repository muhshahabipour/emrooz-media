package com.personal.rozplaytv;

/** Classifies clicks on the video surface without intercepting the player controls. */
final class PlayerPointerState {
    private boolean captured,click;
    private float downX,downY;

    boolean down(boolean visible,boolean insideControls,float x,float y){
        captured=!visible||!insideControls;
        click=captured;
        downX=x;
        downY=y;
        return captured;
    }

    void move(float x,float y,float threshold){
        if(Math.hypot(x-downX,y-downY)>threshold)click=false;
    }

    boolean up(float x,float y,float threshold){
        move(x,y,threshold);
        boolean result=captured&&click;
        cancel();
        return result;
    }

    void rejectClick(){click=false;}
    boolean captured(){return captured;}
    void cancel(){captured=false;click=false;}
}
