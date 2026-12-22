package dev.local.sunwindowdemo;

import android.graphics.Rect;
import android.graphics.Region;
import android.view.MotionEvent;
import android.view.ViewConfiguration;

/** Passive recognition on the existing native input monitor. No input is pilfered or replayed. */
final class OutsideDoubleTap {
    record Area(String token,int task,Rect screen,Region excluded,int slop,int doubleSlop){
        boolean outside(float x,float y){
            return Float.isFinite(x)&&Float.isFinite(y)&&screen.contains((int)x,(int)y)&&!excluded.contains((int)x,(int)y);
        }
    }
    private Area area;
    private int device;
    private long down=-1,lastUp=-1;
    private float x,y;
    private boolean second;

    synchronized void update(Area current){
        if(java.util.Objects.equals(area,current))return;
        area=current;reset();
    }
    private void reset(){down=lastUp=-1;second=false;}
    synchronized Area sample(int action,float px,float py,boolean finger,int pointers,int id,long start,long now){
        if(area==null)return null;
        if(!finger||pointers!=1||action==MotionEvent.ACTION_CANCEL||!area.outside(px,py)){
            reset();return null;
        }
        if(action==MotionEvent.ACTION_DOWN){
            second=down<0&&lastUp>=0&&device==id&&now>lastUp&&now-lastUp<=ViewConfiguration.getDoubleTapTimeout()
                &&Math.hypot(px-x,py-y)<=area.doubleSlop;
            device=id;down=start;lastUp=-1;x=px;y=py;return null;
        }
        if(down<0||start!=down||id!=device||now-down>=ViewConfiguration.getLongPressTimeout()
            ||Math.hypot(px-x,py-y)>area.slop){
            reset();return null;
        }
        if(action!=MotionEvent.ACTION_UP)return null;
        if(second){reset();return area;}
        down=-1;lastUp=now;return null;
    }
}
