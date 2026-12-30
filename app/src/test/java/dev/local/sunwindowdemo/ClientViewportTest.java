package dev.local.sunwindowdemo;

import android.content.Intent;
import android.content.res.Configuration;
import com.android.server.wm.DisplayFrames;
import android.graphics.Insets;
import android.graphics.Rect;
import android.view.WindowInsets;
import android.os.Binder;
import android.os.IBinder;
import android.os.IInterface;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadow.api.Shadow;

import static dev.local.sunwindowdemo.WindowPolicy.ClientViewport.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={35,36},manifest=Config.NONE)
public class ClientViewportTest {
    private static final String TIM="com.tencent.tim";
    private static final Rect SCREEN=new Rect(0,0,1080,2340);
    private static final Rect APP=new Rect(0,79,1080,2272);
    private static final Rect TASK=new Rect(0,0,1080,1920);
    private final Object lock=new Object();
    private FrameworkAccess access;
    private ServerViewport policy;
    private WindowEngine engine;

    public static final class Task {
        final int mTaskId=7;
        final Object lock;
        Window window;
        Configuration page;
        Object bars;
        final Display display=new Display();
        public Activity topRunningActivity(){return Activity.top;}
        public Display getDisplayContent(){return display;}
        Task(Object lock){this.lock=lock;}
        public void forAllWindows(Consumer<Object> visitor,boolean topFirst){
            assertTrue(Thread.holdsLock(lock));
            visitor.accept(window);
        }
    }
    public static final class Display {
        final Rect frame=new Rect(SCREEN);
        int rotation;
        Configuration natural;
        Object projected;
        public void computeScreenConfiguration(Configuration out,int rotation){
            assertEquals(0,rotation);assertNotSame(config,out);out.setTo(natural);
        }
        public boolean updateDisplayFrames(DisplayFrames frames,int rotation,int width,int height){
            assertEquals(0,rotation);assertEquals(SCREEN,new Rect(0,0,width,height));return true;
        }
        public Display getDisplayPolicy(){return this;}
        public void simulateLayoutDisplay(DisplayFrames frames)throws Exception{
            // Robolectric supplies the actual SDK DisplayFrames and InsetsState.
            var field=frames.getClass().getDeclaredField("mInsetsState");
            field.setAccessible(true);
            Object state=field.get(frames);
            state.getClass().getMethod("set",state.getClass(),int.class)
                .invoke(state,projected,WindowInsets.Type.systemBars());
        }
        Configuration config;
        public Rect getBounds(){return frame;}
        public int getRotation(){return rotation;}
        public void getStableRect(Rect out){out.set(APP);}
        public Configuration getConfiguration(){return config;}
        public Display getInsetsStateController(){return this;}
        Object raw;
        public Object getRawInsetsState(){return raw==null?this:raw;}
        public Insets calculateInsets(Rect bounds,Rect frame,int types,boolean ignore){return Insets.NONE;}
    }
    public record Activity(String packageName,Task task) {
        public int getRequestedOrientation(){return 1;}
        public Configuration getConfiguration(){return task.page;}
        public Window findMainWindow(boolean starting){assertFalse(starting);return task.window;}
        static Activity top;
        static IBinder token;
        static int reads;
        public static Activity forTokenLocked(IBinder id){
            reads++;
            if(top!=null)assertTrue(Thread.holdsLock(top.task.lock));
            return token==id?top:null;
        }
        public Task getTask(){return task;}
        public int getUid(){return 10000;}
        public String getState(){return "RESUMED";}
        public boolean isRelaunching(){return false;}
    }
    public record Window(IInterface mClient,Activity mActivityRecord) {
        public Object getInsetsState(){return mActivityRecord.task.bars;}
    }

    private static void set(Object target,String name,Object value)throws Exception{
        Field f=target.getClass().getDeclaredField(name);
        f.setAccessible(true);f.set(target,value);
    }

    @Before public void setUp()throws Exception{
        Class<?> unsafe=Class.forName("sun.misc.Unsafe");
        Field singleton=unsafe.getDeclaredField("theUnsafe");singleton.setAccessible(true);
        access=(FrameworkAccess)unsafe.getMethod("allocateInstance",Class.class)
                .invoke(singleton.get(null),FrameworkAccess.class);
        set(access,"methods",new ConcurrentHashMap<>());
        set(access,"fields",new ConcurrentHashMap<>());
        set(access,"activity",Activity.class);set(access,"task",Task.class);
        policy=new ServerViewport(access);
        engine=new WindowEngine(access,ignored->{});
        set(engine,"lock",lock);
        Activity.top=null;Activity.token=new Binder();Activity.reads=0;
    }

    private Configuration config(int mode,Rect bounds)throws Exception{
        Configuration c=new Configuration();
        c.orientation=Configuration.ORIENTATION_PORTRAIT;
        c.densityDpi=450;
        c.screenWidthDp=384;c.smallestScreenWidthDp=384;
        c.screenHeightDp=Math.round(bounds.height()*160f/c.densityDpi);
        Object wc=access.field(c,"windowConfiguration");
        access.call(wc,"setWindowingMode",new Class<?>[]{int.class},mode);
        access.call(wc,"setBounds",new Class<?>[]{Rect.class},new Rect(bounds));
        access.call(wc,"setAppBounds",new Class<?>[]{Rect.class},new Rect(bounds));
        access.call(wc,"setMaxBounds",new Class<?>[]{Rect.class},new Rect(SCREEN));
        access.call(wc,"setDisplayRotation",new Class<?>[]{int.class},0);
        return c;
    }
    private int mode(Configuration c)throws Exception{
        return access.integer(access.field(c,"windowConfiguration"),"getWindowingMode");
    }
    private Rect maxBounds(Configuration c)throws Exception{
        return (Rect)access.call(access.field(c,"windowConfiguration"),"getMaxBounds");
    }
    private Object merged(Configuration global,Configuration override)throws Exception{
        return Class.forName("android.util.MergedConfiguration")
            .getConstructor(Configuration.class,Configuration.class).newInstance(global,override);
    }

    private static WindowEngine.ClientTarget standalone(String pkg){
        return WindowEngine.ClientTarget.forPackage(null,pkg);
    }

    @Test public void timWithoutALiveFullscreenPageKeepsNativeReports()throws Exception{
        var viewport=standalone(TIM);
        assertEquals(NATIVE,viewport.viewport());
        Configuration fullscreen=config(1,SCREEN),floating=config(5,TASK);
        for(Configuration input:List.of(fullscreen,floating,fullscreen)){
            Configuration before=new Configuration(input);
            Configuration client=policy.configuration(input,viewport);
            assertEquals(mode(before),mode(client));
            assertEquals(SCREEN,maxBounds(client));
            assertEquals(450,client.densityDpi);
            assertSame(input,policy.processConfiguration(input,viewport));
            assertEquals(before,input);
        }
        assertEquals(1,mode(policy.configuration(fullscreen,viewport)));
        assertEquals(5,mode(policy.configuration(floating,viewport)));
        assertEquals(TASK,access.call(access.field(floating,"windowConfiguration"),"getBounds"));
        // Don't manufacture a mode for an override that inherits from its parent.
        assertEquals(0,mode(policy.configuration(new Configuration(),viewport)));
    }

    public static class WindowActivity extends android.app.Activity {
        final List<Boolean> changes=new ArrayList<>();
        // TIM 4050 implements the one-argument callback reached through Activity's bridge.
        @Override public void onMultiWindowModeChanged(boolean multi){
            super.onMultiWindowModeChanged(multi);
            // ShadowActivity has an independent test flag. Read Android's actual field via its getter.
            boolean reported=Shadow.directlyOn(this,android.app.Activity.class,"isInMultiWindowMode");
            assertEquals(multi,reported);
            changes.add(multi);
        }
    }

    @Test public void androidDeliversOneCallbackPerTransitionButNoneForResizes()throws Exception{
        Class<?> thread=Class.forName("android.app.ActivityThread");
        Object current=access.method(thread,"currentActivityThread").invoke(null);
        Class<?> recordType=Class.forName("android.app.ActivityThread$ActivityClientRecord");
        Object record=recordType.getConstructor().newInstance();
        var dispatch=access.method(thread,"handleWindowingModeChangeIfNeeded",recordType,Configuration.class);
        try(var controller=Robolectric.buildActivity(WindowActivity.class).setup()){
            WindowActivity activity=controller.get();
            set(record,"activity",activity);
            set(record,"mLastReportedWindowingMode",1);
            Configuration floating=config(5,TASK),resize=config(5,new Rect(0,0,1080,1800));
            // Converting a live page should not look like a mode transition, even after a resize.
            convert();
            var live=engine.activityViewport(Activity.token);
            for(Configuration report:List.of(config(5,SCREEN),config(5,SCREEN),config(1,SCREEN))){
                dispatch.invoke(current,record,policy.configuration(report,live));
            }
            assertTrue(activity.changes.isEmpty());
            dispatch.invoke(current,record,policy.configuration(floating,standalone("example.app")));
            assertTrue(activity.changes.isEmpty());
            for(Configuration report:List.of(floating,resize,config(1,SCREEN))){
                dispatch.invoke(current,record,policy.configuration(report,standalone(TIM)));
            }
            assertEquals(List.of(true,false),activity.changes);
        }
    }

    private Object insets()throws Exception{
        Object state=Class.forName("android.view.InsetsState").getConstructor().newInstance();
        access.call(state,"setDisplayFrame",new Class<?>[]{Rect.class},new Rect(SCREEN));
        return state;
    }
    private void source(Object state,int id,int type,Rect frame)throws Exception{
        Object item=access.call(state,"getOrCreateSource",new Class<?>[]{int.class,int.class},id,type);
        access.call(item,"setFrame",new Class<?>[]{Rect.class},frame);
        access.call(item,"setVisible",new Class<?>[]{boolean.class},true);
    }
    private Rect frame(Object state,int id)throws Exception{
        Object item=access.call(state,"peekSource",new Class<?>[]{int.class},id);
        return item==null?null:(Rect)access.call(item,"getFrame");
    }
    private WindowEngine.Session convert()throws Exception{
        Task task=new Task(lock);
        task.page=config(1,SCREEN);
        task.page.screenHeightDp=780;
        task.page.screenLayout=Configuration.SCREENLAYOUT_SIZE_NORMAL|Configuration.SCREENLAYOUT_LONG_YES;
        access.call(access.field(task.page,"windowConfiguration"),"setAppBounds",new Class<?>[]{Rect.class},new Rect(APP));
        task.display.config=new Configuration(task.page);
        task.bars=insets();
        source(task.bars,7,WindowInsets.Type.statusBars(),new Rect(0,0,1080,79));
        source(task.bars,8,WindowInsets.Type.navigationBars(),new Rect(0,2272,1080,2340));
        source(task.bars,9,WindowInsets.Type.ime(),new Rect(0,1400,1080,2340));
        Activity.top=new Activity(TIM,task);
        Binder token=new Binder();
        task.window=new Window(()->token,Activity.top);
        WindowEngine.Session s=new WindowEngine.Session();
        s.task=task;s.pkg=TIM;s.logicalShort=1080;
        set(engine,"sessions",List.of(s));
        synchronized(lock){
            engine.captureFullscreenLayout(s,new Intent().putExtra("morphEntry",true));
            assertNotNull(s.fullscreenLayout);
            access.call(engine,"prepareGeometry",new Class<?>[]{WindowEngine.Session.class},s);
        }
        return s;
    }
    private boolean shouldNotify(Configuration from,Configuration to)throws Exception{
        Class<?> thread=Class.forName("android.app.ActivityThread");
        var method=access.method(thread,"shouldReportChange",Configuration.class,Configuration.class,
            Class.forName("android.window.SizeConfigurationBuckets"),int.class,boolean.class);
        // TIM 4050 main Activity configChanges from its manifest.
        return (boolean)method.invoke(null,from,to,null,0x40000da4,false);
    }

    @Test public void convertingTimKeepsPublicConfigurationAndWindowModeAcrossAllReports()throws Exception{
        WindowEngine.Session s=convert();
        Task task=(Task)s.task;
        assertEquals(1080,s.placement.width());assertEquals(2340,s.placement.height());
        assertTrue(s.placement.scale()<1f);
        Rect forced=new Rect();
        engine.bounds(task,forced);
        assertEquals(SCREEN,forced);
        var owner=engine.clientOwner(task.window.mClient);
        var activity=engine.activityViewport(Activity.token);
        var process=engine.recordViewport(Activity.top);
        assertEquals(KEEP_FULLSCREEN,activity.viewport());
        assertSame(s.fullscreenLayout,activity.layout());
        assertEquals(owner,activity);assertEquals(activity,process);
        Configuration previous=task.page,raw=config(5,forced);
        Configuration old=config(5,TASK);
        old.screenLayout=previous.screenLayout;
        assertTrue(shouldNotify(previous,old));
        assertTrue(shouldNotify(previous,policy.configuration(old,standalone("another.app"))));
        Configuration original=new Configuration(raw);
        Configuration client=policy.configuration(raw,activity);
        assertEquals(1,mode(client));
        assertEquals(APP,access.call(access.field(client,"windowConfiguration"),"getAppBounds"));
        assertEquals(SCREEN,maxBounds(client));
        assertFalse(shouldNotify(previous,client));
        assertEquals(0,access.call(previous,"diffPublicOnly",new Class<?>[]{Configuration.class},client));
        assertEquals(client,policy.processConfiguration(raw,process));
        Object nativeResult=merged(raw,raw),mapped=policy.merged(nativeResult,owner);
        assertEquals(client,access.call(mapped,"getGlobalConfiguration"));
        assertEquals(client,access.call(mapped,"getOverrideConfiguration"));
        assertEquals(original,access.call(nativeResult,"getOverrideConfiguration"));
        assertEquals(original,raw);assertEquals(5,mode(raw));
        assertSame(previous,policy.processConfiguration(previous,process));
        assertSame(previous,policy.configuration(previous,activity));
        assertFalse(shouldNotify(client,previous));
    }

    @Test public void androidApplicationReceivesRealChangesButNoResizeDuringConversion()throws Exception{
        WindowEngine.Session session=convert();
        var target=engine.recordViewport(Activity.top);
        Configuration page=((Task)session.task).page;
        List<Configuration> delivered=new ArrayList<>();
        var observer=new android.app.Application(){
            @Override public void onConfigurationChanged(Configuration config){
                delivered.add(new Configuration(config));
            }
        };
        // Use Android's process dispatch, with an isolated callback list instead of the test runner's.
        Class<?> internal=Class.forName("android.app.ActivityThreadInternal");
        Class<?> thread=Class.forName("android.app.ActivityThread");
        Object current=access.method(thread,"currentActivityThread").invoke(null);
        Object callbacks=java.lang.reflect.Proxy.newProxyInstance(internal.getClassLoader(),new Class<?>[]{internal},
            (proxy,method,args)->{
                if(method.getName().equals("collectComponentCallbacks"))return new ArrayList<>(List.of(observer));
                method.setAccessible(true);
                return method.invoke(current,args);
            });
        var ctor=Class.forName("android.app.ConfigurationController").getDeclaredConstructor(internal);
        ctor.setAccessible(true);
        Object controller=ctor.newInstance(callbacks);
        var dispatch=access.method(controller.getClass(),"handleConfigurationChanged",Configuration.class);
        access.call(controller,"setConfiguration",new Class<?>[]{Configuration.class},page);
        Configuration raw=config(5,SCREEN);
        dispatch.invoke(controller,policy.processConfiguration(raw,target));
        assertTrue(delivered.isEmpty());
        raw.fontScale=1.25f;
        dispatch.invoke(controller,policy.processConfiguration(raw,target));
        assertEquals(1,delivered.size());assertEquals(1.25f,delivered.get(0).fontScale,0f);
        assertEquals(1,mode(delivered.get(0)));
        dispatch.invoke(controller,raw);
        assertEquals(2,delivered.size());assertEquals(5,mode(delivered.get(1)));
    }

    @Test public void keepLayoutStillForwardsLiveImeAndNeverEditsWindowManagerSources()throws Exception{
        WindowEngine.Session s=convert();
        Task task=(Task)s.task;
        Object current=insets();
        source(current,10,WindowInsets.Type.ime(),new Rect(100,1050,640,1370));
        if(android.os.Build.VERSION.SDK_INT>=36)access.call(current,"setSeq",new Class<?>[]{int.class},17);
        frame(task.bars,7).setEmpty(); // the capture must not alias the old WM state
        s.frame="mini";s.placement=new Geometry.Placement(1080,2340,.5f,100,200);
        var owner=engine.clientOwner(task.window.mClient);
        Object client=engine.ownerInsets(owner,current);
        assertEquals(SCREEN,access.call(client,"getDisplayFrame"));
        assertEquals(new Rect(0,0,1080,79),frame(client,7));
        assertEquals(new Rect(0,2272,1080,2340),frame(client,8));
        assertNull(frame(client,9));
        assertEquals(new Rect(0,1700,1080,2340),frame(client,10));
        if(android.os.Build.VERSION.SDK_INT>=36)assertEquals(17,access.integer(client,"getSeq"));
        assertNull(frame(current,7));
        assertEquals(new Rect(100,1050,640,1370),frame(current,10));
        frame(client,7).setEmpty();
        Object next=engine.ownerInsets(owner,insets());
        assertEquals(new Rect(0,0,1080,79),frame(next,7));
        assertNull(frame(next,10));
    }

    @Test public void genuineSettingChangesRotationOtherAppsAndRestorationRemainIndependent()throws Exception{
        WindowEngine.Session s=convert();
        Task task=(Task)s.task;
        var receiver=engine.activityViewport(Activity.token);
        Configuration report=config(5,SCREEN);
        report.fontScale=1.4f;report.uiMode=Configuration.UI_MODE_NIGHT_YES;
        report.setLocale(java.util.Locale.forLanguageTag("ar"));
        Configuration outgoing=policy.configuration(report,receiver);
        assertEquals(1.4f,outgoing.fontScale,0f);assertEquals(report.uiMode,outgoing.uiMode);
        assertEquals(report.getLocales(),outgoing.getLocales());
        assertEquals(report.getLayoutDirection(),outgoing.getLayoutDirection());
        Configuration partial=new Configuration();
        assertSame(partial,policy.configuration(partial,receiver));
        report.orientation=Configuration.ORIENTATION_LANDSCAPE;
        assertSame(report,policy.configuration(report,receiver));
        report.orientation=Configuration.ORIENTATION_PORTRAIT;
        report.densityDpi=480;
        assertSame(report,policy.configuration(report,receiver));
        assertFalse(s.fullscreenLayout.matches(SCREEN,0,480,false));
        assertFalse(s.fullscreenLayout.matches(SCREEN,0,450,true));
        assertFalse(s.fullscreenLayout.matches(TASK,0,450,false));
        Activity.top=new Activity("another.app",task);
        assertNull(engine.activityViewport(Activity.token).layout());
        assertNull(FullscreenLayout.capture(access,task,TIM,false));
        Activity.top=task.window.mActivityRecord;
        Window previous=task.window;
        task.window=new Window(previous.mClient,null);
        assertNull(engine.clientOwner(task.window.mClient).layout());
        task.window=previous;
        s.restoring=true;
        assertNull(engine.activityViewport(Activity.token));assertNull(engine.recordViewport(Activity.top));
        assertNull(engine.clientOwner(task.window.mClient));
        s.restoring=false;
        task.display.rotation=2;
        access.call(engine,"prepareGeometry",new Class<?>[]{WindowEngine.Session.class},s);
        assertNull(s.fullscreenLayout);
        assertEquals(1920,s.placement.height());
        assertEquals(NATIVE,engine.activityViewport(Activity.token).viewport());
    }

    private static Intent panel(int taskId){
        return new Intent().putExtra("op","START").putExtra("package",TIM).putExtra("taskId",taskId)
            .putExtra("launched",true).putExtra("launchDispatched",true).putExtra("fadeEntry",true);
    }

    @Test public void panelReusesBackgroundPageDimensionsAndWindowBars()throws Exception{
        var s=convert();Task task=(Task)s.task;
        s.taskId=task.mTaskId;s.fullscreenLayout=null;
        synchronized(lock){
            engine.captureFullscreenLayout(s,panel(s.taskId));
            access.call(engine,"prepareGeometry",new Class<?>[]{WindowEngine.Session.class},s);
        }
        assertEquals(2340,s.placement.height());assertEquals(1080,s.placement.width());
        assertFalse(s.landscape);
        assertTrue(s.fullscreenLayout.description().contains("insets=window"));
        var owner=engine.activityViewport(Activity.token);
        assertEquals(KEEP_FULLSCREEN,owner.viewport());
        Configuration raw=config(5,SCREEN),client=policy.configuration(raw,owner);
        assertEquals(1,mode(client));assertEquals(5,mode(raw));
        assertFalse(shouldNotify(task.page,client));
        assertEquals(client,policy.processConfiguration(raw,owner));
        assertEquals(APP,access.call(access.field(client,"windowConfiguration"),"getAppBounds"));
    }

    @Test public void panelColdStartBeforeFirstWindowUsesRealDisplaySizeAndBars()throws Exception{
        var s=convert();Task task=(Task)s.task;
        s.taskId=task.mTaskId;s.fullscreenLayout=null;
        task.window=null;task.page=new Configuration();task.display.raw=task.bars;
        // The cold case uses the SDK InsetsState directly, not the fake Display adapter.
        set(access,"legacyInsets",access.method(task.bars.getClass(),"calculateInsets",Rect.class,int.class,boolean.class));
        synchronized(lock){
            engine.captureFullscreenLayout(s,panel(s.taskId));
            access.call(engine,"prepareGeometry",new Class<?>[]{WindowEngine.Session.class},s);
        }
        assertEquals(2340,s.placement.height());assertEquals(1080,s.placement.width());
        assertTrue(s.fullscreenLayout.description().contains("insets=display"));
        var owner=engine.activityViewport(Activity.token);
        Configuration projected=policy.configuration(config(5,SCREEN),owner);
        assertEquals(1,mode(projected));assertEquals(450,projected.densityDpi);
        assertFalse(shouldNotify(task.display.config,projected));
        Object outgoing=s.fullscreenLayout.insets(access,insets());
        assertEquals(new Rect(0,0,1080,79),frame(outgoing,7));
        assertEquals(new Rect(0,2272,1080,2340),frame(outgoing,8));
        assertNull(frame(outgoing,9));
    }

    @Test public void panelRequiresDispatchedPackageLaunchAndMatchingTask()throws Exception{
        var s=convert();Task task=(Task)s.task;
        s.taskId=task.mTaskId;s.fullscreenLayout=null;
        for(Intent unrelated:List.of(panel(s.taskId+1),panel(s.taskId).putExtra("package","another.app"),
                panel(s.taskId).putExtra("launchDispatched",false),panel(s.taskId).putExtra("shortcutLaunch",true))){
            engine.captureFullscreenLayout(s,unrelated);
            assertNull(s.fullscreenLayout);
        }
        engine.captureFullscreenLayout(s,panel(s.taskId));
        assertNotNull(s.fullscreenLayout);
        Activity.top=new Activity("another.app",task);
        engine.captureFullscreenLayout(s,panel(s.taskId));
        assertNull(s.fullscreenLayout);
    }

    private static Intent notification(){
        return new Intent().putExtra("notificationLaunch",true).putExtra("launchDispatched",true);
    }

    @Test public void notificationUsesExistingChatPageOnlyAfterDispatch()throws Exception{
        var s=convert();
        Task task=(Task)s.task;
        s.fullscreenLayout=null;
        engine.captureFullscreenLayout(s,new Intent());
        engine.captureFullscreenLayout(s,new Intent().putExtra("notificationLaunch",true));
        assertNull(s.fullscreenLayout);
        s.landscape=true;
        engine.captureFullscreenLayout(s,notification());
        assertFalse(s.landscape);
        assertTrue(s.fullscreenLayout.description().contains("insets=window"));
        var target=engine.activityViewport(Activity.token);
        assertEquals(KEEP_FULLSCREEN,target.viewport());
        Configuration client=policy.configuration(config(5,SCREEN),target);
        assertFalse(shouldNotify(task.page,client));
        assertEquals(1,mode(client));
        assertEquals(client,policy.processConfiguration(config(5,SCREEN),target));
    }

    @Test public void notificationBeforeFirstWindowUsesDisplayBarsAndCurrentIme()throws Exception{
        var s=convert();
        Task task=(Task)s.task;
        s.fullscreenLayout=null;
        task.window=null;task.display.raw=task.bars;
        task.page=new Configuration();
        engine.captureFullscreenLayout(s,notification());
        assertTrue(s.fullscreenLayout.description().contains("insets=display"));
        Object current=insets();
        source(current,10,WindowInsets.Type.ime(),new Rect(0,1500,1080,2340));
        Object client=s.fullscreenLayout.insets(access,current);
        assertEquals(new Rect(0,0,1080,79),frame(client,7));
        assertNull(frame(client,9));assertNotNull(frame(client,10));
        assertNull(frame(task.bars,10));
        Configuration projected=policy.configuration(config(5,SCREEN),engine.activityViewport(Activity.token));
        assertFalse(shouldNotify(task.display.config,projected));
        assertEquals(1,mode(projected));
        assertEquals(APP,access.call(access.field(projected,"windowConfiguration"),"getAppBounds"));
    }

    @Test public void landscapeTimNotificationKeepsNaturalPortraitAndLiveKeyboardOnBothSides()throws Exception{
        checkLandscapeLaunch(notification());
    }

    @Test public void landscapeTimPanelKeepsNaturalPortraitAndLiveKeyboardOnBothSides()throws Exception{
        checkLandscapeLaunch(panel(7));
    }

    private void checkLandscapeLaunch(Intent launch)throws Exception{
        for(int rotation:new int[]{1,3}){
            var s=convert();
            Task task=(Task)s.task;
            task.window=null;
            Display display=task.display;
            Rect wide=new Rect(0,0,2340,1080);
            display.natural=new Configuration(task.page);
            display.projected=task.bars;
            display.frame.set(wide);display.rotation=rotation;
            display.config=config(1,wide);display.config.orientation=Configuration.ORIENTATION_LANDSCAPE;
            task.page=new Configuration();
            s.fullscreenLayout=null;s.landscape=true;
            synchronized(lock){
                s.taskId=task.mTaskId;engine.captureFullscreenLayout(s,launch);
                assertNotNull(s.fullscreenLayout);
                assertFalse(s.landscape);
                access.call(engine,"prepareGeometry",new Class<?>[]{WindowEngine.Session.class},s);
            }
            assertEquals(1080,s.placement.width());assertEquals(2340,s.placement.height());
            assertTrue(s.placement.y()+s.placement.height()*s.placement.scale()+48*450/160f<=1080);
            assertEquals(Configuration.ORIENTATION_LANDSCAPE,display.config.orientation);
            assertEquals(wide,display.frame);
            Configuration raw=config(5,SCREEN);
            Object wc=access.field(raw,"windowConfiguration");
            access.call(wc,"setMaxBounds",new Class<?>[]{Rect.class},wide);
            access.call(wc,"setDisplayRotation",new Class<?>[]{int.class},rotation);
            var owner=engine.activityViewport(Activity.token);
            Configuration client=policy.configuration(raw,owner);
            assertEquals(1,mode(client));assertEquals(SCREEN,maxBounds(client));
            assertEquals(0,access.integer(access.field(client,"windowConfiguration"),"getDisplayRotation"));
            assertFalse(shouldNotify(display.natural,client));
            assertEquals(5,mode(raw));assertEquals(wide,maxBounds(raw));
            Object physical=insets();
            access.call(physical,"setDisplayFrame",new Class<?>[]{Rect.class},wide);
            if(android.os.Build.VERSION.SDK_INT>=36)access.call(physical,"setSeq",new Class<?>[]{int.class},42);
            Rect keyboard=new Rect(0,630,2340,1080);
            source(physical,10,WindowInsets.Type.ime(),keyboard);
            Object result=engine.ownerInsets(owner,physical);
            assertEquals(SCREEN,access.call(result,"getDisplayFrame"));
            if(android.os.Build.VERSION.SDK_INT>=36)assertEquals(42,access.integer(result,"getSeq"));
            assertEquals(new Rect(0,0,1080,79),frame(result,7));
            assertEquals(new Rect(0,2272,1080,2340),frame(result,8));
            assertNull(frame(result,9));assertNotEquals(keyboard,frame(result,10));
            assertEquals(wide,access.call(physical,"getDisplayFrame"));assertEquals(keyboard,frame(physical,10));
            assertTrue(s.fullscreenLayout.matches(wide,4-rotation,450,false));
            assertFalse(s.fullscreenLayout.matches(wide,rotation,420,false));
            assertTrue(s.fullscreenLayout.matches(SCREEN,0,450,false));
        }
    }

    @Test public void portraitNotificationKeepsViewportWhenPhoneTurnsButNotOnAnotherDisplaySize()throws Exception{
        var s=convert();
        assertFalse(s.fullscreenLayout.matches(new Rect(0,0,2340,1080),1,450,false));
        engine.captureFullscreenLayout(s,notification());
        assertTrue(s.fullscreenLayout.matches(new Rect(0,0,2340,1080),1,450,false));
        assertFalse(s.fullscreenLayout.matches(new Rect(0,0,2000,1080),1,450,false));
        assertFalse(s.fullscreenLayout.matches(new Rect(0,0,2340,1080),1,450,true));
    }

    @Test public void notificationRejectsMismatchedDisplayOrUnrelatedActivity()throws Exception{
        var s=convert();
        Task task=(Task)s.task;
        task.display.raw=task.bars;task.bars=insets();
        var fallback=FullscreenLayout.capture(access,task,TIM,true);
        assertTrue(fallback.description().contains("insets=display"));
        assertNotNull(frame(fallback.insets(access,insets()),7));
        task.window=null;task.display.raw=insets();
        access.call(task.display.raw,"setDisplayFrame",new Class<?>[]{Rect.class},TASK);
        assertNull(FullscreenLayout.capture(access,task,TIM,true));
        task.display.raw=task.bars;
        assertNotNull(FullscreenLayout.capture(access,task,TIM,true));
        Activity.top=new Activity("another.app",task);
        assertNull(FullscreenLayout.capture(access,task,TIM,true));
    }

    @Test public void captureSkipsNonFullscreenAndMissingWindows()throws Exception{
        WindowEngine.Session s=convert();
        Task task=(Task)s.task;
        assertNull(FullscreenLayout.capture(access,task,"other.app",false));
        task.page=config(5,TASK);
        assertNull(FullscreenLayout.capture(access,task,TIM,false));
        task.page=config(1,SCREEN);task.window=null;
        assertNull(FullscreenLayout.capture(access,task,TIM,false));
    }

    @Test public void mergedTimResultKeepsGlobalAndOverrideWhileOrdinaryAppsUseLocalBounds()throws Exception{
        Configuration floating=config(5,TASK),global=config(1,SCREEN);
        Object nativeReport=merged(global,floating);
        assertSame(nativeReport,policy.merged(nativeReport,standalone(TIM)));
        Object other=policy.merged(nativeReport,standalone("com.tencent.mobileqq"));
        Configuration local=(Configuration)access.call(other,"getOverrideConfiguration");
        assertEquals(1,mode(local));assertEquals(TASK,maxBounds(local));
        assertEquals(global,access.call(other,"getGlobalConfiguration"));
        assertEquals(floating,access.call(nativeReport,"getOverrideConfiguration"));
        assertSame(global,policy.processConfiguration(global,standalone("example.app")));
        assertEquals(1,mode(policy.processConfiguration(floating,standalone("example.app"))));
        Configuration wechat=policy.configuration(floating,standalone("com.tencent.mm"));
        assertEquals(5,mode(wechat));assertEquals(TASK,maxBounds(wechat));
        assertEquals(5,mode(floating));assertEquals(SCREEN,maxBounds(floating));
    }

    @Test public void tokenProcessAndIWindowAgreeWhenTopActivityDiffersFromTaskRoot()throws Exception{
        WindowEngine.Session s=new WindowEngine.Session();
        Task task=new Task(lock);s.task=task;s.pkg="another.app";
        Activity.top=new Activity(TIM,task);
        Binder client=new Binder();
        task.window=new Window(()->client,Activity.top);
        set(engine,"sessions",List.of(s));
        assertEquals(NATIVE,engine.activityViewport(Activity.token).viewport());
        assertEquals(1,Activity.reads);
        assertEquals(NATIVE,engine.recordViewport(Activity.top).viewport());
        var owner=engine.clientOwner(task.window.mClient());
        assertSame(s,owner.session());assertEquals(NATIVE,owner.viewport());
        assertNull(engine.clientOwner((IInterface)Binder::new));
        // Navigate into a non-TIM Activity in a TIM-rooted task.
        s.pkg=TIM;Activity.top=new Activity("another.app",task);
        task.window=new Window(()->client,Activity.top);
        assertEquals(LOCAL_FULLSCREEN,engine.activityViewport(Activity.token).viewport());
        assertEquals(LOCAL_FULLSCREEN,engine.clientOwner(task.window.mClient()).viewport());
        task.window=new Window(()->client,null);
        assertEquals(NATIVE,engine.clientOwner(task.window.mClient()).viewport());
        task.window=new Window(null,null);
        assertNull(engine.clientOwner((IInterface)()->client));
        task.window=new Window(()->client,Activity.top);
        s.restoring=true;
        assertNull(engine.clientOwner(task.window.mClient()));
        assertNull(engine.activityViewport(Activity.token));
    }

    @Test public void retainedProcessTraceSharesTheActivityBudgetAndReportsBothModes()throws Exception{
        convert();
        var target=engine.recordViewport(Activity.top);
        var lines=new ArrayList<String>();
        EntryTrace trace=new EntryTrace(access,lines::add);
        trace.attach(lock);
        Configuration report=config(5,SCREEN),client=policy.processConfiguration(report,target);
        trace.arm("other.app",1);
        trace.process(Activity.top,report,client,target.viewport());
        assertEquals(1,lines.size());
        trace.arm(TIM,2);
        trace.process(Activity.top,report,report,NATIVE);
        trace.process(Activity.top,report,client,target.viewport());
        assertEquals(3,lines.size());assertEquals(0,Activity.reads);
        assertTrue(lines.get(2).contains("item=ConfigurationChangeItem arg=0 owned=true viewport=KEEP_FULLSCREEN"));
        assertTrue(lines.get(2).contains("before={mode=5,"));
        assertTrue(lines.get(2).contains("outgoing={mode=1,"));
        for(int i=0;i<100;i++)trace.transaction(Activity.token,"ActivityConfigurationChangeItem",1,report,client,target.viewport());
        assertEquals(102,lines.size());assertEquals(99,Activity.reads);
        assertFalse(trace.active());
    }

    @Test public void nativeConfigurationTraceIsPackageScopedBoundedAndSkipsInactiveLookups()throws Exception{
        var lines=new ArrayList<String>();
        EntryTrace trace=new EntryTrace(access,lines::add);
        trace.attach(lock);
        Activity.top=new Activity(TIM,new Task(lock));
        Configuration report=config(5,TASK);
        String item="ActivityConfigurationChangeItem";
        trace.transaction(Activity.token,item,1,report,report,NATIVE);
        assertEquals(0,Activity.reads);
        trace.arm("other.app",1);
        trace.transaction(Activity.token,item,1,report,report,NATIVE);
        assertEquals(1,lines.size()); // TRACE_ARM only
        trace.arm(TIM,2);
        for(int i=0;i<102;i++)trace.transaction(Activity.token,item,1,report,report,NATIVE);
        assertEquals(102,lines.size());
        assertTrue(lines.get(2).contains("owned=true viewport=NATIVE"));
        assertTrue(lines.get(2).contains("outgoing={mode=5,"));
        assertFalse(trace.active());
        assertEquals(101,Activity.reads);
        trace.arm(TIM,3);
        trace.stop();
        trace.resumed(Activity.token);
        assertEquals(101,Activity.reads);
    }

    @Test public void provisionalShareAppliesOnlyToItsExactActivityAndNeverNativeFullscreen()throws Exception{
        Activity.top=new Activity(TIM,new Task(lock));
        assertNull(engine.activityViewport(Activity.token));assertEquals(0,Activity.reads);
        engine.shareLaunch.set(new WindowEngine.ShareLaunch(Activity.top,null,null,null,false));
        assertEquals(NATIVE,engine.activityViewport(Activity.token).viewport());
        assertNull(engine.activityViewport(new Binder()));
        engine.shareLaunch.set(new WindowEngine.ShareLaunch(Activity.top,null,null,null,true));
        assertNull(engine.activityViewport(Activity.token));
        engine.shareLaunch.remove();
        assertNull(engine.activityViewport(Activity.token));
    }

    @Test public void normalDragCommitsOnlyOnReleaseAndSurvivesRefreshMiniAndRotation()throws Exception{
        var s=convert();
        Task task=(Task)s.task;
        Geometry.Placement home=s.normalPlacement;
        int version=s.layoutId;
        assertTrue(WindowEngine.moveNormal(s,"NORMAL_DRAG",0,100));
        assertNotEquals(home,s.dragPlacement);assertEquals(home,s.normalPlacement);
        assertEquals(s.dragPlacement,engine.normalForIme(s));
        assertTrue(WindowEngine.moveNormal(s,"NORMAL_CANCEL",0,0));assertEquals(home,engine.normalForIme(s));
        assertFalse(WindowEngine.moveNormal(s,"NORMAL_DROP",Float.NaN,0));
        assertTrue(WindowEngine.moveNormal(s,"NORMAL_DROP",10000,10000));
        Geometry.Placement dropped=s.normalPlacement;
        assertEquals(home.scale(),dropped.scale(),0);
        assertEquals(s.normalArea.right(),dropped.x()+dropped.scale()*dropped.width(),.001);
        assertEquals(s.normalArea.bottom(),dropped.y()+dropped.scale()*dropped.height(),.001);
        synchronized(lock){
            for(String form:List.of("normal","mini","normal")){
                s.frame=form;
                access.call(engine,"prepareGeometry",new Class<?>[]{WindowEngine.Session.class},s);
                assertEquals(dropped,s.normalPlacement);assertEquals(version,s.layoutId);
            }
            assertTrue(WindowEngine.moveNormal(s,"NORMAL_DRAG",5,70));
            task.display.frame.set(0,0,2340,1080);task.display.rotation=1;
            access.call(engine,"prepareGeometry",new Class<?>[]{WindowEngine.Session.class},s);
            assertNull(s.dragPlacement);assertNotEquals(version,s.layoutId);
            var landscape=s.normalPlacement;
            assertEquals(s.normalArea.right(),landscape.x()+landscape.scale()*landscape.width(),.002);
            assertTrue(landscape.y()>=s.normalArea.top());
            assertTrue(landscape.y()+landscape.height()*landscape.scale()<=s.normalArea.bottom()+.002f);
        }
    }
}
