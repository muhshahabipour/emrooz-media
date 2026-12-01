package com.personal.rozplaytv;

/** Ordinary remote movement/click state, independent of Android event dispatch. */
final class RemoteCursorState {
    static final int LEFT=-1,RIGHT=1,UP=-2,DOWN=2;
    private float width=1280,height=720,x=640,y=360;
    private boolean enabled=true,pressed,left,right,up,down;
    private long held;
    private boolean overlayVisible=true;
    static final class Step {
        final float x,y,scrollX,scrollY;final boolean moved;
        Step(float x,float y,float sx,float sy,boolean moved){this.x=x;this.y=y;scrollX=sx;scrollY=sy;this.moved=moved;}
    }
    void setBounds(float width,float height){this.width=Math.max(1,width);this.height=Math.max(1,height);setPosition(x,y);}
    void setPosition(float x,float y){float margin=margin();this.x=Math.max(margin,Math.min(width-margin,x));this.y=Math.max(margin,Math.min(height-margin,y));}
    float x(){return x;}float y(){return y;}
    boolean enabled(){return enabled;}boolean pressed(){return pressed;}
    boolean visible(){return enabled&&overlayVisible;}
    boolean setOverlayVisible(boolean visible){if(overlayVisible==visible)return false;overlayVisible=visible;return true;}
    void setEnabled(boolean enabled){cancel();this.enabled=enabled;}
    boolean press(){if(!enabled||pressed)return false;pressed=true;return true;}
    boolean release(){if(!pressed)return false;pressed=false;return true;}
    void cancel(){left=false;right=false;up=false;down=false;pressed=false;held=0;}
    void key(int direction,boolean value){
        if(!enabled)return;boolean wasMoving=moving();
        if(direction==LEFT)left=value;else if(direction==RIGHT)right=value;else if(direction==UP)up=value;else if(direction==DOWN)down=value;
        if(!wasMoving||!moving())held=0;
    }
    boolean moving(){return enabled&&((left!=right)||(up!=down));}
    Step step(long elapsedMs){
        if(!moving())return new Step(x,y,0,0,false);
        long dt=Math.max(0,Math.min(50,elapsedMs));held+=dt;
        float scale=width/1280f,speed=(240+480*Math.min(1f,held/900f))*scale;
        int dx=(right?1:0)-(left?1:0),dy=(down?1:0)-(up?1:0);
        float distance=speed*dt/1000f,diagonal=dx!=0&&dy!=0?.7071068f:1;
        float oldX=x,oldY=y,wantedX=x+dx*distance*diagonal,wantedY=y+dy*distance*diagonal;
        setPosition(wantedX,wantedY);
        return new Step(x,y,wantedX==x?0:dx,wantedY==y?0:dy,x!=oldX||y!=oldY);
    }
    private float margin(){return Math.min(12*width/1280f,Math.min(width,height)/4);}
}
