package com.ansui.launcher;

import android.Manifest;
import android.app.Activity;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.Settings;
import android.view.MotionEvent;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Native MediaStore browser and square image cropper. Draw/touch coordinates use
 * SwitchView's logical 1280 x 720 inner-screen coordinate system.
 */
public final class MediaBrowser {
    private static final int PAGE_SIZE = 8;
    private static final long MAX_BYTES = 200L * 1024L * 1024L;
    private static final int THUMB_EDGE = 256;
    private static final int CROP_OUTPUT = 512;
    private static final int COLOR_BLUE = 0xff3c51cb;
    private static final int COLOR_CYAN = 0xff26bdc4;

    private static final String[] IMAGE_COLUMNS = {
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.MIME_TYPE,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT
    };
    private static final String[] VIDEO_COLUMNS = {
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.MIME_TYPE,
            MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.DURATION
    };

    private static final class MediaItem {
        Uri uri;
        String name;
        String mime;
        String album;
        boolean video;
        long size;
        long date;
        int width;
        int height;
        long duration;
        Bitmap thumb;
        boolean thumbLoading;
    }

    private final SwitchView v;
    private final Activity host;
    private final ContentResolver resolver;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService workers = Executors.newFixedThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "media-browser");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicInteger queryGeneration = new AtomicInteger();
    private final List<MediaItem> items = new ArrayList<>();
    private final Set<String> albums = new LinkedHashSet<>();
    private final Map<String, Bitmap> cropCache = new HashMap<>();

    private String purpose = "avatar";
    private String returnPage = "home";
    private String filter = "all";
    private String albumFilter = null;
    private String status = "";
    private int pageIndex = 0;
    private int albumsPage = 0;
    private int cropItemIndex = -1;
    private MediaItem cropItem;
    private Bitmap cropBitmap;
    private float cropScale = 1f;
    private float cropMinScale = 1f;
    private float cropTx;
    private float cropTy;
    private float lastTouchX;
    private float lastTouchY;
    private boolean cropDragging;
    private boolean saving;
    private String filePurpose;
    private boolean fileDirectoriesOnly;
    private boolean fileMultiple;
    private String[] fileMimes = {"*/*"};
    private String fileCreateName;
    private String fileCreateExtension = "";
    private File fileOverwrite;
    private File fileLocation;
    private int fileGeneration;
    private static final float LIST_TOP=222, LIST_BOTTOM=567, ROW_HEIGHT=70;
    private static final float LIST_HEIGHT=LIST_BOTTOM-LIST_TOP;
    private float fileScrollOffset,fileTouchStartY,fileTouchLastY;
    private boolean fileTouchDragging;
    private String fileStatus = "";
    private final List<FileEntry> fileEntries = new ArrayList<>();
    private final List<FileEntry> fileRoots = new ArrayList<>();
    private final Set<File> selectedFiles = new LinkedHashSet<>();

    private static final class FileEntry {
        final String name;
        final boolean directory;
        final File file;
        FileEntry(String name, boolean directory, File file) {
            this.name=name; this.directory=directory; this.file=file;
        }
    }

    private File canonical(File file) {
        try { return file.getCanonicalFile(); } catch (Exception error) { return file.getAbsoluteFile(); }
    }

    private boolean inside(File file, File root) {
        String path=canonical(file).getPath(), base=canonical(root).getPath();
        return path.equals(base)||path.startsWith(base+File.separator);
    }

    private boolean allowedLocation(File file) {
        for(FileEntry root:fileRoots) if(inside(file,root.file)) return true;
        return false;
    }

    private void addFileRoot(String label,File directory) {
        if(directory==null)return;
        directory=canonical(directory);
        for(FileEntry entry:fileRoots)if(entry.file.equals(directory))return;
        fileRoots.add(new FileEntry(label,true,directory));
    }

    private void discoverFileRoots() {
        fileRoots.clear();
        addFileRoot("内部共享存储",Environment.getExternalStorageDirectory());
        if(Build.VERSION.SDK_INT>=30) {
            android.os.storage.StorageManager manager=(android.os.storage.StorageManager)host.getSystemService(Context.STORAGE_SERVICE);
            if(manager!=null)for(android.os.storage.StorageVolume volume:manager.getStorageVolumes())
                addFileRoot(volume.getDescription(host),volume.getDirectory());
        }
        File[] external=host.getExternalFilesDirs(null);
        if(external!=null)for(File appDirectory:external) {
            if(appDirectory==null)continue;
            File directory=appDirectory;
            for(int i=0;i<4&&directory!=null;i++)directory=directory.getParentFile();
            if(directory!=null&&directory.getParentFile()!=null&&"storage".equals(directory.getParentFile().getName()))
                addFileRoot("外部存储 · "+directory.getName(),directory);
        }
        addFileRoot("Ansui 应用文件",host.getFilesDir());
        addFileRoot("Ansui 外部文件",host.getExternalFilesDir(null));
    }

    private void navigateFiles(File directory) { navigateFiles(directory,true); }

    private void navigateFiles(File directory,boolean resetPage) {
        if(directory!=null&&!allowedLocation(directory)) {fileStatus="此位置不在可访问的存储范围内。";v.invalidate();return;}
        final int generation=++fileGeneration;
        final File location=directory==null?null:canonical(directory);
        fileLocation=location; fileOverwrite=null;
        v.navigation.stop();
        if(resetPage){fileScrollOffset=0;v.focus="fileUp";}
        fileStatus=location==null?"选择一个存储位置。":"正在读取文件夹…";
        fileEntries.clear(); v.invalidate();
        if(location==null){fileEntries.addAll(fileRoots);focusLoadedFiles(resetPage);return;}
        workers.execute(() -> {
            List<FileEntry> result=new ArrayList<>(); String message="";
            try {
                File[] children=location.listFiles();
                if(children==null) message="无法读取此文件夹；可返回存储位置，或点击下方授权。";
                else {
                    java.util.Arrays.sort(children,(a,b)->{int d=Boolean.compare(b.isDirectory(),a.isDirectory());return d!=0?d:a.getName().compareToIgnoreCase(b.getName());});
                    for(File child:children) if(!child.isHidden()&&child.canRead()&&allowedLocation(child)
                            &&(child.isDirectory()||(!fileDirectoriesOnly&&matchesFileType(child))))
                        result.add(new FileEntry(child.getName(),child.isDirectory(),canonical(child)));
                    if(result.isEmpty()) message=fileDirectoriesOnly?"此文件夹没有子文件夹，可直接选择当前文件夹。":"此文件夹没有符合类型的文件。";
                }
            } catch(Exception error) { message="读取失败："+safeMessage(error); }
            final String finalMessage=message;
            main.post(()->{
                if(generation!=fileGeneration||!v.page.equals("files"))return;
                fileEntries.clear();fileEntries.addAll(result);fileStatus=finalMessage;
                focusLoadedFiles(resetPage);
                v.invalidate();
            });
        });
    }

    private boolean matchesFileType(File file) {
        String name=file.getName().toLowerCase(java.util.Locale.ROOT);
        // Eden keys and encrypted game images often have no registered Android MIME.
        if("eden-keys".equals(filePurpose))return name.endsWith(".keys");
        if("eden-firmware".equals(filePurpose))return name.endsWith(".zip");
        if("eden-games".equals(filePurpose))return name.endsWith(".nsp")||name.endsWith(".xci")||name.endsWith(".nca")||name.endsWith(".nro")||name.endsWith(".nsz")||name.endsWith(".xcz");
        if("console-rom".equals(filePurpose))return ConsoleGameStore.isSupportedFileName(name);
        if("console-bios".equals(filePurpose))return name.endsWith(".rom")||name.endsWith(".bin")||name.endsWith(".pce")||name.endsWith(".zip");
        String extension=android.webkit.MimeTypeMap.getFileExtensionFromUrl(Uri.fromFile(file).toString());
        String mime=android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension.toLowerCase(java.util.Locale.ROOT));
        if(mime==null) {
            if(name.endsWith(".zip"))mime="application/zip";
            else if(name.endsWith(".bin")||name.endsWith(".keys")||name.endsWith(".nsp")||name.endsWith(".xci")||name.endsWith(".nca")||name.endsWith(".nro")||name.endsWith(".nso"))mime="application/octet-stream";
        }
        for(String requested:fileMimes) {
            if(requested==null)continue;
            requested=requested.toLowerCase(java.util.Locale.ROOT);
            if(requested.equals("*/*"))return true;
            if(requested.startsWith(".")&&name.endsWith(requested))return true;
            if(mime!=null&&(requested.equals(mime)||(requested.endsWith("/*")&&mime.startsWith(requested.substring(0,requested.length()-1)))))return true;
        }
        return false;
    }

    private boolean hasFileAccess() {
        if(Build.VERSION.SDK_INT>=30)return Environment.isExternalStorageManager();
        return Build.VERSION.SDK_INT<23||host.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE)==PackageManager.PERMISSION_GRANTED;
    }

    private void requestFileAccess() {
        if(Build.VERSION.SDK_INT<30){host.requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE,Manifest.permission.WRITE_EXTERNAL_STORAGE},71);return;}
        try {
            Uri uri=Uri.parse("package:"+host.getPackageName());
            host.startActivity(new android.content.Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,uri));
        } catch(Exception error) {
            try {host.startActivity(new android.content.Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));}
            catch(Exception unavailable){fileStatus="无法打开文件访问授权，请在系统设置中允许 Ansui 访问所有文件。";v.invalidate();}
        }
    }

    private void openFileEntry(FileEntry entry) {
        if(entry.directory) { navigateFiles(entry.file); return; }
        if(fileDirectoriesOnly)return;
        if(fileCreateName!=null){fileCreateName=entry.name;saveFileTarget();return;}
        if(fileMultiple) {
            if(!selectedFiles.remove(entry.file))selectedFiles.add(entry.file);
            fileStatus="已选择 "+selectedFiles.size()+" 个文件，可跨文件夹继续选择。";v.invalidate();return;
        }
        completeFiles(Collections.singletonList(Uri.fromFile(entry.file)),false);
    }

    private void completeFiles(List<Uri> uris,boolean directory) {
        if(uris.isEmpty())return;
        String requestedPurpose=filePurpose;
        fileGeneration++;filePurpose=null;fileLocation=null;fileOverwrite=null;
        fileEntries.clear();selectedFiles.clear();v.go(returnPage);
        ((MainActivity)host).onInternalFilesChosen(requestedPurpose,uris,directory);
    }

    private void confirmCurrentFolder() {
        if(fileLocation==null||!fileLocation.isDirectory()||!fileLocation.canRead()){
            fileStatus="请先打开一个可读取的文件夹。";v.invalidate();return;
        }
        completeFiles(Collections.singletonList(Uri.fromFile(fileLocation)),true);
    }

    private void confirmMultipleFiles() {
        List<Uri> result=new ArrayList<>();
        for(File file:selectedFiles)if(file.isFile()&&file.canRead())result.add(Uri.fromFile(file));
        if(result.size()!=selectedFiles.size()){fileStatus="部分已选文件已不可读取，请重新选择。";v.invalidate();return;}
        if(result.isEmpty()){fileStatus="请先选择至少一个文件。";v.invalidate();return;}
        completeFiles(result,false);
    }

    private void editSaveName() {
        ((MainActivity)host).input("保存文件名",fileCreateName,240,value->{
            fileCreateName=value;fileOverwrite=null;fileStatus="文件名："+value;v.invalidate();
        });
    }

    private void saveFileTarget() {
        if(fileLocation==null||!fileLocation.isDirectory()||!fileLocation.canWrite()){
            fileStatus="请先打开一个可写入的文件夹。";v.invalidate();return;
        }
        String name=fileCreateName==null?"":fileCreateName.trim();
        if(name.isEmpty()||name.equals(".")||name.equals("..")||name.indexOf('/')>=0||name.indexOf('\\')>=0||name.chars().anyMatch(c->Character.isISOControl(c))) {
            fileStatus="请输入有效文件名，不能包含路径分隔符或控制字符。";v.invalidate();return;
        }
        if(!fileCreateExtension.isEmpty()&&!name.toLowerCase(java.util.Locale.ROOT).endsWith(fileCreateExtension.toLowerCase(java.util.Locale.ROOT)))name+=fileCreateExtension;
        if(name.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>255){fileStatus="文件名过长，请缩短后重试。";v.invalidate();return;}
        fileCreateName=name;
        File target=canonical(new File(fileLocation,name));
        if(!fileLocation.equals(target.getParentFile())||!allowedLocation(target)) {fileStatus="保存位置无效。";v.invalidate();return;}
        if(target.isDirectory()){fileStatus="同名文件夹已存在，请修改文件名。";v.invalidate();return;}
        if(target.exists()) {
            if(!target.canWrite()){fileStatus="同名文件无法写入，请修改文件名。";v.invalidate();return;}
            fileOverwrite=target;v.focus="fileOverwriteCancel";v.invalidate();return;
        }
        completeFiles(Collections.singletonList(Uri.fromFile(target)),false);
    }

    private void cancelFiles() {
        fileGeneration++;filePurpose=null;fileLocation=null;fileOverwrite=null;
        fileEntries.clear();selectedFiles.clear();
        ((MainActivity)host).onInternalFileCancelled();
        if(!((MainActivity)host).internalPickerMode)v.go(returnPage);
    }

    private void upFiles() {
        if(fileLocation==null){cancelFiles();return;}
        for(FileEntry root:fileRoots)if(fileLocation.equals(root.file)){navigateFiles(null);return;}
        File parent=fileLocation.getParentFile();
        navigateFiles(parent!=null&&allowedLocation(parent)?parent:null);
    }

    public void openFiles(String requestedPurpose, boolean directoriesOnly) { openFiles(requestedPurpose,directoriesOnly,null); }

    public void openFiles(String requestedPurpose, boolean directoriesOnly, String initialPath) {
        openFiles(requestedPurpose,directoriesOnly,initialPath,false,new String[]{"*/*"},null);
    }

    /** Shared contract for single, directory, multiple and create/export pickers. */
    public void openFiles(String requestedPurpose,boolean directoriesOnly,String initialPath,boolean multiple,String[] mimes,String createName) {
        if(saving)return;
        filePurpose=requestedPurpose;fileDirectoriesOnly=directoriesOnly;
        fileCreateName=createName==null||createName.trim().isEmpty()?null:createName.trim();
        fileMultiple=multiple&&!directoriesOnly&&fileCreateName==null;
        fileMimes=mimes==null||mimes.length==0?new String[]{"*/*"}:mimes.clone();
        fileCreateExtension="";
        if(fileCreateName!=null){
            int dot=fileCreateName.lastIndexOf('.');
            if(dot>0&&dot<fileCreateName.length()-1)fileCreateExtension=fileCreateName.substring(dot);
            else for(String mime:fileMimes){
                if(mime==null||mime.contains("*"))continue;
                String extension=android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime);
                if(extension!=null&&!extension.isEmpty()){fileCreateExtension="."+extension;fileCreateName+=fileCreateExtension;break;}
            }
        }
        selectedFiles.clear();fileOverwrite=null;fileScrollOffset=0;
        if(!v.page.equals("files"))returnPage=v.page;
        discoverFileRoots();
        File initial=null;
        if(initialPath!=null&&!initialPath.isEmpty()) {
            Uri uri=Uri.parse(initialPath);
            if(uri.getScheme()==null||"file".equals(uri.getScheme())) {
                String path=uri.getPath();if(path!=null)initial=canonical(new File(path));
                if(initial!=null&&initial.isFile())initial=initial.getParentFile();
                if(initial!=null&&(!initial.isDirectory()||!allowedLocation(initial)))initial=null;
            }
        }
        v.go("files");navigateFiles(initial);
    }

    private String fitFileText(String text,float width,float size) {
        android.text.TextPaint paint=new android.text.TextPaint();paint.setTextSize(size);
        return android.text.TextUtils.ellipsize(text,paint,width,android.text.TextUtils.TruncateAt.END).toString();
    }

    private float maxFileScroll() {
        return Math.max(0, fileEntries.size()*ROW_HEIGHT-LIST_HEIGHT);
    }

    private int focusedEntry() {
        return v.focus.startsWith("fileEntry") ? Integer.parseInt(v.focus.substring(9)) : -1;
    }

    private void focusLoadedFiles(boolean resetPage) {
        fileScrollOffset=Math.min(fileScrollOffset,maxFileScroll());
        if (fileEntries.isEmpty()) {
            v.focus=fileDirectoriesOnly ? "fileChooseFolder" : "fileUp";
        } else if (resetPage || focusedEntry()>=fileEntries.size()) {
            focusEntry(0);
        }
    }

    private void focusEntry(int index) {
        v.focus="fileEntry"+index;
        float top=index*ROW_HEIGHT;
        fileScrollOffset=Math.max(top+ROW_HEIGHT-LIST_HEIGHT,Math.min(top,fileScrollOffset));
    }

    // Only the visible rows have hit rectangles. Walk the directory itself before redrawing.
    boolean moveFiles(int dx,int dy) {
        if (fileOverwrite!=null || fileEntries.isEmpty()) return false;
        int index=focusedEntry();
        if (index>=0) {
            if (dx!=0 || (index==0 && dy<0)) {
                v.focus=dx<0 ? "fileUp" : fileDirectoriesOnly ? "fileChooseFolder" :
                    fileMultiple ? "fileChooseMultiple" : fileCreateName!=null ? "fileSave" : "fileUp";
            } else if (index+dy<fileEntries.size()) {
                focusEntry(index+dy);
            } else if (!hasFileAccess()) v.focus="fileGrant";
        } else if (v.focus.equals("fileGrant")) {
            if (dy<0) focusEntry(fileEntries.size()-1);
        } else if (dy>0) {
            focusEntry((int)Math.ceil(fileScrollOffset/ROW_HEIGHT));
        } else return false;
        v.invalidate();
        return true;
    }

    boolean confirmFileEntry() {
        int index=focusedEntry();
        if (index<0 || fileOverwrite!=null) return false;
        if (index<fileEntries.size()) {
            v.sounds.play("confirm");
            openFileEntry(fileEntries.get(index));
        }
        return true;
    }

    boolean filesTouch(float x,float y,int action) {
        if (!v.page.equals("files") || fileOverwrite!=null) return false;
        if (action==MotionEvent.ACTION_DOWN) {
            fileTouchStartY=fileTouchLastY=y;
            fileTouchDragging=false;
        } else if (action==MotionEvent.ACTION_MOVE) {
            if (fileTouchStartY>=LIST_TOP && fileTouchStartY<=LIST_BOTTOM && Math.abs(y-fileTouchStartY)>8)
                fileTouchDragging=true;
            if (fileTouchDragging) {
                fileScrollOffset=Math.max(0,Math.min(maxFileScroll(),fileScrollOffset+fileTouchLastY-y));
                fileTouchLastY=y;
                if (!fileEntries.isEmpty()) v.focus="fileEntry"+(int)Math.ceil(fileScrollOffset/ROW_HEIGHT);
                v.invalidate();
            }
        } else if (action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_CANCEL) {
            boolean dragged=fileTouchDragging;
            fileTouchDragging=false;
            return dragged;
        }
        return fileTouchDragging;
    }

    public void drawFiles() {
        v.header(fileCreateName!=null?"保存文件":fileDirectoriesOnly?"选择文件夹":fileMultiple?"选择多个文件":"内置文件管理器");v.footer(true);
        if(fileOverwrite!=null) {
            final File target=fileOverwrite;
            v.text("同名文件已存在",640,255,32,v.ink(),true);
            v.text(fitFileText(target.getName(),1100,25),640,317,25,v.ink(),true);
            v.text("继续保存将覆盖此文件的内容。",640,373,23,v.ink(),true);
            v.button("fileOverwriteCancel","返回修改",330,440,270,60,()->{fileOverwrite=null;v.focus="fileSaveName";v.invalidate();});
            v.button("fileOverwriteConfirm","确认覆盖",680,440,270,60,()->{
                if(!target.isFile()||!target.canWrite()||!allowedLocation(target)){fileOverwrite=null;fileStatus="保存目标已变化，请重新选择。";v.invalidate();return;}
                completeFiles(Collections.singletonList(Uri.fromFile(target)),false);
            });
            return;
        }
        v.button("fileUp",fileLocation==null?"取消":"返回上级",55,102,175,48,this::upFiles);
        v.button("fileRoots","存储位置",245,102,160,48,()->navigateFiles(null));
        v.button("fileCancel","取消",1045,102,170,48,this::cancelFiles);
        if(fileCreateName!=null) {
            v.button("fileSaveName",fitFileText(fileCreateName,310,27),420,102,335,48,this::editSaveName);
            v.button("fileSave","保存到此处",775,102,250,48,this::saveFileTarget);
        } else if(fileDirectoriesOnly)v.button("fileChooseFolder","选择此文件夹",775,102,250,48,this::confirmCurrentFolder);
        else if(fileMultiple)v.button("fileChooseMultiple","确定（"+selectedFiles.size()+"）",775,102,250,48,this::confirmMultipleFiles);
        v.text(fileLocation==null?"设备存储位置":fitFileText(fileLocation.getAbsolutePath(),1150,19),65,180,19,v.ink(),false);
        if(!fileStatus.isEmpty())v.text(fitFileText(fileStatus,1150,18),640,211,18,v.ink(),true);
        final float listTop=LIST_TOP,listBottom=LIST_BOTTOM,listHeight=LIST_HEIGHT;
        final float maxScroll=maxFileScroll();
        fileScrollOffset=Math.max(0,Math.min(fileScrollOffset,maxScroll));
        v.c.save();v.c.clipRect(55,listTop,1225,listBottom);v.hitClip=new android.graphics.RectF(55,listTop,1225,listBottom);
        int first=(int)(fileScrollOffset/ROW_HEIGHT);float rowOffset=-(fileScrollOffset-first*ROW_HEIGHT);
        int visibleRows=(int)Math.ceil(listHeight/ROW_HEIGHT)+1;
        for(int i=0;i<visibleRows;i++){
            int index=first+i;if(index>=fileEntries.size())break;FileEntry entry=fileEntries.get(index);
            float rowY=listTop+rowOffset+i*ROW_HEIGHT;
            String label=(entry.directory?"[目录]  ":selectedFiles.contains(entry.file)?"[已选]  ":"[文件]  ")+fitFileText(entry.name,880,26);
            String action=entry.directory?"打开":fileCreateName!=null?"使用名称":fileMultiple?(selectedFiles.contains(entry.file)?"取消选择":"选择"):"选择";
            v.row("fileEntry"+index,label,action,65,rowY,1140,()->openFileEntry(entry));
        }
        v.hitClip=null;v.c.restore();
        if(maxScroll>0){float trackTop=listTop,trackHeight=listHeight;float thumbHeight=Math.max(38,trackHeight*trackHeight/(fileEntries.size()*ROW_HEIGHT));float thumbY=trackTop+(trackHeight-thumbHeight)*(fileScrollOffset/maxScroll);v.fill(1210,trackTop,1218,trackTop+trackHeight,0x33777777);v.fill(1208,thumbY,1220,thumbY+thumbHeight,0xff6a9dd1);}
        if(!hasFileAccess())v.button("fileGrant","授权访问设备文件",55,588,275,42,this::requestFileAccess);
    }

    public MediaBrowser(SwitchView view) {
        if (view == null) throw new IllegalArgumentException("SwitchView must not be null");
        v = view;
        host = view.host;
        resolver = host.getContentResolver();
    }

    /** Opens the native media browser for avatar, home, lock, or cover:N. */
    public void open(String requestedPurpose) {
        if (requestedPurpose == null) requestedPurpose = "avatar";
        requestedPurpose = requestedPurpose.trim();
        String requestedFilter = "all";
        if (requestedPurpose.equals("home:image") || requestedPurpose.equals("home:video")) {
            requestedFilter = requestedPurpose.endsWith(":video") ? "videos" : "images";
            requestedPurpose = "home";
        } else if (requestedPurpose.equals("lock:image") || requestedPurpose.equals("lock:video")) {
            requestedFilter = requestedPurpose.endsWith(":video") ? "videos" : "images";
            requestedPurpose = "lock";
        }
        if (!(requestedPurpose.equals("avatar") || requestedPurpose.equals("home")
                || requestedPurpose.equals("lock") || requestedPurpose.matches("cover:[0-9]+"))) {
            status = "未知的媒体用途";
            requestedPurpose = "avatar";
        }
        if (saving) return;
        purpose = requestedPurpose;
        returnPage = v.page;
        filter = requestedFilter;
        albumFilter = null;
        pageIndex = 0;
        status = "";
        cropItem = null;
        cropBitmap = null;
        v.go("media");
        if (!hasPermission()) {
            status = "需要允许访问照片和视频，才能从媒体库选择内容。";
            host.requestPermissions(mediaPermissions(), 71);
        } else {
            refresh();
        }
    }

    /** Refreshes the MediaStore index without blocking the UI thread. */
    public void refresh() {
        if (v.page.equals("files")) { if(fileOverwrite==null)navigateFiles(fileLocation,false);else v.invalidate();return; }
        if (!hasPermission()) {
            items.clear();
            albums.clear();
            status = "请点“授权媒体访问”，允许读取照片和视频。";
            v.invalidate();
            return;
        }
        final int generation = queryGeneration.incrementAndGet();
        final String requestedFilter = filter;
        status = "正在读取媒体库…";
        items.clear();
        albums.clear();
        pageIndex = 0;
        v.invalidate();
        workers.execute(() -> {
            List<MediaItem> found = new ArrayList<>();
            Set<String> foundAlbums = new LinkedHashSet<>();
            String error = null;
            try {
                if (!requestedFilter.equals("videos") && canReadImages()) queryImages(found, foundAlbums);
                if (!requestedFilter.equals("images") && canReadVideos()) queryVideos(found, foundAlbums);
                Collections.sort(found, (a, b) -> Long.compare(b.date, a.date));
            } catch (SecurityException e) {
                error = "媒体访问未获授权，请重新允许访问照片和视频。";
            } catch (Exception e) {
                error = "读取媒体库失败：" + safeMessage(e);
            }
            final String resultError = error;
            main.post(() -> {
                if (generation != queryGeneration.get()) return;
                items.clear();
                items.addAll(found);
                albums.clear();
                albums.addAll(foundAlbums);
                status = resultError == null ? (found.isEmpty() ? "没有找到媒体文件。" : "") : resultError;
                v.invalidate();
            });
        });
    }

    /** Draws the media grid or square crop screen inside SwitchView's Canvas. */
    public void draw() {
        if (v.c == null) return;
        if (v.page.equals("crop")) drawCrop();
        else drawBrowser();
        if (saving) {
            v.hits.clear();
            v.fill(0, 88, 1280, 647, 0xaa000000);
            v.text("正在保存，请稍候…", 640, 363, 30, Color.WHITE, true);
        }
    }

    private void drawBrowser() {
        v.header(purposeTitle());
        v.footer(true);

        drawTab("全部", "all", 72, 108, 150);
        drawTab("图片", "images", 232, 108, 150);
        drawTab("视频", "videos", 392, 108, 150);
        v.button("mediaAlbums", albumFilter == null ? "相册分组" : trim(albumFilter, 9),
                552, 108, 220, 52, () -> {
                    albumFilter = albumFilter == null ? "__albums__" : null;
                    pageIndex = 0;
                    if (albumFilter == null) refresh();
                    else v.invalidate();
                });
        v.button("mediaRefresh", "刷新", 1030, 108, 170, 52, this::refresh);
        if (!hasPermission()) {
            v.text(status, 640, 295, 25, v.ink(), true);
            v.text("只请求读取照片和视频权限，不需要“管理所有文件”权限。", 640, 345, 20, v.ink(), true);
            v.button("mediaPermission", "授权媒体访问", 440, 405, 400, 68, this::requestPermissionAgain);
            return;
        }

        if (albumFilter != null && albumFilter.equals("__albums__")) {
            drawAlbums();
            return;
        }
        if (status.length() > 0) v.library.label(status,790,141,226,18,v.ink(),false);
        if (items.isEmpty() && status.length() == 0) {
            v.text("没有找到媒体文件。", 640, 285, 28, v.ink(), true);
        }

        List<MediaItem> visible = filteredAlbumItems();
        int pages = Math.max(1, (visible.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        pageIndex = Math.min(pageIndex, pages - 1);
        int start = pageIndex * PAGE_SIZE;
        for (int i = 0; i < PAGE_SIZE; i++) {
            final int index = start + i;
            if (index >= visible.size()) break;
            final MediaItem item = visible.get(index);
            final float x = 72 + (i % 4) * 286;
            final float y = 180 + (i / 4) * 190;
            v.library.tile("mediaItem" + i, x, y, 270, 174, () -> select(item));
            if (item.thumb != null) {
                v.library.art(item.thumb, x + 7, y + 7, 256, 128, true);
            } else {
                v.fill(x + 4, y + 4, x + 262, y + 131, v.dark ? 0xff505050 : 0xffd8d8d8);
                v.text(item.thumbLoading ? "读取缩略图…" : (item.video ? "▶ 视频" : "图片"),
                        x + 133, y + 75, 22, v.dark ? Color.WHITE : 0xff666666, true);
                if (!item.thumbLoading) loadThumbnail(item);
            }
            String caption = item.album == null ? item.name : item.album + " · " + item.name;
            v.library.label(caption, x + 12, y + 161, 246, 18, v.ink(), false);
        }
        v.button("mediaPrev", "上一页", 355, 572, 220, 52,
                () -> { pageIndex = Math.max(0, pageIndex - 1); v.invalidate(); });
        v.text((pageIndex + 1) + " / " + pages + "   " + visible.size() + " 项",
                640, 607, 20, v.ink(), true);
        v.button("mediaNext", "下一页", 705, 572, 220, 52,
                () -> { pageIndex = Math.min(pages - 1, pageIndex + 1); v.invalidate(); });
        if (albumFilter != null) {
            v.button("mediaAllAlbums", "全部相册", 966, 572, 210, 52, () -> {
                albumFilter = null;
                pageIndex = 0;
                v.invalidate();
            });
        }
    }

    private void drawTab(String title, String value, float x, float y, float width) {
        boolean selected = filter.equals(value);
        v.fill(x, y, x + width, y + 52, selected ? 0xfff7ffff : (v.dark ? 0xff383838 : Color.WHITE));
        if (selected) v.stroke(x - 2, y - 2, x + width + 2, y + 54, COLOR_CYAN, 4);
        else v.stroke(x, y, x + width, y + 52, v.lineColor(), 1);
        v.text(title, x + width / 2, y + 34, 22, selected ? COLOR_BLUE : v.ink(), true);
        v.hit("mediaFilter" + value, x, y, width, 52, () -> {
            if (!filter.equals(value)) {
                filter = value;
                albumFilter = null;
                refresh();
            }
        });
    }

    private void drawAlbums() {
        if (albums.isEmpty()) {
            v.text(status.isEmpty() ? "没有相册分组。" : status, 640, 255, 25, v.ink(), true);
            return;
        }
        List<String> names = new ArrayList<>(albums);
        int pages = Math.max(1, (names.size() + 5) / 6);
        albumsPage = Math.min(albumsPage, pages - 1);
        for (int row = 0; row < 6; row++) {
            int index = albumsPage * 6 + row;
            if (index >= names.size()) break;
            final String album = names.get(index);
            float x = 72 + (row % 2) * 574, y = 185 + (row / 2) * 126;
            v.library.tile("mediaAlbum" + row, x, y, 552, 106, () -> {
                albumFilter = album; pageIndex = 0; v.invalidate();
            });
            v.library.label(album, x + 24, y + 62, 504, 24, v.ink(), true);
        }
        v.button("mediaAlbumPrev", "上一页", 250, 578, 220, 48,
                () -> { albumsPage = Math.max(0, albumsPage - 1); v.invalidate(); });
        v.text((albumsPage + 1) + " / " + pages, 640, 610, 22, v.ink(), true);
        v.button("mediaAlbumNext", "下一页", 810, 578, 220, 48,
                () -> { albumsPage = Math.min(pages - 1, albumsPage + 1); v.invalidate(); });
    }

    private void drawCrop() {
        v.header(purposeTitle() + " · 裁剪");
        v.footer(true);
        final float left = 416, top = 142, side = 448;
        v.fill(left - 2, top - 2, left + side + 2, top + side + 2, Color.BLACK);
        if (cropBitmap != null) {
            Canvas canvas = v.c;
            canvas.save();
            canvas.clipRect(left, top, left + side, top + side);
            float cx = left + side / 2f + cropTx;
            float cy = top + side / 2f + cropTy;
            float w = cropBitmap.getWidth() * cropScale;
            float h = cropBitmap.getHeight() * cropScale;
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            canvas.drawBitmap(cropBitmap, null,
                    new RectF(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f), paint);
            Paint shade = new Paint(Paint.ANTI_ALIAS_FLAG);
            shade.setColor(0x55000000);
            canvas.drawRect(left, top, left + side, top + 2, shade);
            canvas.drawRect(left, top + side - 2, left + side, top + side, shade);
            canvas.drawRect(left, top, left + 2, top + side, shade);
            canvas.drawRect(left + side - 2, top, left + side, top + side, shade);
            canvas.restore();
        } else {
            v.text(status.isEmpty() ? "正在准备图片…" : status, 640, 365, 24, v.ink(), true);
        }
        v.button("cropMinus", "−", 275, 332, 100, 66, () -> changeScale(.82f));
        v.button("cropPlus", "＋", 905, 332, 100, 66, () -> changeScale(1.22f));
        v.text("拖动调整位置，使用 + / − 缩放", 640, 620, 21, v.ink(), true);
        v.button("cropCancel", "取消", 190, 568, 180, 56, this::cancelCrop);
        v.button("cropSave", saving ? "正在保存…" : "使用此图片", 905, 568, 230, 56,
                () -> { if (!saving && cropBitmap != null) saveCrop(); });
    }

    private String purposeTitle() {
        if (purpose.equals("home")) return "选择主菜单背景";
        if (purpose.equals("lock")) return "选择锁屏背景";
        if (purpose.startsWith("cover:")) return "选择封面";
        return "选择头像";
    }

    private List<MediaItem> filteredAlbumItems() {
        if (albumFilter == null || albumFilter.equals("__albums__")) return items;
        List<MediaItem> result = new ArrayList<>();
        for (MediaItem item : items) if (albumFilter.equals(item.album)) result.add(item);
        return result;
    }

    private void queryImages(List<MediaItem> result, Set<String> foundAlbums) {
        Uri collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
        String order = MediaStore.Images.Media.DATE_ADDED + " DESC";
        String[] projection = Build.VERSION.SDK_INT >= 29 ? IMAGE_COLUMNS
                : new String[]{MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME,
                MediaStore.Images.Media.MIME_TYPE, MediaStore.Images.Media.DATE_ADDED,
                MediaStore.Images.Media.SIZE, MediaStore.Images.Media.BUCKET_DISPLAY_NAME};
        try (Cursor cursor = resolver.query(collection, projection, null, null, order)) {
            if (cursor == null) return;
            int id = cursor.getColumnIndex(MediaStore.Images.Media._ID);
            int name = cursor.getColumnIndex(MediaStore.Images.Media.DISPLAY_NAME);
            int mime = cursor.getColumnIndex(MediaStore.Images.Media.MIME_TYPE);
            int date = cursor.getColumnIndex(MediaStore.Images.Media.DATE_ADDED);
            int size = cursor.getColumnIndex(MediaStore.Images.Media.SIZE);
            int album = cursor.getColumnIndex(MediaStore.Images.Media.BUCKET_DISPLAY_NAME);
            int width = cursor.getColumnIndex(MediaStore.Images.Media.WIDTH);
            int height = cursor.getColumnIndex(MediaStore.Images.Media.HEIGHT);
            while (cursor.moveToNext()) {
                MediaItem item = new MediaItem();
                item.uri = ContentUris.withAppendedId(collection, cursor.getLong(id));
                item.name = value(cursor, name, "图片");
                item.mime = value(cursor, mime, "image/*");
                item.date = number(cursor, date);
                item.size = number(cursor, size);
                item.album = value(cursor, album, "未分类");
                item.width = (int) number(cursor, width);
                item.height = (int) number(cursor, height);
                item.video = false;
                result.add(item);
                foundAlbums.add(item.album);
            }
        }
    }

    private void queryVideos(List<MediaItem> result, Set<String> foundAlbums) {
        Uri collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
        String order = MediaStore.Video.Media.DATE_ADDED + " DESC";
        String[] projection = Build.VERSION.SDK_INT >= 29 ? VIDEO_COLUMNS
                : new String[]{MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME,
                MediaStore.Video.Media.MIME_TYPE, MediaStore.Video.Media.DATE_ADDED,
                MediaStore.Video.Media.SIZE, MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
                MediaStore.Video.Media.DURATION};
        try (Cursor cursor = resolver.query(collection, projection, null, null, order)) {
            if (cursor == null) return;
            int id = cursor.getColumnIndex(MediaStore.Video.Media._ID);
            int name = cursor.getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME);
            int mime = cursor.getColumnIndex(MediaStore.Video.Media.MIME_TYPE);
            int date = cursor.getColumnIndex(MediaStore.Video.Media.DATE_ADDED);
            int size = cursor.getColumnIndex(MediaStore.Video.Media.SIZE);
            int album = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME);
            int width = cursor.getColumnIndex(MediaStore.Video.Media.WIDTH);
            int height = cursor.getColumnIndex(MediaStore.Video.Media.HEIGHT);
            int duration = cursor.getColumnIndex(MediaStore.Video.Media.DURATION);
            while (cursor.moveToNext()) {
                MediaItem item = new MediaItem();
                item.uri = ContentUris.withAppendedId(collection, cursor.getLong(id));
                item.name = value(cursor, name, "视频");
                item.mime = value(cursor, mime, "video/*");
                item.date = number(cursor, date);
                item.size = number(cursor, size);
                item.album = value(cursor, album, "未分类");
                item.width = (int) number(cursor, width);
                item.height = (int) number(cursor, height);
                item.duration = number(cursor, duration);
                item.video = true;
                result.add(item);
                foundAlbums.add(item.album);
            }
        }
    }

    private String value(Cursor c, int column, String fallback) {
        if (column < 0 || c.isNull(column)) return fallback;
        String value = c.getString(column);
        return value == null || value.length() == 0 ? fallback : value;
    }

    private long number(Cursor c, int column) {
        return column < 0 || c.isNull(column) ? 0 : c.getLong(column);
    }

    private void loadThumbnail(MediaItem item) {
        if (item.thumbLoading) return;
        if (!hasPermission()) return;
        item.thumbLoading = true;
        workers.execute(() -> {
            Bitmap bitmap = null;
            try {
                if (Build.VERSION.SDK_INT >= 29) {
                    android.util.Size size = new android.util.Size(THUMB_EDGE, THUMB_EDGE);
                    bitmap = resolver.loadThumbnail(item.uri, size, null);
                } else {
                    long id = android.content.ContentUris.parseId(item.uri);
                    if (item.video) {
                        bitmap = MediaStore.Video.Thumbnails.getThumbnail(resolver, id,
                                MediaStore.Video.Thumbnails.MICRO_KIND, null);
                    } else {
                        bitmap = MediaStore.Images.Thumbnails.getThumbnail(resolver, id,
                                MediaStore.Images.Thumbnails.MICRO_KIND, null);
                    }
                }
            } catch (Exception ignored) { }
            final Bitmap result = bitmap;
            main.post(() -> {
                if (!items.contains(item)) { if (result != null) result.recycle(); return; }
                int cached = 0;
                for (MediaItem other : items) if (other.thumb != null) cached++;
                if (cached > 24) for (MediaItem other : items) {
                    if (other != item && other.thumb != null) { other.thumb.recycle(); other.thumb = null; }
                }
                item.thumbLoading = false;
                item.thumb = result;
                v.invalidate();
            });
        });
    }

    private void select(MediaItem item) {
        if (item.video && (purpose.equals("avatar") || purpose.startsWith("cover:"))) {
            status = "头像和封面需要选择图片，请切换到“图片”筛选。";
            v.invalidate();
            return;
        }
        if (item.size > MAX_BYTES) {
            status = "文件超过 200 MB，不能用于此用途。";
            v.invalidate();
            return;
        }
        if (item.video) {
            saveWallpaperVideo(item);
            return;
        }
        if (purpose.equals("home") || purpose.equals("lock")) {
            saveWallpaperImage(item);
            return;
        }
        cropItem = item;
        cropItemIndex = items.indexOf(item);
        cropBitmap = null;
        cropScale = 1f;
        cropTx = cropTy = 0;
        status = "正在准备裁剪…";
        v.go("crop");
        loadCropSource(item);
    }

    private void loadCropSource(MediaItem item) {
        workers.execute(() -> {
            Bitmap bitmap = null;
            String error = null;
            try (InputStream stream = resolver.openInputStream(item.uri)) {
                if (stream == null) throw new java.io.IOException("无法打开图片");
                BitmapFactory.Options bounds = new BitmapFactory.Options();
                bounds.inJustDecodeBounds = true;
                BitmapFactory.decodeStream(stream, null, bounds);
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw new java.io.IOException("图片格式无效");
                int sample = 1;
                while ((bounds.outWidth / sample > 3000 || bounds.outHeight / sample > 3000
                        || ((long) bounds.outWidth / sample) * (bounds.outHeight / sample) > 12_000_000L)
                        && sample < 32) sample *= 2;
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inSampleSize = sample;
                options.inPreferredConfig = Bitmap.Config.ARGB_8888;
                try (InputStream decode = resolver.openInputStream(item.uri)) {
                    bitmap = BitmapFactory.decodeStream(decode, null, options);
                }
                if (bitmap == null) throw new java.io.IOException("图片解码失败");
                bitmap = orient(bitmap, item.uri);
            } catch (Exception e) {
                error = "打开图片失败：" + safeMessage(e);
            } catch (OutOfMemoryError e) {
                error = "图片过大，内存不足，请选择较小的图片。";
            }
            final Bitmap result = bitmap;
            final String failure = error;
            main.post(() -> {
                if (!v.page.equals("crop") || cropItem != item) {
                    if (result != null && !result.isRecycled()) result.recycle();
                    return;
                }
                if (failure != null) {
                    status = failure;
                } else {
                    cropBitmap = result;
                    float side = 448f;
                    cropMinScale = Math.max(side / result.getWidth(), side / result.getHeight());
                    cropScale = cropMinScale;
                    cropTx = cropTy = 0;
                    status = "";
                }
                v.invalidate();
            });
        });
    }

    private Bitmap orient(Bitmap source, Uri uri) {
        if (Build.VERSION.SDK_INT < 24) return source;
        try (InputStream stream = resolver.openInputStream(uri)) {
            if (stream == null) return source;
            ExifInterface exif = new ExifInterface(stream);
            int orientation = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL);
            Matrix matrix = new Matrix();
            switch (orientation) {
                case ExifInterface.ORIENTATION_ROTATE_90: matrix.postRotate(90); break;
                case ExifInterface.ORIENTATION_ROTATE_180: matrix.postRotate(180); break;
                case ExifInterface.ORIENTATION_ROTATE_270: matrix.postRotate(270); break;
                case ExifInterface.ORIENTATION_FLIP_HORIZONTAL: matrix.preScale(-1, 1); break;
                case ExifInterface.ORIENTATION_FLIP_VERTICAL: matrix.preScale(1, -1); break;
                case ExifInterface.ORIENTATION_TRANSPOSE: matrix.setRotate(90); matrix.postScale(-1, 1); break;
                case ExifInterface.ORIENTATION_TRANSVERSE: matrix.setRotate(270); matrix.postScale(-1, 1); break;
                default: return source;
            }
            Bitmap result = Bitmap.createBitmap(source, 0, 0, source.getWidth(), source.getHeight(), matrix, true);
            if (result != source) source.recycle();
            return result;
        } catch (Exception ignored) {
            return source;
        }
    }

    private void changeScale(float factor) {
        if (cropBitmap == null) return;
        float maxScale = cropMinScale * 8f;
        cropScale = Math.max(cropMinScale, Math.min(maxScale, cropScale * factor));
        clampCropTranslation();
        v.invalidate();
    }

    private void clampCropTranslation() {
        if (cropBitmap == null) return;
        float side = 448f;
        float maxX = Math.max(0, (cropBitmap.getWidth() * cropScale - side) / 2f);
        float maxY = Math.max(0, (cropBitmap.getHeight() * cropScale - side) / 2f);
        cropTx = Math.max(-maxX, Math.min(maxX, cropTx));
        cropTy = Math.max(-maxY, Math.min(maxY, cropTy));
    }

    /** action follows MotionEvent.ACTION_DOWN/MOVE/UP; returns true only for crop dragging. */
    public boolean touch(float x, float y, int action) {
        if (!v.page.equals("crop") || cropBitmap == null) return false;
        RectF bounds = new RectF(416, 142, 864, 590);
        if (action == MotionEvent.ACTION_DOWN) {
            if (!bounds.contains(x, y)) return false;
            cropDragging = true;
            lastTouchX = x;
            lastTouchY = y;
            return true;
        }
        if (!cropDragging) return false;
        if (action == MotionEvent.ACTION_MOVE) {
            cropTx += x - lastTouchX;
            cropTy += y - lastTouchY;
            lastTouchX = x;
            lastTouchY = y;
            clampCropTranslation();
            v.invalidate();
            return true;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            cropDragging = false;
            return true;
        }
        return true;
    }

    private void saveCrop() {
        final Bitmap source = cropBitmap;
        if (source == null || saving) return;
        final float scale = cropScale;
        final float tx = cropTx;
        final float ty = cropTy;
        final String targetPurpose = purpose;
        saving = true;
        status = "正在保存…";
        v.invalidate();
        workers.execute(() -> {
            String failure = null;
            File target = null;
            try {
                float side = 448f;
                float centerX = source.getWidth() / 2f - tx / scale;
                float centerY = source.getHeight() / 2f - ty / scale;
                int cropSide = Math.max(1, Math.min(Math.min(source.getWidth(), source.getHeight()),
                        Math.round(side / scale)));
                int left = Math.round(centerX - cropSide / 2f);
                int top = Math.round(centerY - cropSide / 2f);
                left = Math.max(0, Math.min(source.getWidth() - cropSide, left));
                top = Math.max(0, Math.min(source.getHeight() - cropSide, top));
                Bitmap square = Bitmap.createBitmap(source, left, top, cropSide, cropSide);
                Bitmap output = Bitmap.createScaledBitmap(square, CROP_OUTPUT, CROP_OUTPUT, true);
                if (output != square && square != source) square.recycle();
                String fileName = targetPurpose.equals("avatar") ? "avatar-custom.png"
                        : "cover-" + parseCoverIndex(targetPurpose) + ".png";
                target = new File(host.getFilesDir(), fileName);
                writeBitmapAtomic(output, target, Bitmap.CompressFormat.PNG, 100);
                if (output != source) output.recycle();
            } catch (Exception e) {
                failure = "保存裁剪图片失败：" + safeMessage(e);
            } catch (OutOfMemoryError e) {
                failure = "内存不足，无法保存图片。";
            }
            final File saved = target;
            final String error = failure;
            main.post(() -> {
                saving = false;
                if (error != null) {
                    status = error;
                    v.invalidate();
                    return;
                }
                if (targetPurpose.equals("avatar")) {
                    v.prefs.edit().putInt("avatar", -2).putString("avatarMedia", saved.getAbsolutePath())
                            .putString("avatarPath", saved.getAbsolutePath()).apply();
                    v.avatarIndex = -2;
                } else {
                    int slot = parseCoverIndex(targetPurpose);
                    if (slot >= 0 && slot < v.covers.length) {
                        if (v.covers[slot] != null && !v.covers[slot].isRecycled()) v.covers[slot].recycle();
                        v.covers[slot] = BitmapFactory.decodeFile(saved.getAbsolutePath());
                    }
                }
                finishAndReturn(saved.getAbsolutePath());
            });
        });
    }

    private int parseCoverIndex(String value) {
        try { return Integer.parseInt(value.substring("cover:".length())); }
        catch (Exception ignored) { return -1; }
    }

    private void saveWallpaperImage(MediaItem item) {
        if (saving) return;
        saving = true;
        final String targetPurpose = purpose;
        status = "正在处理图片…";
        v.invalidate();
        workers.execute(() -> {
            String error = null;
            File target = wallpaperFile(targetPurpose, false);
            try (InputStream input = resolver.openInputStream(item.uri)) {
                if (input == null) throw new java.io.IOException("无法打开图片");
                BitmapFactory.Options bounds = new BitmapFactory.Options();
                bounds.inJustDecodeBounds = true;
                BitmapFactory.decodeStream(input, null, bounds);
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw new java.io.IOException("图片格式无效");
                int sample = 1;
                while ((bounds.outWidth / sample > 2560 || bounds.outHeight / sample > 2560
                        || ((long) bounds.outWidth / sample) * (bounds.outHeight / sample) > 8_000_000L)
                        && sample < 32) sample *= 2;
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inSampleSize = sample;
                Bitmap bitmap;
                try (InputStream decode = resolver.openInputStream(item.uri)) {
                    bitmap = BitmapFactory.decodeStream(decode, null, options);
                }
                if (bitmap == null) throw new java.io.IOException("图片解码失败");
                bitmap = orient(bitmap, item.uri);
                writeBitmapAtomic(bitmap, target, Bitmap.CompressFormat.JPEG, 91);
                bitmap.recycle();
            } catch (Exception e) {
                error = "设置背景失败：" + safeMessage(e);
            } catch (OutOfMemoryError e) {
                error = "图片过大，内存不足，请选择较小的图片。";
            }
            final String failure = error;
            main.post(() -> {
                saving = false;
                if (failure != null) status = failure;
                else {
                    String key = targetPurpose.equals("home") ? "homeMedia" : "lockMedia";
                    String videoKey = targetPurpose.equals("home") ? "homeVideo" : "lockVideo";
                    v.prefs.edit().putString(key, target.getAbsolutePath()).putBoolean(videoKey, false).apply();
                    finishAndReturn(target.getAbsolutePath());
                }
                v.invalidate();
            });
        });
    }

    private void saveWallpaperVideo(MediaItem item) {
        if (saving) return;
        if (item.size <= 0 || item.size > MAX_BYTES) {
            status = item.size <= 0 ? "无法读取文件大小。" : "视频超过 200 MB，不能用于背景。";
            v.invalidate();
            return;
        }
        saving = true;
        status = "正在复制视频…";
        final String targetPurpose = purpose;
        File target = wallpaperFile(targetPurpose, true);
        v.invalidate();
        workers.execute(() -> {
            String error = null;
            try (InputStream input = resolver.openInputStream(item.uri)) {
                if (input == null) throw new java.io.IOException("无法打开视频");
                copyAtomic(input, target, MAX_BYTES);
            } catch (Exception e) {
                error = "设置视频背景失败：" + safeMessage(e);
            }
            final String failure = error;
            main.post(() -> {
                saving = false;
                if (failure != null) status = failure;
                else {
                    String key = targetPurpose.equals("home") ? "homeMedia" : "lockMedia";
                    String videoKey = targetPurpose.equals("home") ? "homeVideo" : "lockVideo";
                    v.prefs.edit().putString(key, target.getAbsolutePath()).putBoolean(videoKey, true).apply();
                    finishAndReturn(target.getAbsolutePath());
                }
                v.invalidate();
            });
        });
    }

    private File wallpaperFile(String targetPurpose, boolean video) {
        String stem = targetPurpose.equals("home") ? "home-wallpaper" : "lock-wallpaper";
        return new File(host.getFilesDir(), stem + (video ? ".mp4" : ".jpg"));
    }

    private void writeBitmapAtomic(Bitmap bitmap, File target, Bitmap.CompressFormat format, int quality)
            throws Exception {
        File parent = target.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) throw new java.io.IOException("无法创建保存目录");
        File temp = new File(target.getAbsolutePath() + ".tmp");
        try (FileOutputStream output = new FileOutputStream(temp);
             BufferedOutputStream buffered = new BufferedOutputStream(output)) {
            if (!bitmap.compress(format, quality, buffered)) throw new java.io.IOException("图片编码失败");
            buffered.flush();
            output.getFD().sync();
        }
        replaceAtomically(temp, target);
    }

    private void copyAtomic(InputStream input, File target, long limit) throws Exception {
        File parent = target.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) throw new java.io.IOException("无法创建保存目录");
        File temp = new File(target.getAbsolutePath() + ".tmp");
        long total = 0;
        byte[] buffer = new byte[64 * 1024];
        try (FileOutputStream output = new FileOutputStream(temp);
             BufferedOutputStream buffered = new BufferedOutputStream(output)) {
            int count;
            while ((count = input.read(buffer)) != -1) {
                total += count;
                if (total > limit) throw new java.io.IOException("视频超过 200 MB");
                buffered.write(buffer, 0, count);
            }
            buffered.flush();
            output.getFD().sync();
        } catch (Exception e) {
            // Keep the old target intact and remove an incomplete temporary copy.
            if (temp.exists()) temp.delete();
            throw e;
        }
        if (total == 0) {
            temp.delete();
            throw new java.io.IOException("文件为空");
        }
        replaceAtomically(temp, target);
    }

    private void replaceAtomically(File temp, File target) throws Exception {
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                java.nio.file.Files.move(temp.toPath(), target.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                        java.nio.file.StandardCopyOption.ATOMIC_MOVE);
                return;
            } catch (Exception ignored) { }
        }
        File old = new File(target.getAbsolutePath() + ".old");
        if (target.exists() && !target.renameTo(old)) throw new java.io.IOException("无法替换旧文件");
        if (!temp.renameTo(target)) {
            if (old.exists()) old.renameTo(target);
            throw new java.io.IOException("无法保存文件");
        }
        if (old.exists()) old.delete();
    }

    private void finishAndReturn(String savedPath) {
        status = "";
        cropBitmap = null;
        cropItem = null;
        v.host.onMediaChanged();
        v.go(returnPage);
        v.toast("媒体已保存");
    }

    /** Handles DPAD/A/B while this view owns the browser or crop screen. */
    public boolean key(int keyCode) {
        if (!v.page.equals("media") && !v.page.equals("crop") && !v.page.equals("files")) return false;
        if (saving) return true;
        switch (keyCode) {
            case android.view.KeyEvent.KEYCODE_DPAD_LEFT: v.move(-1, 0); return true;
            case android.view.KeyEvent.KEYCODE_DPAD_RIGHT: v.move(1, 0); return true;
            case android.view.KeyEvent.KEYCODE_DPAD_UP: v.move(0, -1); return true;
            case android.view.KeyEvent.KEYCODE_DPAD_DOWN: v.move(0, 1); return true;
            case android.view.KeyEvent.KEYCODE_BUTTON_A:
            case android.view.KeyEvent.KEYCODE_ENTER:
            case android.view.KeyEvent.KEYCODE_DPAD_CENTER: v.confirm(); return true;
            case android.view.KeyEvent.KEYCODE_BUTTON_B:
            case android.view.KeyEvent.KEYCODE_ESCAPE: return back();
            case android.view.KeyEvent.KEYCODE_BUTTON_MODE:
            case android.view.KeyEvent.KEYCODE_HOME:
                if(v.page.equals("files")){cancelFiles();return true;}
                return false;
            default: return false;
        }
    }

    /** Returns to the original page; cancelling an image crop returns to the browser. */
    public boolean back() {
        if (saving) return true;
        if (v.page.equals("files")) {
            if(fileOverwrite!=null){fileOverwrite=null;v.focus="fileSaveName";v.invalidate();return true;}
            upFiles();return true;
        }
        if (v.page.equals("crop")) {
            cropDragging = false;
            cropBitmap = null;
            cropItem = null;
            status = "";
            v.go("media");
            return true;
        }
        if (v.page.equals("media")) {
            queryGeneration.incrementAndGet();
            v.go(returnPage);
            return true;
        }
        return false;
    }

    private void cancelCrop() { back(); }

    private boolean canReadImages(){return Build.VERSION.SDK_INT<33||host.checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES)==PackageManager.PERMISSION_GRANTED;}
    private boolean canReadVideos(){return Build.VERSION.SDK_INT<33||host.checkSelfPermission(Manifest.permission.READ_MEDIA_VIDEO)==PackageManager.PERMISSION_GRANTED;}
    private String[] mediaPermissions(){if(Build.VERSION.SDK_INT>=33)return new String[]{Manifest.permission.READ_MEDIA_IMAGES,Manifest.permission.READ_MEDIA_VIDEO};return new String[]{Manifest.permission.READ_EXTERNAL_STORAGE};}
    private boolean hasPermission() {
        if (Build.VERSION.SDK_INT < 23) return true;
        if (Build.VERSION.SDK_INT >= 33) return host.checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
                || host.checkSelfPermission(Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED;
        return host.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestPermissionAgain() {
        status = "等待照片和视频访问授权…";
        host.requestPermissions(mediaPermissions(), 71);
        v.invalidate();
    }

    private String safeMessage(Exception e) {
        String message = e.getMessage();
        return message == null || message.length() == 0 ? e.getClass().getSimpleName() : message;
    }

    private String trim(String text, int max) {
        if (text == null) return "";
        return text.length() > max ? text.substring(0, max) + "…" : text;
    }

    /** True only after the requested file picker owns the inner display. */
    public boolean isFilePickerOpen(String requestedPurpose) {
        return v.page.equals("files") && requestedPurpose.equals(filePurpose);
    }

    /** Exposes the currently requested purpose for host-side diagnostics if desired. */
    public String getPurpose() { return purpose; }

    /** Releases decoded browser and crop bitmaps when the owner is destroyed. */
    public void release() {
        fileGeneration++;
        queryGeneration.incrementAndGet();
        workers.shutdownNow();
        for (MediaItem item : items) if (item.thumb != null && !item.thumb.isRecycled()) item.thumb.recycle();
        for (Bitmap bitmap : cropCache.values()) if (bitmap != null && !bitmap.isRecycled()) bitmap.recycle();
        if (cropBitmap != null && !cropBitmap.isRecycled()) cropBitmap.recycle();
        cropCache.clear();
        items.clear();
    }
}
