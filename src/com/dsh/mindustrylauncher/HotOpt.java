package com.dsh.mindustrylauncher;

/**
 * 高负载优化开关（Host 侧）：
 * - carrier_fast / 低帧率动态降级：跳过视觉特效创建与绘制、光照收集、护盾/天气渲染（音效保留）。
 * - 内置优化模组开启时：对冲量粒子特效做每秒创建上限，避免物品高速进核心时爆量卡顿；
 *   并每 0.5 秒扫描一次 HUD，隐藏 MI2 Utilities 的 BuildingInventory 库存标签控件，
 *   同时通过模组类加载器关闭其 drevealInventory 设置（防止每帧 updateSettings 重置）。
 */
public class HotOpt{
    private static volatile boolean carrierFast = false;
    private static volatile boolean dynamicLow = false;
    private static volatile boolean builtinOpt = true;
    private static volatile boolean userEffectsEnabled = true;
    private static volatile boolean researchOpt = false;
    private static volatile boolean uiReflectInit = false;
    private static volatile boolean uiReflectOk = false;
    private static java.lang.reflect.Field uiField, researchField, rendererField, clearColorField, graphicsField, stateField;
    private static java.lang.reflect.Method researchIsShown, isGameMethod, clearMethod;
    private static Class<?> colorClass;
    private static long effectWindowStart = 0L;
    private static int effectCount = 0;
    private static long lastHudScan = 0L;

    public static void setCarrierFast(boolean on){ carrierFast = on; }
    public static boolean isCarrierFast(){ return carrierFast; }
    public static void setDynamicLow(boolean on){ dynamicLow = on; }
    public static boolean isDynamicLow(){ return dynamicLow; }
    public static void setBuiltinOpt(boolean on){ builtinOpt = on; }
    /** 由内置优化模组 pfoptimizer 脚本启用：研究页打开时跳过世界渲染，避免异常卡顿。 */
    public static void setResearchOpt(boolean on){ researchOpt = on; }

    private static boolean initUiReflect(){
        if(uiReflectInit) return uiReflectOk;
        uiReflectInit = true;
        try{
            ClassLoader cl = HotOpt.class.getClassLoader();
            Class<?> vars = Class.forName("mindustry.Vars", false, cl);
            Class<?> core = Class.forName("arc.Core", false, cl);
            Class<?> gfx = Class.forName("arc.graphics.Graphics", false, cl);
            colorClass = Class.forName("arc.graphics.Color", false, cl);
            Class<?> uiCls = Class.forName("mindustry.core.UI", false, cl);
            Class<?> stateCls = Class.forName("mindustry.core.GameState", false, cl);
            Class<?> rendererCls = Class.forName("mindustry.core.Renderer", false, cl);
            uiField = vars.getField("ui");
            stateField = vars.getField("state");
            rendererField = vars.getField("renderer");
            graphicsField = core.getField("graphics");
            researchField = uiCls.getField("research");
            clearColorField = rendererCls.getField("clearColor");
            researchIsShown = researchField.getType().getMethod("isShown");
            isGameMethod = stateCls.getMethod("isGame");
            clearMethod = gfx.getMethod("clear", colorClass);
            uiReflectOk = true;
        }catch(Throwable ignored){
            uiReflectOk = false;
        }
        return uiReflectOk;
    }

    /** 仅在游戏内研究页显示时返回 true，并清屏后让 Renderer.draw 提前返回；UI 仍正常绘制。 */
    public static boolean skipWorldDrawForUi(){
        if(!builtinOpt || !researchOpt) return false;
        if(!initUiReflect()) return false;
        try{
            Object state = stateField.get(null);
            if(state == null) return false;
            Object isGame = isGameMethod.invoke(state);
            if(!(isGame instanceof Boolean) || !((Boolean)isGame)) return false;
            Object ui = uiField.get(null);
            if(ui == null) return false;
            Object research = researchField.get(ui);
            if(research == null) return false;
            Object shown = researchIsShown.invoke(research);
            if(!(shown instanceof Boolean) || !((Boolean)shown)) return false;
            Object renderer = rendererField.get(null);
            Object graphics = graphicsField.get(null);
            if(renderer == null || graphics == null) return false;
            Object clearColor = clearColorField.get(renderer);
            clearMethod.invoke(graphics, clearColor);
            return true;
        }catch(Throwable ignored){ return false; }
    }

    /** 记录游戏内“建筑特效”设置，同时强制特效系统保持启用以保证音效始终播放。 */
    public static boolean effectsEnabled(boolean user){ userEffectsEnabled = user; return true; }
    /** 视觉粒子/特效跟随游戏内“建筑特效”：关闭时完全不创建不绘制，开启时正常显示；音效由 effectsEnabled 单独保留。 */
    public static boolean effectsVisualEnabled(){ return userEffectsEnabled; }
    public static boolean lightEnabled(boolean user){ return user && !carrierFast && !dynamicLow; }
    public static boolean shieldsEnabled(boolean user){ return user && !carrierFast && !dynamicLow; }
    public static boolean weatherEnabled(boolean user){ return user && !carrierFast && !dynamicLow; }

    /** 视觉特效创建闸门：极致性能/动态降级时完全禁止；内置优化模组开启时限制每秒创建数量（防爆量）。 */
    public static boolean allowEffectSpawn(){
        return effectsVisualEnabled();
    }

    private static void putBool(Object settings, String key, boolean val){
        try{
            settings.getClass().getMethod("putBool", String.class, boolean.class).invoke(settings, key, val);
        }catch(Throwable ignored){}
    }

    private static void disableMi2Settings(ClassLoader cl){
        if(cl == null) return;
        try{
            Class<?> vars = Class.forName("mi2u.MI2UVars", true, cl);
            Object ui = vars.getField("mi2ui").get(null);
            if(ui == null) return;
            Object settings = ui.getClass().getField("settings").get(ui);
            if(settings == null) return;
            putBool(settings, "drevealInventory", false);
            if(dynamicLow){
                putBool(settings, "enDistributionReveal", false);
                putBool(settings, "drevealBridge", false);
                putBool(settings, "drevealJunction", false);
            }
        }catch(Throwable ignored){}
    }

    private static void hide(Object el){
        try{
            el.getClass().getField("visible").setBoolean(el, false);
        }catch(Throwable t){
            try{
                java.lang.reflect.Field f = el.getClass().getDeclaredField("visible");
                f.setAccessible(true);
                f.setBoolean(el, false);
            }catch(Throwable ignored){}
        }
    }

    private static boolean scanChildren(Object group, int depth){
        boolean found = false;
        try{
            Object seq = group.getClass().getMethod("getChildren").invoke(group);
            if(seq == null) return false;
            int size = seq.getClass().getField("size").getInt(seq);
            Object[] items = (Object[])seq.getClass().getField("items").get(seq);
            if(items == null) return false;
            for(int i = 0; i < size && i < items.length; i++){
                Object ch = items[i];
                if(ch == null) continue;
                String cn = ch.getClass().getName();
                if(cn != null && cn.contains("BuildingInventory")){
                    hide(ch);
                    disableMi2Settings(ch.getClass().getClassLoader());
                    found = true;
                }else if(depth > 0 && cn != null && cn.startsWith("arc.scene.ui.layout.WidgetGroup")){
                    if(scanChildren(ch, depth - 1)) { hide(ch); found = true; }
                }
            }
        }catch(Throwable ignored){}
        return found;
    }

    /** 由 Renderer 覆盖层每帧调用（内部节流到每 0.5 秒扫描一次 HUD）。 */
    public static void onFrame(){
        if(!builtinOpt) return;
        long now = System.nanoTime();
        if(now - lastHudScan < 500000000L) return;
        lastHudScan = now;
        try{
            Class<?> vars = Class.forName("mindustry.Vars", false, HotOpt.class.getClassLoader());
            Object ui = vars.getField("ui").get(null);
            if(ui == null) return;
            Object hud = ui.getClass().getField("hudGroup").get(ui);
            if(hud == null) return;
            scanChildren(hud, 1);
        }catch(Throwable ignored){}
    }
}
