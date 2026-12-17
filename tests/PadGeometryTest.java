package com.ansui.launcher;

/** Runs on the host JVM: protects shared shell touch geometry from screen/input overlap. */
public final class PadGeometryTest {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    public static void main(String[] args) {
        check(PadGeometry.COUNT == 18, "Both sticks, d-pad, face, shoulder and utility controls are required");
        check(PadGeometry.BODY.length == PadGeometry.COUNT, "Body controls missing");
        check(PadGeometry.DEFAULT.length == PadGeometry.COUNT, "Floating controls missing");
        check(PadGeometry.CODES[0] == 106, "L3 must map to Android gamepad left-stick click");
        check(PadGeometry.CODES[1] == 107, "R3 must map to Android gamepad right-stick click");
        check(PadGeometry.CODES[11] == 120 && PadGeometry.CODES[12] == 109 && PadGeometry.CODES[13] == 108,
                "Capture/Minus/Plus must map to SYSRQ/SELECT/START, not keyboard symbols");
        check(PadGeometry.LABELS[10].equals("L") && PadGeometry.LABELS[14].equals("R"),
                "L and R shoulder controls must be present");
        for (int i = 0; i < PadGeometry.COUNT; i++) {
            float[] body = PadGeometry.BODY[i];
            float x = body[0], y = body[1];
            if (i == 10 || i == 14) y = 12; // Narrow visible L/R silhouettes.
            check(PadGeometry.bodyHit(x, y) == i, "Shell control is unreachable: " + PadGeometry.LABELS[i]);
            float[] floating = PadGeometry.DEFAULT[i];
            check(floating[0] >= 0 && floating[0] <= 1280 && floating[1] >= 0 && floating[1] <= 720,
                "Floating control lies outside the logical viewport: " + PadGeometry.LABELS[i]);
            for (int j = i + 1; j < PadGeometry.COUNT; j++)
                check(PadGeometry.CODES[i] != PadGeometry.CODES[j], "Duplicate Android button code");
        }
        for (int y = (int)PadGeometry.SCREEN_TOP; y < PadGeometry.SCREEN_BOTTOM; y += 8)
            for (int x = (int)PadGeometry.SCREEN_LEFT; x < PadGeometry.SCREEN_RIGHT; x += 8)
                check(PadGeometry.bodyHit(x, y) == -1, "A shell control captures a game touchscreen point");
        float[][] moved = new float[PadGeometry.COUNT][3];
        for (int i = 0; i < PadGeometry.COUNT; i++) moved[i] = PadGeometry.BODY[i].clone();
        moved[6][0] = 1300; moved[6][1] = 300; moved[6][2] = 42;
        check(PadGeometry.bodyHit(1300, 300, moved) == 6, "Moved body control is not hit-testable");
        check(PadGeometry.bodyHit(PadGeometry.BODY[6][0], PadGeometry.BODY[6][1], moved) != 6,
            "Old body position remains active after moving control");
        check(PadGeometry.clampBodySize(.1f) == .55f, "Body size lower bound changed");
        check(PadGeometry.clampBodySize(3f) == 1.8f, "Body size upper bound changed");
        check(PadGeometry.scaledBodyRadius(6, 1.5f) == PadGeometry.BODY[6][2] * 1.5f,
            "Scaled body radius mismatch");
        check(PadGeometry.bodyHit(-50, 400) == -1, "Offscreen point captured");
        check(PadGeometry.bodyHit(1900, 400) == -1, "Offscreen point captured");
        moved[10][0]=700;moved[10][1]=400;moved[10][2]=36;
        check(PadGeometry.bodyHit(750,400,moved)==10,"Shoulder skin width is outside its touch bounds");
        check(PadGeometry.bodyHit(114,32,moved)!=10,"Original L hit area persisted after relocation");
        check(PadGeometry.stickCenter(0,0,67),"Stick center click missing");
        check(!PadGeometry.stickCenter(40,0,67),"Stick edge must not trigger L3/R3");
        float[] neutral=PadGeometry.stickTilt(0,0),east=PadGeometry.stickTilt(1,0),west=PadGeometry.stickTilt(-1,0),north=PadGeometry.stickTilt(0,-1),south=PadGeometry.stickTilt(0,1);
        float[] shiftE=PadGeometry.stickDisplacement(1,0,22),shiftW=PadGeometry.stickDisplacement(-1,0,22),shiftN=PadGeometry.stickDisplacement(0,-1,22);
        check(shiftE[0]>20&&Math.abs(shiftE[1])<.01f&&shiftW[0]<-20&&shiftN[1]<-20,"The whole shell stick must shift in its tilt direction");
        check(PadGeometry.stickColumnLength(shiftE[0],shiftE[1])>20,"Tilted stick needs a visible connecting column");
        float visualTravel=PadGeometry.stickVisualTravel(67f);
        float[] visibleShift=PadGeometry.stickDisplacement(1f,0f,visualTravel);
        check(visibleShift[0]>50f,"Stick cap must move far enough to expose the dark pivot socket");
        check(neutral[3]==1,"Neutral stick must not be flattened");
        check(east[0]==1&&west[0]==-1&&north[1]==-1&&south[1]==1,"Tilt direction lost its sign");
        check(Math.abs(east[2])<.001&&Math.abs(Math.abs(west[2])-180)<.001&&north[2]==-90&&south[2]==90,"Flattening axis must track every direction");
        check(east[3]==west[3]&&east[3]<1&&east[3]>.5f,"Flattening must preserve a visible cap");
        check(Math.abs(PadGeometry.stickTilt(3,4)[0]-.6f)<.001&&Math.abs(PadGeometry.stickTilt(3,4)[1]-.8f)<.001,"Diagonal stick vector must normalize");
        check(PadGeometry.SCREEN_LEFT==340&&PadGeometry.SCREEN_TOP==78&&PadGeometry.SCREEN_RIGHT==1540&&PadGeometry.SCREEN_BOTTOM==753,"Aperture must use the enlarged visible shell screen bounds");
        float pressure=0,axisX=0,axisY=0;
        for(int frame=0;frame<32;frame++){pressure+=(1-pressure)*.46f;axisX+=(26-axisX)*.42f;axisY+=(-26-axisY)*.42f;}
        check(PadGeometry.animationSettled(pressure,true,axisX,axisY,26,-26),"Held joystick must stop requesting redraws once settled");
        check(!PadGeometry.animationSettled(0,true,0,0,26,0),"Changing input still needs animation frames");
        for(int frame=0;frame<32;frame++){pressure+=(0-pressure)*.46f;axisX+=(0-axisX)*.42f;axisY+=(0-axisY)*.42f;}
        check(PadGeometry.animationSettled(pressure,false,axisX,axisY,0,0),"Released joystick must become idle");
        System.out.println("PASS: controller mapping, skin geometry, tilt direction, center click area and idle redraw regression");
    }
}
