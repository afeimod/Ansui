package com.ansui.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.SurfaceTexture;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.opengl.GLUtils;
import android.os.Handler;
import android.os.HandlerThread;
import android.view.Surface;
import android.view.TextureView;
import com.ansui.launcher.presentation.PresentationPolicy;
import com.ansui.launcher.presentation.PresentationPostProcessor;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/** Nokia GLES2 presentation pipeline for the console Bitmap mailbox. GL resources stay on one thread. */
final class ConsoleGlView extends TextureView implements TextureView.SurfaceTextureListener {
    private final HandlerThread thread=new HandlerThread("AnsuiConsoleTextureEGL");
    private final Handler gl;
    private final Object mailbox=new Object();
    private Bitmap frame;
    private long frameGeneration,uploadedGeneration=-1;
    private volatile String filter="nearest",aspect="16:9";
    private volatile boolean highQuality;
    private EGLDisplay display=EGL14.EGL_NO_DISPLAY;
    private EGLContext context=EGL14.EGL_NO_CONTEXT;
    private EGLSurface window=EGL14.EGL_NO_SURFACE;
    private Surface surface;
    private PresentationPostProcessor presenter;
    private int texture,viewportWidth,viewportHeight,outputTexture,outputFramebuffer,outputWidth,outputHeight,maxTextureSize=2048;
    private String appliedKey="",presenterKey="";
    private PresentationPostProcessor processor;
    private final FloatBuffer vertices=ByteBuffer.allocateDirect(16*4).order(ByteOrder.nativeOrder()).asFloatBuffer();
    private final FloatBuffer stagingVertices=ByteBuffer.allocateDirect(16*4).order(ByteOrder.nativeOrder()).asFloatBuffer();

    ConsoleGlView(Context context){super(context);setOpaque(false);setSurfaceTextureListener(this);thread.start();gl=new Handler(thread.getLooper());setFocusable(false);}
    void submitFrame(Bitmap bitmap){synchronized(mailbox){frame=bitmap;frameGeneration++;}requestDraw();}
    void configure(String selectedFilter,String selectedAspect,boolean quality){filter=selectedFilter==null?"nearest":selectedFilter;aspect=selectedAspect==null?"16:9":selectedAspect;highQuality=quality;requestDraw();}
    void requestDraw(){if(gl!=null)gl.post(this::drawFrame);}
    private void initialize(SurfaceTexture output,int width,int height){
        try {
            display=EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);int[] version=new int[2];if(display==EGL14.EGL_NO_DISPLAY||!EGL14.eglInitialize(display,version,0,version,1))throw new IllegalStateException("eglInitialize failed");
            int[] attrs={EGL14.EGL_RED_SIZE,8,EGL14.EGL_GREEN_SIZE,8,EGL14.EGL_BLUE_SIZE,8,EGL14.EGL_ALPHA_SIZE,8,EGL14.EGL_SURFACE_TYPE,EGL14.EGL_WINDOW_BIT,EGL14.EGL_RENDERABLE_TYPE,4,EGL14.EGL_NONE};EGLConfig[] configs=new EGLConfig[1];int[] count=new int[1];if(!EGL14.eglChooseConfig(display,attrs,0,configs,0,1,count,0)||count[0]<1)throw new IllegalStateException("eglChooseConfig failed");
            int[] ctxAttrs={EGL14.EGL_CONTEXT_CLIENT_VERSION,2,EGL14.EGL_NONE};context=EGL14.eglCreateContext(display,configs[0],EGL14.EGL_NO_CONTEXT,ctxAttrs,0);surface=new Surface(output);int[] surfAttrs={EGL14.EGL_NONE};window=EGL14.eglCreateWindowSurface(display,configs[0],surface,surfAttrs,0);if(context==EGL14.EGL_NO_CONTEXT||window==EGL14.EGL_NO_SURFACE||!EGL14.eglMakeCurrent(display,window,window,context))throw new IllegalStateException("EGL window context unavailable");
            viewportWidth=Math.max(1,width);viewportHeight=Math.max(1,height);int[] ids=new int[1];GLES20.glGenTextures(1,ids,0);texture=ids[0];GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,texture);GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_NEAREST);GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_NEAREST);GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_WRAP_S,GLES20.GL_CLAMP_TO_EDGE);GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_WRAP_T,GLES20.GL_CLAMP_TO_EDGE);drawFrame();
        }catch(RuntimeException error){android.util.Log.e("AnsuiConsoleGL","GL initialization failed",error);}
    }
    private void drawFrame(){
        if(display==EGL14.EGL_NO_DISPLAY||window==EGL14.EGL_NO_SURFACE||!EGL14.eglMakeCurrent(display,window,window,context))return;
        Bitmap image;long generation;synchronized(mailbox){image=frame;generation=frameGeneration;if(image==null||image.isRecycled())return;GLES20.glActiveTexture(GLES20.GL_TEXTURE0);GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,texture);if(uploadedGeneration!=generation){if(image.getWidth()<1||image.getHeight()<1)return;if(uploadedGeneration<0||image.getWidth()!=lastWidth||image.getHeight()!=lastHeight){lastWidth=image.getWidth();lastHeight=image.getHeight();GLUtils.texImage2D(GLES20.GL_TEXTURE_2D,0,image,0);}else GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D,0,0,0,image);uploadedGeneration=generation;}}
        String requested=filter;String[] stages=requested.split("\\+");int split=stages.length;while(split>0&&isMask(stages[split-1]))split--;String bufferFilter=join(stages,0,split);String outputFilter=join(stages,split,stages.length);if(bufferFilter.isEmpty())bufferFilter="nearest";if(outputFilter.isEmpty())outputFilter="nearest";
        int scale=highQuality?2:1;int[] max=new int[1];GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE,max,0);maxTextureSize=Math.max(1,max[0]);int targetW=Math.max(1,Math.min(viewportWidth*scale,maxTextureSize));int targetH=Math.max(1,Math.min(viewportHeight*scale,maxTextureSize));while((long)targetW*targetH>8L*1024*1024){if(targetW>=targetH)targetW=Math.max(1,targetW/2);else targetH=Math.max(1,targetH/2);}
        String key=bufferFilter+":"+scale;if(!key.equals(appliedKey)){if(processor!=null)processor.release();processor=new PresentationPostProcessor(new PresentationPolicy(bufferFilter,scale));appliedKey=key;}
        String pkey=outputFilter;if(!pkey.equals(presenterKey)){if(presenter!=null)presenter.release();presenter=new PresentationPostProcessor(new PresentationPolicy(outputFilter,1));presenterKey=pkey;}
        processor.setDisplayPixelScale(1,1);presenter.setDisplayPixelScale(1,1);presenter.setFinalLinearSampling(highQuality);
        GLES20.glViewport(0,0,viewportWidth,viewportHeight);GLES20.glClearColor(0,0,0,1);GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
        float ratio="4:3".equals(aspect)?4f/3:"16:9".equals(aspect)?16f/9:"1:1".equals(aspect)?1f:(float)lastWidth/Math.max(1,lastHeight);float available=(float)viewportWidth/viewportHeight;float sx=1,sy=1;if(!"stretch".equals(aspect)){if(ratio>available)sy=available/ratio;else sx=ratio/available;}
        float[] stage={-1,-1,0,0,-1,1,0,1,1,-1,1,0,1,1,1,1};stagingVertices.clear();stagingVertices.put(stage).flip();float[] v={-sx,sy,0,0,-sx,-sy,0,1,sx,sy,1,0,sx,-sy,1,1};vertices.clear();vertices.put(v).flip();
        if(highQuality||!"nearest".equals(outputFilter)){
            if(ensureOutputBuffer(targetW,targetH)){processor.drawToFramebuffer(texture,lastWidth,lastHeight,lastWidth,lastHeight,stagingVertices,targetW,targetH,outputFramebuffer);if(GLES20.glGetError()==GLES20.GL_NO_ERROR)presenter.draw(outputTexture,targetW,targetH,targetW,targetH,vertices,viewportWidth,viewportHeight);else processor.draw(texture,lastWidth,lastHeight,lastWidth,lastHeight,vertices,viewportWidth,viewportHeight);}
            else processor.draw(texture,lastWidth,lastHeight,lastWidth,lastHeight,vertices,viewportWidth,viewportHeight);
        }else processor.draw(texture,lastWidth,lastHeight,lastWidth,lastHeight,vertices,viewportWidth,viewportHeight);
        EGL14.eglSwapBuffers(display,window);
    }
    private static boolean isMask(String filter){return "dot".equals(filter)||"crt".equals(filter)||"scanlines".equals(filter);}
    private static String join(String[] values,int start,int end){StringBuilder out=new StringBuilder();for(int i=start;i<end;i++){if(out.length()>0)out.append('+');out.append(values[i]);}return out.toString();}
    private boolean ensureOutputBuffer(int width,int height){if(outputFramebuffer!=0&&outputWidth==width&&outputHeight==height)return true;deleteOutputBuffer();int[] ids=new int[1];GLES20.glGenTextures(1,ids,0);outputTexture=ids[0];GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,outputTexture);GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_NEAREST);GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_NEAREST);GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_WRAP_S,GLES20.GL_CLAMP_TO_EDGE);GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_WRAP_T,GLES20.GL_CLAMP_TO_EDGE);GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D,0,GLES20.GL_RGBA,width,height,0,GLES20.GL_RGBA,GLES20.GL_UNSIGNED_BYTE,null);GLES20.glGenFramebuffers(1,ids,0);outputFramebuffer=ids[0];GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER,outputFramebuffer);GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER,GLES20.GL_COLOR_ATTACHMENT0,GLES20.GL_TEXTURE_2D,outputTexture,0);boolean ok=GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER)==GLES20.GL_FRAMEBUFFER_COMPLETE&&GLES20.glGetError()==GLES20.GL_NO_ERROR;GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER,0);if(!ok){deleteOutputBuffer();return false;}outputWidth=width;outputHeight=height;return true;}
    private void deleteOutputBuffer(){int[] ids=new int[1];if(outputFramebuffer!=0){ids[0]=outputFramebuffer;GLES20.glDeleteFramebuffers(1,ids,0);}if(outputTexture!=0){ids[0]=outputTexture;GLES20.glDeleteTextures(1,ids,0);}outputFramebuffer=outputTexture=outputWidth=outputHeight=0;}
    private int lastWidth,lastHeight;
    @Override public void onSurfaceTextureAvailable(SurfaceTexture st,int w,int h){gl.post(()->initialize(st,w,h));}
    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture st,int w,int h){gl.post(()->{viewportWidth=Math.max(1,w);viewportHeight=Math.max(1,h);drawFrame();});}
    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture st){gl.post(()->{releaseGl();st.release();});return false;}
    @Override public void onSurfaceTextureUpdated(SurfaceTexture st){}
    void release(){synchronized(mailbox){frame=null;frameGeneration++;}gl.post(()->{releaseGl();thread.quitSafely();});}
    private void releaseGl(){if(display!=EGL14.EGL_NO_DISPLAY&&context!=EGL14.EGL_NO_CONTEXT&&EGL14.eglGetCurrentContext().equals(context)){if(processor!=null){processor.release();processor=null;}if(presenter!=null){presenter.release();presenter=null;}deleteOutputBuffer();if(texture!=0){GLES20.glDeleteTextures(1,new int[]{texture},0);texture=0;}}if(display!=EGL14.EGL_NO_DISPLAY){EGL14.eglMakeCurrent(display,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_CONTEXT);if(window!=EGL14.EGL_NO_SURFACE)EGL14.eglDestroySurface(display,window);if(context!=EGL14.EGL_NO_CONTEXT)EGL14.eglDestroyContext(display,context);EGL14.eglTerminate(display);}if(surface!=null){surface.release();surface=null;}display=EGL14.EGL_NO_DISPLAY;window=EGL14.EGL_NO_SURFACE;context=EGL14.EGL_NO_CONTEXT;appliedKey="";}
}
