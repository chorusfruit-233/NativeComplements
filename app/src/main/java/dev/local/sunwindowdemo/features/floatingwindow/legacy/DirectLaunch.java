package dev.local.sunwindowdemo;

import android.content.Intent;
import java.lang.reflect.Method;
import java.util.List;
import java.util.function.Consumer;
import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/** Recognize a foreground app launch only after Android has selected its actual task. */
final class DirectLaunch {
    private static final int SPECIAL=Intent.FLAG_ACTIVITY_CLEAR_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP
        |Intent.FLAG_ACTIVITY_MULTIPLE_TASK|Intent.FLAG_ACTIVITY_NEW_DOCUMENT|Intent.FLAG_ACTIVITY_FORWARD_RESULT
        |Intent.FLAG_ACTIVITY_REORDER_TO_FRONT|Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT|Intent.FLAG_ACTIVITY_NO_HISTORY
        |Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY;

    static boolean icon(Intent intent,String pkg,String caller){
        return intent!=null&&Intent.ACTION_MAIN.equals(intent.getAction())&&intent.hasCategory(Intent.CATEGORY_LAUNCHER)
            &&intent.getComponent()!=null&&intent.getComponent().getPackageName().equals(pkg)
            &&intent.getData()==null&&intent.getType()==null&&intent.getClipData()==null&&intent.getSelector()==null
            &&(intent.getFlags()&SPECIAL)==0&&caller!=null&&!caller.equals(pkg)&&!Wire.PKG.equals(caller)
            &&!BackBridge.PACKAGE.equals(caller)&&!"android".equals(caller);
    }

    static WindowEngine.Session selected(FrameworkAccess a,WindowEngine engine,Object starter)throws Exception{
        if(!engine.hasWindows())return null;
        Object task=a.field(starter,"mTargetTask");
        WindowEngine.Session s=engine.directTarget(task);
        if(s==null)return null;
        Object activity=a.field(starter,"mStartActivity");
        if(activity==null||!icon((Intent)a.field(activity,"intent"),s.pkg,(String)a.field(activity,"launchedFromPackage"))
            ||(Integer)a.field(activity,"mUserId")!=s.userId||a.field(activity,"resultTo")!=null
            ||!s.hosted&&a.integer(activity,"getUid")!=s.uid||!(Boolean)a.field(starter,"mDoResume")
            ||a.bool(starter,"avoidMoveToFront"))return null;
        Object request=a.field(starter,"mRequest"),source=a.field(starter,"mSourceRecord");
        if(request==null||a.field(request,"originatingPendingIntent")!=null
            ||source!=null&&engine.owns(a.call(source,"getTask")))return null;
        return s;
    }

    static boolean foregroundOptions(FrameworkAccess a,Object safe)throws Exception{
        Object options=safe==null?null:a.call(safe,"getOriginalOptions");
        if(options==null)return true;
        int mode=a.integer(options,"getLaunchWindowingMode");
        return (mode==0||mode==1)&&a.call(options,"getLaunchRootTask")==null&&a.integer(options,"getLaunchDisplayId")<=0;
    }

    static void install(XposedModule module,List<XposedInterface.HookHandle> handles,FrameworkAccess a,
            WindowEngine engine,Class<?> starter,Consumer<String> log){
        ClassLoader loader=starter.getClassLoader();
        try{
            // In recycleTask, the system has already checked launch permission, selected
            // the existing root and collected its transition. A plain icon tap needs
            // no resetTaskIfNeeded, performClearTop or second launcher Activity.
            Method flags=a.method(starter,"complyActivityFlags",a.task,a.activity,
                Class.forName("com.android.server.uri.NeededUriGrants",false,loader));
            if(flags.getReturnType()!=void.class)throw new NoSuchMethodException("complyActivityFlags");
            handles.add(module.hook(flags).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain->{
                if(chain.getArg(1)!=null&&chain.getArg(2)==null&&engine.owns(chain.getArg(0)))try{
                    Object instance=chain.getThisObject();
                    WindowEngine.Session s=selected(a,engine,instance);
                    if(s!=null&&s.task==chain.getArg(0)&&!(Boolean)a.field(instance,"mAddingToTask")){
                        Object activity=a.field(instance,"mStartActivity");
                        Intent intent=(Intent)a.field(activity,"intent");
                        android.os.Bundle extras=intent.getExtras();
                        if((intent.getFlags()&Intent.FLAG_ACTIVITY_NEW_TASK)!=0&&(extras==null||extras.isEmpty())){
                            log.accept("DIRECT_LAUNCH_KEEP_PAGE task="+s.taskId);
                            return null;
                        }
                    }
                }catch(Exception error){log.accept("DIRECT_LAUNCH_NATIVE "+FrameworkAccess.reason(error));}
                return chain.proceed();
            }));
        }catch(Exception|LinkageError error){log.accept("DIRECT_KEEP_UNAVAILABLE "+FrameworkAccess.reason(error));}
        try{
            Class<?> supervisor=Class.forName("com.android.server.wm.ActivityTaskSupervisor",false,loader);
            Class<?> safe=Class.forName("com.android.server.wm.SafeActivityOptions",false,loader);
            Method recents=a.method(supervisor,"startActivityFromRecents",int.class,int.class,int.class,safe);
            if(recents.getReturnType()!=int.class)throw new NoSuchMethodException("startActivityFromRecents");
            handles.add(module.hook(recents).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain->{
                WindowEngine.Session s=engine.recentsTarget((Integer)chain.getArg(2));
                if(s!=null)try{
                    if(!foregroundOptions(a,chain.getArg(3)))s=null;
                }catch(Exception error){s=null;}
                Object result=chain.proceed();
                // START_TASK_TO_FRONT is the native fast path for a live recent task.
                if(s!=null&&Integer.valueOf(2).equals(result))engine.directStarted(s,s.task,"recents");
                return result;
            }));
        }catch(Exception|LinkageError error){log.accept("DIRECT_RECENTS_UNAVAILABLE "+FrameworkAccess.reason(error));}
    }
}
