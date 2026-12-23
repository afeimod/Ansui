package com.ansui.launcher;

import android.content.ContentResolver;
import android.content.res.AssetManager;
import android.net.Uri;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Private import, BIOS and save paths for the seven bundled small-console cores. */
final class ConsoleHub {
    static final String[] SYSTEMS={"FC","SFC","GB","GBC","GBA","MD","PCE"};
    static final String[] TITLES={"FC / Famicom","SFC / Super Famicom","Game Boy","Game Boy Color","Game Boy Advance","Mega Drive / Master System","PC Engine"};
    static final String[] BIOS_NAMES={"disksys.rom","gb_bios.bin","gbc_bios.bin","sgb_bios.bin","gba_bios.bin"};
    final ConsoleGameStore store;
    final File root,bios;
    ConsoleHub(File filesDir) throws IOException { this(filesDir,null); }
    ConsoleHub(File filesDir,AssetManager assets) throws IOException {
        root=new File(filesDir.getCanonicalFile(),"small-console");
        if(!root.getAbsoluteFile().equals(root.getCanonicalFile()))throw new IOException("模拟器目录包含符号链接");
        if(!root.isDirectory()&&!root.mkdirs())throw new IOException("无法创建模拟器目录");
        bios=new File(root,"system");if(!bios.isDirectory()&&!bios.mkdirs())throw new IOException("无法创建 BIOS 目录");
        store=new ConsoleGameStore(filesDir,"console");
        if(assets!=null)prepareBundledFdsBios(assets);
    }
    private void prepareBundledFdsBios(AssetManager assets)throws IOException {
        File target=new File(bios,"disksys.rom");
        if(target.exists()){
            if(!target.isFile()||target.length()!=8192)throw new IOException("disksys.rom 大小应为 8192 字节，请重新导入");
            return;
        }
        File temp=File.createTempFile("fds-bios-",".tmp",bios);int total=0;
        try{
            MessageDigest digest;
            try{digest=MessageDigest.getInstance("SHA-256");}catch(NoSuchAlgorithmException error){throw new IOException(error);}
            try(InputStream in=assets.open("portable-bios/disksys.rom");FileOutputStream out=new FileOutputStream(temp)){
                byte[] buffer=new byte[4096];int n;
                while((n=in.read(buffer))!=-1){if(n>8192-total)throw new IOException("内置 FDS BIOS 大小不符");digest.update(buffer,0,n);out.write(buffer,0,n);total+=n;}
                out.getFD().sync();
            }
            StringBuilder hex=new StringBuilder();for(byte value:digest.digest())hex.append(String.format(java.util.Locale.ROOT,"%02x",value&255));
            if(total!=8192||!"99c18490ed9002d9c6d999b9d8d15be5c051bdfa7cc7e73318053c9a994b0178".equals(hex.toString()))throw new IOException("内置 FDS BIOS 校验失败");
            if(!temp.renameTo(target))throw new IOException("无法准备 FDS BIOS");
        }finally{if(temp.exists())temp.delete();}
    }
    List<ConsoleGameStore.Entry> games() throws IOException { return store.list(); }
    File saveDirectory(String id)throws IOException{return store.saveDirectory(id);}
    ConsoleGameStore.Entry importRom(ContentResolver resolver,Uri uri,String name)throws IOException {
        try(InputStream in=resolver.openInputStream(uri)){if(in==null)throw new IOException("无法读取 ROM 文件");return store.importPackage(in,name);}
    }
    File importBios(ContentResolver resolver,Uri uri,String name)throws IOException {
        String normalized=new File(name==null?"":name).getName().toLowerCase(java.util.Locale.ROOT);
        boolean allowed=false;for(String candidate:BIOS_NAMES)if(candidate.equalsIgnoreCase(normalized)){allowed=true;break;}
        if(!allowed)throw new IOException("不支持此 BIOS 文件名。请导入 disksys.rom、gb_bios.bin、gbc_bios.bin、sgb_bios.bin 或 gba_bios.bin。");
        long expected=expectedSize(normalized);File temp=File.createTempFile("bios-",".tmp",bios);long total=0;
        try(InputStream in=resolver.openInputStream(uri);FileOutputStream out=new FileOutputStream(temp)){
            if(in==null)throw new IOException("无法读取 BIOS 文件");byte[] buffer=new byte[16384];int n;
            while((n=in.read(buffer))!=-1){if(n==0)continue;total+=n;if(total>16L*1024*1024||expected>0&&total>expected)throw new IOException("BIOS 文件大小不符");out.write(buffer,0,n);}out.getFD().sync();
        }catch(Throwable failure){temp.delete();if(failure instanceof IOException)throw(IOException)failure;throw new IOException(failure);}
        if(total<128||expected>0&&total!=expected){temp.delete();throw new IOException("BIOS 文件大小不符");}
        File target=new File(bios,normalized);if(!target.getCanonicalFile().equals(target.getAbsoluteFile())){temp.delete();throw new IOException("BIOS 目标路径无效");}
        if(target.exists()&&!target.delete()){temp.delete();throw new IOException("无法替换旧 BIOS");}
        if(!temp.renameTo(target)){temp.delete();throw new IOException("无法保存 BIOS");}return target;
    }
    private static long expectedSize(String name){switch(name){case "disksys.rom":return 8192;case "gb_bios.bin":case "sgb_bios.bin":return 256;case "gbc_bios.bin":return 2304;case "gba_bios.bin":return 16384;default:return 0;}}
    File biosDirectory(){return bios;}
    boolean hasBios(String name){File f=new File(bios,name);return f.isFile()&&f.length()>0;}
    static String title(String id){for(int i=0;i<SYSTEMS.length;i++)if(SYSTEMS[i].equals(id))return TITLES[i];return id;}
    static int index(String id){for(int i=0;i<SYSTEMS.length;i++)if(SYSTEMS[i].equals(id))return i;return -1;}
}
