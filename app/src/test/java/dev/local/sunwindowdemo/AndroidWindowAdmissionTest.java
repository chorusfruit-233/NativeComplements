package dev.local.sunwindowdemo;

import android.content.ComponentName;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.Binder;
import android.os.Handler;
import android.os.Looper;
import java.lang.reflect.*;
import java.util.ArrayList;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,manifest=Config.NONE)
public class AndroidWindowAdmissionTest {
    static final Object LOCK=new Object();
    public static final class Atm { public boolean mSupportsMultiWindow=true,mSupportsFreeformWindowManagement=true; }
    public record Root(Task task) {
        public Task focused(){return task;}
        public void forAllTasks(java.util.function.Consumer<Object> visitor){
            assertTrue(Thread.holdsLock(LOCK));visitor.accept(task);
        }
        public Task anyTaskForId(int id,int mode){return id==task.mTaskId&&mode==0?task:null;}
    }
    public static final class Display { public int mDisplayId;public Rect getBounds(){return new Rect(0,0,1200,2600);} }
    public static final class Area {
        public boolean isValidWindowingMode(int mode,Object activity,Task task){
            assertTrue(Thread.holdsLock(LOCK));assertSame(task,task.candidate.get());return task.areaValid;
        }
    }
    public static final class Animator {
        boolean leashed;int reads;
        public boolean hasLeash(){assertTrue(Thread.holdsLock(LOCK));reads++;return leashed;}
    }
    public static final class TransitionController {
        boolean transitioning;int reads;
        public boolean inTransition(Task task){assertTrue(Thread.holdsLock(LOCK));reads++;return transitioning;}
    }
    public static final class Page {
        final String packageName;
        final Task task;
        boolean finishing;
        int uid=12345;
        Page(Task task,String pkg){this.task=task;packageName=pkg;}
        public int getUid(){return uid;}
        public Task getTask(){return task;}
    }
    public static final class Task {
        public final Animator mSurfaceAnimator=new Animator();
        public final TransitionController mTransitionController=new TransitionController();
        public long mLastTimeMoved=123;
        public int mTaskId=42,mUserId;public ComponentName realActivity=new ComponentName("example.app","example.app.Main");
        public Point mLastSurfaceSize=new Point(1200,2133);
        final ThreadLocal<Object> candidate;final Area area=new Area();final Display display=new Display();
        final Configuration requested=new Configuration();
        int mode=1,relativeRotation,displayReads,resizeReads;boolean opaque,root=true,freeform=true,areaValid=true,throwResize,top,focusable=true;
        Task(ThreadLocal<Object> candidate){this.candidate=candidate;}
        public boolean isForceOpaque(){assertTrue(Thread.holdsLock(LOCK));return opaque;}
        public boolean isRootTask(){return root;}
        public boolean isLeafTask(){return true;}
        public boolean isAttached(){return true;}
        public Area getParent(){return area;}
        public Display getDisplayContent(){displayReads++;return display;}
        int activityType=1;public int getActivityType(){return activityType;}
        public int getRelativeDisplayRotation(){return relativeRotation;}
        public Area getDisplayArea(){return area;}
        public boolean supportsFreeformInDisplayArea(Area area){
            assertTrue(Thread.holdsLock(LOCK));assertSame(this,candidate.get());resizeReads++;
            if(throwResize)throw new IllegalStateException("native query failed");return freeform;
        }
        public boolean isOverrideBoundsAllowed(){assertSame(this,candidate.get());return true;}
        public boolean isOverrideWindowingModeAllowed(){assertSame(this,candidate.get());return true;}
        Page topPage,rootPage;
        boolean visible=true;
        public Object topRunningActivity(){return topPage;}
        public Object getRootActivity(){return rootPage;}
        public boolean isVisibleRequested(){return visible;}
        public Intent getBaseIntent(){return new Intent();}
        public int getWindowingMode(){return mode;}
        public boolean isAlwaysOnTop(){return top;}
        public boolean isFocusable(){return focusable;}
        public Configuration getRequestedOverrideConfiguration(){return requested;}
        public boolean isForceTranslucent(){return true;}
    }
    private static void set(Object target,String name,Object value)throws Exception{
        Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);f.set(target,value);
    }
    private static FrameworkAccess access()throws Exception{
        Class<?> unsafe=Class.forName("sun.misc.Unsafe");Field singleton=unsafe.getDeclaredField("theUnsafe");singleton.setAccessible(true);
        FrameworkAccess a=(FrameworkAccess)unsafe.getMethod("allocateInstance",Class.class).invoke(singleton.get(null),FrameworkAccess.class);
        set(a,"methods",new java.util.concurrent.ConcurrentHashMap<>());set(a,"fields",new java.util.concurrent.ConcurrentHashMap<>());
        set(a,"tda",Area.class);set(a,"task",Task.class);set(a,"wc",Task.class);set(a,"activity",Object.class);return a;
    }
    private static void rejected(AndroidWindowAdmission adapter,Task task,String message)throws Exception{
        try{synchronized(LOCK){adapter.validate(task,true);}fail("expected rejection");}
        catch(IllegalStateException error){assertEquals(message,error.getMessage());}
    }
    @Test public void legacyOverridePolicyStillRequiresNativeFreeformAndAreaAdmission()throws Exception{
        ThreadLocal<Object> candidate=new ThreadLocal<>();Task task=new Task(candidate);FrameworkAccess a=access();
        set(a,"nativeOverrideValidation",true);
        Atm atm=new Atm();AndroidWindowAdmission adapter=new AndroidWindowAdmission(a,atm,candidate);
        atm.mSupportsFreeformWindowManagement=false;rejected(adapter,task,WindowAdmission.Rejection.CAPABILITY.message);
        atm.mSupportsFreeformWindowManagement=true;task.freeform=false;
        rejected(adapter,task,WindowAdmission.Rejection.RESIZE.message);assertNull(candidate.get());
        task.freeform=true;task.areaValid=false;rejected(adapter,task,WindowAdmission.Rejection.RESIZE.message);
    }
    @Test public void earlyRejectionNeverQueriesDisplayResizeOrLaterNativeApis()throws Exception{
        ThreadLocal<Object> candidate=new ThreadLocal<>();Atm atm=new Atm();Task task=new Task(candidate);
        AndroidWindowAdmission adapter=new AndroidWindowAdmission(access(),atm,candidate);
        task.opaque=true;rejected(adapter,task,WindowAdmission.Rejection.OPAQUE.message);assertEquals(0,task.displayReads);
        task.opaque=false;atm.mSupportsMultiWindow=false;rejected(adapter,task,WindowAdmission.Rejection.CAPABILITY.message);assertEquals(0,task.displayReads);
        atm.mSupportsMultiWindow=true;task.root=false;rejected(adapter,task,WindowAdmission.Rejection.HIERARCHY.message);assertEquals(0,task.displayReads);
        assertEquals(0,task.resizeReads);assertNull(candidate.get());
    }
    @Test public void resizeCandidateIsExactAndPreviousCandidateSurvivesSuccessRejectionAndNativeFailure()throws Exception{
        ThreadLocal<Object> candidate=new ThreadLocal<>();Task task=new Task(candidate);Object previous=new Object();candidate.set(previous);
        AndroidWindowAdmission adapter=new AndroidWindowAdmission(access(),new Atm(),candidate);
        synchronized(LOCK){adapter.validate(task,true);}assertSame(previous,candidate.get());
        task.freeform=false;rejected(adapter,task,WindowAdmission.Rejection.RESIZE.message);assertSame(previous,candidate.get());
        task.freeform=true;task.throwResize=true;
        try{synchronized(LOCK){adapter.validate(task,true);}fail("expected native failure");}catch(InvocationTargetException expected){assertEquals("native query failed",expected.getCause().getMessage());}
        assertSame(previous,candidate.get());candidate.remove();task.throwResize=false;
        synchronized(LOCK){adapter.validate(task,true);}assertNull(candidate.get());
    }
    @Test public void busyEntryKeepsRetryExceptionAndNeverGrantsResizeCandidate()throws Exception{
        ThreadLocal<Object> candidate=new ThreadLocal<>();Task task=new Task(candidate);task.relativeRotation=1;
        AndroidWindowAdmission adapter=new AndroidWindowAdmission(access(),new Atm(),candidate);
        try{synchronized(LOCK){adapter.validate(task,true);}fail("expected retry");}catch(WindowEngine.EntryNotReady expected){assertEquals(WindowAdmission.Rejection.WAIT.message,expected.getMessage());}
        assertEquals(0,task.resizeReads);assertNull(candidate.get());
    }
    @Test public void ordinaryEntryRejectsNativeLeashAndTransitionButLinkedEntryOnlyBypassesThose()throws Exception{
        ThreadLocal<Object> candidate=new ThreadLocal<>();Task task=new Task(candidate);
        AndroidWindowAdmission adapter=new AndroidWindowAdmission(access(),new Atm(),candidate);
        synchronized(LOCK){adapter.validate(task,false);}
        assertEquals(1,task.mSurfaceAnimator.reads);assertEquals(1,task.mTransitionController.reads);
        task.mSurfaceAnimator.leashed=true;
        try{synchronized(LOCK){adapter.validate(task,false);}fail("ordinary entry must wait for leash");}
        catch(WindowEngine.EntryNotReady expected){assertEquals("leash rejection short-circuits native transition query",1,task.mTransitionController.reads);}
        task.mSurfaceAnimator.leashed=false;task.mTransitionController.transitioning=true;
        try{synchronized(LOCK){adapter.validate(task,false);}fail("ordinary entry must wait for transition");}
        catch(WindowEngine.EntryNotReady expected){assertNull(candidate.get());}
        int animatorReads=task.mSurfaceAnimator.reads,transitionReads=task.mTransitionController.reads;
        synchronized(LOCK){adapter.validate(task,true);}
        assertEquals(animatorReads,task.mSurfaceAnimator.reads);assertEquals(transitionReads,task.mTransitionController.reads);
        task.relativeRotation=1;
        try{synchronized(LOCK){adapter.validate(task,true);}fail("linked entry must still wait for relative rotation");}
        catch(WindowEngine.EntryNotReady expected){assertNull(candidate.get());}
    }
    @Test public void snapshotCopiesNativeConfigurationAndInheritedFreeformGetsLocalFullscreenEndpoint()throws Exception{
        ThreadLocal<Object> candidate=new ThreadLocal<>();Task task=new Task(candidate);FrameworkAccess a=access();
        AndroidWindowAdmission adapter=new AndroidWindowAdmission(a,new Atm(),candidate);
        Object nativeConfig=a.field(task.requested,"windowConfiguration");
        a.call(nativeConfig,"setWindowingMode",new Class<?>[]{int.class},1);a.call(nativeConfig,"setAlwaysOnTop",new Class<?>[]{int.class},2);
        WindowEngine.Session snapshot;
        synchronized(LOCK){snapshot=adapter.snapshot(task,"example.app","token",true,null);}
        assertSame(task,snapshot.task);assertNotSame(task.requested,snapshot.originalConfig);assertTrue(snapshot.forceTranslucent);
        assertEquals(1,snapshot.mode);assertTrue(snapshot.bounds.isEmpty());assertEquals(1200,snapshot.logicalShort);
        task.mode=5;task.focusable=false;
        a.call(nativeConfig,"setWindowingMode",new Class<?>[]{int.class},5);a.call(nativeConfig,"setAlwaysOnTop",new Class<?>[]{int.class},1);
        a.call(nativeConfig,"setBounds",new Class<?>[]{Rect.class},new Rect(20,30,620,1030));
        synchronized(LOCK){snapshot=adapter.snapshot(task,"example.app","token",true,null);}
        assertEquals(1,snapshot.mode);assertEquals(2,snapshot.topState);assertTrue(snapshot.bounds.isEmpty());
        assertEquals(5,a.integer(nativeConfig,"getWindowingMode"));assertEquals(new Rect(20,30,620,1030),a.call(nativeConfig,"getBounds"));
        try{synchronized(LOCK){adapter.snapshot(task,"example.app","token",false,null);}fail("cannot acquire unlinked native freeform");}
        catch(IllegalStateException error){assertEquals(WindowAdmission.Rejection.OWNERSHIP.message,error.getMessage());}
    }

    private static final String GEMINI="com.google.android.apps.bard";
    private static final String GOOGLE="com.google.android.googlequicksearchbox";
    private static Task hostedTask(ThreadLocal<Object> candidate){
        Task task=new Task(candidate);
        task.realActivity=new ComponentName(GEMINI,GEMINI+".shellapp.BardEntryPointActivity");
        task.topPage=task.rootPage=new Page(task,GOOGLE);
        return task;
    }

    @Test public void shellEntryAndLiveHostHaveSeparateIdentities()throws Exception{
        Task task=hostedTask(new ThreadLocal<>());FrameworkAccess a=access();
        var adapter=new AndroidWindowAdmission(a,new Atm(),task.candidate);
        synchronized(LOCK){
            var binding=AndroidWindowAdmission.hostedRoot(a,task,GOOGLE);
            assertNotNull(binding);
            assertTrue(binding.matches(a,task));
            assertFalse(binding.matches(a,hostedTask(task.candidate)));
            var snapshot=adapter.snapshot(task,binding.entry().getPackageName(),"token",false,null);
            assertEquals(GEMINI,snapshot.pkg);
            assertEquals(task.realActivity.flattenToString(),snapshot.component);
            assertEquals(task.topPage.uid,snapshot.uid);
            assertSame(task.topPage,snapshot.orientationActivity);
            assertNull(AndroidWindowAdmission.hostedRoot(a,task,GEMINI));
            assertNull(AndroidWindowAdmission.hostedRoot(a,task,"other.host"));
            try{adapter.snapshot(task,GOOGLE,"token",false,null);fail("ordinary request must still match the task");}
            catch(IllegalStateException e){assertEquals(WindowAdmission.Rejection.IDENTITY.message,e.getMessage());}
            task.topPage=task.rootPage=new Page(task,GOOGLE);
            assertFalse(binding.matches(a,task));
        }
    }

    @Test public void foreignChildOrSystemSurfaceCannotBeMistakenForHostedRoot()throws Exception{
        Task task=hostedTask(new ThreadLocal<>());FrameworkAccess a=access();
        synchronized(LOCK){
            task.rootPage=new Page(task,GEMINI);
            assertNull(AndroidWindowAdmission.hostedRoot(a,task,GOOGLE));
            task.rootPage=task.topPage;
            task.topPage.finishing=true;
            assertNull(AndroidWindowAdmission.hostedRoot(a,task,GOOGLE));
            task.topPage.finishing=false;task.topPage.uid=1000;
            assertNull(AndroidWindowAdmission.hostedRoot(a,task,GOOGLE));
            task.topPage.uid=1012345;
            assertNull(AndroidWindowAdmission.hostedRoot(a,task,GOOGLE));
            task.topPage.uid=12345;task.activityType=4;
            assertNull(AndroidWindowAdmission.hostedRoot(a,task,GOOGLE));
            task.activityType=1;task.mode=5;
            assertNull(AndroidWindowAdmission.hostedRoot(a,task,GOOGLE));
            task.mode=1;task.visible=false;
            assertNull(AndroidWindowAdmission.hostedRoot(a,task,GOOGLE));
            task.visible=true;
            for(String excluded:new String[]{"com.android.launcher3",Wire.PKG,BackBridge.PACKAGE}){
                task.realActivity=new ComponentName(excluded,"Entry");
                assertNull(AndroidWindowAdmission.hostedRoot(a,task,GOOGLE));
            }
        }
    }

    @Test public void longBackUsesBoundHostOnlyForSamePreparedPageAndToken()throws Exception{
        FrameworkAccess a=access();
        set(a,"lookup",Root.class.getMethod("anyTaskForId",int.class,int.class));
        set(a,"focused",Root.class.getMethod("focused"));set(a,"nativeOverrideValidation",true);
        var logs=new ArrayList<String>();WindowEngine engine=new WindowEngine(a,logs::add);
        Field candidate=WindowEngine.class.getDeclaredField("resizeCandidate");candidate.setAccessible(true);
        @SuppressWarnings("unchecked") Task task=hostedTask((ThreadLocal<Object>)candidate.get(engine));
        task.mSurfaceAnimator.leashed=true;
        Handler handler=new Handler(Looper.getMainLooper());
        set(engine,"context",RuntimeEnvironment.getApplication());set(engine,"handler",handler);
        set(engine,"lock",LOCK);set(engine,"root",new Root(task));set(engine,"atm",new Atm());
        Binder lease=new Binder();set(engine,"uiLease",lease);set(engine,"attached",true);engine.preflightReady();
        String token=Wire.token();
        var ctor=Class.forName("dev.local.sunwindowdemo.WindowEngine$BackPreparation").getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var host=AndroidWindowAdmission.hostedRoot(a,task,GOOGLE);
        set(engine,"backPreparation",ctor.newInstance(task,token,null,null,lease,host));
        Method command=WindowEngine.class.getDeclaredMethod("command",Intent.class);command.setAccessible(true);
        Intent request=new Intent().putExtra("op","GESTURE").putExtra("predictiveEntry",true).putExtra("protocol",Wire.PROTOCOL)
            .putExtra("package",GOOGLE).putExtra("taskId",task.mTaskId);
        try{
            command.invoke(engine,request.putExtra("token",Wire.token()));
            assertTrue(logs.toString(),logs.stream().anyMatch(line->line.contains("手势任务已变化")));
            logs.clear();
            command.invoke(engine,request.putExtra("token",token));
            assertTrue(logs.toString(),logs.contains("ENTRY_WAIT task="+task.mTaskId));
            task.topPage=task.rootPage=new Page(task,GOOGLE);
            org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(35));
            assertTrue(logs.toString(),logs.stream().anyMatch(line->line.contains("托管页面已改变")));
        }finally{handler.removeCallbacksAndMessages(null);}
    }

    @Test public void panelDispatchesMainOnlyOnceAndWaitsForTimBeforeEnteringFreeform()throws Exception{
        FrameworkAccess a=access();
        set(a,"lookup",Root.class.getMethod("anyTaskForId",int.class,int.class));
        set(a,"focused",Root.class.getMethod("focused"));set(a,"nativeOverrideValidation",true);
        var logs=new ArrayList<String>();WindowEngine engine=new WindowEngine(a,logs::add);
        Field candidate=WindowEngine.class.getDeclaredField("resizeCandidate");candidate.setAccessible(true);
        @SuppressWarnings("unchecked") Task task=new Task((ThreadLocal<Object>)candidate.get(engine));
        task.visible=false;task.realActivity=new ComponentName("com.tencent.tim","com.tencent.mobileqq.activity.SplashActivity");
        var app=RuntimeEnvironment.getApplication();
        var packages=org.robolectric.Shadows.shadowOf(app.getPackageManager());
        packages.addActivityIfNotPresent(task.realActivity).exported=true;
        var filter=new android.content.IntentFilter(Intent.ACTION_MAIN);
        filter.addCategory(Intent.CATEGORY_LAUNCHER);
        packages.addIntentFilterForActivity(task.realActivity,filter);
        var starts=new ArrayList<Intent>();
        var context=new android.content.ContextWrapper(app){
            @Override public void startActivity(Intent target,android.os.Bundle options){starts.add(target);}
        };
        Handler handler=new Handler(Looper.getMainLooper());
        set(engine,"context",context);set(engine,"handler",handler);
        set(engine,"lock",LOCK);set(engine,"root",new Root(task));set(engine,"atm",new Atm());
        set(engine,"uiLease",new Binder());set(engine,"attached",true);engine.preflightReady();
        var request=new Intent().putExtra("op","OPEN").putExtra("protocol",Wire.PROTOCOL)
            .putExtra("package","com.tencent.tim").putExtra("taskId",-1).putExtra("token",Wire.token());
        try{
            a.call(engine,"command",new Class<?>[]{Intent.class},request);
            var looper=org.robolectric.Shadows.shadowOf(Looper.getMainLooper());
            looper.idleFor(java.time.Duration.ofMillis(100));
            assertEquals(logs.toString(),1,starts.size());
            assertEquals(task.realActivity,starts.get(0).getComponent());
            assertTrue(logs.toString(),logs.contains("ENTRY_WAIT task=42"));
            assertTrue(logs.toString(),logs.contains("FULLSCREEN_LAYOUT_SKIP task=42 panel=true"));
            looper.idleFor(java.time.Duration.ofSeconds(2));
            assertTrue(logs.toString(),logs.stream().anyMatch(line->line.contains("TIM 全屏布局尚未就绪")));
            assertEquals(1,starts.size());assertFalse(engine.hasWindows());assertEquals(1,task.mode);
        }finally{handler.removeCallbacksAndMessages(null);}
    }

    @Test public void api35LongBackUsesReadyBackendAndNativeAdmission()throws Exception {
        FrameworkAccess a=access();set(a,"lookup",Root.class.getMethod("anyTaskForId",int.class,int.class));
        set(a,"nativeOverrideValidation",true);
        var logs=new ArrayList<String>();WindowEngine engine=new WindowEngine(a,logs::add);
        Field candidate=WindowEngine.class.getDeclaredField("resizeCandidate");candidate.setAccessible(true);
        @SuppressWarnings("unchecked") Task task=new Task((ThreadLocal<Object>)candidate.get(engine));
        task.mSurfaceAnimator.leashed=true;
        Atm atm=new Atm();Handler handler=new Handler(Looper.getMainLooper());
        set(engine,"context",RuntimeEnvironment.getApplication());set(engine,"handler",handler);
        set(engine,"lock",LOCK);set(engine,"root",new Root(task));set(engine,"atm",atm);
        set(engine,"uiLease",new Binder());set(engine,"attached",true);
        Method command=WindowEngine.class.getDeclaredMethod("command",Intent.class);command.setAccessible(true);
        Intent request=new Intent().putExtra("op","GESTURE").putExtra("predictiveEntry",true).putExtra("protocol",Wire.PROTOCOL)
            .putExtra("package","example.app").putExtra("taskId",task.mTaskId).putExtra("token",Wire.token());
        try{
            command.invoke(engine,request);
            assertTrue(logs.stream().anyMatch(s->s.contains("小窗后端预检未就绪")));
            assertEquals(0,task.displayReads);

            logs.clear();engine.preflightReady();atm.mSupportsFreeformWindowManagement=false;
            command.invoke(engine,request);
            assertTrue(logs.toString(),logs.stream().anyMatch(s->s.contains(WindowAdmission.Rejection.CAPABILITY.message)));
            assertEquals(0,task.displayReads);

            logs.clear();atm.mSupportsFreeformWindowManagement=true;
            command.invoke(engine,request);
            assertTrue(logs.toString(),logs.contains("ENTRY_WAIT task="+task.mTaskId));
            assertTrue(task.displayReads>0);
        }finally{handler.removeCallbacksAndMessages(null);}
    }
}
