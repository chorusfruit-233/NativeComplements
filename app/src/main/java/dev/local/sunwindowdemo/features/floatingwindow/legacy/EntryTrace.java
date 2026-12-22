package dev.local.sunwindowdemo;

import android.content.res.Configuration;
import android.os.IBinder;
import android.os.SystemClock;
import java.util.function.Consumer;

/** Bounded, system-side diagnostics for an explicitly requested launch, including
 * transactions built before WindowEngine owns the task. Never changes arguments.
 */
final class EntryTrace {
    private final FrameworkAccess a;
    private final Consumer<String> log;
    private volatile Object wmLock;
    private String pkg;
    private long request;
    private volatile long until;
    private int remaining;
    EntryTrace(FrameworkAccess access,Consumer<String> logger){a=access;log=logger;}
    void attach(Object lock){wmLock=lock;}
    synchronized void arm(String packageName,long generation){
        pkg=packageName;request=generation;remaining=100;until=SystemClock.elapsedRealtime()+20000;
        log.accept("ENTRY_LAYOUT_TRACE_ARM request="+request+" package="+pkg+" budget=100 windowMs=20000");
    }
    synchronized void stop(){until=0;}
    // A cold trace must not trigger another ActivityRecord lookup, lock or argument copy.
    boolean active(){
        long deadline=until;
        return deadline!=0&&SystemClock.elapsedRealtime()<deadline;
    }
    private synchronized boolean matches(Object record)throws Exception {
        return record!=null&&remaining>0&&active()
            &&pkg!=null&&pkg.equals(a.field(record,"packageName"))&&a.integer(record,"getUid")/100000==0;
    }
    private synchronized void emit(String message){
        if(remaining<=0||!active())return;
        if(--remaining==0)until=0;
        log.accept("ENTRY_LAYOUT_"+message+" request="+request);
    }
    private Object record(IBinder token)throws Exception {
        return token==null?null:a.method(a.activity,"forTokenLocked",IBinder.class).invoke(null,token);
    }
    private String identity(Object record)throws Exception {
        Object task=a.call(record,"getTask");
        return " task="+(task==null?-1:a.field(task,"mTaskId"))+" package="+a.field(record,"packageName")
            +" record="+Integer.toHexString(System.identityHashCode(record))+" state="+a.call(record,"getState")
            +" relaunching="+a.bool(record,"isRelaunching");
    }
    private String config(Configuration c)throws Exception {
        if(c==null)return "null";
        Object w=a.field(c,"windowConfiguration");
        return "{mode="+a.integer(w,"getWindowingMode")+",bounds="+a.call(w,"getBounds")
            +",appBounds="+a.call(w,"getAppBounds")+",maxBounds="+a.call(w,"getMaxBounds")
            +",orientation="+c.orientation+",rotation="+a.integer(w,"getRotation")
            +",displayRotation="+a.integer(w,"getDisplayRotation")+",density="+c.densityDpi
            +",dp="+c.screenWidthDp+"x"+c.screenHeightDp+",smallest="+c.smallestScreenWidthDp+"}";
    }
    private void report(Object r,String item,int index,Object before,Object after,WindowPolicy.ClientViewport viewport)throws Exception{
        if(!matches(r))return;
        String label="TX_CONFIG item="+item+" arg="+index+" owned="+(viewport!=null)
            +" viewport="+(viewport==null?"UNOWNED":viewport)+identity(r);
        if(before instanceof Configuration c){
            emit(label+" before="+config(c)+" outgoing="+config((Configuration)after));
        }else if(before!=null&&before.getClass().getName().equals("android.util.MergedConfiguration")){
            emit(label+" before="+config((Configuration)a.call(before,"getMergedConfiguration"))
                +" outgoing="+config((Configuration)a.call(after,"getMergedConfiguration")));
        }
    }
    void transaction(IBinder token,String item,int index,Object before,Object after,WindowPolicy.ClientViewport viewport){
        if(wmLock==null||!active())return;
        try{synchronized(wmLock){report(record(token),item,index,before,after,viewport);}}
        catch(Exception e){emit("TRACE_ERROR "+FrameworkAccess.reason(e));}
    }
    // Process-wide changes already have an exact source ActivityRecord, not a transaction token.
    void process(Object source,Configuration before,Configuration after,WindowPolicy.ClientViewport viewport){
        if(wmLock==null||!active()||viewport!=WindowPolicy.ClientViewport.KEEP_FULLSCREEN)return;
        try{synchronized(wmLock){report(source,"ConfigurationChangeItem",0,before,after,viewport);}}
        catch(Exception e){emit("TRACE_ERROR "+FrameworkAccess.reason(e));}
    }
    void state(String event,Object r){
        if(wmLock==null||!active())return;
        try{synchronized(wmLock){if(matches(r))emit(event+identity(r)+" effective="+config(a.config(r,false)));}}
        catch(Exception e){emit("TRACE_ERROR "+FrameworkAccess.reason(e));}
    }
    void resumed(IBinder token){
        if(wmLock==null||!active())return;
        try{synchronized(wmLock){state("SERVER_RESUMED",record(token));}}
        catch(Exception e){emit("TRACE_ERROR "+FrameworkAccess.reason(e));}
    }
}
