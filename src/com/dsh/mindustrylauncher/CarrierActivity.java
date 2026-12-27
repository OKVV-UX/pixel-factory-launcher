package com.dsh.mindustrylauncher;

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.content.res.AssetManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.opengl.GLSurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import dalvik.system.DexClassLoader;

import java.io.*;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** 载体入口：在 :game 进程里把导入的 Mindustry APK 的 dex / assets / 原生库注入宿主后启动游戏 Activity。 */
public class CarrierActivity extends Activity{
    private float resScale = 1f;
    private boolean pinBigcore = false;
    private boolean glCacheEnabled = true;
    private boolean safeMode = false;
    private int overrideMask = 7;
    private String targetClass = "mindustry.android.AndroidLauncher";
    private String targetPkg = "";
    private String targetVersion = "";
    private String activeOverride = "none";
    private int appliedW, appliedH;
    private String aspectRatio = "16:9";
    private int aspectW = -1, aspectH = -1;
    private String appliedAspectSpec = "";
    private boolean gameLockLandscape = false;
    private boolean portraitLocked = false;
    private boolean orientationLogged = false;
    private Handler orientationHandler;
    private Runnable orientationWatchRunnable;
    private Activity currentTargetActivity;

    private native static int nativePinTid(int tid);
    private native static int nativeBigCoreCount();
    private int bigCoreCount = -1;

    @Override
    protected void onCreate(Bundle savedInstanceState){
        super.onCreate(savedInstanceState);
        try{ setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE); }catch(Throwable ignored){}
        try{ resScale = getIntent().getFloatExtra("res_scale", 1f); }catch(Throwable ignored){}
        try{ pinBigcore = getIntent().getBooleanExtra("pin_bigcore", false); }catch(Throwable ignored){}
        try{ glCacheEnabled = getIntent().getBooleanExtra("gl_cache", true); }catch(Throwable ignored){}
        try{ safeMode = getIntent().getBooleanExtra("safe_mode", false); }catch(Throwable ignored){}
        try{ overrideMask = getIntent().getIntExtra("ovr_mask", 7); }catch(Throwable ignored){}
        try{ String ar = getIntent().getStringExtra("aspect_ratio"); if(ar != null) aspectRatio = ar; }catch(Throwable ignored){}
        if(overrideMask < 0) overrideMask = 0;
        if(overrideMask > 7) overrideMask = 7;
        if(resScale > 1f) resScale = 1f;
        if(resScale < 0.35f) resScale = 0.35f;
        TextView tv = new TextView(this);
        tv.setText("正在通过载体加载安装包...");
        tv.setTextColor(Color.WHITE);
        tv.setBackgroundColor(Color.BLACK);
        tv.setTextSize(15);
        tv.setPadding(40, 100, 40, 40);
        setContentView(tv);
        try{
            String apkPath = getIntent().getStringExtra("apk_path");
            if(apkPath == null || apkPath.isEmpty()) throw new Exception("缺少安装包路径");
            File apk = new File(apkPath);
            if(!apk.isFile()) throw new Exception("安装包不存在: " + apkPath);
            targetVersion = getIntent().getStringExtra("target_version");
            if(targetVersion == null) targetVersion = "";
            targetPkg = getIntent().getStringExtra("target_pkg");
            if(targetPkg == null) targetPkg = "";
            appendEvent("carrier.inject pkg=" + targetPkg + " ver=" + targetVersion + " safe=" + safeMode + " mask=" + overrideMask + " glcache=" + glCacheEnabled);
            injectDex(apk, targetVersion, targetPkg);
            loadNatives(apk);
            mountAssets(apk);
            String cls = getIntent().getStringExtra("activity_class");
            if(cls == null || cls.isEmpty()) cls = "mindustry.android.AndroidLauncher";
            targetClass = cls;
            GLCache.setEnabled(glCacheEnabled);
            setupGlCacheLifecycle();
            setupRenderScale();
            installCrashHandler();
            gameLockLandscape = readGameLandscapeSetting();
            portraitLocked = isSystemPortraitLocked();
            appendEvent("orientation detect gameLandscape=" + gameLockLandscape + " portraitLocked=" + portraitLocked);
            Intent i = new Intent();
            i.setClassName(this, cls);
            i.putExtras(getIntent());
            i.removeExtra("apk_path");
            i.removeExtra("activity_class");
            try{
                File dir = getExternalFilesDir(null);
                if(dir != null) new File(dir, "carrier_error.txt").delete();
            }catch(Throwable ignored){}
            startActivity(i);
            startBigCorePin();
            startPerfProbe();
            finish();
        }catch(Throwable t){
            StringBuilder sb = new StringBuilder("载体加载失败:\n").append(t).append("\n");
            for(StackTraceElement e : t.getStackTrace()) sb.append(e).append("\n");
            tv.setText(sb.toString());
            writeCrash("载体加载失败", t);
        }
    }



    private boolean loadOptLibrary(){
        try{
            File dir = new File(getFilesDir(), "carrier_opt");
            dir.mkdirs();
            File out = new File(dir, "libcarrier_opt.so");
            try(InputStream in = getAssets().open("carrier/libcarrier_opt.so"); OutputStream os = new FileOutputStream(out)){
                byte[] buf = new byte[8192];
                int r;
                while((r = in.read(buf)) > 0) os.write(buf, 0, r);
            }
            System.load(out.getAbsolutePath());
            try{ bigCoreCount = nativeBigCoreCount(); }catch(Throwable ignored){}
            return true;
        }catch(Throwable t){
            Log.w("Carrier", "big-core native load failed: " + t);
            return false;
        }
    }

    private void startBigCorePin(){
        if(!pinBigcore) return;
        if(!loadOptLibrary()) return;
        Thread t = new Thread(() -> {
            while(true){
                try{
                    File[] tasks = new File("/proc/self/task").listFiles();
                    if(tasks != null){
                        for(File tf : tasks){
                            String comm = readSmall(new File(tf, "comm")).trim();
                            if(comm.equals("GLThread") || comm.equals("main") || comm.equals("RenderThread")){
                                try{
                                    int tid = Integer.parseInt(tf.getName());
                                    nativePinTid(tid);
                                    android.os.Process.setThreadPriority(tid,
                                        comm.equals("main") ? android.os.Process.THREAD_PRIORITY_FOREGROUND : android.os.Process.THREAD_PRIORITY_DISPLAY);
                                }catch(Throwable ignored){}
                            }
                        }
                    }
                    Thread.sleep(1500);
                }catch(Throwable ignored){
                    try{ Thread.sleep(1500); }catch(Throwable ignored2){}
                }
            }
        }, "CarrierBigCore");
        t.setDaemon(true);
        t.start();
    }



    private void installCrashHandler(){
        try{
            final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler(){
                @Override public void uncaughtException(Thread t, Throwable e){
                    try{
                        writeCrash("游戏进程未捕获异常 thread=" + (t == null ? "?" : t.getName()), e);
                    }catch(Throwable ignored){}
                    if(prev != null){
                        prev.uncaughtException(t, e);
                    }else{
                        try{ android.os.Process.killProcess(android.os.Process.myPid()); }catch(Throwable ignored){}
                        System.exit(10);
                    }
                }
            });
        }catch(Throwable ignored){}
    }

    private void writeCrash(String title, Throwable e){
        try{
            StringBuilder sb = new StringBuilder();
            sb.append(title).append("\n");
            sb.append("carrier=9.0\n");
            sb.append("target=").append(targetPkg).append(" version=").append(targetVersion)
              .append(" override=").append(activeOverride).append("\n");
            sb.append("device=").append(Build.MANUFACTURER).append(" ").append(Build.MODEL)
              .append(" android=").append(Build.VERSION.RELEASE).append(" sdk=").append(Build.VERSION.SDK_INT).append("\n");
            Throwable cur = e;
            int depth = 0;
            while(cur != null && depth < 8){
                if(depth > 0) sb.append("\nCaused by: ");
                sb.append(cur).append("\n");
                for(StackTraceElement el : cur.getStackTrace()) sb.append("  at ").append(el).append("\n");
                cur = cur.getCause();
                depth++;
            }
            File dir = getExternalFilesDir(null);
            if(dir != null){
                if(!dir.exists()) dir.mkdirs();
                try(OutputStream os = new FileOutputStream(new File(dir, "carrier_error.txt"))){
                    os.write(sb.toString().getBytes("UTF-8"));
                }
                if(activeOverride != null && !activeOverride.isEmpty() && !"none".equals(activeOverride)){
                    try(OutputStream os = new FileOutputStream(new File(dir, "carrier_override_failed.txt"))){
                        os.write(activeOverride.getBytes("UTF-8"));
                    }
                }
            }
            Log.e("Carrier", sb.toString());
        }catch(Throwable ignored){}
    }

    private void setupGlCacheLifecycle(){
        try{
            getApplication().registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks(){
                private boolean isTarget(Activity a){
                    if(a == null || a == CarrierActivity.this) return false;
                    return targetClass != null && targetClass.equals(a.getClass().getName());
                }
                @Override public void onActivityCreated(Activity a, Bundle b){
                    if(isTarget(a)){ appendEvent("target.created"); enforceLandscape(a); }
                }
                @Override public void onActivityStarted(Activity a){
                    if(isTarget(a)){ appendEvent("target.started"); enforceLandscape(a); }
                }
                @Override public void onActivityResumed(Activity a){
                    if(isTarget(a)){ appendEvent("target.resumed"); enforceLandscape(a); startOrientationWatch(a); }
                }
                @Override public void onActivityPaused(Activity a){
                    if(isTarget(a)){ GLCache.clear(); appendEvent("target.paused"); }
                }
                @Override public void onActivityStopped(Activity a){
                    if(isTarget(a)){ GLCache.clear(); appendEvent("target.stopped"); stopOrientationWatch(); }
                }
                @Override public void onActivitySaveInstanceState(Activity a, Bundle b){}
                @Override public void onActivityDestroyed(Activity a){
                    if(isTarget(a)){ GLCache.clear(); appendEvent("target.destroyed"); stopOrientationWatch(); }
                }
            });
        }catch(Throwable ignored){}
    }

    private void appendEvent(String ev){
        try{
            File dir = getExternalFilesDir(null);
            if(dir == null) return;
            if(!dir.exists()) dir.mkdirs();
            File log = new File(dir, "carrier_perf.log");
            String line = "# event " + new java.util.Date() + " " + ev + "\n";
            try(FileOutputStream fos = new FileOutputStream(log, true)){
                fos.write(line.getBytes("UTF-8"));
            }
        }catch(Throwable ignored){}
    }

    /** 读取游戏内“锁定横屏”设置（settings.bin 的 landscape 项）。 */
    private boolean readGameLandscapeSetting(){
        try{
            File dir = getExternalFilesDir(null);
            if(dir == null) return false;
            File f = new File(dir, "settings.bin");
            if(!f.isFile()) return false;
            LinkedHashMap<String, SettingsBin.Val> map = SettingsBin.read(f);
            SettingsBin.Val v = map.get("landscape");
            return v != null && v.value instanceof Boolean && ((Boolean)v.value).booleanValue();
        }catch(Throwable t){
            return false;
        }
    }

    /** 检测系统是否处于竖屏锁定（自动旋转关闭且用户旋转方向为竖屏）。 */
    private boolean isSystemPortraitLocked(){
        try{
            int auto = android.provider.Settings.System.getInt(getContentResolver(), android.provider.Settings.System.ACCELEROMETER_ROTATION, 1);
            if(auto != 0) return false;
            int user = android.provider.Settings.System.getInt(getContentResolver(), android.provider.Settings.System.USER_ROTATION, android.view.Surface.ROTATION_0);
            return user == android.view.Surface.ROTATION_0 || user == android.view.Surface.ROTATION_180;
        }catch(Throwable t){
            try{
                int rot = getWindowManager().getDefaultDisplay().getRotation();
                return rot == android.view.Surface.ROTATION_0 || rot == android.view.Surface.ROTATION_180;
            }catch(Throwable t2){
                return false;
            }
        }
    }

    /** 强制目标游戏 Activity 保持横屏，避免竖屏锁定时画面缩成中间一条/两片。 */
    private void enforceLandscape(Activity a){
        try{
            if(a == null) return;
            boolean portrait = a.getResources().getConfiguration().orientation != android.content.res.Configuration.ORIENTATION_LANDSCAPE;
            if(!portrait && !gameLockLandscape && !portraitLocked) return;
            if(a.getRequestedOrientation() != android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE){
                a.setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
                if(!orientationLogged){
                    orientationLogged = true;
                    appendEvent("orientation.enforce gameLandscape=" + gameLockLandscape + " portraitLocked=" + portraitLocked + " wasPortrait=" + portrait);
                }
            }
        }catch(Throwable ignored){}
    }

    private void startOrientationWatch(final Activity a){
        try{
            stopOrientationWatch();
            currentTargetActivity = a;
            orientationHandler = new Handler(Looper.getMainLooper());
            orientationWatchRunnable = new Runnable(){
                public void run(){
                    Activity cur = currentTargetActivity;
                    if(cur == null || cur.isFinishing() || cur.isDestroyed()) return;
                    enforceLandscape(cur);
                    if(orientationHandler != null){
                        orientationHandler.postDelayed(this, 700);
                    }
                }
            };
            orientationHandler.postDelayed(orientationWatchRunnable, 400);
        }catch(Throwable ignored){}
    }

    private void stopOrientationWatch(){
        try{
            if(orientationHandler != null && orientationWatchRunnable != null){
                orientationHandler.removeCallbacks(orientationWatchRunnable);
            }
        }catch(Throwable ignored){}
        orientationHandler = null;
        orientationWatchRunnable = null;
        currentTargetActivity = null;
    }

    private void setupRenderScale(){
        try{
            getApplication().registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks(){
                @Override public void onActivityCreated(Activity a, Bundle b){}
                @Override public void onActivityStarted(Activity a){}
                @Override public void onActivityResumed(Activity a){
                    if(a == CarrierActivity.this) return;
                    String n = a.getClass().getName();
                    if(targetClass != null && !targetClass.equals(n)) return;
                    Handler h = new Handler(Looper.getMainLooper());
                    h.postDelayed(() -> applyRenderScale(a), 300);
                    h.postDelayed(() -> applyRenderScale(a), 800);
                    h.postDelayed(() -> applyRenderScale(a), 1600);
                    h.postDelayed(() -> applyRenderScale(a), 3000);
                }
                @Override public void onActivityPaused(Activity a){}
                @Override public void onActivityStopped(Activity a){}
                @Override public void onActivitySaveInstanceState(Activity a, Bundle b){}
                @Override public void onActivityDestroyed(Activity a){}
            });
        }catch(Throwable ignored){}
    }

    private void applyRenderScale(Activity a){
        try{
            if(a.getResources().getConfiguration().orientation != android.content.res.Configuration.ORIENTATION_LANDSCAPE){
                enforceLandscape(a);
                return;
            }
            View root = a.getWindow().getDecorView();
            GLSurfaceView gl = findGlSurface(root);
            if(gl == null) return;
            boolean aspectChanged = applyAspectLayout(a, gl);
            if(aspectChanged){
                gl.postDelayed(() -> applyRenderScaleOnly(a, gl), 120);
                gl.postDelayed(() -> applyRenderScaleOnly(a, gl), 650);
                return;
            }
            applyRenderScaleOnly(a, gl);
        }catch(Throwable ignored){}
    }

    private boolean applyAspectLayout(Activity a, GLSurfaceView gl){
        try{
            boolean want169 = "16:9".equals(aspectRatio);
            View pview = (gl.getParent() instanceof View) ? (View)gl.getParent() : null;
            // 以真实横屏屏幕尺寸计算 16:9 区域；避免 Activity 刚旋转时父容器仍返回竖屏 720x1608 导致游戏被缩成 720x405。
            android.util.DisplayMetrics dm = new android.util.DisplayMetrics();
            try{
                a.getWindowManager().getDefaultDisplay().getRealMetrics(dm);
            }catch(Throwable ignored){
                dm = a.getResources().getDisplayMetrics();
            }
            int availW = Math.max(dm.widthPixels, dm.heightPixels);
            int availH = Math.min(dm.widthPixels, dm.heightPixels);
            View root = a.getWindow().getDecorView();
            int rw = root.getWidth(), rh = root.getHeight();
            if(rw > rh && rw >= availW * 0.85 && rh >= availH * 0.85){
                availW = rw;
                availH = rh;
            }
            if(availW <= 0 || availH <= 0) return false;
            if(!want169){
                String spec = "screen:" + availW + "x" + availH;
                if(spec.equals(appliedAspectSpec)) return false;
                appliedAspectSpec = spec;
                aspectW = availW; aspectH = availH;
                if(pview instanceof android.widget.FrameLayout){
                    gl.setLayoutParams(new android.widget.FrameLayout.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT));
                }else{
                    gl.setLayoutParams(new android.view.ViewGroup.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT));
                }
                return true;
            }
            int tw, th;
            if(availW * 9L > availH * 16L){
                th = availH;
                tw = Math.max(1, Math.round(availH * 16f / 9f));
            }else{
                tw = availW;
                th = Math.max(1, Math.round(availW * 9f / 16f));
            }
            String spec = "16:9:" + availW + "x" + availH + "->" + tw + "x" + th;
            if(spec.equals(appliedAspectSpec)) return false;
            appliedAspectSpec = spec;
            aspectW = tw; aspectH = th;
            if(pview instanceof android.view.ViewGroup){
                ((android.view.ViewGroup)pview).setBackgroundColor(Color.BLACK);
            }
            if(pview instanceof android.widget.FrameLayout){
                android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(tw, th);
                lp.gravity = android.view.Gravity.CENTER;
                gl.setLayoutParams(lp);
            }else{
                gl.setLayoutParams(new android.view.ViewGroup.LayoutParams(tw, th));
            }
            return true;
        }catch(Throwable t){
            return false;
        }
    }

    private void applyRenderScaleOnly(Activity a, GLSurfaceView gl){
        try{
            if(resScale >= 0.999f) return;
            int w = gl.getWidth();
            int h = gl.getHeight();
            if(w <= 0 || h <= 0) return;
            int sw = Math.max(1, Math.round(w * resScale));
            int sh = Math.max(1, Math.round(h * resScale));
            if(sw == appliedW && sh == appliedH) return;
            gl.getHolder().setFixedSize(sw, sh);
            appliedW = sw;
            appliedH = sh;
            Log.i("Carrier", "render scale " + resScale + " -> " + sw + "x" + sh + " (view " + w + "x" + h + ")");
        }catch(Throwable ignored){}
    }

    private static GLSurfaceView findGlSurface(View v){
        if(v == null) return null;
        if(v instanceof GLSurfaceView) return (GLSurfaceView)v;
        if(v instanceof ViewGroup){
            ViewGroup g = (ViewGroup)v;
            for(int i = 0; i < g.getChildCount(); i++){
                GLSurfaceView r = findGlSurface(g.getChildAt(i));
                if(r != null) return r;
            }
        }
        return null;
    }

    private static Field findField(Object obj, String name) throws Exception{
        Class<?> c = obj.getClass();
        while(c != null){
            try{
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            }catch(NoSuchFieldException e){
                c = c.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }

    private Object[] dexElements(File zip, ClassLoader host, File opt, String name) throws Exception{
        DexClassLoader dcl = new DexClassLoader(zip.getAbsolutePath(), new File(opt, name).getAbsolutePath(), null, host);
        Object pl = findField(dcl, "pathList").get(dcl);
        return (Object[])findField(pl, "dexElements").get(pl);
    }

    private File extractAsset(String asset, File dst) throws Exception{
        if(dst.exists() && dst.length() > 0) return dst;
        File parent = dst.getParentFile();
        if(parent != null) parent.mkdirs();
        try(InputStream in = getAssets().open(asset); OutputStream out = new FileOutputStream(dst)){
            byte[] buf = new byte[64 * 1024];
            int r;
            while((r = in.read(buf)) > 0) out.write(buf, 0, r);
        }
        return dst;
    }

    private void injectDex(File apk, String targetVersion, String targetPkg) throws Exception{
        ClassLoader host = getClassLoader();
        Object hostPathList = findField(host, "pathList").get(host);
        Field hostElementsField = findField(hostPathList, "dexElements");
        Object[] oldElements = (Object[])hostElementsField.get(hostPathList);
        File opt = new File(getCodeCacheDir(), "carrier_dex");
        opt.mkdirs();
        Object[] overrideElements = null;
        try{
            String ovTag = null;
            boolean officialPkg = targetPkg != null && (targetPkg.equals("io.anuke.mindustry") || targetPkg.equals("io.anuke.mindustry.opt135"));
            if(!safeMode && officialPkg && targetVersion != null){
                if(targetVersion.equals("135.2")) ovTag = "135";
                else if(targetVersion.equals("146")) ovTag = "146";
                else if(targetVersion.equals("153")) ovTag = "153";
                else if(targetVersion.equals("160.7")) ovTag = "160";
            }
            if(ovTag != null){
                String[] parts = {"renderer", "gl20", "batch"};
                StringBuilder active = new StringBuilder();
                for(int pi = 0; pi < parts.length; pi++){
                    if((overrideMask & (1 << pi)) == 0) continue;
                    try{
                        String nm = "override_" + ovTag + "_" + parts[pi];
                        File ov = extractAsset("carrier/" + nm + ".zip", new File(getCodeCacheDir(), nm + ".zip"));
                        Object[] els = dexElements(ov, host, opt, nm);
                        if(els != null && els.length > 0){
                            overrideElements = concatElements(overrideElements, els);
                            if(active.length() > 0) active.append('+');
                            active.append(parts[pi]);
                        }
                    }catch(Throwable ignored){}
                }
                activeOverride = active.length() == 0 ? "none" : (ovTag + ":" + active);
            }
        }catch(Throwable ignored){}
        Object[] newElements = dexElements(apk, host, opt, "target");
        int extra = overrideElements == null ? 0 : overrideElements.length;
        Object[] merged = (Object[])Array.newInstance(oldElements.getClass().getComponentType(), oldElements.length + extra + newElements.length);
        System.arraycopy(oldElements, 0, merged, 0, oldElements.length);
        if(overrideElements != null) System.arraycopy(overrideElements, 0, merged, oldElements.length, overrideElements.length);
        System.arraycopy(newElements, 0, merged, oldElements.length + extra, newElements.length);
        hostElementsField.set(hostPathList, merged);
    }

    private static Object[] concatElements(Object[] a, Object[] b){
        if(a == null || a.length == 0) return b;
        if(b == null || b.length == 0) return a;
        Object[] r = (Object[])Array.newInstance(a.getClass().getComponentType(), a.length + b.length);
        System.arraycopy(a, 0, r, 0, a.length);
        System.arraycopy(b, 0, r, a.length, b.length);
        return r;
    }

    private void loadNatives(File apk) throws Exception{
        String abi = null;
        String[] abis = Build.SUPPORTED_ABIS;
        if(abis != null){
            for(String want : new String[]{"arm64-v8a", "armeabi-v7a", "armeabi", "x86_64", "x86"}){
                for(String have : abis){
                    if(want.equals(have)){ abi = want; break; }
                }
                if(abi != null) break;
            }
        }
        if(abi == null) throw new Exception("设备没有可用 ABI");
        File dir = new File(getFilesDir(), "carrier_natives");
        dir.mkdirs();
        List<File> loaded = new ArrayList<>();
        boolean hasRustNative = false;
        try(ZipFile zf = new ZipFile(apk)){
            java.util.Enumeration<? extends ZipEntry> en = zf.entries();
            while(en.hasMoreElements()){
                ZipEntry e = en.nextElement();
                String n = e.getName();
                if(e.isDirectory() || !n.startsWith("lib/" + abi + "/") || !n.endsWith(".so")) continue;
                File out = new File(dir, n.substring(n.lastIndexOf('/') + 1));
                try(InputStream in = zf.getInputStream(e); OutputStream os = new FileOutputStream(out)){
                    byte[] buf = new byte[64 * 1024];
                    int r;
                    while((r = in.read(buf)) > 0) os.write(buf, 0, r);
                }
                if(n.endsWith("/libmindustry_rust.so")) hasRustNative = true;
                loaded.add(out);
            }
        }
        if(loaded.isEmpty()) throw new Exception("安装包里没有 " + abi + " 原生库");
        for(File f : loaded){
            System.load(f.getAbsolutePath());
        }
        try{
            Class<?> sll = Class.forName("arc.util.SharedLibraryLoader", true, getClassLoader());
            Method setLoaded = sll.getMethod("setLoaded", String.class);
            for(File f : loaded){
                String name = f.getName();
                if(name.startsWith("lib")) name = name.substring(3);
                if(name.endsWith(".so")) name = name.substring(0, name.length() - 3);
                try{ setLoaded.invoke(null, name); }catch(Throwable ignored){}
            }
        }catch(Throwable ignored){}
        if(hasRustNative){
            // 目标 APK 的 RustBridge 静态初始化会调用 System.loadLibrary("mindustry_rust")，
            // 而宿主 APK 的 lib 目录里没有该库，会导致它把 loaded 置为 false 从而失去 Rust 帧限速/大核绑定。
            // 我们已经用 System.load(绝对路径) 把库加载进进程，这里把 loaded 标记恢复为 true。
            try{
                Class<?> rb = Class.forName("mindustry.RustBridge", true, getClassLoader());
                Field lf = rb.getDeclaredField("loaded");
                lf.setAccessible(true);
                lf.setBoolean(null, true);
            }catch(Throwable ignored){}
        }
    }

    private void mountAssets(File apk) throws Exception{
        Method addAssetPath = AssetManager.class.getDeclaredMethod("addAssetPath", String.class);
        addAssetPath.setAccessible(true);
        Object r1 = addAssetPath.invoke(getApplicationContext().getAssets(), apk.getAbsolutePath());
        Object r2 = addAssetPath.invoke(getAssets(), apk.getAbsolutePath());
        if((!(r1 instanceof Integer) || (Integer)r1 == 0) && (!(r2 instanceof Integer) || (Integer)r2 == 0)){
            throw new Exception("addAssetPath 失败");
        }
    }

    private void startPerfProbe(){
        try{
            File dir = getExternalFilesDir(null);
            if(dir != null){
                if(!dir.exists()) dir.mkdirs();
                File log = new File(dir, "carrier_perf.log");
                String hdr = String.format(java.util.Locale.US,
                    "# carrier=9.0 pkg=%s version=%s override=%s glcache=%b safeMode=%b resScale=%.2f bigcore=%b bigcores=%d\n",
                    targetPkg, targetVersion, activeOverride, glCacheEnabled, safeMode, resScale, pinBigcore, bigCoreCount);
                try(FileOutputStream fos = new FileOutputStream(log, true)){
                    fos.write(hdr.getBytes("UTF-8"));
                }
            }
        }catch(Throwable ignored){}
        Thread t = new Thread(() -> {
            Map<String, Long> last = new HashMap<>();
            long lastNs = System.nanoTime();
            while(true){
                try{
                    Thread.sleep(1000);
                    long nowNs = System.nanoTime();
                    double elapsedSec = (nowNs - lastNs) / 1e9;
                    lastNs = nowNs;
                    Map<String, Long> cur = new HashMap<>();
                    Map<String, String> names = new HashMap<>();
                    File taskDir = new File("/proc/self/task");
                    File[] tasks = taskDir.listFiles();
                    int cores = Runtime.getRuntime().availableProcessors();
                    if(tasks != null){
                        for(File tf : tasks){
                            String tid = tf.getName();
                            try{
                                String stat = readSmall(new File(tf, "stat"));
                                int rp = stat.lastIndexOf(')');
                                if(rp < 0) continue;
                                String comm = stat.substring(stat.indexOf('(') + 1, rp);
                                String[] rest = stat.substring(rp + 1).trim().split("\\s+");
                                if(rest.length < 13) continue;
                                long ticks = Long.parseLong(rest[11]) + Long.parseLong(rest[12]);
                                cur.put(tid, ticks);
                                names.put(tid, comm);
                            }catch(Throwable ignored){}
                        }
                    }
                    StringBuilder sb = new StringBuilder();
                    sb.append("=== ").append(new java.util.Date()).append(" pid=").append(android.os.Process.myPid())
                      .append(" cores=").append(cores).append(" ===\n");
                    long totalTicks = 0;
                    StringBuilder lines = new StringBuilder();
                    for(Map.Entry<String, Long> e : cur.entrySet()){
                        Long old = last.get(e.getKey());
                        long d = old == null ? 0 : e.getValue() - old;
                        if(d > 0) totalTicks += d;
                        if(d > 0 && elapsedSec > 0){
                            double pct = (d / 100.0) / elapsedSec * 100.0;
                            if(pct >= 1.0){
                                lines.append(String.format(java.util.Locale.US, "  tid=%s %-20s cpu=%.0f%%%n", e.getKey(), names.get(e.getKey()), pct));
                            }
                        }
                    }
                    double totalPct = elapsedSec > 0 ? (totalTicks / 100.0) / elapsedSec * 100.0 : 0;
                    sb.append(String.format(java.util.Locale.US, "  total_cpu=%.0f%% (of one core), threads_used=%.2f cores%n", totalPct, totalPct / 100.0));
                    sb.append(lines);
                    try{
                        sb.append("  render: ").append(FrameStats.snapshot()).append('\n');
                    }catch(Throwable ignored){}
                    try{
                        sb.append("  glcache: ").append(GLCache.stats()).append('\n');
                    }catch(Throwable ignored){}
                    try{
                        String[] gpuPaths = {
                            "/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage",
                            "/sys/kernel/gpu/gpu_busy",
                            "/sys/kernel/gpu/gpu_utilization",
                            "/sys/class/misc/mali0/device/utilisation",
                            "/sys/class/thermal/thermal_zone0/temp"
                        };
                        for(String gp : gpuPaths){
                            File gf = new File(gp);
                            if(gf.exists()){
                                String gv = readSmall(gf).trim();
                                if(!gv.isEmpty()) sb.append("  hw ").append(gf.getName()).append('=').append(gv).append('\n');
                            }
                        }
                    }catch(Throwable ignored){}
                    try{
                        String status = readSmall(new File("/proc/self/status"));
                        for(String ln : status.split("\n")){
                            if(ln.startsWith("VmRSS:") || ln.startsWith("Threads:")) sb.append("  ").append(ln.trim()).append('\n');
                        }
                    }catch(Throwable ignored){}
                    sb.append("  javaHeap=").append(Runtime.getRuntime().totalMemory() / 1048576).append("MB nativeHeap=").append(android.os.Debug.getNativeHeapAllocatedSize() / 1048576).append("MB\n");
                    last = cur;
                    File dir = getExternalFilesDir(null);
                    if(dir != null){
                        File log = new File(dir, "carrier_perf.log");
                        try{
                            if(log.exists() && log.length() > 512 * 1024) log.delete();
                            FileOutputStream fos = new FileOutputStream(log, true);
                            fos.write(sb.toString().getBytes("UTF-8"));
                            fos.close();
                        }catch(Throwable ignored){}
                    }
                }catch(Throwable ignored){}
            }
        }, "CarrierPerfProbe");
        t.setDaemon(true);
        t.start();
    }

    private static String readSmall(File f){
        try(InputStream in = new FileInputStream(f)){
            byte[] buf = new byte[8192];
            int n = in.read(buf);
            return n <= 0 ? "" : new String(buf, 0, n, "UTF-8");
        }catch(Throwable t){
            return "";
        }
    }
}
