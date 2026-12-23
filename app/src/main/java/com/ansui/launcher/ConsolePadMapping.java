package com.ansui.launcher;

import java.util.LinkedHashMap;
import java.util.Map;

/** User-customizable mapping from Ansui's shared chassis/virtual pad IDs to core button bits. */
final class ConsolePadMapping {
    static final String[] CONTROL_IDS = {"LEFT", "UP", "RIGHT", "DOWN", "A", "B", "X", "Y", "L", "R", "SELECT", "START"};
    static final String[] CONTROL_LABELS = {"方向左", "方向上", "方向右", "方向下", "机身 A", "机身 B", "机身 X", "机身 Y", "肩键 L", "肩键 R", "− / Select", "+ / Start"};
    private final String system;
    private final Map<String, Integer> bits = new LinkedHashMap<>();
    ConsolePadMapping(String system) { this.system=system; reset(); }
    synchronized void reset() {
        bits.clear();
        set("LEFT",6); set("UP",4); set("RIGHT",7); set("DOWN",5);
        switch(system) {
            case "MD":
                set("A",0); set("B",1); set("X",8); set("Y",9); set("L",10); set("R",11); set("SELECT",2); set("START",3); break;
            case "PCE":
                set("A",8); set("B",0); set("X",9); set("Y",1); set("L",10); set("R",11); set("SELECT",2); set("START",3); break;
            case "SFC":
                set("A",8); set("B",0); set("X",9); set("Y",1); set("L",10); set("R",11); set("SELECT",2); set("START",3); break;
            case "GBA":
                set("A",8); set("B",0); set("X",0); set("Y",0); set("L",10); set("R",11); set("SELECT",2); set("START",3); break;
            case "GB":case "GBC":
                set("A",8); set("B",0); set("X",0); set("Y",0); set("L",0); set("R",0); set("SELECT",2); set("START",3); break;
            default:
                set("A",8); set("B",0); set("X",0); set("Y",0); set("L",0); set("R",0); set("SELECT",2); set("START",3);
        }
    }
    private void set(String id,int bit) { bits.put(id,1<<bit); }
    synchronized int get(String id) { return bits.getOrDefault(id,0); }
    synchronized void setMask(String id,int mask){if(bits.containsKey(id))bits.put(id,mask);}
    synchronized void cycle(String id) {
        int[] choices;
        if (id.equals("LEFT")) choices=new int[]{0,1<<6,1<<4,1<<5,1<<7};
        else if (id.equals("RIGHT")) choices=new int[]{0,1<<7,1<<4,1<<5,1<<6};
        else if (id.equals("UP")) choices=new int[]{0,1<<4,1<<5,1<<6,1<<7};
        else if (id.equals("DOWN")) choices=new int[]{0,1<<5,1<<4,1<<6,1<<7};
        else if (id.equals("SELECT")) choices=new int[]{0,1<<2,1<<3};
        else if (id.equals("START")) choices=new int[]{0,1<<3,1<<2};
        else if ("MD".equals(system)) choices=new int[]{0,1<<0,1<<1,1<<8,1<<9,1<<10,1<<11};
        else if ("PCE".equals(system)) choices=new int[]{0,1<<0,1<<8,1<<1,1<<9,1<<10,1<<11};
        else choices=new int[]{0,1<<0,1<<8,1<<1,1<<9,1<<10,1<<11};
        int current=get(id),at=-1;for(int i=0;i<choices.length;i++)if(current==choices[i]){at=i;break;}bits.put(id,choices[(at+1)%choices.length]);
    }
    synchronized String describe(String id) {
        int value=get(id); if(value==0)return "未绑定";
        int bit=Integer.numberOfTrailingZeros(value);
        String[] names="MD".equals(system)?new String[]{"A","B","Select","Start","上","下","左","右","X","Y","L","R"}:new String[]{"B","Y","Select","Start","上","下","左","右","A","X","L","R"};
        return bit<names.length?names[bit]:"按键";
    }
    int combined() { int value=0; for(int b:bits.values())value|=b;return value; }
    static String controlForPad(int id) {
        switch(id) {
            case 2:return "LEFT"; case 3:return "UP"; case 4:return "RIGHT"; case 5:return "DOWN";
            case 6:return "A"; case 7:return "B"; case 8:return "X"; case 9:return "Y";
            case 10:case 16:return "L"; case 14:case 17:return "R"; case 12:return "SELECT"; case 13:return "START";
            default:return null;
        }
    }
    static int padIdForKey(int keyCode) {
        for(int i=0;i<Pad.CODES.length;i++)if(Pad.CODES[i]==keyCode)return i;
        switch(keyCode){case android.view.KeyEvent.KEYCODE_DPAD_LEFT:return 2;case android.view.KeyEvent.KEYCODE_DPAD_UP:return 3;case android.view.KeyEvent.KEYCODE_DPAD_RIGHT:return 4;case android.view.KeyEvent.KEYCODE_DPAD_DOWN:return 5;case android.view.KeyEvent.KEYCODE_BUTTON_A:case android.view.KeyEvent.KEYCODE_ENTER:case android.view.KeyEvent.KEYCODE_DPAD_CENTER:return 6;case android.view.KeyEvent.KEYCODE_BUTTON_B:case android.view.KeyEvent.KEYCODE_ESCAPE:return 7;case android.view.KeyEvent.KEYCODE_BUTTON_X:return 8;case android.view.KeyEvent.KEYCODE_BUTTON_Y:return 9;case android.view.KeyEvent.KEYCODE_BUTTON_L1:return 10;case android.view.KeyEvent.KEYCODE_BUTTON_R1:return 14;case android.view.KeyEvent.KEYCODE_BUTTON_SELECT:return 12;case android.view.KeyEvent.KEYCODE_BUTTON_START:return 13;default:return -1;}
    }
}
