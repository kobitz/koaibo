package com.group_finity.mascot;
import java.lang.management.*;
import java.util.*;
import java.nio.file.*;
import java.awt.Point;
import java.awt.EventQueue;
import java.awt.Window;
import java.util.concurrent.locks.LockSupport;
import com.group_finity.mascot.invent.*;
import java.lang.ref.WeakReference;

public class EngineAudit {
 static final Main app=Main.getInstance();
 static final Manager manager=app.getManager();
 static final com.sun.management.OperatingSystemMXBean os=(com.sun.management.OperatingSystemMXBean)ManagementFactory.getOperatingSystemMXBean();
 static final com.sun.management.ThreadMXBean threads=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
 static final ArrayList<Mascot> pets=new ArrayList<>();
 static final ArrayList<WeakReference<Mascot>> retired=new ArrayList<>();
 static final Thread driver=Thread.currentThread();
 static java.lang.reflect.Method tick;
 static volatile long entered;
 static volatile String phase;
 static void watch(){
  var watcher=new Thread(()->{
   long last=0;
   while(true){
    long start=entered;
    if(start!=0 && last!=start && System.nanoTime()-start>40000000){
     last=start;
     var trace=driver.getStackTrace();
     if(start==entered)System.out.println("SLOWPATH "+phase+" "+Arrays.stream(trace).filter(f->f.getClassName().startsWith("com.group_finity")).limit(5).map(f->f.getClassName().substring("com.group_finity.mascot.".length())+"."+f.getMethodName()+":"+f.getLineNumber()).toList());
    }
    LockSupport.parkNanos(5000000);
   }
  });
  watcher.setDaemon(true);watcher.start();
 }
 static long used(){return Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory();}
 static long children(){return ProcessHandle.current().descendants().filter(ProcessHandle::isAlive).count();}
 static void drain() throws Exception {EventQueue.invokeAndWait(()->{});}
 static void size(int n) throws Exception {
  while(pets.size()>n){var p=pets.remove(pets.size()-1); retired.add(new WeakReference<>(p)); p.dispose();}
  while(pets.size()<n){
   Mascot p=new Mascot("koaibo");
   manager.add(p);
   p.setAnchor(new Point(80+(pets.size()%8)*130,250+(pets.size()/8)*140));
   p.getEnvironment().tick();
   p.setAnchor(new Point(p.getAnchor().x,p.getEnvironment().getWorkArea().getBottom()));
   p.setAnimating(true);
   p.setBehavior(app.getConfiguration("koaibo").buildBehavior("SitAndFaceMouse"));
   pets.add(p);
  }
 }
 static long helperMemory(){
  return ProcessHandle.current().descendants().mapToLong(p->{
   try{return Files.readAllLines(Path.of("/proc/"+p.pid()+"/smaps_rollup")).stream().filter(x->x.startsWith("Pss:")).mapToLong(x->Long.parseLong(x.split("\\s+")[1])).sum();}
   catch(Exception e){return 0L;}
  }).sum()/1024;
 }
 static long childCpu(){
  return ProcessHandle.current().descendants().mapToLong(p->p.info().totalCpuDuration().orElse(java.time.Duration.ZERO).toNanos()).sum();
 }
 static long gcTime(){return ManagementFactory.getGarbageCollectorMXBeans().stream().mapToLong(GarbageCollectorMXBean::getCollectionTime).sum();}
 static void stage(String name,int n,int count,boolean load) throws Exception {
  size(n);
  var overlays=new ArrayList<PropOverlay>();
  var prop=new HeldProp(new Toolbag().props().get("magnifying_glass"),"sweep","");
  if(load) for(int i=0;i<Math.min(4,n);i++) overlays.add(new PropOverlay());
  for(int i=0;i<35;i++){
   long a=System.nanoTime();
   tick.invoke(manager);
   if(i==0)System.out.println("FIRST "+name+" ms="+(System.nanoTime()-a)/1e6);
   Thread.sleep(39);
  }
  drain();System.gc();Thread.sleep(180);
  long alloc=threads.getThreadAllocatedBytes(driver.getId()),cpu=os.getProcessCpuTime(),gc=gcTime();
  long childStart=childCpu();long start=System.nanoTime(),target=start;
  long[] ms=new long[count],edt=new long[count/10];
  int missed=0;
  for(int i=0;i<count;i++){
   phase=name;long a=System.nanoTime();entered=a;
   if(load){
    for(int j=0;j<overlays.size();j++)overlays.get(j).show(prop,pets.get(j).getAnchor(),1,i%50<25);
    if(i%25==0)for(int j=1;j<n;j+=2)ForcedInteractions.knock(pets.get(j),pets.get(j-1),new Knockback.Profile(12,-12,5));
   }
   tick.invoke(manager);
   entered=0;ms[i]=System.nanoTime()-a;
   if(ms[i]>40000000)missed++;
   if(i%10==0){long before=System.nanoTime();drain();edt[i/10]=System.nanoTime()-before;}
   target+=40000000; long delta=target-System.nanoTime();
   if(delta>0)LockSupport.parkNanos(delta);else target=System.nanoTime();
  }
  long elapsed=System.nanoTime()-start;
  long childElapsed=childCpu()-childStart;cpu=os.getProcessCpuTime()-cpu;gc=gcTime()-gc;
  alloc=threads.getThreadAllocatedBytes(driver.getId())-alloc;
  Arrays.sort(ms);Arrays.sort(edt);
  System.gc();Thread.sleep(350);drain();
  int visible=(int)Arrays.stream(Window.getWindows()).filter(Window::isVisible).count();
  System.out.printf(Locale.ROOT,"AUDIT %s pets=%d ticks=%d avg=%.3f p50=%.3f p95=%.3f p99=%.3f max=%.3f slow=%d edtMax=%.2f cpu=%.1f childCpuDelta=%.1f allocKiB=%.1f heapMiB=%.1f gcMs=%d threads=%d visible=%d helperPssMiB=%d helpers=%d retained=%d deadlock=%s%n",name,manager.getMascotList().size(),count,Arrays.stream(ms).average().getAsDouble()/1e6,ms[count/2]/1e6,ms[95*count/100]/1e6,ms[99*count/100]/1e6,ms[count-1]/1e6,missed,edt[edt.length-1]/1e6,100.0*cpu/elapsed,100.0*childElapsed/elapsed,alloc/1024.0/count,used()/1048576.0,gc,threads.getThreadCount(),visible,helperMemory(),children(),retired.stream().filter(x->x.get()!=null).count(),threads.findDeadlockedThreads()!=null);
  overlays.forEach(PropOverlay::hide);drain();
  if(manager.getMascotList().size()!=n)throw new AssertionError("population drift");
 }
 static void profile() throws Exception {
  size(8);
  for(int i=0;i<25;i++){tick.invoke(manager);Thread.sleep(40);}
  Map<String,Integer> hits=new java.util.concurrent.ConcurrentHashMap<>();
  var sampler=new Thread(()->{
   while(!Thread.currentThread().isInterrupted()){
    for(StackTraceElement e:driver.getStackTrace()){
     if(e.getClassName().startsWith("com.group_finity.mascot.") && !e.getClassName().endsWith("EngineAudit")){
      hits.merge(e.getClassName().substring("com.group_finity.mascot.".length())+"."+e.getMethodName(),1,Integer::sum);
      break;
     }
    }
    LockSupport.parkNanos(1300000);
   }
  });
  sampler.setDaemon(true);sampler.start();
  for(int i=0;i<250;i++){
   long start=System.nanoTime();
   if(i%25==0)ForcedInteractions.knock(pets.get(1),pets.get(0),new Knockback.Profile(12,-12,5));
   tick.invoke(manager);
   LockSupport.parkNanos(40000000-(System.nanoTime()-start));
  }
  sampler.interrupt();sampler.join();
  System.out.println("AUDIT samples="+hits.values().stream().mapToInt(x->x).sum()+" top="+hits.entrySet().stream().sorted(Map.Entry.<String,Integer>comparingByValue().reversed()).limit(8).toList());
  size(0);tick.invoke(manager);drain();
 }
 public static void main(String[] args)throws Exception{
  try {
   var settings=app.getProperties();
   try(var in=Files.newInputStream(Path.of("conf/settings.properties"))){settings.load(in);}
   for(String k:List.of("AiEnabled","WhisperVoiceEnabled","AmbientLighting","EnableSound","InventBehaviors"))settings.setProperty(k,"false");
   var lang=Main.class.getDeclaredField("languageBundle");lang.setAccessible(true);lang.set(app,ResourceBundle.getBundle("language",Locale.UK));
   manager.setExitOnLastRemoved(false);
   tick=Manager.class.getDeclaredMethod("tick");tick.setAccessible(true);
   if(!app.loadConfiguration("koaibo"))throw new AssertionError("config");
   System.out.println("AUDIT "+System.getProperty("os.name")+" "+System.getProperty("java.version")+" "+NativeFactory.getInstance().getClass());
   watch();stage("idle",0,100,false);
   stage("single",1,200,false);
   stage("eight",8,200,false);
   stage("crowd",24,250,false);
   stage("effects",8,250,true);
   stage("empty",0,100,false);
   for(int i=0;i<4;i++){stage("cycle"+i,8,60,true);stage("after"+i,0,60,false);}
   stage("settled",0,200,false);
   profile();
   var ids=new ArrayList<Integer>();
   for(int round=0;round<4;round++){
    size(8);tick.invoke(manager);
    var bag=new Toolbag().props();
    EventQueue.invokeAndWait(()->{
     for(var p:pets){
      var recipe=Recipe.parse("name: test"+p.getId()+"\nstep: pose Sit 2 sign bob hi",Inventor.poses(p.getConfiguration()),bag.keySet());
      if(!Inventor.play(p,recipe))throw new AssertionError("recipe failed");
      ids.add(p.getId());
     }
    });
    for(int i=0;i<28;i++){tick.invoke(manager);Thread.sleep(40);}
    size(0);tick.invoke(manager);drain();Thread.sleep(800);System.gc();Thread.sleep(300);
    System.out.printf("AUDIT invented=%d lastAfterDispose=%d retained=%d visible=%d helpers=%d%n",ids.size(),ids.stream().filter(id->Inventor.last(id)!=null).count(),retired.stream().filter(x->x.get()!=null).count(),Arrays.stream(Window.getWindows()).filter(Window::isVisible).count(),children());
   }
   if(ids.stream().anyMatch(id -> Inventor.last(id)!=null))throw new AssertionError("recipe retention");
   stage("final",0,150,false);
   System.exit(0);
  } catch(Throwable ex){ex.printStackTrace();System.exit(1);}
 }
}
