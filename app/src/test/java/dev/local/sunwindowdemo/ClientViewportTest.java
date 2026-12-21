package dev.local.sunwindowdemo;

import android.content.res.Configuration;
import android.graphics.Rect;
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
    private static final Rect TASK=new Rect(0,0,1080,1920);
    private final Object lock=new Object();
    private FrameworkAccess access;
    private ServerViewport policy;
    private WindowEngine engine;

    public static final class Task {
        final int mTaskId=7;
        final Object lock;
        Window window;
        Task(Object lock){this.lock=lock;}
        public void forAllWindows(Consumer<Object> visitor,boolean topFirst){
            assertTrue(Thread.holdsLock(lock));
            visitor.accept(window);
        }
    }
    public record Activity(String packageName,Task task) {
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
    public record Window(IInterface mClient,Activity mActivityRecord) {}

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
        c.screenWidthDp=384;
        c.screenHeightDp=Math.round(bounds.height()*160f/c.densityDpi);
        Object wc=access.field(c,"windowConfiguration");
        access.call(wc,"setWindowingMode",new Class<?>[]{int.class},mode);
        access.call(wc,"setBounds",new Class<?>[]{Rect.class},new Rect(bounds));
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

    @Test public void timReceivesNativeEntryResizeAndExitWithoutAChangeOfDisplay()throws Exception{
        var viewport=WindowPolicy.viewport(TIM);
        assertEquals(NATIVE,viewport);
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
            // Previously the local fullscreen report masked the Android multi-window callback.
            dispatch.invoke(current,record,policy.configuration(floating,LOCAL_FULLSCREEN));
            assertTrue(activity.changes.isEmpty());
            for(Configuration report:List.of(floating,resize,config(1,SCREEN))){
                dispatch.invoke(current,record,policy.configuration(report,WindowPolicy.viewport(TIM)));
            }
            assertEquals(List.of(true,false),activity.changes);
        }
    }

    @Test public void mergedTimResultKeepsGlobalAndOverrideWhileOrdinaryAppsUseLocalBounds()throws Exception{
        Configuration floating=config(5,TASK),global=config(1,SCREEN);
        Object nativeReport=merged(global,floating);
        assertSame(nativeReport,policy.merged(nativeReport,WindowPolicy.viewport(TIM)));
        Object other=policy.merged(nativeReport,WindowPolicy.viewport("com.tencent.mobileqq"));
        Configuration local=(Configuration)access.call(other,"getOverrideConfiguration");
        assertEquals(1,mode(local));assertEquals(TASK,maxBounds(local));
        assertEquals(global,access.call(other,"getGlobalConfiguration"));
        assertEquals(floating,access.call(nativeReport,"getOverrideConfiguration"));
        assertSame(global,policy.processConfiguration(global,LOCAL_FULLSCREEN));
        assertEquals(1,mode(policy.processConfiguration(floating,LOCAL_FULLSCREEN)));
        Configuration wechat=policy.configuration(floating,WindowPolicy.viewport("com.tencent.mm"));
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
        assertEquals(NATIVE,engine.activityViewport(Activity.token));
        assertEquals(1,Activity.reads);
        assertEquals(NATIVE,engine.recordViewport(Activity.top));
        var owner=engine.clientOwner(task.window.mClient());
        assertSame(s,owner.session());assertEquals(NATIVE,owner.viewport());
        assertNull(engine.clientOwner((IInterface)Binder::new));
        // Navigate into a non-TIM Activity in a TIM-rooted task.
        s.pkg=TIM;Activity.top=new Activity("another.app",task);
        task.window=new Window(()->client,Activity.top);
        assertEquals(LOCAL_FULLSCREEN,engine.activityViewport(Activity.token));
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
        assertEquals(NATIVE,engine.activityViewport(Activity.token));
        assertNull(engine.activityViewport(new Binder()));
        engine.shareLaunch.set(new WindowEngine.ShareLaunch(Activity.top,null,null,null,true));
        assertNull(engine.activityViewport(Activity.token));
        engine.shareLaunch.remove();
        assertNull(engine.activityViewport(Activity.token));
    }
}
