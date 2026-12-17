package com.ansui.launcher;

import android.app.*;
import android.os.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.net.Uri;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import androidx.appcompat.app.AppCompatActivity;
import java.io.*;

/** Native Activity: there is no WebView, browser or HTML in this application. */
public class MainActivity extends AppCompatActivity {
    public FrameLayout root;
    public SwitchView console;
    public android.content.SharedPreferences prefs;
    private FrameLayout editor;
    public boolean internalPickerMode;
    interface Result { void accept(String value); }
    public void initializeAnsuiShell(Bundle state) {
        getWindow().setFlags(1024,1024);
        getWindow().getDecorView().setSystemUiVisibility(5894);
        if (Build.VERSION.SDK_INT>=28) { WindowManager.LayoutParams a=getWindow().getAttributes(); a.layoutInDisplayCutoutMode=Build.VERSION.SDK_INT>=30?3:1; getWindow().setAttributes(a); }
        if(Build.VERSION.SDK_INT>=30)getWindow().setDecorFitsSystemWindows(false);
        prefs=getSharedPreferences("launcher",MODE_PRIVATE);
        root=new FrameLayout(this); console=new SwitchView(this); root.addView(console); setContentView(root);
        console.requestFocus();
        internalPickerMode=getIntent().getBooleanExtra("ansuiInternalPicker",false);
        if(internalPickerMode){
            setResult(RESULT_CANCELED);
            boolean directory=getIntent().getBooleanExtra("ansuiPickerDirectory",false);
            Object requested=getIntent().getExtras()==null?null:getIntent().getExtras().get("ansuiPickerMimes");
            if(requested==null&&getIntent().getExtras()!=null)requested=getIntent().getExtras().get("ansuiPickerMime");
            String[] mimes=requested instanceof String[]?(String[])requested:requested instanceof String?new String[]{(String)requested}:new String[]{"*/*"};
            console.mediaBrowser.openFiles("picker",directory,getIntent().getStringExtra("ansuiPickerInitialUri"),getIntent().getBooleanExtra("ansuiPickerMultiple",false),mimes,getIntent().getStringExtra("ansuiPickerCreateName"));
        }
    }
    public void showEmulationContent(View content) {
        if (content.getParent() instanceof ViewGroup) ((ViewGroup) content.getParent()).removeView(content);
        // Keep the chassis/home view beneath Eden while its SurfaceView is being measured.
        // The Ansui controller overlay and the inset game surface replace only the inner display.
        if (console != null) console.setVisibility(View.VISIBLE);
        root.addView(content, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }
    public void restoreLauncherContent(View content) {
        if (content != null && content.getParent() instanceof ViewGroup)
            ((ViewGroup) content.getParent()).removeView(content);
        if (console != null) { console.setVisibility(View.VISIBLE); console.invalidate(); }
    }
    @Override protected void onResume(){super.onResume();getWindow().getDecorView().setSystemUiVisibility(5894);if(console!=null){if(console.wallpaper!=null)console.wallpaper.resume();console.refresh();}}
    @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);if(focus)getWindow().getDecorView().setSystemUiVisibility(5894);}
    @Override protected void onPause(){if(console!=null){console.pad.reset();if(console.wallpaper!=null)console.wallpaper.pause();}super.onPause();}
    @Override protected void onDestroy(){if(console!=null){if(console.wallpaper!=null)console.wallpaper.release();if(console.mediaBrowser!=null)console.mediaBrowser.release();if(console.lockScreen!=null)console.lockScreen.release();if(console.sounds!=null)console.sounds.release();}super.onDestroy();}
    @Override public boolean onKeyUp(int key,KeyEvent event){if(this instanceof org.yuzu.yuzu_emu.activities.EmulationActivity&&getIntent().getBooleanExtra("ansuiEmulationActive",false))return super.onKeyUp(key,event);console.pad.physical(key,false);return super.onKeyUp(key,event);}
    boolean editing(){return editor!=null;}
    void onMediaChanged(){console.loadCovers();console.avatarIndex=prefs.getInt("avatar",-1);console.wallpaper.reload();console.invalidate();}
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] grants){super.onRequestPermissionsResult(request,permissions,grants);if(request==71){if(console!=null){console.mediaBrowser.refresh();}}}
    void editorAction(int code){if(code==96&&editorOk!=null)editorOk.performClick();else if(code==97||code==69)closeEditor();else if(code==109)console.screenshot();}
    public boolean edenReady(){return false;}
    public String edenKeysStatus(){return "核心未就绪";}
    public String edenFirmwareStatus(){return "核心未就绪";}
    public String edenDirectoryStatus(){return "0 个目录";}
    public void importEdenKeys(){configureEden();}
    public void importEdenFirmware(){configureEden();}
    public void addEdenGameFile(){console.message("Eden 核心未集成","请使用包含 Eden Android 核心的 Ansui 版本。");}
    public void addEdenGameFolder(){addEdenGameFile();}
    public void refreshEdenGames(){console.invalidate();}
    public void openEdenLibrary(){console.go("eden");refreshEdenGames();}
    public void onInternalFileChosen(String purpose,Uri uri,boolean directory){
        if(internalPickerMode){onInternalFilesChosen(purpose,java.util.Collections.singletonList(uri),directory);return;}
        if("export-photo".equals(purpose)&&pendingExportPhoto!=null){
            final File source=pendingExportPhoto;pendingExportPhoto=null;
            if("file".equals(uri.getScheme()))try {
                if(source.getCanonicalFile().equals(new File(uri.getPath()).getCanonicalFile())){
                    console.message("已导出","截图已经保存在此位置。");return;
                }
            }catch(IOException error){console.message("导出失败",error.getMessage());return;}
            new Thread(()->{
                try(InputStream in=new FileInputStream(source);OutputStream out=getContentResolver().openOutputStream(uri,"wt")){
                    if(out==null)throw new IOException("不能写入目标");
                    byte[] buffer=new byte[8192];int count;while((count=in.read(buffer))!=-1)out.write(buffer,0,count);
                    runOnUiThread(()->console.message("已导出","截图已保存到你选择的位置。"));
                }catch(Exception error){runOnUiThread(()->console.message("导出失败",error.getMessage()));}
            },"ansui-photo-export").start();
        }
    }
    public void onInternalFilesChosen(String purpose,java.util.List<Uri> uris,boolean directory){
        if(uris==null||uris.isEmpty()){onInternalFileCancelled();return;}
        if(internalPickerMode){
            // Keep file:// values inside same-app string extras. Raw data/ClipData
            // would be inspected as an exposed file URI by Android at finish().
            java.util.ArrayList<String> values=new java.util.ArrayList<>();
            for(Uri uri:uris)values.add(uri.toString());
            Intent result=new Intent().putExtra("ansuiPickerDirectory",directory)
                    .putExtra("ansuiPickerUri",values.get(0)).putStringArrayListExtra("ansuiPickerUris",values);
            setResult(RESULT_OK,result);finish();return;
        }
        for(Uri uri:uris)onInternalFileChosen(purpose,uri,directory);
    }
    public void onInternalFileCancelled(){pendingExportPhoto=null;if(internalPickerMode){setResult(RESULT_CANCELED);finish();}}
    public void openEdenSettings(String uri){if(this instanceof org.yuzu.yuzu_emu.activities.EmulationActivity&&getIntent().getBooleanExtra("ansuiEmulationActive",false)){androidx.fragment.app.FragmentManager fm=((androidx.fragment.app.FragmentActivity)this).getSupportFragmentManager();org.yuzu.yuzu_emu.fragments.EmulationFragment fragment=(org.yuzu.yuzu_emu.fragments.EmulationFragment)fm.findFragmentById(org.yuzu.yuzu_emu.R.id.fragment_container);if(fragment!=null)fragment.openAnsuiSettings(uri);}else if(console!=null)console.go("edensettings");}
    public void openEdenDriverManager(){if(this instanceof org.yuzu.yuzu_emu.activities.EmulationActivity&&getIntent().getBooleanExtra("ansuiEmulationActive",false)){androidx.fragment.app.FragmentManager fm=((androidx.fragment.app.FragmentActivity)this).getSupportFragmentManager();org.yuzu.yuzu_emu.fragments.EmulationFragment fragment=(org.yuzu.yuzu_emu.fragments.EmulationFragment)fm.findFragmentById(org.yuzu.yuzu_emu.R.id.fragment_container);if(fragment!=null)fragment.openAnsuiDriverManager();}}
    public void openEdenDriverFetcher(){if(this instanceof org.yuzu.yuzu_emu.activities.EmulationActivity&&getIntent().getBooleanExtra("ansuiEmulationActive",false)){androidx.fragment.app.FragmentManager fm=((androidx.fragment.app.FragmentActivity)this).getSupportFragmentManager();org.yuzu.yuzu_emu.fragments.EmulationFragment fragment=(org.yuzu.yuzu_emu.fragments.EmulationFragment)fm.findFragmentById(org.yuzu.yuzu_emu.R.id.fragment_container);if(fragment!=null)fragment.openAnsuiDriverFetcher();}}
    public void showEdenDetails(String uri){console.message("游戏详情","Eden 核心尚未初始化。");}
    public void syncEdenPreferences(){}
    public void exportEdenDiagnostics(){console.message("运行诊断","请使用包含 Eden 核心的集成版本。");}

    public String edenDriverStatus(){return "系统驱动";}
    public String[] edenDriverOptions(){return new String[]{"系统默认"};}
    public void selectEdenDriver(int index){}
    public void addEdenDriver(){console.message("GPU 驱动","Eden 核心未集成。");}
    public void useSystemEdenDriver(){}
    public String edenGraphicsValue(String key){return "默认";}
    public void cycleEdenGraphicsValue(String key){}
    public boolean edenDockedMode(){return true;}
    public void toggleEdenDockedMode(){}
    public void configureEden(){console.message("首次配置 Eden","需要添加合法来源的密钥文件、固件和游戏文件夹。");}
    public void launchEdenGame(String uri){console.message("无法启动游戏","Eden 核心尚未初始化。");}
    public void setEdenGames(java.util.List<SwitchView.EdenEntry> games){
        if(console!=null)console.setEdenGames(games);
        if(games==null)return;
        SharedPreferences.Editor editor=prefs.edit().putInt("edenCacheCount",games.size());
        for(int i=0;i<games.size();i++){
            SwitchView.EdenEntry entry=games.get(i);
            editor.putString("edenCacheUri_"+i,entry.uri).putString("edenCacheTitle_"+i,entry.title);
            if(entry.icon!=null){
                File iconFile=new File(getFilesDir(),"eden-icon-"+i+".png");
                try(FileOutputStream out=new FileOutputStream(iconFile)){entry.icon.compress(Bitmap.CompressFormat.PNG,100,out);}
                catch(IOException error){android.util.Log.w("Ansui","Unable to cache game artwork",error);}
            }
        }
        editor.apply();
    }
    public void syncEdenCards(java.util.List<SwitchView.EdenEntry> games){if(console!=null)console.syncEdenCards(games);}
    @Override public void onBackPressed(){if(editor!=null)closeEditor();else console.back();}
    @Override public boolean onKeyDown(int key,KeyEvent e){
        if(editor!=null){
            if(key==KeyEvent.KEYCODE_BUTTON_B||key==KeyEvent.KEYCODE_ESCAPE){closeEditor();return true;}
            if(key==KeyEvent.KEYCODE_BUTTON_A||key==KeyEvent.KEYCODE_ENTER){View focused=getCurrentFocus();if(focused instanceof Button)focused.performClick();else if(editorOk!=null)editorOk.performClick();return true;}
            if(key==KeyEvent.KEYCODE_SYSRQ){console.screenshot();return true;}
            return super.onKeyDown(key,e);
        }
        if(this instanceof org.yuzu.yuzu_emu.activities.EmulationActivity&&getIntent().getBooleanExtra("ansuiEmulationActive",false))return super.onKeyDown(key,e);
        console.pad.physical(key,true);if(console.page.equals("files")&&console.mediaBrowser.key(key))return true;if(console.key(key,e))return true;return super.onKeyDown(key,e);
    }
    @Override public boolean onGenericMotionEvent(android.view.MotionEvent e){if(editor!=null&&(e.getSource()&InputDevice.SOURCE_JOYSTICK)!=0)return true;if(console.motion(e))return true;return super.onGenericMotionEvent(e);}
    private Button editorOk;
    void nickname(){input("请输入昵称",prefs.getString("name","玩家"), v->{prefs.edit().putString("name",v.isEmpty()?"玩家":v).apply();console.invalidate();});}
    void input(String title,String value,Result result){input(title,value,20,result);}
    void input(String title,String value,int maxLength,Result result){
        closeEditor(); editor=new FrameLayout(this);editor.setClickable(true); editor.setBackgroundColor(0xddEAEAEA);
        android.graphics.RectF s=console.screenBounds(); FrameLayout.LayoutParams p=new FrameLayout.LayoutParams((int)s.width(),(int)s.height());p.leftMargin=(int)s.left;p.topMargin=(int)s.top;root.addView(editor,p);
        LinearLayout content=new LinearLayout(this);content.setOrientation(1);content.setPadding(24,12,24,12);content.setBackgroundColor(0xffeeeeee);
        TextView heading=new TextView(this);heading.setText(title);heading.setTextColor(0xff333333);heading.setTextSize(18);content.addView(heading);
        EditText edit=new EditText(this);edit.setSingleLine(true);edit.setText(value);edit.setTextColor(0xff333333);edit.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(maxLength)});content.addView(edit);
        LinearLayout buttons=new LinearLayout(this); Button cancel=new Button(this);cancel.setText("取消");Button ok=new Button(this);editorOk=ok;ok.setText("确定");buttons.addView(cancel);buttons.addView(ok);content.addView(buttons);
        FrameLayout.LayoutParams box=new FrameLayout.LayoutParams(Math.max(200,(int)(s.width()*.7)), -2,Gravity.CENTER);editor.addView(content,box);
        cancel.setOnClickListener(v->closeEditor());ok.setOnClickListener(v->{String text=edit.getText().toString().trim();closeEditor();result.accept(text);});edit.requestFocus();
    }
    void closeEditor(){if(editor!=null){((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(editor.getWindowToken(),0);root.removeView(editor);editor=null;console.requestFocus();}}
    void pickCover(int slot){console.pendingCover=slot;console.mediaBrowser.open("cover:"+slot);}
    private File pendingExportPhoto;
    void exportPhoto(){
        if(console.currentPhoto==null){console.message("无法导出","请先选择一张截图。");return;}
        pendingExportPhoto=console.currentPhoto;
        console.mediaBrowser.openFiles("export-photo",false,null,false,new String[]{"image/png"},"Ansui-"+System.currentTimeMillis()+".png");
    }
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(result!=RESULT_OK||data==null||data.getData()==null)return;
        try {if(request==21){BitmapFactory.Options op=new BitmapFactory.Options();op.inJustDecodeBounds=true;try(InputStream in=getContentResolver().openInputStream(data.getData())){BitmapFactory.decodeStream(in,null,op);}if(op.outWidth<=0||op.outHeight<=0)throw new IOException("不能读取图片");op.inSampleSize=Math.max(1,Math.max(op.outWidth,op.outHeight)/1024);op.inJustDecodeBounds=false;Bitmap b;try(InputStream in=getContentResolver().openInputStream(data.getData())){b=BitmapFactory.decodeStream(in,null,op);}if(b==null)throw new IOException("不能解码图片");File file=new File(getFilesDir(),"cover-"+console.pendingCover+".png");try(FileOutputStream out=new FileOutputStream(file)){b.compress(Bitmap.CompressFormat.PNG,100,out);}console.loadCovers();console.invalidate();}
        else if(request==22&&console.currentPhoto!=null){try(InputStream in=new FileInputStream(console.currentPhoto);OutputStream out=getContentResolver().openOutputStream(data.getData())){if(out==null)throw new IOException("不能写入目标");byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);}console.message("已导出","截图已保存到你选择的位置。");}}catch(Exception e){console.message("操作失败",e.getMessage());}
    }
}
