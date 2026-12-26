package com.dsh.mindustrylauncher;

import java.util.Arrays;

/**
 * 自研 GLES 状态缓存层：载体覆盖的 AndroidGL20 在每个 GL 调用前先询问本类，
 * 重复的纹理/缓冲/程序/能力/混合/视口/裁剪状态直接跳过，减少 JNI 与驱动调用。
 * 每帧开始时清空缓存，保证与直接 GLES 调用、上下文重建和模组自定义着色器兼容。
 */
public class GLCache{
    private static volatile boolean enabled = true;
    private static long hits;
    private static long misses;

    private static final int TEX_SLOTS = 8 * 2; // 8 texture units, 2 targets (2D/CUBE)
    private static final int[] textures = new int[TEX_SLOTS];
    private static final int[] buffers = new int[2]; // ARRAY / ELEMENT_ARRAY
    private static final int[] blend = new int[4];   // srcRGB, dstRGB, srcAlpha, dstAlpha
    private static final int[] viewport = new int[4];
    private static final int[] scissor = new int[4];
    // 0 = 未知/本帧未调用, 1 = 已启用, 2 = 已禁用
    private static final byte[] caps = new byte[0x10000];
    private static int activeUnit = 0;
    private static int framebuffer = -1;
    private static int renderbuffer = -1;
    private static int program = -1;
    private static int depthMaskState = 0; // 0 unknown, 1 false, 2 true
    private static int colorMaskState = -1;
    private static int cullFaceState = -1;
    private static int frontFaceState = -1;
    private static int depthFuncState = -1;
    private static final int[] clearColorState = new int[4];
    private static int clearDepthState = -1;

    static{
        reset();
    }

    public static void setEnabled(boolean on){
        enabled = on;
        reset();
    }

    public static boolean isEnabled(){
        return enabled;
    }

    public static String stats(){
        long h = hits, m = misses;
        long t = h + m;
        double pct = t == 0 ? 0.0 : h * 100.0 / t;
        return String.format(java.util.Locale.US, "hit=%.1f%% skipped=%d total=%d", pct, h, t);
    }

    /**
     * 每帧开始时调用：对象绑定/能力/混合/视口等重置为“未知”，保证下一帧第一次调用一定真正执行；
     * activeUnit 保留上一帧值（GL 上下文未重建时活动纹理单元会保持），清空对象绑定不会导致漏调用。
     */
    public static void beginFrame(){
        if(enabled) resetForFrame();
    }

    /**
     * Activity 暂停/停止/销毁时调用：上下文即使被保留，活动纹理单元也可能不在 0，
     * 上下文也可能被系统回收重建。这里把 activeUnit 标为未知（-1）：
     * 之后必须真正执行一次 glActiveTexture 才会恢复纹理绑定缓存，
     * 若游戏完全不调用 glActiveTexture，则 glBindTexture 永远真正调用，保证不会绑错单元。
     */
    public static void clear(){
        resetForFrame();
        if(activeUnit != 0) activeUnit = -1;
    }

    private static void reset(){
        resetForFrame();
        activeUnit = 0;
    }

    private static void resetForFrame(){
        Arrays.fill(textures, -1);
        Arrays.fill(buffers, -1);
        Arrays.fill(blend, -1);
        Arrays.fill(viewport, Integer.MIN_VALUE);
        Arrays.fill(scissor, Integer.MIN_VALUE);
        Arrays.fill(caps, (byte)0);
        framebuffer = -1;
        renderbuffer = -1;
        program = -1;
        depthMaskState = 0;
        colorMaskState = -1;
        cullFaceState = -1;
        frontFaceState = -1;
        depthFuncState = -1;
        Arrays.fill(clearColorState, -1);
        clearDepthState = -1;
    }

    public static boolean activeTexture(int texture){
        if(!enabled) return false;
        int unit = texture - 0x84C0; // GL_TEXTURE0
        if(unit < 0 || unit >= 8){
            activeUnit = -1;
            return false;
        }
        // glActiveTexture 本身调用频率很低，为保证纹理单元状态绝对准确，不跳过真实 GL 调用，
        // 只更新 activeUnit 供 glBindTexture 缓存分槽使用。
        activeUnit = unit;
        return false;
    }

    public static boolean bindTexture(int target, int texture){
        if(!enabled || activeUnit < 0) return false;
        int ti = target == 0x0DE1 ? 0 : (target == 0x8513 ? 1 : -1);
        if(ti < 0) return false;
        int idx = activeUnit * 2 + ti;
        if(textures[idx] == texture){ hits++; return true; }
        textures[idx] = texture;
        misses++;
        return false;
    }

    public static boolean bindBuffer(int target, int buffer){
        // GLES3 的 ELEMENT_ARRAY_BUFFER 绑定属于 VAO 状态，glBindVertexArray 会隐式切换它，
        // 不经过 glBindBuffer 调用，因此缓冲绑定不做跳过，始终交给驱动执行，避免 VAO 场景错乱。
        return false;
    }

    public static boolean bindFramebuffer(int target, int fbo){
        if(!enabled) return false;
        if(target != 0x8D40){
            // GLES3 的 READ/DRAW framebuffer 绑定会改变真实状态，遇到时清空缓存不跳过
            framebuffer = -1;
            return false;
        }
        if(framebuffer == fbo){ hits++; return true; }
        framebuffer = fbo;
        misses++;
        return false;
    }

    public static boolean bindRenderbuffer(int target, int rbo){
        if(!enabled) return false;
        if(target != 0x8D41){
            renderbuffer = -1;
            return false;
        }
        if(renderbuffer == rbo){ hits++; return true; }
        renderbuffer = rbo;
        misses++;
        return false;
    }

    public static boolean useProgram(int p){
        if(!enabled) return false;
        if(program == p){ hits++; return true; }
        program = p;
        misses++;
        return false;
    }

    public static boolean setCapability(int cap, boolean on){
        if(!enabled) return false;
        if(cap < 0 || cap >= caps.length) return false;
        byte state = on ? (byte)1 : (byte)2;
        if(caps[cap] == state){ hits++; return true; }
        caps[cap] = state;
        misses++;
        return false;
    }

    public static boolean blendFunc(int sfactor, int dfactor){
        return blendFuncSeparate(sfactor, dfactor, sfactor, dfactor);
    }

    public static boolean blendFuncSeparate(int srcRGB, int dstRGB, int srcAlpha, int dstAlpha){
        if(!enabled) return false;
        if(blend[0] == srcRGB && blend[1] == dstRGB && blend[2] == srcAlpha && blend[3] == dstAlpha){ hits++; return true; }
        blend[0] = srcRGB;
        blend[1] = dstRGB;
        blend[2] = srcAlpha;
        blend[3] = dstAlpha;
        misses++;
        return false;
    }

    public static boolean viewport(int x, int y, int w, int h){
        if(!enabled) return false;
        if(viewport[0] == x && viewport[1] == y && viewport[2] == w && viewport[3] == h){ hits++; return true; }
        viewport[0] = x; viewport[1] = y; viewport[2] = w; viewport[3] = h;
        misses++;
        return false;
    }

    public static boolean scissor(int x, int y, int w, int h){
        if(!enabled) return false;
        if(scissor[0] == x && scissor[1] == y && scissor[2] == w && scissor[3] == h){ hits++; return true; }
        scissor[0] = x; scissor[1] = y; scissor[2] = w; scissor[3] = h;
        misses++;
        return false;
    }

    public static boolean depthMask(boolean flag){
        if(!enabled) return false;
        int state = flag ? 2 : 1;
        if(depthMaskState == state){ hits++; return true; }
        depthMaskState = state;
        misses++;
        return false;
    }

    public static boolean colorMask(boolean r, boolean g, boolean b, boolean a){
        if(!enabled) return false;
        int state = (r ? 1 : 0) | (g ? 2 : 0) | (b ? 4 : 0) | (a ? 8 : 0);
        if(colorMaskState == state){ hits++; return true; }
        colorMaskState = state;
        misses++;
        return false;
    }

    public static boolean cullFace(int mode){
        if(!enabled) return false;
        if(cullFaceState == mode){ hits++; return true; }
        cullFaceState = mode;
        misses++;
        return false;
    }

    public static boolean frontFace(int mode){
        if(!enabled) return false;
        if(frontFaceState == mode){ hits++; return true; }
        frontFaceState = mode;
        misses++;
        return false;
    }

    public static boolean depthFunc(int func){
        if(!enabled) return false;
        if(depthFuncState == func){ hits++; return true; }
        depthFuncState = func;
        misses++;
        return false;
    }

    public static boolean clearColor(float r, float g, float b, float a){
        if(!enabled) return false;
        int br = Float.floatToRawIntBits(r), bg = Float.floatToRawIntBits(g);
        int bb = Float.floatToRawIntBits(b), ba = Float.floatToRawIntBits(a);
        if(clearColorState[0] == br && clearColorState[1] == bg && clearColorState[2] == bb && clearColorState[3] == ba){ hits++; return true; }
        clearColorState[0] = br; clearColorState[1] = bg; clearColorState[2] = bb; clearColorState[3] = ba;
        misses++;
        return false;
    }

    public static boolean clearDepth(float d){
        if(!enabled) return false;
        int bits = Float.floatToRawIntBits(d);
        if(clearDepthState == bits){ hits++; return true; }
        clearDepthState = bits;
        misses++;
        return false;
    }

    public static void invalidateTexture(int texture){
        if(texture < 0) return;
        for(int i = 0; i < textures.length; i++) if(textures[i] == texture) textures[i] = -1;
    }

    public static void invalidateBuffer(int buffer){
        if(buffer < 0) return;
        for(int i = 0; i < buffers.length; i++) if(buffers[i] == buffer) buffers[i] = -1;
    }

    public static void invalidateFramebuffer(int fbo){
        if(framebuffer == fbo) framebuffer = -1;
    }

    public static void invalidateRenderbuffer(int rbo){
        if(renderbuffer == rbo) renderbuffer = -1;
    }

    public static void invalidateProgram(int p){
        if(program == p) program = -1;
    }
}
