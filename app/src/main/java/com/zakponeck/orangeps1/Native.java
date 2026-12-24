package com.zakponeck.orangeps1;
import java.nio.ByteBuffer;
public class Native {
    static { System.loadLibrary("orange"); }
    public static native boolean loadCore(String corePath, String systemDir, String saveDir);
    public static native boolean loadGame(String romPath);
    public static native void runFrame();
    public static native int copyFrame(ByteBuffer buffer);
    public static native long frameSeq(); // frames nuevos presentados (sin duplicados)
    public static native int sampleRate();
    public static native int fpsX100();
    public static native int drainAudio(short[] out);
    public static native void setAudioOccupancy(int percent, boolean underrun);
    public static native void setButton(int id, boolean pressed);
    public static native void setButtonPort(int port, int id, boolean pressed);
    public static native void reset();
    public static native byte[] serialize();
    public static native boolean unserialize(byte[] data);
    public static native byte[] getSaveRam();
    public static native void setSaveRam(byte[] data);
    public static native boolean setCheat(int index, boolean enabled, String code);
    public static native void resetCheats();
    public static native void unload();
    public static native void setAnalog(int port,int index,int x,int y);
    public static native void setMouse(int port,int dx,int dy,boolean left,boolean right);
    public static native void setLightgun(int port,int x,int y,boolean trigger);
    public static native void setControllerDevice(int port,int device);
    public static native void setCoreOption(String key,String value);
    // Libretro joypad ids; en PS1: B=Cruz, A=Circulo, Y=Cuadrado, X=Triangulo
    public static final int CRUZ=0,CUADRADO=1,SELECT=2,START=3,UP=4,DOWN=5,LEFT=6,RIGHT=7,
        CIRCULO=8,TRIANGULO=9,L1=10,R1=11,L2=12,R2=13,L3=14,R3=15;
    public static final int DEV_STANDARD=1,DEV_DUALSHOCK=517,DEV_ANALOG=261;
}
