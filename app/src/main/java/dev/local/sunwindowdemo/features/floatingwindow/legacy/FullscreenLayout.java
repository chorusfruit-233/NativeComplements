package dev.local.sunwindowdemo;

import android.content.res.Configuration;
import android.graphics.Rect;
import android.view.WindowInsets;

/**
 * A live fullscreen page can retain its resource dimensions while WM scales the task surface.
 * Only layout values and the bar sources are sampled. No Activity, WindowState or app process
 * is retained, and nothing here is part of the task's persistent restoration record.
 */
final class FullscreenLayout {
    private static final int BARS=WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout();
    final int width,height;
    private final int rotation,density,widthDp,heightDp,smallestDp,screenLayout;
    private final Rect appBounds;
    private final Object bars;
    private final boolean displayInsets;

    private FullscreenLayout(Configuration config,Rect display,Rect appBounds,int rotation,Object bars,boolean displayInsets){
        width=display.width();height=display.height();this.rotation=rotation;
        density=config.densityDpi;widthDp=config.screenWidthDp;heightDp=config.screenHeightDp;
        smallestDp=config.smallestScreenWidthDp;screenLayout=config.screenLayout;
        this.appBounds=new Rect(appBounds);this.bars=bars;this.displayInsets=displayInsets;
    }

    private static boolean usable(FrameworkAccess a,Configuration config,Rect frame)throws Exception{
        Object wc=a.field(config,"windowConfiguration");
        Rect app=(Rect)a.call(wc,"getAppBounds");
        return a.integer(wc,"getWindowingMode")==1&&frame.equals(a.call(wc,"getBounds"))
            &&app!=null&&!app.isEmpty()&&frame.contains(app)&&config.densityDpi>0
            &&config.screenWidthDp>0&&config.screenHeightDp>0&&config.smallestScreenWidthDp>0;
    }

    /** Called under the WM lock before changing the windowing mode of the bound task. */
    static FullscreenLayout capture(FrameworkAccess a,Object task,String pkg,boolean notification)throws Exception{
        if(!WindowPolicy.preserveFullscreen(pkg))return null;
        Object activity=a.call(task,"topRunningActivity");
        if(activity==null||!pkg.equals(a.field(activity,"packageName")))return null;
        Object display=a.call(task,"getDisplayContent");
        Rect frame=(Rect)a.call(display,"getBounds");
        int rotation=a.integer(display,"getRotation");
        if(frame.left!=0||frame.top!=0||frame.isEmpty()||rotation<0)return null;
        Configuration config=a.config(activity,false);
        boolean pageReady=usable(a,config,frame);
        if(!pageReady){
            // A notification can be bound before its chat page has resolved its override.
            if(!notification)return null;
            config=a.config(display,false);
            if(!usable(a,config,frame))return null;
        }
        Object wc=a.field(config,"windowConfiguration");
        Rect app=(Rect)a.call(wc,"getAppBounds");
        a.method(wc.getClass(),"setAppBounds",Rect.class);
        Object window=pageReady?a.call(activity,"findMainWindow",new Class<?>[]{boolean.class},false):null;
        Object state=window==null?null:a.call(window,"getInsetsState");
        boolean displayInsets=state==null||!frame.equals(a.call(state,"getDisplayFrame"))
            ||notification&&a.integer(state,"sourceSize")==0;
        if(displayInsets){
            // setAvoidMoveToFront can leave the newly started Activity without an app window.
            // Waiting for it to draw would deadlock the open. Sample this display's bars only.
            if(!notification)return null;
            state=a.call(a.call(display,"getInsetsStateController"),"getRawInsetsState");
            if(state==null||!frame.equals(a.call(state,"getDisplayFrame")))return null;
        }
        Class<?> type=state.getClass();
        Object selected=type.getDeclaredConstructor().newInstance();
        a.call(selected,"set",new Class<?>[]{type,int.class},state,BARS);
        Object bars=type.getDeclaredConstructor(type,boolean.class).newInstance(selected,true);
        return new FullscreenLayout(config,frame,app,rotation,bars,displayInsets);
    }

    String description(){
        return "canvas="+width+"x"+height+" app="+appBounds+" dp="+widthDp+"x"+heightDp+" dpi="+density+" insets="+(displayInsets?"display":"window");
    }

    boolean sameFrame(Rect frame){
        return frame.left==0&&frame.top==0&&frame.right==width&&frame.bottom==height;
    }

    boolean matches(Rect display,int currentRotation,int dpi,boolean landscape){
        return rotation==currentRotation&&density==dpi&&landscape==(width>height)&&sameFrame(display);
    }

    /** Leave real configuration changes (e.g. locale, font, night mode and sequence) intact. */
    Configuration project(FrameworkAccess a,Configuration original)throws Exception{
        Object wc=a.field(original,"windowConfiguration");
        if(a.integer(wc,"getWindowingMode")!=5)return original;
        Rect bounds=(Rect)a.call(wc,"getBounds");
        int currentRotation=a.integer(wc,"getDisplayRotation");
        Rect maximum=(Rect)a.call(wc,"getMaxBounds");
        if(!bounds.isEmpty()&&!sameFrame(bounds)||!maximum.isEmpty()&&!sameFrame(maximum)
            ||original.orientation!=0&&(original.orientation==Configuration.ORIENTATION_LANDSCAPE)!=(width>height)
            ||original.densityDpi!=0&&original.densityDpi!=density
            ||currentRotation>=0&&currentRotation!=rotation)return original;
        Configuration copy=new Configuration(original);
        copy.screenWidthDp=widthDp;copy.screenHeightDp=heightDp;copy.smallestScreenWidthDp=smallestDp;
        int direction=Configuration.SCREENLAYOUT_LAYOUTDIR_MASK;
        copy.screenLayout=(screenLayout&~direction)|(original.screenLayout&direction);
        Object mapped=a.field(copy,"windowConfiguration");
        a.call(mapped,"setWindowingMode",new Class<?>[]{int.class},1);
        a.call(mapped,"setAppBounds",new Class<?>[]{Rect.class},new Rect(appBounds));
        return copy;
    }

    /** Freeform removes the bar sources. Merge only those back, using the current IME and sequence. */
    Object insets(FrameworkAccess a,Object current)throws Exception{
        Class<?> type=current.getClass();
        Object merged=type.getDeclaredConstructor().newInstance();
        Class<?>[] params={type,int.class};
        a.call(merged,"set",params,bars,BARS);
        a.call(merged,"set",params,current,~BARS);
        // set(state, types) shares sources. Deep-copy before transforming the IME frames.
        return type.getDeclaredConstructor(type,boolean.class).newInstance(merged,true);
    }
}
