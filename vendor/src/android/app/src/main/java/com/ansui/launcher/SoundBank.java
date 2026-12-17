package com.ansui.launcher;
import android.media.*;
import android.content.Context;
import java.util.*;

final class SoundBank {
    private final SoundPool pool = new SoundPool.Builder().setMaxStreams(5).setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build();
    private final Map<String,Integer> clips=new HashMap<>();
    private final Set<Integer> ready=new HashSet<>();
    private final Context context;
    private boolean released;
    SoundBank(Context ctx,boolean intro){
        context=ctx;
        pool.setOnLoadCompleteListener((p,id,status)->{
            if(released || status!=0)return;
            ready.add(id);
            if(intro && Integer.valueOf(id).equals(clips.get("boot")))play("boot");
        });
        for(String key:"boot move select confirm open back home capture alert slider done wake sleep".split(" ")){
            int res=ctx.getResources().getIdentifier(key,"raw",ctx.getPackageName());
            if(res!=0)clips.put(key,pool.load(ctx,res,1));
        }
    }
    void play(String key){
        Integer id=clips.get(key);
        if(!released && ready.contains(id) && context.getSharedPreferences("launcher",0).getBoolean("sound",true)){
            float v=key.equals("move")||key.equals("select")?.42f:.68f;
            pool.play(id,v,v,1,0,1);
        }
    }
    void release(){released=true;pool.release();}
}
