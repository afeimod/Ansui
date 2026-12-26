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
import java.util.*;

/** Native Activity: there is no WebView, browser or HTML in this application. */
public class MainActivity extends AppCompatActivity implements BrowserPickerHost {
    public FrameLayout root;
    public SwitchView console;
    public android.content.SharedPreferences prefs;
    ConsoleSession consoleSession;
    ConsolePadMapping consoleInputMapping;
    private ConsoleHub smallConsoleHub;
    private ConsoleGlView consoleGlView;
    private View.OnLayoutChangeListener consoleGlLayoutListener;
    private final Map<Integer,String> heldConsoleHardware=new HashMap<>();
    private FrameLayout editor;
    private BrowserHostView browserHost;
    private SwitchView.PadInputListener browserPadInputListener;
    private boolean browserFolderPickerActive;
    private static final int BROWSER_OPEN_REQUEST=8120, BROWSER_TREE_REQUEST=8121, BROWSER_SAVE_REQUEST=8122;
    private java.util.function.Consumer<Uri[]> browserOpenResult;
    private java.util.function.Consumer<Uri> browserTreeResult;
    private java.util.function.Consumer<Uri> browserSaveResult;
    private byte[] browserSaveBytes;
    private int[] browserAxisControl={-1,-1};
    public boolean internalPickerMode;
    interface Result { void accept(String value); }
    public void initializeAnsuiShell(Bundle state) {
        getWindow().setFlags(1024,1024);
        getWindow().getDecorView().setSystemUiVisibility(5894);
        if (Build.VERSION.SDK_INT>=28) { WindowManager.LayoutParams a=getWindow().getAttributes(); a.layoutInDisplayCutoutMode=Build.VERSION.SDK_INT>=30?3:1; getWindow().setAttributes(a); }
        if(Build.VERSION.SDK_INT>=30)getWindow().setDecorFitsSystemWindows(false);
        prefs=getSharedPreferences("launcher",MODE_PRIVATE);
        com.linbox.LinBoxApp.initialize(this);
        BrowserPickerBridge.install(this);
        com.linbox.apps.browser.BrowserActivityPermissionBridge.install(this);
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
    void setBrowserImeEnabled(boolean enabled){
        Window window=getWindow();
        if(enabled){
            window.clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
        }else{
            android.view.inputmethod.InputMethodManager input=(android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);
            if(input!=null&&root!=null)input.hideSoftInputFromWindow(root.getWindowToken(),0);
            window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
        }
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING|(enabled?WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED:WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN));
    }
    public void openBrowser(){
        if(browserHost!=null||root==null)return;
        setBrowserImeEnabled(false);
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED&&!prefs.getBoolean("browserNotificationPermissionAsked",false)){prefs.edit().putBoolean("browserNotificationPermissionAsked",true).apply();requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},8460);}
        RectF browserBounds=console==null?new RectF(0,0,root.getWidth(),root.getHeight()):console.screenBounds();
        float browserDensity=Math.max(.75f,Math.min(2.5f,browserBounds.width()/1280f));
        browserHost=new BrowserHostView(this,()->{closeBrowser();return kotlin.Unit.INSTANCE;},()->{openBrowserFolderPicker();return kotlin.Unit.INSTANCE;},browserDensity);
        FrameLayout.LayoutParams browserParams=new FrameLayout.LayoutParams(Math.max(1,(int)browserBounds.width()),Math.max(1,(int)browserBounds.height()));browserParams.leftMargin=(int)browserBounds.left;browserParams.topMargin=(int)browserBounds.top;
        root.addView(browserHost,browserParams);
        if(console!=null){
            console.browserInputOverlay=true;
            browserPadInputListener=new SwitchView.PadInputListener(){
                public void button(int control,boolean down){
                     if(control==15){if(down)browserHost.showBrowserMenu();return;}
                     String browserControl=browserControlName(control);
                     if(browserControl!=null){browserHost.dispatchControl(browserControl,down);return;}
                 }
public void axis(int stick,float x,float y){
                     int control=Math.abs(x)>=Math.abs(y)?(x>.35f?21:x<-.35f?20:-1):(y>.35f?19:y<-.35f?18:-1);
                     if(stick<0||stick>=browserAxisControl.length)return;
                     int previous=browserAxisControl[stick];
                     if(control==previous)return;
                     if(previous>=0&&!axisHeldByOther(stick,previous))browserHost.dispatchControl(browserControlName(previous),false);
                     browserAxisControl[stick]=control;
                     if(control>=0&&!axisHeldByOther(stick,control))browserHost.dispatchControl(browserControlName(control),true);
                 }
            };
            console.inputListener=browserPadInputListener;
            console.invalidate();
        }
        browserHost.bringToFront();if(console!=null)console.bringToFront();
    }
    private void openBrowserFolderPicker(){
        if(console==null||browserHost==null||browserFolderPickerActive)return;
        // Release browser-owned input before handing the existing chassis keys to the picker.
        console.pad.reset();
        com.linbox.core.input.gamepad.GamepadController.INSTANCE.releaseAll();
        java.util.Arrays.fill(browserAxisControl,-1);
        browserFolderPickerActive=true;
        console.inputListener=null;
        console.browserInputOverlay=false;
        browserHost.setVisibility(View.INVISIBLE);
        console.setVisibility(View.VISIBLE);
        console.bringToFront();
        console.requestFocus();
        try{
            console.mediaBrowser.openFiles("browser-folder",true);
            if(!console.mediaBrowser.isFilePickerOpen("browser-folder"))
                throw new IllegalStateException("文件管理器当前不可用，请稍后重试。");
            console.invalidate();
        }catch(Exception error){
            restoreBrowserAfterFolderPicker();
            Toast.makeText(this,"无法打开本地文件夹："+error.getMessage(),Toast.LENGTH_LONG).show();
        }
    }
    private void restoreBrowserAfterFolderPicker(){
        if(!browserFolderPickerActive)return;
        // Reset while no browser listener is attached: the picker may still own a held key.
        if(console!=null)console.pad.reset();
        browserFolderPickerActive=false;
        if(browserHost!=null){browserHost.setVisibility(View.VISIBLE);browserHost.bringToFront();}
        if(console!=null){
            console.inputListener=browserHost==null?null:browserPadInputListener;
            console.browserInputOverlay=browserHost!=null;
            console.setVisibility(View.VISIBLE);
            // The chassis stays above the browser, with its LCD area left transparent.
            console.bringToFront();
            console.invalidate();
        }
    }
    private void closeBrowser(){if(browserHost==null)return;resetBrowserAxes();browserHost.releaseInputForOverlay();com.linbox.core.input.gamepad.GamepadController.INSTANCE.detachWebView(null);if(console!=null){console.pad.reset();console.inputListener=null;console.browserInputOverlay=false;console.invalidate();}browserFolderPickerActive=false;browserPadInputListener=null;java.util.Arrays.fill(browserAxisControl,-1);View old=browserHost;browserHost=null;if(old.getParent() instanceof ViewGroup)((ViewGroup)old.getParent()).removeView(old);setBrowserImeEnabled(true);getWindow().getDecorView().setSystemUiVisibility(5894);}
    private boolean browserVisible(){return browserHost!=null&&!browserFolderPickerActive;}
    private String browserHat;
    private void resetBrowserAxes(){
        if(browserHost!=null && browserHat!=null)browserHost.dispatchControl(browserHat,false);
        browserHat=null;
        if(browserPadInputListener!=null){
            browserPadInputListener.axis(0,0,0);
            browserPadInputListener.axis(1,0,0);
        }
    }
    @Override public boolean dispatchGenericMotionEvent(MotionEvent event){
        if(!browserVisible() || !event.isFromSource(InputDevice.SOURCE_JOYSTICK))
            return super.dispatchGenericMotionEvent(event);
        if(event.getActionMasked()==MotionEvent.ACTION_CANCEL){resetBrowserAxes();return true;}
        float x=event.getAxisValue(MotionEvent.AXIS_HAT_X), y=event.getAxisValue(MotionEvent.AXIS_HAT_Y);
        String next=x<-.5f?"LEFT":x>.5f?"RIGHT":y<-.5f?"UP":y>.5f?"DOWN":null;
        if(!Objects.equals(next,browserHat)){
            if(browserHat!=null)browserHost.dispatchControl(browserHat,false);
            browserHat=next;
            if(next!=null){console.keyPulse();browserHost.dispatchControl(next,true);}
        }
        if(browserPadInputListener!=null){
            browserPadInputListener.axis(0,event.getAxisValue(MotionEvent.AXIS_X),event.getAxisValue(MotionEvent.AXIS_Y));
            browserPadInputListener.axis(1,event.getAxisValue(MotionEvent.AXIS_Z),event.getAxisValue(MotionEvent.AXIS_RZ));
        }
        return true;
    }
    private boolean axisHeldByOther(int stick,int control){for(int i=0;i<browserAxisControl.length;i++)if(i!=stick&&browserAxisControl[i]==control)return true;return false;}
    private String browserControlName(int control){switch(control){case 2:return "LEFT";case 3:return "UP";case 4:return "RIGHT";case 5:return "DOWN";case 6:return "A";case 7:return "B";case 8:return "X";case 9:return "Y";case 10:return "L";case 12:return "MINUS";case 13:return "PLUS";case 14:return "R";case 16:return "L2";case 17:return "R2";case 18:return "STICK_UP";case 19:return "STICK_DOWN";case 20:return "STICK_LEFT";case 21:return "STICK_RIGHT";default:return null;}}
    private static void persistReadGrant(Context context,Uri uri){try{context.getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(Exception ignored){}}
    @Override public void open(String[] types,boolean multiple,String title,UriArrayResult result){
        browserOpenResult=result::complete;Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(types==null||types.length!=1?"*/*":types[0]).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        if(types!=null&&types.length>1)intent.putExtra(Intent.EXTRA_MIME_TYPES,types);intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,multiple);startActivityForResult(intent,BROWSER_OPEN_REQUEST);
    }
    @Override public void tree(String title,UriResult result){browserTreeResult=result::complete;Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);startActivityForResult(intent,BROWSER_TREE_REQUEST);}
    @Override public void save(String name,String mime,byte[] bytes,UriResult result){browserSaveResult=result::complete;browserSaveBytes=bytes;Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(mime==null?"application/octet-stream":mime).putExtra(Intent.EXTRA_TITLE,name==null?"download":name).addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION|Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivityForResult(intent,BROWSER_SAVE_REQUEST);}
    private static boolean isBrowserHardwareKey(int key){return key>=KeyEvent.KEYCODE_DPAD_UP&&key<=KeyEvent.KEYCODE_DPAD_RIGHT||key==KeyEvent.KEYCODE_DPAD_CENTER||key==KeyEvent.KEYCODE_ENTER||key==KeyEvent.KEYCODE_BUTTON_A||key==KeyEvent.KEYCODE_BUTTON_B||key==KeyEvent.KEYCODE_BUTTON_X||key==KeyEvent.KEYCODE_BUTTON_Y||key==KeyEvent.KEYCODE_BUTTON_L1||key==KeyEvent.KEYCODE_BUTTON_R1||key==KeyEvent.KEYCODE_BUTTON_START||key==KeyEvent.KEYCODE_BUTTON_SELECT||key==KeyEvent.KEYCODE_SPACE;}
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
    @Override protected void onResume(){super.onResume();getWindow().getDecorView().setSystemUiVisibility(5894);if(browserVisible()){setBrowserImeEnabled(false);browserHost.onResume();}if(console!=null){if(console.wallpaper!=null)console.wallpaper.resume();console.refresh();}if(consoleSession!=null&&console!=null&&console.page.equals("small-console-game")&&!prefs.getBoolean("consoleMenuOpen",false))consoleSession.resume();}
    @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);if(!focus&&browserVisible()){resetBrowserAxes();browserHost.releaseInputForWindowFocusLoss();}if(focus)getWindow().getDecorView().setSystemUiVisibility(5894);}
    @Override protected void onPause(){if(browserVisible()){browserHost.onPause();com.linbox.core.input.gamepad.GamepadController.INSTANCE.releaseAll();}if(consoleSession!=null)consoleSession.pause();if(console!=null){console.pad.reset();if(console.wallpaper!=null)console.wallpaper.pause();}super.onPause();}
    @Override protected void onDestroy(){closeBrowser();BrowserPickerBridge.clear();exitSmallConsoleGame();if(console!=null){if(console.wallpaper!=null)console.wallpaper.release();if(console.mediaBrowser!=null)console.mediaBrowser.release();if(console.lockScreen!=null)console.lockScreen.release();if(console.sounds!=null)console.sounds.release();}super.onDestroy();}
    boolean captureGameIfVisible(){
        if(browserVisible())GameScreenshot.capture(this,browserHost);
        else if(isSmallConsoleGame())GameScreenshot.capture(this,consoleGlView);
        else return false;
        return true;
    }
    @Override public boolean dispatchKeyEvent(KeyEvent event){
        int key=event.getKeyCode();
        if(console!=null && !getIntent().getBooleanExtra("ansuiEmulationActive",false)){
            boolean down=event.getAction()==KeyEvent.ACTION_DOWN;
            if(key==KeyEvent.KEYCODE_SYSRQ){
                if(down && event.getRepeatCount()==0)console.screenshot();
                return true;
            }
            if(editor==null && console.page.equals("files")){
                if(key>=KeyEvent.KEYCODE_DPAD_UP && key<=KeyEvent.KEYCODE_DPAD_RIGHT){
                    console.pad.physical(key,down);
                    if(!down || event.getRepeatCount()==0)console.navigation.key(key,down);
                    return true;
                }
                if(down && event.getRepeatCount()>0 && (KeyEvent.isGamepadButton(key) ||
                        key==KeyEvent.KEYCODE_ENTER || key==KeyEvent.KEYCODE_DPAD_CENTER))return true;
            }
        }
        if(browserVisible()){if(key==KeyEvent.KEYCODE_BUTTON_MODE||key==KeyEvent.KEYCODE_HOME){if(event.getAction()==KeyEvent.ACTION_DOWN&&event.getRepeatCount()==0)browserHost.showBrowserMenu();return true;}if(browserHost.dispatchKey(event))return true;}return super.dispatchKeyEvent(event);}
    @Override public boolean onKeyUp(int key,KeyEvent event){if(browserVisible()&&browserHost.dispatchKey(event))return true;if(this instanceof org.yuzu.yuzu_emu.activities.EmulationActivity&&getIntent().getBooleanExtra("ansuiEmulationActive",false))return super.onKeyUp(key,event);if(consoleHardwareKey(key,false))return true;console.pad.physical(key,false);return super.onKeyUp(key,event);}
    boolean editing(){return editor!=null;}
    void onMediaChanged(){console.loadCovers();console.avatarIndex=prefs.getInt("avatar",-1);console.wallpaper.reload();console.invalidate();}
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] grants){super.onRequestPermissionsResult(request,permissions,grants);com.linbox.apps.browser.BrowserActivityPermissionBridge.onRequestPermissionsResult(this,request);if(request==71){if(console!=null){console.mediaBrowser.refresh();}}}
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
    private ConsoleHub smallConsoleHub() throws IOException { if(smallConsoleHub==null)smallConsoleHub=new ConsoleHub(getFilesDir(),getAssets()); return smallConsoleHub; }
    private void ensureSmallConsolePrefs(){String aspect;try{aspect=prefs.getString("smallConsoleAspect","16:9");}catch(ClassCastException error){aspect="16:9";}if("native".equals(aspect)||!prefs.contains("smallConsoleAspect"))prefs.edit().putString("smallConsoleAspect","16:9").apply();try{prefs.getString("smallConsoleFilter","nearest");}catch(ClassCastException error){int old=Math.max(0,Math.min(6,prefs.getInt("smallConsoleFilter",0)));String[] migrated={"nearest","scanlines","crt","dot","xbr2x","hq2x","hq4x"};prefs.edit().putString("smallConsoleFilter",migrated[old]).apply();}}
    public void consolePageChanged(String page){if(consoleGlView!=null)consoleGlView.setAlpha("small-console-game".equals(page)?1f:0f);}
    private void updateConsoleGlBounds(){if(console==null||consoleGlView==null||root==null)return;RectF bounds=console.screenBounds();FrameLayout.LayoutParams params=(FrameLayout.LayoutParams)consoleGlView.getLayoutParams();params.width=Math.max(1,(int)bounds.width());params.height=Math.max(1,(int)bounds.height());params.leftMargin=(int)bounds.left;params.topMargin=(int)bounds.top;consoleGlView.setLayoutParams(params);}
    public void openSmallConsole(){if(console==null)return;try{ensureSmallConsolePrefs();smallConsoleHub();console.go("small-console");refreshSmallConsole();}catch(Exception error){console.message("模拟器初始化失败",error.getMessage());}}
    public void refreshSmallConsole(){if(console==null)return;new Thread(()->{try{List<ConsoleGameStore.Entry> entries=smallConsoleHub().games();runOnUiThread(()->{if(console!=null)console.setSmallConsoleGames(entries);});}catch(Exception error){runOnUiThread(()->{if(console!=null)console.message("读取本地游戏失败",error.getMessage());});}},"ansui-console-library").start();}
    public void pickSmallConsoleRom(){if(console!=null)console.mediaBrowser.openFiles("console-rom",false,null,false,new String[]{"*/*"},null);}
    public void pickSmallConsoleFolder(){if(console!=null)console.mediaBrowser.openFiles("console-folder",true,null,false,new String[]{"*/*"},null);}
    public void openSmallConsoleMenu(){if(console!=null&&isSmallConsoleGame()){if(consoleSession!=null)consoleSession.pause();prefs.edit().putBoolean("consoleMenuOpen",true).apply();console.go("small-console-game-menu");}}
    public void resumeSmallConsoleGame(){prefs.edit().putBoolean("consoleMenuOpen",false).apply();if(consoleSession!=null)consoleSession.resume();if(console!=null)console.go("small-console-game");}
    public void pickSmallConsoleBios(){if(console!=null)console.mediaBrowser.openFiles("console-bios",false,null,false,new String[]{"*/*"},null);}
    private String displayName(Uri uri){String name=null;try(android.database.Cursor cursor=getContentResolver().query(uri,new String[]{android.provider.OpenableColumns.DISPLAY_NAME},null,null,null)){if(cursor!=null&&cursor.moveToFirst())name=cursor.getString(0);}catch(Exception ignored){}if(name==null||name.isEmpty())name=uri.getLastPathSegment();return name==null?"game.nes":name;}
    public void launchSmallConsole(ConsoleGameStore.Entry entry){if(consoleSession!=null)exitSmallConsoleGame();try{if(consoleGlView!=null){if(consoleGlLayoutListener!=null&&console!=null){console.removeOnLayoutChangeListener(consoleGlLayoutListener);consoleGlLayoutListener=null;}root.removeView(consoleGlView);consoleGlView.release();consoleGlView=null;}consoleGlView=new ConsoleGlView(this);consoleGlView.setAlpha(0f);consoleGlView.configure(prefs.getString("smallConsoleFilter","nearest"),prefs.getString("smallConsoleAspect","16:9"),prefs.getBoolean("smallConsoleHighQuality",false));console.externalGlDisplay=false;RectF bounds=console.screenBounds();FrameLayout.LayoutParams glParams=new FrameLayout.LayoutParams(Math.max(1,(int)bounds.width()),Math.max(1,(int)bounds.height()));glParams.leftMargin=(int)bounds.left;glParams.topMargin=(int)bounds.top;root.addView(consoleGlView,glParams);consoleGlLayoutListener=(v,l,t,r,b,ol,ot,or_,ob)->updateConsoleGlBounds();console.addOnLayoutChangeListener(consoleGlLayoutListener);ConsoleHub hub=smallConsoleHub();ConsolePadMapping mapping=new ConsolePadMapping(entry.system);for(String id:ConsolePadMapping.CONTROL_IDS){String key="console.map."+entry.system+"."+id;if(prefs.contains(key))mapping.setMask(id,prefs.getInt(key,mapping.get(id)));}consoleInputMapping=mapping;File saves=hub.saveDirectory(entry.id);Map<String,String> options=new LinkedHashMap<>();for(ConsoleCoreOptions.Option option:ConsoleCoreOptions.forSystem(entry.system)){String value=prefs.getString("console.option."+entry.system+"."+option.key,option.values[0]);if(!Arrays.asList(option.values).contains(value))value=option.values[0];options.put(option.key,value);}console.consoleSystem=entry.system;console.consoleGameTitle=entry.title;console.consoleGameId=entry.id;console.go("small-console-game");console.inputListener=new SwitchView.PadInputListener(){public void button(int control,boolean down){if(control==15){if(down)openSmallConsoleMenu();return;}if(console==null||!console.page.equals("small-console-game")){if(down&&console!=null&&console.page.startsWith("small-console-")){if(console.page.equals("small-console-game-menu"))console.menuPadButton(control);else console.menuPadButtonGeneric(control);}return;}if(consoleSession==null||consoleInputMapping==null)return;String name=ConsolePadMapping.controlForPad(control);if(name!=null)consoleSession.press("pad:"+control,name,down);}public void axis(int stick,float x,float y){if(console!=null&&console.page.startsWith("small-console-")&&!console.page.equals("small-console-game")){if(console.page.equals("small-console-game-menu"))console.menuPadAxis(x,y);else console.menuPadAxisGeneric(x,y);return;}if(consoleSession!=null)consoleSession.axis("stick:"+stick,x,y);}};consoleSession=new ConsoleSession(ConsoleCore.System.valueOf(entry.system),entry.rom.getAbsolutePath(),entry.id,hub.biosDirectory().getAbsolutePath(),saves.getAbsolutePath(),options,mapping,prefs.getString("smallConsoleFilter","nearest"),prefs.getBoolean("smallConsoleHighQuality",false),new ConsoleSession.Listener(){public void frame(Bitmap bitmap,int width,int height){if(console==null||!console.page.equals("small-console-game")){bitmap.recycle();return;}Bitmap old=console.consoleFrame;console.consoleFrame=bitmap;console.consoleFrameWidth=width;console.consoleFrameHeight=height;if(consoleGlView!=null){consoleGlView.configure(prefs.getString("smallConsoleFilter","nearest"),prefs.getString("smallConsoleAspect","16:9"),prefs.getBoolean("smallConsoleHighQuality",false));consoleGlView.submitFrame(bitmap);}if(old!=null&&!old.isRecycled())old.recycle();console.invalidate();}public void error(String error){runOnUiThread(()->{if(console!=null){console.message("主机运行提示",error==null?"模拟核心已停止":error);}});}public void closed(){}});consoleSession.setMuted(!prefs.getBoolean("smallConsoleSound",true));}catch(Exception error){console.message("启动失败",error.getMessage());exitSmallConsoleGame();}}
    public void exitSmallConsoleGame(){boolean hadSession=consoleSession!=null;if(consoleSession!=null){consoleSession.close();consoleSession=null;}if(consoleGlView!=null){if(consoleGlLayoutListener!=null&&console!=null){console.removeOnLayoutChangeListener(consoleGlLayoutListener);consoleGlLayoutListener=null;}root.removeView(consoleGlView);consoleGlView.release();consoleGlView=null;}heldConsoleHardware.clear();consoleInputMapping=null;prefs.edit().putBoolean("consoleMenuOpen",false).apply();if(console!=null){console.pad.reset();console.inputListener=null;console.externalGlDisplay=false;Bitmap old=console.consoleFrame;console.consoleFrame=null;if(old!=null&&!old.isRecycled())old.recycle();if(hadSession&&console.page.startsWith("small-console-"))console.go("small-console");refreshSmallConsole();}}
    public boolean smallConsoleRunning(){return consoleSession!=null;}
    public boolean isSmallConsoleGame(){return console!=null&&console.page.equals("small-console-game")&&consoleSession!=null;}
    private boolean consoleHardwareKey(int key,boolean down){if(!isSmallConsoleGame())return false;int id=ConsolePadMapping.padIdForKey(key);if(id<0)return false;if(id==15){if(down)openSmallConsoleMenu();return true;}String control=ConsolePadMapping.controlForPad(id);if(control==null)return false;console.pad.physical(key,down);String owner="hardware:"+key;if(down)heldConsoleHardware.put(key,control);else heldConsoleHardware.remove(key);consoleSession.press(owner,control,down);return true;}
    public void consoleSetMuted(boolean muted){if(consoleSession!=null)consoleSession.setMuted(muted);}
    public void cycleSmallConsoleFilter(){java.util.ArrayList<String> choices=new java.util.ArrayList<>(ConsoleFrameProcessor.FILTERS);choices.addAll(ConsoleFrameProcessor.COMPOSITE_PRESETS);String current=ConsoleFrameProcessor.normalize(prefs.getString("smallConsoleFilter","nearest"));int index=Math.max(0,choices.indexOf(current));String next=choices.get((index+1)%choices.size());prefs.edit().putString("smallConsoleFilter",next).apply();if(consoleSession!=null)consoleSession.setVideoFilter(next,prefs.getBoolean("smallConsoleHighQuality",false));if(console!=null)console.invalidate();}
    public void applySmallConsoleFilter(String filter){String normalized=ConsoleFrameProcessor.normalize(filter);prefs.edit().putString("smallConsoleFilter",normalized).apply();if(consoleSession!=null)consoleSession.setVideoFilter(normalized,prefs.getBoolean("smallConsoleHighQuality",false));if(consoleGlView!=null)consoleGlView.configure(normalized,prefs.getString("smallConsoleAspect","16:9"),prefs.getBoolean("smallConsoleHighQuality",false));if(console!=null){if(prefs.getBoolean("consoleMenuOpen",false))console.go("small-console-game-menu");else console.invalidate();}}
    public String smallConsoleFilterLabel(){return ConsoleFrameProcessor.label(prefs.getString("smallConsoleFilter","nearest"));}
    public void toggleSmallConsoleHighQuality(){boolean value=!prefs.getBoolean("smallConsoleHighQuality",false);prefs.edit().putBoolean("smallConsoleHighQuality",value).apply();if(consoleSession!=null)consoleSession.setVideoFilter(prefs.getString("smallConsoleFilter","nearest"),value);if(consoleGlView!=null)consoleGlView.configure(prefs.getString("smallConsoleFilter","nearest"),prefs.getString("smallConsoleAspect","16:9"),value);if(console!=null)console.invalidate();}
    public String smallConsoleHighQualityLabel(){return prefs.getBoolean("smallConsoleHighQuality",false)?"开启":"关闭";}
    public String smallConsoleOptionLabel(String system,String key){
for(ConsoleCoreOptions.Option option:ConsoleCoreOptions.forSystem(system))if(option.key.equals(key)){String saved=prefs.getString("console.option."+system+"."+key,option.values[0]);for(int i=0;i<option.values.length;i++)if(option.values[i].equals(saved))return option.labels[i];return option.labels[0];}return "默认";}
    public void cycleSmallConsoleOption(String system,String key){for(ConsoleCoreOptions.Option option:ConsoleCoreOptions.forSystem(system))if(option.key.equals(key)){String saved=prefs.getString("console.option."+system+"."+key,option.values[0]);int i=0;for(int n=0;n<option.values.length;n++)if(option.values[n].equals(saved))i=n;String next=option.values[(i+1)%option.values.length];prefs.edit().putString("console.option."+system+"."+key,next).apply();if(consoleSession!=null&&console.consoleSystem.equals(system))consoleSession.setOption(key,next);console.invalidate();return;}}
    public String smallConsoleBindingLabel(String system,String id){ConsolePadMapping mapping=consoleInputMapping;if(mapping==null||!console.consoleSystem.equals(system)){mapping=new ConsolePadMapping(system);for(String control:ConsolePadMapping.CONTROL_IDS){String key="console.map."+system+"."+control;if(prefs.contains(key))mapping.setMask(control,prefs.getInt(key,mapping.get(control)));}}return mapping.describe(id);}
    public void cycleSmallConsoleBinding(String system,String id){ConsolePadMapping mapping=consoleInputMapping;if(mapping==null||!console.consoleSystem.equals(system)){mapping=new ConsolePadMapping(system);for(String control:ConsolePadMapping.CONTROL_IDS){String key="console.map."+system+"."+control;if(prefs.contains(key))mapping.setMask(control,prefs.getInt(key,mapping.get(control)));}}mapping.cycle(id);prefs.edit().putInt("console.map."+system+"."+id,mapping.get(id)).apply();if(consoleInputMapping!=null&&console.consoleSystem.equals(system)&&consoleSession!=null){consoleSession.resetInput();}console.invalidate();}
    boolean consoleDiskInserted(){return consoleSession!=null&&consoleSession.diskInserted();}
    int consoleDiskSide(){return consoleSession==null?-1:consoleSession.diskSide();}
    String consoleDiskStatus(){return consoleSession==null?"游戏未运行":("磁盘"+(consoleDiskInserted()?"已插入":"已弹出")+" · " + (consoleDiskSide()<0?"侧未知":"第 "+(consoleDiskSide()+1)+" 面"));}
    void refreshConsoleDisk(){if(console!=null)console.invalidate();}
    void consoleDisk(int action,int side){if(consoleSession!=null)consoleSession.disk(action,side);}
    public boolean consoleHasBios(String name){try{return smallConsoleHub().hasBios(name);}catch(Exception ignored){return false;}}
    public void consoleState(boolean save,int slot){if(consoleSession!=null)consoleSession.saveState(slot,save);}
    private static final class FolderImportResult {int imported;int visited;int unreadableDirectories;boolean truncated;}
    private FolderImportResult importConsoleFolder(File selected,ConsoleHub hub)throws IOException {
        File root=selected.getCanonicalFile();if(!root.isDirectory()||!root.canRead())throw new IOException("无法读取所选文件夹");
        String rootPath=root.getPath();String childPrefix=rootPath.endsWith(File.separator)?rootPath:rootPath+File.separator;
        java.util.ArrayDeque<File> pending=new java.util.ArrayDeque<>();pending.add(root);FolderImportResult result=new FolderImportResult();
        while(!pending.isEmpty()&&result.visited<10000&&result.imported<2000){File dir=pending.removeFirst();File[] children=dir.listFiles();if(children==null){result.unreadableDirectories++;continue;}java.util.Arrays.sort(children,(a,b)->a.getName().compareToIgnoreCase(b.getName()));for(File child:children){if(++result.visited>10000){result.truncated=true;break;}File canonical;try{canonical=child.getCanonicalFile();}catch(IOException ignored){continue;}String path=canonical.getPath();if(!canonical.equals(root)&&!path.startsWith(childPrefix))continue;if(child.isDirectory()&&!java.nio.file.Files.isSymbolicLink(child.toPath())){pending.addLast(child);continue;}if(!child.isFile()||!child.canRead()||!ConsoleGameStore.isSupportedFileName(child.getName()))continue;try(java.io.InputStream in=new java.io.FileInputStream(child)){hub.store.importPackage(in,child.getName());result.imported++;}catch(Exception error){android.util.Log.w("AnsuiConsole","Skipping unrecognized ROM file "+child.getName(),error);}}}
        if(!pending.isEmpty()||result.visited>=10000||result.imported>=2000)result.truncated=true;if(result.imported==0)throw new IOException("所选文件夹中没有可识别的 ROM（或 ZIP 内不是单个支持的 ROM）");return result;
    }
    public void onInternalFileChosen(String purpose,Uri uri,boolean directory){
        if(internalPickerMode){onInternalFilesChosen(purpose,java.util.Collections.singletonList(uri),directory);return;}
        if("console-rom".equals(purpose)||"console-bios".equals(purpose)||"console-folder".equals(purpose)){
            final String name=displayName(uri);new Thread(()->{try{ConsoleHub hub=smallConsoleHub();if("console-rom".equals(purpose)){ConsoleGameStore.Entry entry=hub.importRom(getContentResolver(),uri,name);runOnUiThread(()->{if(console!=null){console.go("small-console");refreshSmallConsole();console.message("导入完成",entry.title+"（"+entry.system+"）已存入本机游戏库。");}});}else if("console-folder".equals(purpose)){if(!"file".equals(uri.getScheme())||!directory)throw new IOException("请选择本机可访问的文件夹");FolderImportResult scan=importConsoleFolder(new File(uri.getPath()),hub);runOnUiThread(()->{if(console!=null){console.go("small-console");refreshSmallConsole();String detail="共导入 "+scan.imported+" 个游戏，扫描 "+scan.visited+" 个条目。"+(scan.unreadableDirectories>0?" 有 "+scan.unreadableDirectories+" 个目录无法读取。":"")+(scan.truncated?" 扫描达到上限，请分批选择子文件夹。":"");console.message("文件夹导入完成",detail);}});}else{File bios=hub.importBios(getContentResolver(),uri,name);runOnUiThread(()->{if(console!=null){console.go("small-console-bios");console.message("BIOS 已导入",bios.getName()+" 已保存到本机 BIOS 目录。");}});}}catch(Exception error){runOnUiThread(()->{if(console!=null)console.message("导入失败",error.getMessage());});}},"ansui-console-import").start();return;
        }
        if("browser-folder".equals(purpose)&&browserHost!=null){
            restoreBrowserAfterFolderPicker();
            try{
                if(uri==null||!directory||!"file".equals(uri.getScheme())||uri.getPath()==null
                        ||!browserHost.acceptLocalFolder(new File(uri.getPath())))
                    throw new IOException("请选择一个可访问的文件夹。");
            }catch(Exception error){
                // SwitchView dialogs are not drawn in browser-only overlay mode.
                Toast.makeText(this,"无法读取 SWF 文件夹："+error.getMessage(),Toast.LENGTH_LONG).show();
            }
            return;
        }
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
    public void onInternalFileCancelled(){pendingExportPhoto=null;if(browserFolderPickerActive)restoreBrowserAfterFolderPicker();if(internalPickerMode){setResult(RESULT_CANCELED);finish();}}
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
    @Override public void onBackPressed(){if(browserVisible()){if(browserHost.onBackPressed())return;}if(editor!=null)closeEditor();else if(console!=null&&console.page.equals("small-console-game"))openSmallConsoleMenu();else if(console!=null&&console.page.equals("small-console-game-menu"))resumeSmallConsoleGame();else console.back();}
    @Override public boolean onKeyDown(int key,KeyEvent e){
        if(editor!=null){
            if(key==KeyEvent.KEYCODE_BUTTON_B||key==KeyEvent.KEYCODE_ESCAPE){closeEditor();return true;}
            if(key==KeyEvent.KEYCODE_BUTTON_A||key==KeyEvent.KEYCODE_ENTER){View focused=getCurrentFocus();if(focused instanceof Button)focused.performClick();else if(editorOk!=null)editorOk.performClick();return true;}
            if(key==KeyEvent.KEYCODE_SYSRQ){console.screenshot();return true;}
            return super.onKeyDown(key,e);
        }
        if(this instanceof org.yuzu.yuzu_emu.activities.EmulationActivity&&getIntent().getBooleanExtra("ansuiEmulationActive",false))return super.onKeyDown(key,e);
        if(browserVisible()){
            if(key==KeyEvent.KEYCODE_BUTTON_MODE||key==KeyEvent.KEYCODE_HOME){browserHost.showBrowserMenu();return true;}
            if(key==KeyEvent.KEYCODE_BACK||key==KeyEvent.KEYCODE_ESCAPE){if(browserHost.onBackPressed())return true;}
            if(isBrowserHardwareKey(key)&&browserHost.dispatchKey(e))return true;
        }
        if(console!=null&&console.menuKey(key))return true;
        if(consoleHardwareKey(key,true))return true;
        console.pad.physical(key,true);if(console.page.equals("files")&&console.mediaBrowser.key(key))return true;if(console.key(key,e))return true;return super.onKeyDown(key,e);
    }
    @Override public boolean onGenericMotionEvent(android.view.MotionEvent e){if(editor!=null&&(e.getSource()&InputDevice.SOURCE_JOYSTICK)!=0)return true;if(isSmallConsoleGame()&&(e.getSource()&InputDevice.SOURCE_JOYSTICK)!=0){consoleSession.axis("pad:"+e.getDeviceId(),e.getAxisValue(android.view.MotionEvent.AXIS_X),e.getAxisValue(android.view.MotionEvent.AXIS_Y));return true;}if(console.motion(e))return true;return super.onGenericMotionEvent(e);}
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
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);
        if(request==BROWSER_OPEN_REQUEST){java.util.function.Consumer<Uri[]> callback=browserOpenResult;browserOpenResult=null;if(result!=RESULT_OK||data==null){if(callback!=null)callback.accept(null);return;}ArrayList<Uri> picked=new ArrayList<>();if(data.getClipData()!=null){for(int i=0;i<data.getClipData().getItemCount();i++){Uri uri=data.getClipData().getItemAt(i).getUri();if(uri!=null)picked.add(uri);}}else if(data.getData()!=null)picked.add(data.getData());for(Uri uri:picked)persistReadGrant(this,uri);if(callback!=null)callback.accept(picked.toArray(new Uri[0]));return;}
        if(request==BROWSER_TREE_REQUEST){java.util.function.Consumer<Uri> callback=browserTreeResult;browserTreeResult=null;Uri uri=result==RESULT_OK&&data!=null?data.getData():null;if(uri!=null)persistReadGrant(this,uri);if(callback!=null)callback.accept(uri);return;}
        if(request==BROWSER_SAVE_REQUEST){java.util.function.Consumer<Uri> callback=browserSaveResult;browserSaveResult=null;Uri uri=result==RESULT_OK&&data!=null?data.getData():null;byte[] bytes=browserSaveBytes;browserSaveBytes=null;if(uri!=null&&bytes!=null)try(OutputStream out=getContentResolver().openOutputStream(uri,"wt")){if(out==null)throw new IOException("无法打开所选位置");out.write(bytes);}catch(Exception error){if(console!=null)console.message("保存下载失败",error.getMessage());uri=null;}if(callback!=null)callback.accept(uri);return;}
        if(result!=RESULT_OK||data==null||data.getData()==null)return;
        try {if(request==21){BitmapFactory.Options op=new BitmapFactory.Options();op.inJustDecodeBounds=true;try(InputStream in=getContentResolver().openInputStream(data.getData())){BitmapFactory.decodeStream(in,null,op);}if(op.outWidth<=0||op.outHeight<=0)throw new IOException("不能读取图片");op.inSampleSize=Math.max(1,Math.max(op.outWidth,op.outHeight)/1024);op.inJustDecodeBounds=false;Bitmap b;try(InputStream in=getContentResolver().openInputStream(data.getData())){b=BitmapFactory.decodeStream(in,null,op);}if(b==null)throw new IOException("不能解码图片");File file=new File(getFilesDir(),"cover-"+console.pendingCover+".png");try(FileOutputStream out=new FileOutputStream(file)){b.compress(Bitmap.CompressFormat.PNG,100,out);}console.loadCovers();console.invalidate();}
        else if(request==22&&console.currentPhoto!=null){try(InputStream in=new FileInputStream(console.currentPhoto);OutputStream out=getContentResolver().openOutputStream(data.getData())){if(out==null)throw new IOException("不能写入目标");byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);}console.message("已导出","截图已保存到你选择的位置。");}}catch(Exception e){console.message("操作失败",e.getMessage());}
    }
}
