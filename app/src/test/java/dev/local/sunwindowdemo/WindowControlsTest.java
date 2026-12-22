package dev.local.sunwindowdemo;

import android.app.Activity;
import android.content.*;
import android.graphics.Region;
import android.os.Bundle;
import android.view.*;
import android.widget.FrameLayout;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class WindowControlsTest {
    private Intent frame(long sequence, String mode, boolean transition, boolean pending) {
        return new Intent().putExtra("protocol",Wire.PROTOCOL).putExtra("sequence",sequence)
            .putExtra("state","active").putExtra("presented",true).putExtra("taskId",10)
            .putExtra("token","sunwindow5:11111111-1111-1111-1111-111111111111")
            .putExtra("frame",mode).putExtra("transitioning",transition).putExtra("inputPending",pending)
            .putExtra("x",100f).putExtra("y",200f).putExtra("width",200f).putExtra("height",300f)
            .putExtra("scale",.5f).putExtra("logicalW",400).putExtra("logicalH",600);
    }
    private void layout(View root) {
        root.measure(View.MeasureSpec.makeMeasureSpec(1000,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1800,View.MeasureSpec.EXACTLY));
        root.layout(0,0,1000,1800);
    }
    @Test public void oneWindowKeepsCompactInputRegionsAndSuppressesTransitionTouches() {
        var activity=Robolectric.buildActivity(Activity.class).setup();
        Context context=new ContextWrapper(activity.get()) {
            @Override public Context createWindowContext(int type, Bundle options){return this;}
        };
        WindowControls controls=new WindowControls(context);
        try {
            controls.update(frame(1,"mini",false,false));
            FrameLayout root=ReflectionHelpers.getField(controls,"controlsRoot");
            assertNotNull(root);assertEquals(3,root.getChildCount());layout(root);
            Region region=new Region();controls.fillTouchRegion(region);
            assertTrue(region.toString()+" child="+root.getChildAt(0).getLeft()+","+root.getChildAt(0).getTop()
                +","+root.getChildAt(0).getRight()+","+root.getChildAt(0).getBottom(),region.contains(150,250));
            assertFalse(region.contains(400,700));
            controls.update(frame(2,"normal",true,false));layout(root);
            controls.fillTouchRegion(region);assertTrue(region.isEmpty());
            assertSame(root,ReflectionHelpers.getField(controls,"controlsRoot"));
            controls.update(frame(3,"normal",true,true));layout(root);
            controls.fillTouchRegion(region);assertTrue(region.contains(150,250));
            controls.systemOverlay(true);layout(root);controls.fillTouchRegion(region);assertTrue(region.isEmpty());
            controls.systemOverlay(false);layout(root);controls.fillTouchRegion(region);assertFalse(region.isEmpty());
            controls.update(frame(4,"normal",false,false));layout(root);
            controls.fillTouchRegion(region);assertFalse(region.contains(150,250));
            assertSame(root,ReflectionHelpers.getField(controls,"controlsRoot"));
            controls.hide();assertNull(ReflectionHelpers.getField(controls,"controlsRoot"));
        } finally {controls.hide();activity.pause().stop().destroy();}
    }

    @Test @Config(sdk=35,qualifiers="w900dp-h400dp-land-mdpi")
    public void landscapeHandleIsBelowWindowWithNoBlankInputOverlay(){
        var activity=Robolectric.buildActivity(Activity.class).setup();
        Context context=new ContextWrapper(activity.get()){
            @Override public Context createWindowContext(int type,Bundle options){return this;}
        };
        WindowControls controls=new WindowControls(context),mini=new WindowControls(context);
        try{
            controls.update(frame(1,"normal",false,false).putExtra("y",30f));
            FrameLayout root=ReflectionHelpers.getField(controls,"controlsRoot");
            layout(root);
            assertTrue(ReflectionHelpers.<Boolean>getField(controls,"landscape"));
            assertEquals(3,root.getChildCount());
            View handle=root.getChildAt(1);
            assertEquals(330,handle.getTop());assertTrue(handle.getWidth()>handle.getHeight());
            Region region=new Region();controls.fillTouchRegion(region);
            assertTrue(region.contains(200,348));assertFalse(region.contains(310,160));assertFalse(region.contains(30,180));
            mini.update(frame(1,"mini",false,false).putExtra("taskId",20).putExtra("x",550f).putExtra("y",35f));
            var area=controls.outsideArea(java.util.List.of(mini));
            assertTrue(area.outside(400,200));assertFalse(area.outside(200,100));assertFalse(area.outside(600,100));
            assertEquals(area,controls.outsideArea(java.util.List.of(mini)));
            controls.imeTop(180);assertFalse(controls.outsideArea(java.util.List.of(mini)).outside(400,200));
        }finally{mini.hide();controls.hide();activity.pause().stop().destroy();}
    }
    @Test public void outsideRequiresTwoCompletedNearbyTapsInSameArea(){
        var tap=new OutsideDoubleTap();
        var blocked=new Region(100,100,300,300);
        var screen=new android.graphics.Rect(0,25,900,400);
        var area=new OutsideDoubleTap.Area("one",1,screen,blocked,8,60);
        tap.update(area);
        assertNull(tap.sample(0,50,100,true,1,2,100,100));
        assertNull(tap.sample(1,51,102,true,1,2,100,132));
        tap.update(new OutsideDoubleTap.Area("one",1,screen,new Region(blocked),8,60));
        assertNull(tap.sample(0,52,103,true,1,2,207,207));
        assertEquals(area,tap.sample(1,51,104,true,1,2,207,235));
        for(int action:new int[]{MotionEvent.ACTION_CANCEL,MotionEvent.ACTION_MOVE,MotionEvent.ACTION_POINTER_DOWN}){
            assertNull(tap.sample(0,50,100,true,1,2,270,270));
            assertNull(tap.sample(action,80,100,true,1,2,270,280));
            assertNull(tap.sample(1,50,100,true,1,2,270,290));
        }
        for(int x:new int[]{50,150,50,450}){
            assertNull(tap.sample(0,x,100,true,1,2,300+x,300+x));
            assertNull(tap.sample(1,x,100,true,1,2,300+x,325+x));
        }
        tap.update(new OutsideDoubleTap.Area("two",1,screen,blocked,8,60));
        assertNull(tap.sample(0,450,100,true,1,2,850,850));
        assertNull(tap.sample(1,450,100,true,1,2,850,880));
        tap.update(null);
        assertNull(tap.sample(0,450,100,true,1,2,945,945));
        assertNull(tap.sample(1,450,100,true,1,2,945,960));
    }

    @Test @Config(sdk=35,qualifiers="w420dp-h840dp-port-mdpi")
    public void topGripDragUsesRawFingerDeltaAndCancelsOnLayoutChange(){
        var activity=Robolectric.buildActivity(Activity.class).setup();
        Context context=new ContextWrapper(activity.get()){
            @Override public Context createWindowContext(int type,Bundle options){return this;}
        };
        WindowControls controls=new WindowControls(context);
        java.util.List<Intent> sent=new java.util.ArrayList<>();
        android.os.IBinder old=ReflectionHelpers.getStaticField(Wire.class,"endpoint");
        ReflectionHelpers.setStaticField(Wire.class,"endpoint",new android.os.Binder(){
            @Override protected boolean onTransact(int code,android.os.Parcel data,android.os.Parcel reply,int flags){
                assertEquals(Wire.MESSAGE,code);data.enforceInterface(Wire.CHANNEL);
                sent.add(Intent.CREATOR.createFromParcel(data));return true;
            }
        });
        try{
            controls.update(frame(1,"normal",false,false).putExtra("layoutId",3));
            FrameLayout root=ReflectionHelpers.getField(controls,"controlsRoot");layout(root);
            View grip=root.getChildAt(2);assertEquals(200,grip.getBottom());
            Region region=new Region();controls.fillTouchRegion(region);
            assertTrue(region.contains(200,185));assertFalse(region.contains(200,203));
            assertFalse(region.contains(110,185));assertEquals(8,controls.protectedRects().length);
            assertFalse(controls.outsideArea(java.util.List.of()).outside(200,185));
            finger(grip,MotionEvent.ACTION_DOWN,200,185);finger(grip,MotionEvent.ACTION_UP,201,185);
            assertTrue(sent.isEmpty());
            finger(grip,MotionEvent.ACTION_DOWN,200,185);finger(grip,MotionEvent.ACTION_MOVE,150,139);
            finger(grip,MotionEvent.ACTION_UP,157,133);
            Intent drop=sent.get(sent.size()-1);
            assertEquals("NORMAL_DROP",drop.getStringExtra("op"));
            assertEquals(57,drop.getFloatExtra("x",-1),0);assertEquals(148,drop.getFloatExtra("y",-1),0);
            assertEquals(3,drop.getIntExtra("layoutId",-1));assertEquals(10,drop.getIntExtra("taskId",-1));
            finger(grip,MotionEvent.ACTION_DOWN,200,185);finger(grip,MotionEvent.ACTION_MOVE,282,225);
            controls.update(frame(2,"normal",false,false).putExtra("layoutId",4));layout(root);
            assertEquals("NORMAL_CANCEL",sent.get(sent.size()-1).getStringExtra("op"));
            int count=sent.size();finger(grip,MotionEvent.ACTION_UP,282,225);
            assertEquals(count,sent.size());
            controls.update(frame(3,"mini",false,false));layout(root);
            assertEquals(View.GONE,grip.getVisibility());
        }finally{
            controls.hide();ReflectionHelpers.setStaticField(Wire.class,"endpoint",old);
            activity.pause().stop().destroy();
        }
    }
    private static void finger(View v,int action,float x,float y){
        MotionEvent e=MotionEvent.obtain(1,2,action,x,y,0);
        try{v.dispatchTouchEvent(e);}finally{e.recycle();}
    }
}
