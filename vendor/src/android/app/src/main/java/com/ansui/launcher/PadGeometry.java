package com.ansui.launcher;

/** Pure geometry shared by painting and hit-testing. All body coordinates are source-image pixels. */
final class PadGeometry {
    static final int COUNT=18;
    static final float SCREEN_LEFT=340,SCREEN_TOP=78,SCREEN_RIGHT=1540,SCREEN_BOTTOM=753;
    static final int[] CODES={106,107,21,19,22,20,96,97,99,100,102,120,109,108,103,110,104,105};
    static final String[] LABELS={"L3","R3","LEFT","UP","RIGHT","DOWN","A","B","X","Y","L","CAPTURE","−","+","R","HOME","L2","R2"};
    // Independent lower-side clusters, shoulder keys outside the status-bar region, utilities at bottom centre.
    static final float[][] DEFAULT={
        {110,393},{1170,393},
        {54,558},{110,502},{166,558},{110,614},
        {1226,558},{1170,614},{1170,502},{1114,558},
        {78,168},{582,680},{494,680},{786,680},{1202,168},{698,680},{78,237},{1202,237}
    };
    static final float[][] BODY={
        {143,216,67},{1714,442,67},
        {79,442,31},{143,382,31},{208,442,31},{143,503,31},
        {1779,216,31},{1714,277,31},{1714,156,31},{1649,216,31},
        {114,32,24},{188,596,27},{225,92,23},{1632,92,23},{1744,32,24},{1669,596,34},
        {110,700,28},{1748,700,28}
    };
    static float clampBodySize(float multiplier){return Math.max(.55f,Math.min(1.8f,multiplier));}
    static float scaledBodyRadius(int i,float multiplier){return BODY[i][2]<=0?0:BODY[i][2]*clampBodySize(multiplier);}
    static float baseX(float referenceX,float logicalWidth){
        if(referenceX<320)return referenceX;
        if(referenceX>960)return logicalWidth-(1280-referenceX);
        return referenceX+(logicalWidth-1280)/2;
    }
    static float baseY(float referenceY,float logicalHeight){return referenceY>600?logicalHeight-(720-referenceY):referenceY;}
    static int bodyHit(float x,float y){return bodyHit(x,y,BODY);}
    static float bodyX(int i, float[][] body){return body[i][0];}
    static float bodyY(int i, float[][] body){return body[i][1];}
    static float bodyRadius(int i, float[][] body){return body[i][2];}
    static boolean bodyContains(int i,float x,float y,float[][] body){
        float r=bodyRadius(i,body); if(r<=0)return false;
        float dx=x-bodyX(i,body),dy=y-bodyY(i,body);
        if(i==10||i==14||i==16||i==17)return Math.abs(dx)<=r*1.5f&&Math.abs(dy)<=r*.85f;
        if(i==11)return Math.abs(dx)<=r&&Math.abs(dy)<=r;
        if(i==12)return Math.abs(dx)<=r&&Math.abs(dy)<=Math.max(8,r*.48f);
        if(i==13)return (Math.abs(dx)<=r&&Math.abs(dy)<=Math.max(8,r*.35f))||(Math.abs(dx)<=Math.max(8,r*.35f)&&Math.abs(dy)<=r);
        return dx*dx+dy*dy<=r*r;
    }
    static int bodyHit(float x,float y,float[][] body){
        for(int i=0;i<COUNT;i++) if(bodyContains(i,x,y,body)) return i;
        return -1;
    }
    static boolean stickCenter(float dx,float dy,float radius){return dx*dx+dy*dy<=radius*radius*.16f;}
    static float stickVisualTravel(float radius){return radius*.82f;}
    static float[] stickDisplacement(float x,float y,float travel){
        float length=(float)Math.hypot(x,y),amount=Math.min(1f,length),divisor=Math.max(1f,length);
        return new float[]{x/divisor*travel*amount,y/divisor*travel*amount};
    }
    static float stickColumnLength(float shiftX,float shiftY){return (float)Math.hypot(shiftX,shiftY);}
    static float[] stickTilt(float x,float y){
        float length=(float)Math.hypot(x,y),divisor=Math.max(1f,length);
        x/=divisor;y/=divisor;
        float amount=Math.min(1f,length);
        return new float[]{x,y,amount>.001f?(float)Math.toDegrees(Math.atan2(y,x)):0f,1f-.26f*amount};
    }
    static boolean animationSettled(float pressure,boolean down,float x,float y,float targetX,float targetY){
        return Math.abs(pressure-(down?1f:0f))<.012f&&Math.abs(x-targetX)<.1f&&Math.abs(y-targetY)<.1f;
    }
}