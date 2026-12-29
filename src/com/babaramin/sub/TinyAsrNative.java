package com.babaramin.sub;

public class TinyAsrNative {
    static {
        System.loadLibrary("tinyasr_jni");
    }

    public static native long nativeLoad(String asrPath, String vadPath);
    public static native void nativeFree(long handle);
    public static native String nativeTranscribe(long handle, String lang, float[] pcm16k);
}
