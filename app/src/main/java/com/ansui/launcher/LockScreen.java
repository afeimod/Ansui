package com.ansui.launcher;

import android.util.Base64;
import android.os.SystemClock;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.*;
import java.util.concurrent.*;

/** Local launcher PIN. No plaintext password is persisted. */
final class LockScreen {
    final SwitchView v;
    String entry="", first="", stage="unlock", note="输入数字 PIN";
    boolean busy;
    int failures;
    long retryAt;
    final ExecutorService worker=Executors.newSingleThreadExecutor();
    LockScreen(SwitchView view){v=view;}
    boolean enabled(){return !v.prefs.getString("pinHash","").isEmpty();}
    void open(String action){stage=action;first="";entry="";note="new".equals(action)?"设置 4–12 位数字 PIN":"输入当前 PIN";if("unlock".equals(action))note="输入 PIN 解锁";v.go("pin");}
    void configure(){open(enabled()?"change":"new");}
    void draw(){v.fill(0,0,1280,720,0x88000000);v.text("unlock".equals(stage)?"解锁":"锁屏密码",640,105,34,0xffffffff,true);v.text(busy?"验证中…":retryAt>SystemClock.elapsedRealtime()?"请稍候 "+((retryAt-SystemClock.elapsedRealtime()+999)/1000)+" 秒":note,640,159,23,0xffdddddd,true);
        String dots="";for(int i=0;i<entry.length();i++)dots+="●";v.text(dots,640,210,27,0xffffffff,true);
        for(int n=1;n<=9;n++){final String digit=""+n;float x=430+(n-1)%3*145,y=245+(n-1)/3*83;v.button("pin"+n,digit,x,y,130,65,()->digit(digit));}
        v.button("pinDelete","删除",430,494,130,65,()->{if(!busy&&entry.length()>0)entry=entry.substring(0,entry.length()-1);});
        v.button("pin0","0",575,494,130,65,()->digit("0"));v.button("pinOK","确定",720,494,130,65,this::submit);
        v.button("pinCancel","返回",510,600,260,58,this::back);
    }
    void digit(String s){if(!busy&&retryAt<=SystemClock.elapsedRealtime()&&entry.length()<12)entry+=s;v.invalidate();}
    void submit(){if(busy||retryAt>SystemClock.elapsedRealtime())return;if(entry.length()<4){note="请输入至少 4 位数字";v.invalidate();return;}
        if(stage.equals("new")||stage.equals("repeat")){
            if(stage.equals("new")){first=entry;entry="";stage="repeat";note="再次输入以确认 PIN";v.invalidate();return;}
            if(!first.equals(entry)){stage="new";entry="";first="";note="两次 PIN 不一致，请重新设置";v.invalidate();return;}
            final String pin=entry;busy=true;worker.execute(()->{try{byte[] salt=new byte[16];new SecureRandom().nextBytes(salt);String hash=derive(pin,salt);v.ui.post(()->{v.prefs.edit().putString("pinHash",hash).putString("pinSalt",Base64.encodeToString(salt,2)).putBoolean("lock",true).apply();busy=false;entry=first="";v.go("settings");v.toast("PIN 已设置");});}catch(Exception e){failed("无法保存 PIN");}});return;
        }
        final String pin=entry,action=stage;busy=true;worker.execute(()->{try{byte[] salt=Base64.decode(v.prefs.getString("pinSalt",""),2);String hash=derive(pin,salt);boolean match=MessageDigest.isEqual(hash.getBytes("UTF-8"),v.prefs.getString("pinHash","").getBytes("UTF-8"));v.ui.post(()->{busy=false;entry="";if(!match){failures++;if(failures>=5){retryAt=SystemClock.elapsedRealtime()+30000;failures=0;}note="PIN 不正确";v.sounds.play("alert");v.invalidate();return;}failures=0;if(action.equals("change")){stage="new";note="输入新的 4–12 位 PIN";v.invalidate();}else if(action.equals("remove")){v.prefs.edit().remove("pinHash").remove("pinSalt").apply();v.go("settings");v.toast("PIN 已移除");}else if(action.equals("disable")){v.prefs.edit().putBoolean("lock",false).remove("pinHash").remove("pinSalt").apply();v.go("settings");}else{v.sounds.play("wake");v.unlock=0;v.go("home");}});}catch(Exception e){failed("PIN 验证不可用，请重试");}});
    }
    void failed(String text){v.ui.post(()->{busy=false;entry="";note=text;v.invalidate();});}
    static String derive(String pin,byte[] salt)throws Exception{PBEKeySpec spec=new PBEKeySpec(pin.toCharArray(),salt,60000,256);try{return Base64.encodeToString(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded(),2);}finally{spec.clearPassword();}}
    void back(){if(busy)return;boolean locked=stage.equals("unlock");entry=first="";v.go(locked?"sleep":"settings");}
    boolean key(int key){if(key>=7&&key<=16){digit(""+(key-7));return true;}if(key==67){if(!busy&&entry.length()>0)entry=entry.substring(0,entry.length()-1);v.invalidate();return true;}if(key==4||key==97||key==111){back();return true;}if(key==66){submit();return true;}return false;}
    void release(){worker.shutdownNow();}
}
