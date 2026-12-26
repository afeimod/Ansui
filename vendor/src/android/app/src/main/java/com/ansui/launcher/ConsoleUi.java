package com.ansui.launcher;

import android.graphics.*;
import android.os.SystemClock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/** Native dashboard and shared motion language for the small-console pages. */
final class ConsoleUi {
    static final int BG=0xff080d1b, PANEL=0xff111b30, EDGE=0xff263550;
    static final int INK=0xfff2f6ff, MUTED=0xff98abc7, MINT=0xff5af3cc, VIOLET=0xffa496ff;
    private final SwitchView v;
    private final Paint brush=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect=new RectF();
    private final Map<String,Float> emphasis=new HashMap<>();
    private final Shader backdrop=new LinearGradient(0,0,1280,720,new int[]{0xff10152e,BG,0xff10253a},null,Shader.TileMode.CLAMP);
    private final Shader aurora=new RadialGradient(0,0,390,new int[]{0x373c66ff,0x0010253a},null,Shader.TileMode.CLAMP);
    private long frameAt,contentAt=SystemClock.uptimeMillis(),activatedAt;
    private String pressed="",activated="",contentKey="",stateReturn="small-console-game-menu";
    private float dt=.2f,railY=Float.NaN;
    ConsoleUi(SwitchView view){v=view;}
    private Canvas c(){return v.c;}
    private long now(){return SystemClock.uptimeMillis();}
    private void box(float x,float y,float w,float h,float radius,int color){brush.setStyle(Paint.Style.FILL);brush.setColor(color);rect.set(x,y,x+w,y+h);c().drawRoundRect(rect,radius,radius,brush);}
    private void outline(float x,float y,float w,float h,float radius,int color,float width){brush.setStyle(Paint.Style.STROKE);brush.setStrokeWidth(width);brush.setColor(color);rect.set(x,y,x+w,y+h);c().drawRoundRect(rect,radius,radius,brush);brush.setStyle(Paint.Style.FILL);}
    private void line(float x,float y,float xx,float yy,int color,float width){brush.setColor(color);brush.setStrokeWidth(width);c().drawLine(x,y,xx,yy,brush);}
    private void label(String s,float x,float y,float size,int color){v.text(s,x,y,size,color,false);}
    private void center(String s,float x,float y,float size,int color){v.text(s,x,y,size,color,true);}
    private String fit(String value,float width,float size){brush.setTextSize(size);brush.setTypeface(Typeface.create("sans-serif",Typeface.NORMAL));if(brush.measureText(value)<=width)return value;int count=brush.breakText(value,true,Math.max(0,width-brush.measureText("…")),null);return value.substring(0,count)+"…";}
    private int tint(int color,int alpha){return(color&0x00ffffff)|(alpha<<24);}
    private int accent(String system){switch(system){case "FC":return 0xffff899c;case "SFC":return 0xffb2a0ff;case "GB":return 0xffcced86;case "GBC":return 0xff77d6ff;case "GBA":return 0xffa99cff;case "MD":return 0xff80b0ff;case "PCE":return 0xffffc887;default:return MINT;}}
    private float energy(String id){float target=v.focus.equals(id)?1:0;float last=emphasis.containsKey(id)?emphasis.get(id):0;float value=last+(target-last)*dt;emphasis.put(id,value);return value;}
    private int begin(String id,float x,float y,float w,float h){int save=c().save();float focus=energy(id),age=(now()-activatedAt)/300f;float tap=id.equals(pressed)?.025f:id.equals(activated)&&age<1?.018f*(float)Math.sin(age*Math.PI):0;float scale=1+.009f*focus-tap;c().scale(scale,scale,x+w/2,y+h/2);return save;}
    private void end(int save){c().restoreToCount(save);}
    void feedback(SwitchView.Hit hit){activated=hit.id;activatedAt=now();pressed="";}
    void press(float x,float y){pressed="";for(int i=v.hits.size()-1;i>=0;i--){SwitchView.Hit h=v.hits.get(i);if(!h.id.startsWith("footer")&&h.r.contains(x,y)){pressed=h.id;v.focus=h.id;break;}}v.invalidate();}
    void release(){pressed="";v.invalidate();}
    void changed(){contentAt=now();}
    void statesReturn(String page){stateReturn=page;}
    String statesReturn(){return stateReturn;}
    void backdrop(){
        long time=now();dt=1-(float)Math.exp(-Math.min(50,Math.max(1,time-frameAt))/65f);frameAt=time;
        String key=v.page+":"+v.consoleSystem+":"+v.consoleListPage+":"+v.consoleCorePage+":"+v.consoleStatePage;
        if(!key.equals(contentKey)){contentKey=key;contentAt=time;emphasis.clear();}
        brush.setShader(backdrop);c().drawRect(0,0,1280,720,brush);brush.setShader(null);
        c().save();c().translate(970+(float)Math.sin(time/6500.0)*75,90);brush.setShader(aurora);c().drawCircle(0,0,390,brush);brush.setShader(null);c().restore();
        for(int x=0;x<=1280;x+=64)line(x,110,x,638,0x0719d9d1,1);
        for(int y=126;y<638;y+=64)line(30,y,1250,y,0x0719d9d1,1);
        float sweep=118+(time%11000)/11000f*510;line(30,sweep,1250,sweep,0x0b5af3cc,1);
        for(int i=0;i<12;i++){float x=40+(i*137)%1190,y=125+(i*91)%490+(float)Math.sin(time/2300.0+i)*8;v.circle(x,y,1.4f,0x386ccedf);}
    }
    void header(String title){
        box(32,28,45,45,14,0xff20344a);controller(39,34,31,MINT);
        label("ANSUI",91,48,13,MINT);label(fit(title,845,27),91,80,27,INK);
        box(1087,37,155,38,19,0xff142c32);float pulse=(float)(.5+.5*Math.sin(now()/600.0));v.circle(1107,56,3.5f+pulse,MINT);label("LOCAL  /  PLAY",1120,61,12,MINT);
        line(32,100,1248,100,EDGE,1);box(32,99,66,3,1,MINT);
    }
    void footer(boolean back){
        line(32,650,1248,650,EDGE,1);controller(40,671,27,MUTED);
        label(v.page.equals("small-console")?"方向键选择  ·  左右滑动翻页  ·  X 导入":"方向键选择  ·  A 确定  ·  B 返回",82,690,15,MUTED);
        if(back){box(997,666,31,31,15,0xff253149);center("B",1012.5f,688,16,INK);label("返回",1039,688,17,MUTED);v.hit("footerB",990,656,120,64,v::back);}
        box(1122,666,31,31,15,MINT);center("A",1137.5f,688,16,BG);label("确定",1164,688,17,INK);v.hit("footerA",1115,656,133,64,v::confirm);
    }
    void button(String id,String title,float x,float y,float w,float h,Runnable action){
        int save=begin(id,x,y,w,h);float e=energyValue(id);boolean primary=id.equals("consoleImport")||id.equals("emptyImport")||id.equals("gameResume");
        box(x,y,w,h,14,primary?MINT:e>.1f?0xff20354a:PANEL);outline(x,y,w,h,14,primary?MINT:tint(MINT,(int)(35+e*135)),1);
        center(title,x+w/2,y+h/2+7,Math.min(20,h*.38f),primary?BG:e>.2f?MINT:INK);end(save);v.hit(id,x,y,w,h,action);
    }
    private float energyValue(String id){Float value=emphasis.get(id);return value==null?0:value;}
    void row(String id,String title,String value,float x,float y,float w,Runnable action){
        int save=begin(id,x,y,w,64);float e=energyValue(id);box(x,y,w,64,14,e>.1f?0xff1b3046:PANEL);outline(x,y,w,64,14,tint(MINT,(int)(25+110*e)),1);
        box(x+14,y+19,26,26,8,tint(MINT,24));center("›",x+27,y+38,22,MINT);
        float valueWidth=value==null||value.isEmpty()?0:Math.min(w*.43f,330);label(fit(title,w-90-valueWidth,20),x+54,y+40,20,INK);
        if(valueWidth>0){String shown=fit(value,valueWidth-12,17);brush.setTextSize(17);label(shown,x+w-38-brush.measureText(shown),y+40,17,e>.2f?MINT:MUTED);}end(save);v.hit(id,x,y,w,64,action);
    }
    private void controller(float x,float y,float size,int color){
        box(x,y+size*.22f,size,size*.60f,size*.18f,color);box(x+size*.18f,y+size*.40f,size*.24f,size*.075f,1,BG);box(x+size*.26f,y+size*.32f,size*.075f,size*.24f,1,BG);v.circle(x+size*.72f,y+size*.42f,size*.055f,BG);v.circle(x+size*.82f,y+size*.58f,size*.055f,BG);
    }
    private void cartridge(float x,float y,float size,String system){
        int color=accent(system);box(x,y,size,size,18,tint(color,22));outline(x,y,size,size,18,tint(color,60),1);
        box(x+size*.22f,y+size*.16f,size*.56f,size*.68f,6,color);box(x+size*.29f,y+size*.27f,size*.42f,size*.31f,3,BG);
        for(int i=0;i<4;i++)box(x+size*(.33f+i*.09f),y+size*.70f,size*.045f,size*.11f,1,BG);
        center(system,x+size*.5f,y+size*.49f,Math.max(10,size*.16f),color);
    }
    private int content(){float progress=Math.min(1,(now()-contentAt)/270f);float ease=1-(float)Math.pow(1-progress,3);int save=c().saveLayerAlpha(270,110,1253,640,(int)(255*ease));c().translate(0,12*(1-ease));return save;}
    void library(){
        header("小型主机模拟器");footer(true);
        box(32,118,222,516,22,0xe610192c);label("PLATFORMS",52,149,12,MUTED);label("主机空间",52,179,23,INK);
        String[] tabs={"全部","FC","SFC","GB","GBC","GBA","MD","PCE"};int selected=0;for(int i=0;i<tabs.length;i++)if(tabs[i].equals(v.consoleSystem))selected=i;
        float target=196+selected*49;if(Float.isNaN(railY))railY=target;railY+=(target-railY)*dt;box(43,railY,200,43,12,0xff203849);box(43,railY+12,3,19,2,MINT);
        for(int i=0;i<tabs.length;i++){final String tab=tabs[i];int count=0;for(ConsoleGameStore.Entry entry:v.consoleGames)if(i==0||entry.system.equals(tab))count++;float y=196+i*49;int color=i==selected?MINT:MUTED;
            label(i==0?"所有游戏":tab,60,y+28,18,color);box(192,y+10,35,24,8,i==selected?0xff315449:0xff1a263d);center(""+count,209,y+27,12,color);
            v.hit("console-tab-"+i,43,y,200,43,()->{v.consoleSystem=tab;v.consoleListPage=0;v.prefs.edit().putString("consoleLibrarySystem",tab).apply();changed();v.invalidate();});}
        int save=content();ArrayList<ConsoleGameStore.Entry> games=new ArrayList<>();for(ConsoleGameStore.Entry game:v.consoleGames)if("全部".equals(v.consoleSystem)||v.consoleSystem.equals(game.system))games.add(game);
        v.consoleListPage=Math.max(0,Math.min(v.consoleListPage,Math.max(0,(games.size()-1)/6)));int start=v.consoleListPage*6;
        box(278,118,970,110,22,0xff14233a);box(298,138,4,68,2,accent(v.consoleSystem));
        boolean running=v.host.smallConsoleRunning();label(running?"CONTINUE YOUR SESSION":"YOUR NEXT ADVENTURE",320,148,12,MINT);
        label(fit(running?v.consoleGameTitle:"全部".equals(v.consoleSystem)?"经典，即刻重启。":ConsoleHub.title(v.consoleSystem),650,30),320,184,30,INK);
        label(running?"游戏已暂停，可随时接着玩":"已收录 "+games.size()+" 款游戏   /   本地游戏库",320,209,14,MUTED);
        if(running)button("consoleResume","继续游戏  ›",1034,151,190,49,()->v.go("small-console-game"));else{cartridge(1146,135,75,v.consoleSystem.equals("全部")?"FC":v.consoleSystem);}
        button("consoleImport","＋  导入 ROM",278,244,230,54,v.host::pickSmallConsoleRom);button("consoleFolder","导入文件夹",524,244,230,54,v.host::pickSmallConsoleFolder);
        button("consoleBios","BIOS 管理",770,244,230,54,()->{v.consoleListPage=0;v.go("small-console-bios");});button("consoleSettings","主机设置  ↗",1016,244,232,54,()->{if(ConsoleHub.index(v.consoleSystem)<0)v.consoleSystem="FC";v.go("small-console-settings");});
        if(games.isEmpty()){
            box(278,316,970,266,22,0xcc111c30);outline(278,316,970,266,22,EDGE,1);
            float lift=(float)Math.sin(now()/900.0)*5;box(330,354+lift,154,154,32,0xff1a2e43);controller(355,382+lift,104,MINT);
            label(v.consoleGames.isEmpty()?"让经典，在这里相遇":"这个主机还没有游戏",533,393,28,INK);label("导入本机 ROM 或文件夹，建立你的专属游戏库。",533,430,18,MUTED);
            label("FC / SFC / GB / GBC / GBA / MD / PCE",533,460,14,MUTED);button("emptyImport","＋  导入第一款游戏",533,487,290,54,v.host::pickSmallConsoleRom);
        }else for(int i=start;i<Math.min(start+6,games.size());i++){
            ConsoleGameStore.Entry game=games.get(i);int local=i-start;float x=278+(local%3)*330,y=316+(local/3)*140;String id="console-game-"+game.id;int cardSave=begin(id,x,y,310,126);float e=energyValue(id);int color=accent(game.system);
            box(x,y,310,126,18,e>.1f?0xff203049:PANEL);outline(x,y,310,126,18,tint(color,(int)(35+e*150)),1.4f);cartridge(x+16,y+19,76,game.system);
            label(game.system+"   /   LOCAL",x+108,y+30,11,color);String title=game.title;brush.setTextSize(19);int count=brush.breakText(title,true,182,null);
            label(title.substring(0,count),x+108,y+60,19,INK);if(count<title.length())label(fit(title.substring(count),182,19),x+108,y+85,19,INK);
            label("开始游玩",x+108,y+109,13,e>.1f?MINT:MUTED);center("↗",x+282,y+108,18,color);end(cardSave);v.hit(id,x,y,310,126,()->v.host.launchSmallConsole(game));
        }
        button("consolePrev","‹",278,597,57,36,()->turnPage(-1));button("consoleNext","›",1191,597,57,36,()->turnPage(1));
        int pages=Math.max(1,(games.size()+5)/6);center(String.format(java.util.Locale.ROOT,"%02d  /  %02d",v.consoleListPage+1,pages),763,622,15,MUTED);
        label("LIBRARY  /  "+games.size(),355,621,11,MUTED);end(save);
    }
    void turnPage(int direction){int count=0;for(ConsoleGameStore.Entry game:v.consoleGames)if("全部".equals(v.consoleSystem)||v.consoleSystem.equals(game.system))count++;int pages=Math.max(1,(count+5)/6);v.consoleListPage=Math.floorMod(v.consoleListPage+direction,pages);changed();v.focus=direction<0?"consolePrev":"consoleNext";v.invalidate();}
    void filters(){
        header("画面实验室");footer(true);String selected=ConsoleFrameProcessor.normalize(v.prefs.getString("smallConsoleFilter","nearest"));
        label("选择一种风格",42,135,19,INK);label("当前："+fit(ConsoleFrameProcessor.label(selected),790,16),280,135,16,MINT);
        ArrayList<String> choices=new ArrayList<>(ConsoleFrameProcessor.FILTERS);choices.addAll(ConsoleFrameProcessor.COMPOSITE_PRESETS);
        for(int i=0;i<choices.size();i++){final String value=choices.get(i);float x=40+(i%3)*414,y=151+(i/3)*48;String id="filter-choice-"+i;int save=begin(id,x,y,398,39);boolean active=value.equals(selected);
            box(x,y,398,39,11,active?0xff22473f:PANEL);outline(x,y,398,39,11,active?MINT:EDGE,1);label(fit(ConsoleFrameProcessor.label(value),345,16),x+16,y+26,16,active?MINT:INK);if(active)center("✓",x+373,y+26,18,MINT);end(save);v.hit(id,x,y,398,39,()->{v.host.applySmallConsoleFilter(value);changed();});}
        label("自定义混合  /  依次叠加三层滤镜",42,462,18,INK);String[] keys={"smallConsoleCustom1","smallConsoleCustom2","smallConsoleCustom3"};
        for(int i=0;i<3;i++){final String key=keys[i];String value=v.prefs.getString(key,"无");button("custom-filter-"+i,(i+1)+"  /  "+("无".equals(value)?"不添加":ConsoleFrameProcessor.label(value)),40+i*414,480,398,52,()->{ArrayList<String> options=new ArrayList<>();options.add("无");options.addAll(ConsoleFrameProcessor.FILTERS);int index=Math.max(0,options.indexOf(v.prefs.getString(key,"无")));v.prefs.edit().putString(key,options.get((index+1)%options.size())).apply();v.invalidate();});}
        button("custom-filter-apply","应用混合滤镜",40,553,605,58,()->{StringBuilder chain=new StringBuilder();for(String key:keys){String value=v.prefs.getString(key,"无");if(!"无".equals(value)){if(chain.length()>0)chain.append('+');chain.append(value);}}v.host.applySmallConsoleFilter(chain.length()==0?"nearest":chain.toString());});button("filter-done","完成  ›",665,553,605-20,58,()->v.go("small-console-settings"));
    }
    void gameMenu(){
        header(fit(v.consoleGameTitle,780,27));footer(true);box(40,124,525,505,24,PANEL);label("SESSION PAUSED",64,159,13,MINT);
        box(64,180,477,297,18,BG);if(v.consoleFrame!=null&&!v.consoleFrame.isRecycled()){
            float ratio=v.consoleFrameWidth>0&&v.consoleFrameHeight>0?(float)v.consoleFrameWidth/v.consoleFrameHeight:4f/3;float w=Math.min(453,273*ratio),h=w/ratio;v.image(v.consoleFrame,302.5f-w/2,328.5f-h/2,w,h);
        }else{controller(244,270,117,MINT);center("游戏已暂停",302,428,21,MUTED);}
        label(fit(v.consoleGameTitle,450,24),64,520,24,INK);label(v.consoleSystem+"   /   "+v.consoleAspectLabel()+"   /   本地运行",64,555,16,MUTED);label("调整好状态，再出发。",64,598,16,MUTED);
        button("gameResume","继续游戏  ›",593,124,647,78,v.host::resumeSmallConsoleGame);
        row("gameAspect","画面比例",v.consoleAspectLabel(),593,220,647,()->{String[] values={"native","4:3","16:9","1:1","stretch"};String cur=v.prefs.getString("smallConsoleAspect","16:9");int i=0;for(int j=0;j<values.length;j++)if(values[j].equals(cur))i=j;v.prefs.edit().putString("smallConsoleAspect",values[(i+1)%values.length]).apply();v.invalidate();});
        row("gameSettings","主机 / 按键设置","自定义",593,302,647,()->v.go("small-console-settings"));row("gameStates","即时存档 / 读档","10 个槽位",593,384,647,()->{v.consoleStatePage=0;v.consoleSavingState=true;statesReturn("small-console-game-menu");v.go("small-console-states");});
        if(v.consoleSystem.equals("FC"))row("gameDisk","FDS 磁盘管理","换面 / 插入",593,466,647,()->{v.host.refreshConsoleDisk();v.go("small-console-disk");});
        row("gameQuit","结束游戏","退出本次会话",593,548,647,()->v.ask("结束游戏","确认结束当前游戏？请先保存进度。",new String[]{"取消","结束游戏"},new Runnable[]{()->{},v.host::exitSmallConsoleGame}));
    }
    void modalBackground(){box(204,121,872,478,26,PANEL);outline(204,121,872,478,26,0xff416376,1.5f);box(602,123,76,3,1,MINT);}
}
