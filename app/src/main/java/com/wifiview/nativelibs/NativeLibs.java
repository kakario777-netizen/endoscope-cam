package com.wifiview.nativelibs;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.graphics.Bitmap;

import java.io.File;

/**
 * 와이파이 귀이개용 연결 다리.
 * 영상 해독 라이브러리는 폰에 설치된 iTiMO 앱에 들어 있는 것을 그대로 불러 쓴다
 * (이 저장소에는 그 파일을 넣지 않음).
 */
public class NativeLibs {
    public static final String ITIMO_PACKAGE = "com.molink.john.itimo";
    private static final String LIB_NAME = "libmlcamera-2.5.so";
    private static boolean loaded = false;

    private long mNativePtr;

    /** 0 = 성공, 1 = iTiMO 앱 없음, 2 = 라이브러리 불러오기 실패 */
    public static synchronized int load(Context ctx) {
        if (loaded) return 0;
        ApplicationInfo ai;
        try {
            ai = ctx.getPackageManager().getApplicationInfo(ITIMO_PACKAGE, 0);
        } catch (Exception e) {
            return 1;
        }
        File f = new File(ai.nativeLibraryDir, LIB_NAME);
        if (!f.exists()) return 2;
        try {
            System.load(f.getAbsolutePath());
            loaded = true;
            return 0;
        } catch (Throwable t) {
            return 2;
        }
    }

    public NativeLibs() {
        mNativePtr = nativeCreateCamera();
    }

    public boolean startPreview() {
        return startPreviewDual(mNativePtr, 7060, 8031);
    }

    public void stopPreview() {
        nativeStopPreview(mNativePtr);
    }

    public int getVideoFormat(StreamSelf.VideoParams p) {
        return nativeGetVideoFormat(mNativePtr, p);
    }

    public byte[] getOneFrameBuffer() {
        return nativeGetFrameBuffer(mNativePtr);
    }

    public int drawYUV2ARGB(Bitmap bmp) {
        return nativeYUV2ABGR(mNativePtr, bmp);
    }

    public void destroyCamera() {
        if (mNativePtr != 0) nativeDestroyCamera(mNativePtr);
        mNativePtr = 0;
    }

    private static native long nativeCreateCamera();
    private static native void nativeDestroyCamera(long ptr);
    private static native boolean startPreviewDual(long ptr, int cmdPort, int dataPort);
    private static native void nativeStopPreview(long ptr);
    private static native int nativeGetVideoFormat(long ptr, StreamSelf.VideoParams p);
    private static native byte[] nativeGetFrameBuffer(long ptr);
    private static native int nativeYUV2ABGR(long ptr, Bitmap bmp);
    public static native int nativeCmdSendSwitchLamp();
}
