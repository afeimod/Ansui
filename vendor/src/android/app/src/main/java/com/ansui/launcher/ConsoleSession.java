package com.ansui.launcher;

import android.graphics.Bitmap;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import java.io.File;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/** Single-owner native core thread with a bounded, non-blocking PCM pump and UI-frame snapshots. */
final class ConsoleSession {
    interface Listener { void frame(Bitmap bitmap,int width,int height); void error(String message); void closed(); }
    private final ConsoleCore core=new ConsoleCore();
    private final ConsoleCore.System system;
    private final String rom, id, biosDir, saveDir;
    private final Map<String,String> options;
    private final ConsolePadMapping mapping;
    private final Listener listener;
    private volatile String videoFilter;
    private volatile boolean highQualityScaling;
    private final boolean autoSave,autoResume;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final HandlerThread thread=new HandlerThread("AnsuiSmallConsoleCore");
    private Handler worker;
    private final AtomicBoolean stopped=new AtomicBoolean();
    private final AtomicBoolean paused=new AtomicBoolean();
    private volatile boolean muted;
    private final AtomicInteger buttons=new AtomicInteger();
    private final Set<String> pressed=ConcurrentHashMap.newKeySet();
    private AudioTrack audio;
    private final java.util.concurrent.atomic.AtomicReference<FrameSnapshot> pendingFrame=new java.util.concurrent.atomic.AtomicReference<>();
    private final AtomicBoolean frameCallbackPosted=new AtomicBoolean();
    private static final class FrameSnapshot {final Bitmap bitmap;final int width,height;FrameSnapshot(Bitmap b,int w,int h){bitmap=b;width=w;height=h;}}
    private Runnable tick;
    ConsoleSession(ConsoleCore.System system,String rom,String id,String biosDir,String saveDir,Map<String,String> options,ConsolePadMapping mapping,String filter,boolean highQuality,Listener listener){this.system=system;this.rom=rom;this.id=id;this.biosDir=biosDir;this.saveDir=saveDir;this.options=options;this.mapping=mapping;this.videoFilter=ConsoleFrameProcessor.normalize(filter);this.highQualityScaling=highQuality;this.listener=listener;this.autoSave=true;this.autoResume=false;thread.start();worker=new Handler(thread.getLooper());worker.post(this::start);}
    private void start(){
        if(stopped.get())return;
        if(!core.load(system,rom,biosDir,saveDir,id,options)){fail(core.lastError());return;}
if(autoResume){File auto=new File(saveDir,"slot-0.state");if(auto.isFile())core.loadState(0,auto.getAbsolutePath());}
        int rate=core.audioSampleRate();
        if(rate>0){try{int min=AudioTrack.getMinBufferSize(rate,AudioFormat.CHANNEL_OUT_STEREO,AudioFormat.ENCODING_PCM_16BIT);audio=new AudioTrack.Builder().setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()).setAudioFormat(new AudioFormat.Builder().setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build()).setBufferSizeInBytes(Math.max(min,rate/4*4)).setTransferMode(AudioTrack.MODE_STREAM).build();audio.play();}catch(RuntimeException ignored){audio=null;}}
        final double hz=validRate(core.videoRefreshRate())?core.videoRefreshRate():60.0;
        final long period=Math.max(1,Math.round(1000.0/hz));
        tick=new Runnable(){long next=SystemClock.uptimeMillis();public void run(){if(stopped.get())return;if(paused.get()){worker.postDelayed(this,40);return;}try{core.input(0,buttons.get());core.stepFrame();short[] pcm=new short[4096];int frames=core.readAudio(pcm);if(!muted&&audio!=null&&frames>0){int count=Math.min(pcm.length,frames*2);audio.write(pcm,0,count,AudioTrack.WRITE_NON_BLOCKING);}Bitmap frame=core.frame();if(frame!=null){Bitmap copy=frame.copy(Bitmap.Config.ARGB_8888,false);FrameSnapshot old=pendingFrame.getAndSet(new FrameSnapshot(copy,core.width(),core.height()));if(old!=null&&!old.bitmap.isRecycled())old.bitmap.recycle();postFrameCallback();}}catch(Throwable failure){fail(failure.getMessage());return;}next+=period;long delay=next-SystemClock.uptimeMillis();if(delay<0){next=SystemClock.uptimeMillis();delay=0;}worker.postDelayed(this,delay);}};
        worker.post(tick);
    }
    private void postFrameCallback(){if(frameCallbackPosted.compareAndSet(false,true))ui.post(()->{FrameSnapshot frame=pendingFrame.getAndSet(null);frameCallbackPosted.set(false);if(frame!=null){if(!stopped.get())listener.frame(frame.bitmap,frame.width,frame.height);else if(!frame.bitmap.isRecycled())frame.bitmap.recycle();}if(pendingFrame.get()!=null)postFrameCallback();});}
    private static boolean validRate(double rate){return Double.isFinite(rate)&&rate>=20&&rate<=120;}
    private void fail(String error){if(stopped.compareAndSet(false,true)){worker.post(()->finish());ui.post(()->listener.error(error==null||error.isEmpty()?"模拟核心启动失败":error));}}
    void press(String owner,String control,boolean down){if(owner==null||control==null)return;if(down)pressed.add(owner+"="+control);else pressed.remove(owner+"="+control);recompute();}
    void axis(String owner,float x,float y){press(owner+":L","LEFT",x<-.35f);press(owner+":R","RIGHT",x>.35f);press(owner+":U","UP",y<-.35f);press(owner+":D","DOWN",y>.35f);}
    private void recompute(){int mask=0;for(String item:pressed){int cut=item.indexOf('=');if(cut>0)mask|=mapping.get(item.substring(cut+1));}buttons.set(mask);}
    void resetInput(){pressed.clear();buttons.set(0);}
    void setOption(String key,String value){if(worker!=null)worker.post(()->core.setOption(key,value));}
    void setVideoFilter(String filter,boolean highQuality){videoFilter=ConsoleFrameProcessor.normalize(filter);highQualityScaling=highQuality;}
    void saveState(int slot,boolean save){if(worker==null)return;worker.post(()->{File f=new File(saveDir,"slot-"+slot+".state");boolean ok=save?core.saveState(slot,f.getAbsolutePath()):core.loadState(slot,f.getAbsolutePath());if(!ok)ui.post(()->listener.error(save?"核心未能保存即时存档":"此槽没有兼容的即时存档"));});}
    void setMuted(boolean value){muted=value;}
    void pause(){paused.set(true);resetInput();if(audio!=null)worker.post(()->{try{audio.pause();}catch(RuntimeException ignored){}});}
    void resume(){if(stopped.get())return;paused.set(false);if(audio!=null)worker.post(()->{try{audio.play();}catch(RuntimeException ignored){}});}
    void disk(int action,int side){if(worker==null)return;worker.post(()->{boolean ok=action==0?core.setDiskInserted(side!=0):core.setDiskSide(side);if(!ok)ui.post(()->listener.error("磁盘操作未成功。换盘前请先弹出磁盘。"));});}
    int diskCount(){return core.diskCount();}
    int diskSide(){return core.diskSide();}
    boolean diskInserted(){return core.diskInserted();}
    void reset(){if(worker!=null)worker.post(()->core.reset(true));}
    void close(){if(stopped.compareAndSet(false,true)){resetInput();if(worker!=null)worker.removeCallbacksAndMessages(null);if(worker!=null)worker.post(()->{if(autoSave)core.saveState(0,new File(saveDir,"slot-0.state").getAbsolutePath());finish();});}}
    private void finish(){if(tick!=null&&worker!=null)worker.removeCallbacks(tick);FrameSnapshot pending=pendingFrame.getAndSet(null);if(pending!=null&&!pending.bitmap.isRecycled())pending.bitmap.recycle();if(audio!=null){try{audio.pause();audio.flush();audio.release();}catch(RuntimeException ignored){}audio=null;}try{core.close();}catch(Throwable ignored){}thread.quitSafely();ui.post(listener::closed);}
}
