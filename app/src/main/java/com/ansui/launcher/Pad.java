package com.ansui.launcher;

import android.graphics.*;
import android.os.SystemClock;
import android.view.*;
import java.util.*;
import static android.view.KeyEvent.*;

/** Independent physical PNG skins and a movable virtual controller share input and geometry. */
final class Pad {
    final SwitchView v; final Paint p=new Paint(3); final RectF frame=new RectF(0,0,1858,838);
    static final int COUNT=PadGeometry.COUNT;
    static final int[] CODES=PadGeometry.CODES;
    static final String[] LABELS=PadGeometry.LABELS;
    static final float[][] DEFAULT=PadGeometry.DEFAULT;
    final Key[] keys=new Key[COUNT];
    private final java.util.Map<Integer,java.util.Set<Integer>> dpadPointers=new java.util.HashMap<>();
    private final int[] dpadDirectionRefs=new int[6];
    private long nextBrowserDpadHeartbeat;
    boolean editMode, bodyEditMode; int selected=-1, activePointer=-1, analogPointer=-1, analogIndex=-1, resizePointer=-1; float lastX,lastY; boolean moved; float resizeStartDistance, resizeStartSize;
    class Key {int id,code,pointer=-1,dir;float x,y,dx,dy,tx,ty,pressure;long repeat,pulse,touchGeneration,touchStart,clickUntil;boolean held,stickClicked,centerCandidate;float touchX,touchY,maxTravel;Key(int i){id=i;code=CODES[i];x=v.prefs.getFloat("padX_"+i,DEFAULT[i][0]);y=v.prefs.getFloat("padY_"+i,DEFAULT[i][1]);}}
    Pad(SwitchView view){v=view;boolean fresh=!view.prefs.contains("padLayoutV2");for(int i=0;i<COUNT;i++){keys[i]=new Key(i);if(fresh){keys[i].x=DEFAULT[i][0];keys[i].y=DEFAULT[i][1];}}if(fresh){view.prefs.edit().putBoolean("padLayoutV2",true).apply();}bodyEditMode=false;editMode=false;loadSkins();}
    /** Toggle the transparent overlay editor; settings may call this to expose free placement. */
    void shellEditMode(boolean enabled){editMode=enabled;v.prefs.edit().putBoolean("layoutEdit",enabled).apply();v.invalidate();}
    /** Toggle editing the physical shell controls independently of the shell artwork. */
    void bodyEditMode(boolean enabled){bodyEditMode=enabled;v.prefs.edit().putBoolean("bodyLayoutEdit",enabled).apply();v.invalidate();}
    boolean isShellEditMode(){return editMode;}
    boolean isBodyEditMode(){return bodyEditMode;}
    void setKeySize(int index,float multiplier){if(index<0||index>=COUNT)return;float value=Math.max(.55f,Math.min(1.8f,multiplier));v.prefs.edit().putFloat("padSize_"+index,value).apply();v.invalidate();}
    void resetKeySizes(){android.content.SharedPreferences.Editor e=v.prefs.edit();for(int i=0;i<COUNT;i++)e.remove("padSize_"+i);e.apply();v.invalidate();}
    float keySize(int i){return v.prefs.getFloat("padSize_"+i,1f);}
    float bodyX(int i){return v.prefs.getFloat("bodyX_"+i,PadGeometry.BODY[i][0]);}
    float bodyY(int i){return v.prefs.getFloat("bodyY_"+i,PadGeometry.BODY[i][1]);}
    float controlOpacity(int i){return Math.max(.1f,Math.min(1f,v.prefs.getFloat("padOpacity_"+i,1f)));}
    void setControlOpacity(int i,float opacity){if(i<0||i>=COUNT)return;v.prefs.edit().putFloat("padOpacity_"+i,Math.max(.1f,Math.min(1f,opacity))).apply();v.invalidate();}
    float bodyRadius(int i){return PadGeometry.BODY[i][2];}
    float bodyOpacity(int i){return Math.max(.1f,Math.min(1f,v.prefs.getFloat("bodyOpacity_"+i,1f)));}
    void setBodyOpacity(int i,float opacity){if(i<0||i>=COUNT)return;v.prefs.edit().putFloat("bodyOpacity_"+i,Math.max(.1f,Math.min(1f,opacity))).apply();v.invalidate();}
    float bodySizeValue(int i){return bodySize(i);}
    void setBodySize(int i,float value){if(i<0||i>=COUNT)return;v.prefs.edit().putFloat("bodySize_"+i,Math.max(.55f,Math.min(1.8f,value))).apply();v.invalidate();}
    private float bodySize(int i){return Math.max(.55f,Math.min(1.8f,v.prefs.getFloat("bodySize_"+i,1f)));}
    float[][] bodyGeometry(){float[][] out=new float[COUNT][3];for(int i=0;i<COUNT;i++){out[i][0]=bodyX(i);out[i][1]=bodyY(i);out[i][2]=bodyRadiusScaled(i);}return out;}
    boolean noBody(){return v.prefs.getBoolean("controllerless",false);}
    boolean overlayVisible(){return v.prefs.getBoolean("overlayVisible",true)||editMode;}
    float scale(){return v.prefs.getFloat("overlayScale",1f);}
    float alpha(){return v.prefs.getFloat("overlayAlpha",.68f);}
    float radius(int i){float base=(i<2?39:i>=10?24:29);return base*scale()*keySize(i);}
    float bodyRadiusScaled(int i){return bodyRadius(i)*bodySize(i);}
    private float editableBodyRadius(int i){float r=bodyRadiusScaled(i);return r>0?r:19f*bodySize(i);}
    private int color(int a){return Color.argb(Math.round(255*a),0xffeeeeee,0xffeeeeee,0xffeeeeee);}
    private void centerDefault(Key k){k.x=v.prefs.getFloat("padX_"+k.id,DEFAULT[k.id][0]);k.y=v.prefs.getFloat("padY_"+k.id,DEFAULT[k.id][1]);}
    void draw(Canvas canvas){
        if(noBody()){drawOverlay(canvas);return;}
        drawBackground(canvas);drawShellControls(canvas);
    }
    void drawBackground(Canvas canvas){
        canvas.save();canvas.scale(v.getWidth()/1858f,v.getHeight()/838f);
        if(v.emulationOverlay||v.browserInputOverlay||v.externalGlDisplay&&v.page.equals("small-console-game"))canvas.clipOutRect(PadGeometry.SCREEN_LEFT,PadGeometry.SCREEN_TOP,PadGeometry.SCREEN_RIGHT,PadGeometry.SCREEN_BOTTOM);
        p.setColor(Color.WHITE);p.setStyle(Paint.Style.FILL);p.setShader(null);canvas.drawBitmap(v.body,null,frame,p);canvas.restore();
    }
    void drawShellControls(Canvas canvas){
        canvas.save();canvas.scale(v.getWidth()/1858f,v.getHeight()/838f);
        long now=SystemClock.uptimeMillis();boolean active=false;
        for(int i=0;i<COUNT;i++){
            Key k=keys[i];boolean down=k.pointer>=0||k.held||now<k.pulse||(k.id>=2&&k.id<=5&&dpadDirectionRefs[k.id]>0);
            active|=advanceAnimation(k,down);
            float r=bodyEditMode?editableBodyRadius(i):bodyRadiusScaled(i);
            if(r<=0)continue;
            int alpha=Math.round(255*bodyOpacity(i));
            RectF layer=new RectF(bodyX(i)-r*2f,bodyY(i)-r*2f,bodyX(i)+r*2f,bodyY(i)+r*2f);
            int layerSave=canvas.saveLayerAlpha(layer,alpha);
            drawBodySkin(canvas,k,bodyX(i),bodyY(i),r,down);
            canvas.restoreToCount(layerSave);
            if(bodyEditMode&&i==selected){p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(3);p.setColor(0xff53e1e4);canvas.drawCircle(bodyX(i),bodyY(i),r+8,p);p.setStyle(Paint.Style.FILL);}
            if(k.id<2&&k.pointer>=0&&k.dir!=0&&now>=k.repeat){int code=k.dir;k.repeat=now+140;if(v.inputListener==null)v.post(()->v.padAction(code));}
            if(!v.emulationOverlay&&k.pointer>=0&&k.dir!=0)active=true;
        }
        if(v.browserInputOverlay&&v.inputListener!=null&&now>=nextBrowserDpadHeartbeat){
            for(int id=2;id<=5;id++)if(dpadDirectionRefs[id]>0)v.inputListener.button(id,true);
            nextBrowserDpadHeartbeat=now+160;
        }
        if(bodyEditMode){
            p.setColor(0xed17212b);canvas.drawRoundRect(390,108,1468,165,14,14,p);
            p.setColor(Color.WHITE);p.setTextSize(22);p.setTextAlign(Paint.Align.LEFT);canvas.drawText("机身按键：拖动移动 · 拖外圈缩放",416,145,p);
            p.setColor(0xff42d7da);canvas.drawRoundRect(1300,116,1456,157,10,10,p);p.setColor(0xff10222a);p.setTextAlign(Paint.Align.CENTER);canvas.drawText("完成编辑",1378,145,p);
        }
        canvas.restore();if(active)v.postInvalidateOnAnimation();
    }

    private final Bitmap[] skins=new Bitmap[COUNT];
    private final RectF skinDestination=new RectF();
    private final Camera stickCamera=new Camera();
    private final Matrix stickMatrix=new Matrix();
    private void loadSkins(){
        String[] names={"stick-left","stick-right","left","up","right","down","a","b","x","y","l","capture","minus","plus","r","home","l2","r2"};
        for(int i=0;i<COUNT;i++)skins[i]=v.asset("controller-skin/"+names[i]+".png");
    }
    private void drawBodySkin(Canvas canvas,Key key,float x,float y,float radius,boolean down){
        int id=key.id;
        if(id<2){drawStickSkin(canvas,key,x,y,radius,down);return;}
        Bitmap skin=skins[id];if(skin==null)return;
        float size=radius/bodyRadius(id),press=1-key.pressure*.07f;
        float w=skin.getWidth()*size,h=skin.getHeight()*size;
        if(id==10||id==14||id==16||id==17){w=radius*3f;h=radius*1.65f;}
        canvas.save();canvas.translate(x,y+key.pressure*1.4f);canvas.scale(press,press);
        p.setColor(Color.WHITE);p.setStyle(Paint.Style.FILL);p.setShader(null);p.clearShadowLayer();
        skinDestination.set(-w/2,-h/2,w/2,h/2);canvas.drawBitmap(skin,null,skinDestination,p);canvas.restore();
    }
    private boolean advanceAnimation(Key key,boolean down){
        key.pressure+=((down?1:0)-key.pressure)*.46f;
        key.dx+=(key.tx-key.dx)*.42f;key.dy+=(key.ty-key.dy)*.42f;
        boolean settled=PadGeometry.animationSettled(key.pressure,down,key.dx,key.dy,key.tx,key.ty);
        if(settled){key.pressure=down?1:0;key.dx=key.tx;key.dy=key.ty;}
        return !settled;
    }
    private void drawStickSkin(Canvas canvas,Key key,float x,float y,float radius,boolean down){
        Bitmap skin=skins[key.id];if(skin==null)return;
        float vx=key.dx/26f,vy=key.dy/26f,length=(float)Math.hypot(vx,vy),divisor=Math.max(1f,length);
        float nx=vx/divisor,ny=vy/divisor,amount=Math.min(1f,length);
        float angle=amount>.001f?(float)Math.toDegrees(Math.atan2(vy,vx)):0f;
        float[] shift=PadGeometry.stickDisplacement(vx,vy,PadGeometry.stickVisualTravel(radius));
        float shiftX=shift[0],shiftY=shift[1];
        boolean clicked=key.stickClicked||SystemClock.uptimeMillis()<key.clickUntil;
        float half=72f*radius/67f*(clicked?1-key.pressure*.045f:1);
        p.setShader(null);p.clearShadowLayer();p.setStyle(Paint.Style.FILL);
        p.setColor(0x44000000);canvas.drawOval(x-radius*.99f,y-radius*.89f,x+radius*.99f,y+radius*1.04f,p);
        float column=PadGeometry.stickColumnLength(shiftX,shiftY);
        if(column>1f){
            float axisX=shiftX/column,axisY=shiftY/column,sideX=-axisY,sideY=axisX;
            float hole=radius*.31f;
            p.setShader(new RadialGradient(x-hole*.2f,y-hole*.25f,hole*1.35f,
                new int[]{0xff020304,0xff07090c,0xff242a30},null,Shader.TileMode.CLAMP));
            p.setStyle(Paint.Style.FILL);canvas.drawCircle(x,y,hole,p);p.setShader(null);
            p.setColor(0xff373d44);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(Math.max(2f,radius*.045f));
            canvas.drawCircle(x,y,hole*.94f,p);p.setStyle(Paint.Style.FILL);

            float width=Math.max(18f,radius*.88f),sideOffset=width*.30f;
            float startX=x+axisX*hole*.62f,startY=y+axisY*hole*.62f;
            float endX=x+shiftX,endY=y+shiftY;
            p.setShader(null);p.setShadowLayer(5f,1f,3f,0xcc000000);p.setColor(0xff030405);
            p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeWidth(width);p.setStyle(Paint.Style.STROKE);
            canvas.drawLine(startX,startY,endX,endY,p);p.clearShadowLayer();p.setStyle(Paint.Style.FILL);
            p.setColor(0xff525a64);p.setStrokeWidth(Math.max(4f,radius*.14f));p.setStrokeCap(Paint.Cap.ROUND);p.setStyle(Paint.Style.STROKE);
            canvas.drawLine(startX+sideX*sideOffset,startY+sideY*sideOffset,endX+sideX*sideOffset,endY+sideY*sideOffset,p);p.setStyle(Paint.Style.FILL);
            p.setColor(0xff171b20);canvas.save();canvas.rotate(angle+90f,endX,endY);
            canvas.drawOval(endX-width*.58f,endY-width*.34f,endX+width*.58f,endY+width*.34f,p);
            p.setColor(0xff555d66);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(Math.max(2f,radius*.06f));
            canvas.drawOval(endX-width*.58f,endY-width*.34f,endX+width*.58f,endY+width*.34f,p);p.setStyle(Paint.Style.FILL);canvas.restore();
        }
        canvas.save();canvas.translate(x+shiftX,y+shiftY);
        stickCamera.save();stickCamera.rotateX(-ny*25);stickCamera.rotateY(nx*25);stickCamera.getMatrix(stickMatrix);stickCamera.restore();
        canvas.concat(stickMatrix);
        canvas.rotate(angle);canvas.scale(1f-.26f*amount,1f);canvas.rotate(-angle);
        p.setColor(Color.WHITE);skinDestination.set(-half,-half,half,half);canvas.drawBitmap(skin,null,skinDestination,p);
        if(clicked){p.setColor(0x33000000);canvas.drawCircle(0,0,radius*.92f,p);}
        canvas.restore();
    }
    void drawOverlay(Canvas canvas){if(!overlayVisible())return;long now=SystemClock.uptimeMillis();float sx=v.getWidth()/1280f,sy=v.getHeight()/720f,unit=Math.min(sx,sy),alpha=alpha();boolean anim=false;for(Key k:keys){float r=radius(k.id)*unit;boolean down=k.pointer>=0||k.held||now<k.pulse||(k.id>=2&&k.id<=5&&dpadDirectionRefs[k.id]>0);anim|=advanceAnimation(k,down);float x=k.x*sx,y=k.y*sy;if(!v.emulationOverlay&&k.pointer>=0&&k.dir!=0)anim=true;drawControl(canvas,k,x,y,r,alpha*controlOpacity(k.id),down);if(k.pointer>=0&&k.dir!=0&&now>=k.repeat){int code=k.dir;k.repeat=now+140;if(v.inputListener==null)v.post(()->v.padAction(code));}}if(editMode){p.setStyle(Paint.Style.FILL);p.setColor(0xb0222733);canvas.drawRoundRect(18,18,585,58,20,20,p);p.setColor(Color.WHITE);p.setTextSize(17);p.setTextAlign(Paint.Align.LEFT);canvas.drawText("编辑布局：按住虚拟按键拖动",34,44,p);}if(anim)v.postInvalidateOnAnimation();}
    private void drawControl(Canvas c,Key k,float x,float y,float r,float opacity,boolean down){
        float press=1-k.pressure*.055f;r*=press;int id=k.id;int alpha=Math.round(255*Math.max(.25f,Math.min(.92f,opacity)));
        p.setStyle(Paint.Style.FILL);p.setShadowLayer(7,0,3,0x55000000);p.setColor(Color.argb(alpha,28,33,44));c.drawCircle(x,y,r,p);p.clearShadowLayer();
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(editMode&&id==selected?3.2f:1.6f);p.setColor(editMode&&id==selected?0xff53e1e4:Color.argb(Math.min(255,alpha+55),246,249,255));c.drawCircle(x,y,r,p);p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.CENTER);p.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));p.setColor(Color.argb(Math.min(255,alpha+60),255,255,255));
        if(id==0||id==1){
            drawStickSkin(c,k,x,y,r,down);
        } else if(id==2||id==3||id==4||id==5){p.setTextSize(r*1.14f);String glyph=id==2?"‹":id==4?"›":id==3?"⌃":"⌄";c.drawText(glyph,x,y+r*.40f,p);
        } else if(id==6||id==7||id==8||id==9){p.setTextSize(r*.66f);c.drawText(id==6?"A":id==7?"B":id==8?"X":"Y",x,y+r*.25f,p);
        } else if(id==10||id==14){p.setTextSize(r*.72f);c.drawText(id==10?"L":"R",x,y+r*.25f,p);
        } else {p.setTextSize(r*.46f);c.drawText(LABELS[id],x,y+r*.26f,p);}
        if(editMode){p.setColor(0xff50dce1);c.drawCircle(x+r*.68f,y-r*.68f,4,p);}
    }
    void reloadLayout(){for(Key k:keys)centerDefault(k);v.invalidate();}
    void resetLayout(){android.content.SharedPreferences.Editor e=v.prefs.edit();for(Key k:keys){k.x=DEFAULT[k.id][0];k.y=DEFAULT[k.id][1];e.remove("padX_"+k.id).remove("padY_"+k.id).remove("bodyX_"+k.id).remove("bodyY_"+k.id).remove("bodySize_"+k.id).remove("padSize_"+k.id);}e.putBoolean("bodyLayoutEdit",false).putBoolean("layoutEdit",false).apply();bodyEditMode=false;editMode=false;v.toast("按键布局已恢复默认");v.invalidate();}
    void axis(int index,float x,float y){Key k=keys[index];k.tx=26*x;k.ty=26*y;k.pulse=SystemClock.uptimeMillis()+90;if(v.inputListener!=null)v.inputListener.axis(index,Math.max(-1,Math.min(1,x)),Math.max(-1,Math.min(1,y)));v.invalidate();}
    private void fire(Key k,boolean down){
        if(k.id<2&&!k.stickClicked)return;
        if(k.id>=2&&k.id<=5){dispatchDpad(k.id,down);return;}
        if(down)v.keyPulse();
        if(!v.emulationOverlay && k.code==KEYCODE_SYSRQ){
            if(down)v.screenshot();
            return;
        }
        if(v.inputListener!=null && (v.emulationOverlay || !v.page.equals("files")))v.inputListener.button(k.id,down);
        else if(down)v.padAction(k.code);
    }
    private void updateAnalogDirection(Key k,int next){if(k.dir==next)return;k.dir=next;k.repeat=SystemClock.uptimeMillis()+350;if(next!=0){v.keyPulse();if(v.inputListener==null)v.padAction(next);}}
    private void beginTouch(Key key,int pointer,float x,float y,float cx,float cy,float radius){
        key.pointer=pointer;key.touchStart=SystemClock.uptimeMillis();key.touchGeneration++;
        key.touchX=x;key.touchY=y;key.maxTravel=0;key.stickClicked=false;
        key.centerCandidate=key.id<2&&PadGeometry.stickCenter(x-cx,y-cy,radius);
        key.pulse=SystemClock.uptimeMillis()+100;v.invalidate();
        if(key.centerCandidate&&v.inputListener!=null){
            long generation=key.touchGeneration;
            v.postDelayed(()->{if(key.pointer==pointer&&key.touchGeneration==generation&&key.centerCandidate&&!key.stickClicked){key.stickClicked=true;v.keyPulse();v.inputListener.button(key.id,true);v.invalidate();}},350);
        }
    }
    private void trackStick(Key key,float x,float y){
        key.maxTravel=Math.max(key.maxTravel,(float)Math.hypot(x-key.touchX,y-key.touchY));
        if(key.maxTravel>10)key.centerCandidate=false;
    }
    void physical(int code,boolean down){for(Key k:keys)if(k.code==code){k.held=down;if(down)k.pulse=SystemClock.uptimeMillis()+95;}v.invalidate();}
    void reset(){v.navigation.stop();releaseAllDpadPointers();nextBrowserDpadHeartbeat=0;for(Key k:keys){if(k.pointer>=0)fire(k,false);k.pointer=-1;k.dir=0;k.tx=k.ty=0;k.held=k.stickClicked=k.centerCandidate=false;k.touchGeneration++;}if(v.inputListener!=null){v.inputListener.axis(0,0,0);v.inputListener.axis(1,0,0);}analogPointer=activePointer=-1;v.invalidate();}
    float logicalX(MotionEvent e,int i){if(noBody()){float sx=v.getWidth()/1280f;return e.getX(i)/sx;}return (e.getX(i)-v.screenBounds().left)*1280/v.screenBounds().width();}
    float logicalY(MotionEvent e,int i){if(noBody()){float sy=v.getHeight()/720f;return e.getY(i)/sy;}return (e.getY(i)-v.screenBounds().top)*720/v.screenBounds().height();}
    boolean event(MotionEvent e){
        if(!noBody()){if(bodyEditMode)return bodyEditEvent(e);return bodyEvent(e);}
        if(!overlayVisible())return false;
        int action=e.getActionMasked(),idx=e.getActionIndex(),pid=e.getPointerId(idx);
        if(action==MotionEvent.ACTION_CANCEL){reset();return true;}
        if(editMode)return editEvent(e,action,idx,pid);
        if(action==MotionEvent.ACTION_MOVE){
            boolean owned=false;
            for(Integer pointer:new java.util.ArrayList<>(dpadPointers.keySet())){int j=e.findPointerIndex(pointer);if(j<0)continue;owned=true;updateDpadPointer(pointer,overlayDirectionAt(logicalX(e,j),logicalY(e,j)));}
            for(Key k:keys)if(k.pointer>=0){owned=true;int j=e.findPointerIndex(k.pointer);if(j<0)continue;float x=logicalX(e,j),y=logicalY(e,j);if(k.id<2){trackStick(k,x,y);float dx=(x-k.x)/radius(k.id),dy=(y-k.y)/radius(k.id);float len=(float)Math.hypot(dx,dy);axis(k.id,dx/Math.max(1,len),dy/Math.max(1,len));int dir=len<.35?0:Math.abs(dx)>Math.abs(dy)?(dx>0?22:21):(dy>0?20:19);updateAnalogDirection(k,dir);}}
            return owned;
        }
        if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_POINTER_UP){boolean owned=dpadActive(pid);for(Key k:keys)if(k.pointer==pid)owned=true;if(owned)release(pid);return owned;}
        if(action!=MotionEvent.ACTION_DOWN&&action!=MotionEvent.ACTION_POINTER_DOWN)return false;
        float x=logicalX(e,idx),y=logicalY(e,idx);java.util.Set<Integer> directions=overlayDirectionAt(x,y);
        if(!directions.isEmpty()){updateDpadPointer(pid,directions);return true;}
        Key best=null;float bd=Float.MAX_VALUE;for(Key k:keys){float d=(float)Math.hypot(x-k.x,y-k.y);if(d<radius(k.id)*1.2f&&d<bd&&k.pointer<0){best=k;bd=d;}}
        if(best==null)return false;beginTouch(best,pid,x,y,best.x,best.y,radius(best.id));if(best.id<2)axis(best.id,0,0);fire(best,true);v.invalidate();return true;
    }
    private boolean bodyEditEvent(MotionEvent e){int a=e.getActionMasked(),idx=e.getActionIndex(),pid=e.getPointerId(idx);if(a==MotionEvent.ACTION_CANCEL){activePointer=-1;resizePointer=-1;return true;}if(a==MotionEvent.ACTION_MOVE){int j=e.findPointerIndex(activePointer);if(j<0||selected<0)return true;float x=e.getX(j)*1858/v.getWidth(),y=e.getY(j)*838/v.getHeight();if(resizePointer==activePointer){float d=(float)Math.hypot(x-bodyX(selected),y-bodyY(selected));float value=Math.max(.55f,Math.min(1.8f,d/Math.max(1,bodyRadius(selected))));v.prefs.edit().putFloat("bodySize_"+selected,value).apply();}else{float r=bodyRadiusScaled(selected);v.prefs.edit().putFloat("bodyX_"+selected,Math.max(r,Math.min(1858-r,x))).putFloat("bodyY_"+selected,Math.max(r,Math.min(838-r,y))).apply();}v.invalidate();return true;}if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_POINTER_UP){if(activePointer==pid){activePointer=-1;resizePointer=-1;v.toast("机身按键布局已保存");return true;}return false;}if(a!=MotionEvent.ACTION_DOWN&&a!=MotionEvent.ACTION_POINTER_DOWN)return true;float x=e.getX(idx)*1858/v.getWidth(),y=e.getY(idx)*838/v.getHeight();if(x>=1300&&x<=1456&&y>=108&&y<=165){reset();bodyEditMode(false);return true;}selected=PadGeometry.bodyHit(x,y,bodyGeometry());if(selected<0)return false;float r=bodyRadiusScaled(selected);if(Math.hypot(x-bodyX(selected),y-bodyY(selected))>r*.58f){resizePointer=pid;}else resizePointer=-1;activePointer=pid;return true;
    }
    private boolean editEvent(MotionEvent e,int a,int idx,int pid){if(a==MotionEvent.ACTION_MOVE){if(activePointer<0)return false;int j=e.findPointerIndex(activePointer);if(j>=0){Key k=keys[selected];float x=logicalX(e,j),y=logicalY(e,j);if(resizePointer==activePointer){float distance=(float)Math.hypot(x-k.x,y-k.y);setKeySize(selected,Math.max(.55f,Math.min(1.8f,distance/Math.max(1,39*scale()))));}else{k.x=Math.max(radius(k.id),Math.min(1280-radius(k.id),x));k.y=Math.max(radius(k.id),Math.min(720-radius(k.id),y));}v.invalidate();}return true;}if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_POINTER_UP){if(activePointer>=0){Key k=keys[selected];k.pointer=-1;k.x=Math.max(radius(k.id),Math.min(1280-radius(k.id),k.x));k.y=Math.max(radius(k.id),Math.min(720-radius(k.id),k.y));v.prefs.edit().putFloat("padX_"+selected,k.x).putFloat("padY_"+selected,k.y).apply();activePointer=-1;resizePointer=-1;v.toast("按键位置/大小已保存");return true;}return false;}if(a!=MotionEvent.ACTION_DOWN&&a!=MotionEvent.ACTION_POINTER_DOWN)return activePointer>=0;float x=logicalX(e,idx),y=logicalY(e,idx);Key best=null;float distance=Float.MAX_VALUE;for(Key k:keys){float d=(float)Math.hypot(x-k.x,y-k.y);if(d<radius(k.id)*1.8f&&d<distance){best=k;distance=d;}}if(best==null)return false;selected=best.id;activePointer=pid;best.pointer=pid;resizePointer=distance>radius(best.id)*.9f?pid:-1;v.invalidate();return true;}
    private java.util.Set<Integer> dpadSector(float x,float y,float cx,float cy,float radius){
        float dx=x-cx,dy=y-cy,distance=(float)Math.hypot(dx,dy);if(distance<radius*.45f)return java.util.Collections.emptySet();
        double angle=Math.atan2(dy,dx);int sector=(int)Math.floor((angle+Math.PI/8)/(Math.PI/4));sector=(sector%8+8)%8;
         java.util.Set<Integer> result;
         switch(sector){
             case 0: result=java.util.Collections.singleton(4);break;
             case 1: result=new java.util.HashSet<>(java.util.Arrays.asList(4,5));break;
             case 2: result=java.util.Collections.singleton(5);break;
             case 3: result=new java.util.HashSet<>(java.util.Arrays.asList(2,5));break;
             case 4: result=java.util.Collections.singleton(2);break;
             case 5: result=new java.util.HashSet<>(java.util.Arrays.asList(2,3));break;
             case 6: result=java.util.Collections.singleton(3);break;
             default: result=new java.util.HashSet<>(java.util.Arrays.asList(3,4));break;
         }
         // Diagonal sectors extend farther outward than cardinal sectors.
         float maxDistance=radius*(result.size()==2?3.25f:2.45f);
         return distance>maxDistance?java.util.Collections.emptySet():result;








    }
    private void dispatchDpad(int id,boolean down){
        if(down)v.keyPulse();
        if(!v.emulationOverlay && v.page.equals("files"))v.navigation.key(keys[id].code,down);
        else if(v.inputListener!=null)v.inputListener.button(id,down);
        else if(down)v.padAction(keys[id].code);
        v.invalidate();
    }
    private void updateDpadPointer(int pointer,java.util.Set<Integer> desired){java.util.Set<Integer> old=dpadPointers.get(pointer);if(old==null)old=java.util.Collections.emptySet();for(int id:old)if(!desired.contains(id)){int n=--dpadDirectionRefs[id];if(n<=0){dpadDirectionRefs[id]=0;dispatchDpad(id,false);}}for(int id:desired)if(!old.contains(id)){if(dpadDirectionRefs[id]++==0)dispatchDpad(id,true);}dpadPointers.put(pointer,new java.util.HashSet<>(desired));}
    boolean dpadActive(int pointer){return dpadPointers.containsKey(pointer);}
    private void releaseDpadPointer(int pointer){if(!dpadPointers.containsKey(pointer))return;updateDpadPointer(pointer,java.util.Collections.emptySet());dpadPointers.remove(pointer);}
    private void releaseAllDpadPointers(){for(int pointer:new java.util.ArrayList<>(dpadPointers.keySet()))releaseDpadPointer(pointer);}
         private java.util.Set<Integer> directionAt(float x,float y,boolean body){
         int closest=-1;float best=Float.MAX_VALUE;
         for(int id=2;id<=5;id++){
             float cx=body?bodyX(id):keys[id].x,cy=body?bodyY(id):keys[id].y;
             float r=body?bodyRadiusScaled(id):radius(id);
             float distance=(float)Math.hypot(x-cx,y-cy);
             if(distance<=r*1.25f&&distance<best){closest=id;best=distance;}
         }
         if(closest>=0)return java.util.Collections.singleton(closest);
         return body?bodyDirections(x,y):overlayDirections(x,y);
     }
     private java.util.Set<Integer> overlayDirectionAt(float x,float y){return directionAt(x,y,false);}
     private java.util.Set<Integer> bodyDirectionAt(float x,float y){return directionAt(x,y,true);}
     private java.util.Set<Integer> overlayDirections(float x,float y){float cx=(keys[2].x+keys[3].x+keys[4].x+keys[5].x)/4f,cy=(keys[2].y+keys[3].y+keys[4].y+keys[5].y)/4f;float r=(radius(2)+radius(3)+radius(4)+radius(5))/4f;return dpadSector(x,y,cx,cy,r);}
    private java.util.Set<Integer> bodyDirections(float x,float y){float cx=(bodyX(2)+bodyX(3)+bodyX(4)+bodyX(5))/4f,cy=(bodyY(2)+bodyY(3)+bodyY(4)+bodyY(5))/4f;float r=(bodyRadiusScaled(2)+bodyRadiusScaled(3)+bodyRadiusScaled(4)+bodyRadiusScaled(5))/4f;return dpadSector(x,y,cx,cy,r);}
    private void release(int pid){
        releaseDpadPointer(pid);
        for(Key key:keys)if(key.pointer==pid){
            if(key.id<2&&!key.stickClicked&&key.centerCandidate&&SystemClock.uptimeMillis()-key.touchStart<450&&v.inputListener!=null){
                int control=key.id;key.stickClicked=true;key.clickUntil=SystemClock.uptimeMillis()+90;v.keyPulse();v.inputListener.button(control,true);
                SwitchView.PadInputListener listener=v.inputListener;
                v.postDelayed(()->listener.button(control,false),70);
            }else fire(key,false);
            if(key.id<2)axis(key.id,0,0);
            if(key.id<2&&key.dir!=0)updateAnalogDirection(key,0);
            key.pointer=-1;key.dir=0;key.tx=key.ty=0;key.stickClicked=false;key.centerCandidate=false;
        }
        v.invalidate();
    }
    private boolean bodyEvent(MotionEvent e){
        if(bodyEditMode)return bodyEditEvent(e);
        int action=e.getActionMasked(),idx=e.getActionIndex(),pid=e.getPointerId(idx);
        if(action==MotionEvent.ACTION_CANCEL){reset();return true;}
        if(action==MotionEvent.ACTION_MOVE){
            boolean owned=false;
            for(Integer pointer:new java.util.ArrayList<>(dpadPointers.keySet())){int j=e.findPointerIndex(pointer);if(j<0)continue;owned=true;float x=e.getX(j)*1858/v.getWidth(),y=e.getY(j)*838/v.getHeight();updateDpadPointer(pointer,bodyDirectionAt(x,y));}
            for(int i=0;i<2;i++){Key k=keys[i];if(k.pointer<0)continue;owned=true;int j=e.findPointerIndex(k.pointer);if(j<0)continue;float px=e.getX(j)*1858/v.getWidth(),py=e.getY(j)*838/v.getHeight();trackStick(k,px,py);float x=px-bodyX(i),y=py-bodyY(i);axis(i,x/52,y/52);int dir=Math.hypot(x,y)<17?0:Math.abs(x)>Math.abs(y)?(x>0?22:21):(y>0?20:19);updateAnalogDirection(k,dir);}
            return owned;
        }
        if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_POINTER_UP){release(pid);return true;}
        if(action!=MotionEvent.ACTION_DOWN&&action!=MotionEvent.ACTION_POINTER_DOWN)return true;
        float x=e.getX(idx)*1858/v.getWidth(),y=e.getY(idx)*838/v.getHeight();
        if(x>=1300&&x<=1456&&y>=108&&y<=165){reset();bodyEditMode(false);return true;}
        java.util.Set<Integer> directions=bodyDirectionAt(x,y);if(!directions.isEmpty()){updateDpadPointer(pid,directions);return true;}
        int index=bodyIndex(x,y);if(index<0)return false;Key k=keys[index];if(k.pointer>=0)return true;beginTouch(k,pid,x,y,bodyX(k.id),bodyY(k.id),bodyRadiusScaled(k.id));if(index<2)axis(index,0,0);else fire(k,true);return true;
    }
    private int bodyIndex(float x,float y){return PadGeometry.bodyHit(x,y,bodyGeometry());}
}
