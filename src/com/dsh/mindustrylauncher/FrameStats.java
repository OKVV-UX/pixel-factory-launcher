package com.dsh.mindustrylauncher;

import java.util.Locale;

/** 载体渲染钩子：由覆盖版 Renderer.draw() 在帧首/帧尾调用，统计真实渲染帧率与帧时间。 */
public class FrameStats{
    private static final Object LOCK = new Object();
    private static long frameStartNs;
    private static long windowStartNs;
    private static long windowFrames;
    private static long windowSumNs;
    private static long windowMaxNs;
    private static long windowJank;
    private static volatile String lastText = "fps=0.0 avg=0.0ms max=0.0ms jank=0 frames=0";

    public static void beginFrame(){
        frameStartNs = System.nanoTime();
        try{ GLCache.beginFrame(); }catch(Throwable ignored){}
    }

    public static void endFrame(){
        long now = System.nanoTime();
        long dt = now - frameStartNs;
        if(dt < 0 || dt > 5_000_000_000L) dt = 0;
        synchronized(LOCK){
            if(windowStartNs == 0) windowStartNs = now;
            windowFrames++;
            windowSumNs += dt;
            if(dt > windowMaxNs) windowMaxNs = dt;
            if(dt > 33_000_000L) windowJank++;
            long elapsed = now - windowStartNs;
            if(elapsed >= 1_000_000_000L && windowFrames > 0){
                double fps = windowFrames * 1_000_000_000.0 / elapsed;
                double avg = windowSumNs / 1_000_000.0 / windowFrames;
                double max = windowMaxNs / 1_000_000.0;
                lastText = String.format(Locale.US, "fps=%.1f avg=%.1fms max=%.1fms jank=%d frames=%d", fps, avg, max, windowJank, windowFrames);
                windowStartNs = now;
                windowFrames = 0;
                windowSumNs = 0;
                windowMaxNs = 0;
                windowJank = 0;
            }
        }
    }

    public static String snapshot(){
        return lastText;
    }
}
