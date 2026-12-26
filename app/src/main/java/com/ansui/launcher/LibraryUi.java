package com.ansui.launcher;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Collection screens in the shell's 1280 x 720 coordinate space. */
final class LibraryUi {
    private final SwitchView v;
    private final TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path clip = new Path();
    private final RectF bounds = new RectF();
    private final List<DeviceServices.AppEntry> matching = new ArrayList<>();
    private List<DeviceServices.AppEntry> source;
    private String query;
    private int edenPage, cardPage, photoPage;
    private int pages, current;
    private String prefix;

    LibraryUi(SwitchView view) { v = view; }

    boolean active() {
        return v.page.equals("eden") || v.page.equals("apps") || v.page.equals("cards") || v.page.equals("album");
    }

    private int accent() { return v.dark ? 0xff65edd3 : 0xff006e64; }
    private int muted() { return v.dark ? 0xffb0bfbe : 0xff506062; }
    private int surface() { return v.dark ? 0xff283135 : Color.WHITE; }

    private void box(float x,float y,float w,float h,int color) {
        paint.setColor(color);
        v.c.drawRoundRect(x,y,x+w,y+h,8,8,paint);
    }

    void label(String text,float x,float baseline,float width,float size,int color,boolean bold) {
        paint.setTextSize(size);
        paint.setColor(color);
        paint.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        String title = text == null ? "" : text.replace('\n',' ');
        v.c.drawText(TextUtils.ellipsize(title,paint,width,TextUtils.TruncateAt.END).toString(),x,baseline,paint);
    }

    void art(Bitmap bitmap,float x,float y,float w,float h,boolean crop) {
        if (bitmap == null || bitmap.isRecycled()) return;
        float sx=w/bitmap.getWidth(), sy=h/bitmap.getHeight();
        float scale=crop ? Math.max(sx,sy) : Math.min(sx,sy);
        float dx=(bitmap.getWidth()*scale-w)/2, dy=(bitmap.getHeight()*scale-h)/2;
        bounds.set(x,y,x+w,y+h);
        clip.rewind();
        clip.addRoundRect(bounds,8,8,Path.Direction.CW);
        v.c.save();
        v.c.clipPath(clip);
        bounds.inset(-dx,-dy);
        paint.setColor(Color.WHITE);
        v.c.drawBitmap(bitmap,null,bounds,paint);
        v.c.restore();
    }

    private void begin(String title,int count,int page,int capacity,String id) {
        pages=Math.max(1,(count+capacity-1)/capacity);
        current=Math.max(0,Math.min(page,pages-1));
        prefix=id;
        v.fill(0,0,1280,720,v.dark?0xff171d20:0xffeef3f4);
        box(54,33,7,34,accent());
        label(title,78,62,710,32,v.ink(),true);
        label(count+" 项",1082,59,142,21,muted(),false);
        v.fill(54,88,1226,90,v.dark?0xff364044:0xffd4dfe1);
        v.footer(true);
    }

    private void action(String id,String title,float x,float y,float w,boolean primary,Runnable run) {
        boolean selected=id.equals(v.focus);
        box(x,y,w,58,primary?0xff00786d:selected?(v.dark?0xff214e48:0xffcdf3e9):surface());
        label(title,x+18,y+37,w-34,21,primary?Color.WHITE:v.ink(),primary||selected);
        v.hit(id,x,y,w,58,run);
    }

    private void finish(int start,boolean hasItems) {
        if (pages>1) {
            for (int side : new int[]{-1,1}) {
                float x=side<0?470:738;
                boolean enabled=current+side>=0 && current+side<pages;
                box(x,577,72,50,surface());
                v.text(side<0?"‹":"›",x+36,613,38,enabled?accent():SwitchView.GRAY,true);
                if (enabled) v.hit(side<0?"libraryPrev":"libraryNext",x,577,72,50,()->turn(side));
            }
        }
        if (hasItems) v.text((current+1)+"  /  "+pages,640,610,21,muted(),true);
        if (v.dialogTitle!=null) return;
        for (SwitchView.Hit hit:v.hits) if (hit.id.equals(v.focus)) return;
        if (hasItems) v.focus=prefix+start;
        else for (SwitchView.Hit hit:v.hits) if (!hit.id.startsWith("footer")) { v.focus=hit.id; break; }
    }

    void turn(int direction) {
        int next=current+direction;
        if (next<0 || next>=pages) return;
        switch (v.page) {
            case "eden": edenPage=next; break;
            case "apps": v.appPage=next; break;
            case "cards": cardPage=next; break;
            case "album": photoPage=next; break;
            default: return;
        }
        v.focus="";
        v.sounds.play("move");
        v.invalidate();
    }

    void tile(String id,float x,float y,float w,float h,Runnable run) {
        box(x,y+3,w,h,v.dark?0x44000000:0x12093135);
        box(x,y,w,h,id.equals(v.focus)?(v.dark?0xff22443e:0xffd9f5ef):surface());
        v.hit(id,x,y,w,h,run);
    }

    private void empty(String title,String detail,float center) {
        v.text(title,center,332,30,v.ink(),true);
        v.text(detail,center,378,21,muted(),true);
    }

    void eden() {
        int count=v.edenGames.size();
        begin("Eden 游戏库",count,edenPage,8,"edenGame");
        edenPage=current;
        int start=current*8;
        boolean ready=v.host.edenReady();
        label(ready?"环境已就绪":"待配置密钥或固件",54,149,230,21,ready?accent():v.dark?0xffffc45e:0xff924600,true);
        action("edenFolder","＋  添加游戏文件夹",54,184,238,true,v.host::addEdenGameFolder);
        action("edenFile","添加游戏文件",54,256,238,false,v.host::addEdenGameFile);
        action("edenRefresh","刷新游戏库",54,328,238,false,v.host::refreshEdenGames);
        action("edenConfigure","配置密钥与固件",54,400,238,false,v.host::configureEden);
        label("游戏库设置",54,529,230,19,muted(),false);
        action("librarySettings","Eden 设置",54,551,238,false,()->v.go("edensettings"));
        if (count==0) empty("还没有游戏","添加游戏文件或文件夹后刷新游戏库",775);
        for (int j=0;j<8 && start+j<count;j++) {
            int i=start+j;
            SwitchView.EdenEntry entry=v.edenGames.get(i);
            float x=322+j%4*230, y=112+j/4*232;
            tile("edenGame"+i,x,y,214,216,()->v.addEdenCard(entry));
            if (entry.icon!=null) art(entry.icon,x+26,y+10,162,162,false);
            else {
                box(x+26,y+10,162,162,0xff234945);
                v.text("EDEN",x+107,y+102,32,Color.WHITE,true);
            }
            label(entry.title,x+14,y+201,186,20,v.ink(),true);
        }
        finish(start,count>0);
    }

    void apps() {
        if (source!=v.apps || !v.filter.equals(query)) {
            matching.clear(); source=v.apps; query=v.filter;
            String needle=query.toLowerCase(Locale.ROOT);
            for (DeviceServices.AppEntry app:source) if (app.label.toLowerCase(Locale.ROOT).contains(needle)) matching.add(app);
        }
        begin(v.bindSlot>=0?"选择应用 · 绑定封面":"所有应用",matching.size(),v.appPage,10,"app");
        v.appPage=current;
        action("search",query.isEmpty()?"搜索应用":"搜索："+query,54,108,970,false,
            ()->v.host.input("搜索应用",v.filter,value->{v.filter=value;v.appPage=0;v.invalidate();}));
        action("refresh","刷新",1040,108,186,true,v::refresh);
        int start=current*10;
        if (matching.isEmpty()) empty("未找到应用","更换搜索词或刷新应用列表",640);
        for (int j=0;j<10 && start+j<matching.size();j++) {
            DeviceServices.AppEntry app=matching.get(start+j);
            float x=54+j%5*238,y=184+j/5*194;
            tile("app"+(start+j),x,y,220,176,()->v.selectApp(app));
            art(app.icon,x+54,y+14,112,112,false);
            label(app.label,x+16,y+155,188,20,v.ink(),true);
        }
        finish(start,!matching.isEmpty());
    }

    void cards() {
        int count=v.slotCount();
        begin("虚拟游戏卡",count,cardPage,4,"card");
        cardPage=current;
        action("allApps","所有应用",54,108,242,false,()->{v.bindSlot=-1;v.openApps();});
        action("addApp","＋  添加应用卡",312,108,242,true,()->{v.bindSlot=v.slotCount();v.openApps();});
        int start=current*4;
        if (count==0) empty("暂无游戏卡","从应用列表选择应用，或在游戏库添加游戏",640);
        for (int j=0;j<4 && start+j<count;j++) {
            int i=start+j;
            float x=54+j%4*298;
            tile("card"+i,x,190,278,354,()->v.slotOptions(i));
            v.cover(i,x+14,204,250);
            label(v.gameName(i),x+16,491,246,21,v.ink(),true);
            label(v.mapping(i).startsWith("eden:")?"Eden":"应用",x+16,525,246,17,muted(),false);
        }
        finish(start,count>0);
    }

    void album() {
        int count=v.photos.size();
        begin("截图相册",count,photoPage,8,"photo");
        photoPage=current;
        int start=current*8;
        if (count==0) empty("还没有截图","保存的掌机截图将在这里显示",640);
        for (int j=0;j<8 && start+j<count;j++) {
            File file=v.photos.get(start+j);
            float x=54+j%4*298, y=116+j/4*230;
            tile("photo"+(start+j),x,y,278,209,()->{
                v.currentPhoto=file;
                v.photoBitmap=android.graphics.BitmapFactory.decodeFile(file.toString());
                v.go("photo");
            });
            art(v.thumbnail(file),x+8,y+8,262,147,true);
            label(android.text.format.DateFormat.format("yyyy-MM-dd  HH:mm",file.lastModified()).toString(),
                x+16,y+188,246,19,muted(),false);
        }
        finish(start,count>0);
    }
}
