// 像素工厂启动器内置性能优化模组（Mindustry 135 / 146 / 153 / 160 通用）
// 功能：动态画质降级、粒子特效数量上限、MI2 Utilities 建筑库存标签限流/关闭。
// 仅通过公开游戏 API 与 Host 侧 HotOpt 开关协作，不修改游戏本体文件。

var HotOpt = null;
try { HotOpt = Packages.com.dsh.mindustrylauncher.HotOpt; } catch(e) {}
try { if(HotOpt != null) HotOpt.setResearchOpt(true); } catch(e) {}

var smoothedFps = 60;
var lastNs = 0;
var lowTimer = 0;
var highTimer = 0;
var lowMode = false;
var effectTimer = 0;
var overlayTimer = 0;
var overlayDisabled = false;
var logCount = 0;

function nowSeconds(){
    try { return Packages.java.lang.System.nanoTime() / 1000000000.0; } catch(e){}
    try { return Time.timeRaw; } catch(e){}
    try { return Time.time; } catch(e){}
    return 0;
}

function setHostLow(on){
    lowMode = on;
    try { if(HotOpt != null) HotOpt.setDynamicLow(on); } catch(e){}
}

function findModClass(className){
    try {
        var cls = Packages.java.lang.Class.forName(className);
        if(cls != null) return cls;
    } catch(e){}
    try {
        var mods = Vars.mods.list();
        if(mods != null){
            var n = 0;
            try { n = mods.size; } catch(e){ n = 0; }
            for(var i = 0; i < n; i++){
                try {
                    var mod = mods.get(i);
                    if(mod == null) continue;
                    var cl = null;
                    try { cl = mod.loader; } catch(e){}
                    if(cl == null) continue;
                    try {
                        var c = cl.loadClass(className);
                        if(c != null) return c;
                    } catch(e2){}
                } catch(e3){}
            }
        }
    } catch(e){}
    return null;
}

function getMi2Settings(){
    try {
        var vars = findModClass("mi2u.MI2UVars");
        if(vars == null) return null;
        var ui = vars.getField("mi2ui").get(null);
        if(ui == null) return null;
        var f = ui.getClass().getField("settings");
        return f.get(ui);
    } catch(e){ return null; }
}

function mi2PutBool(key, val){
    try {
        var st = getMi2Settings();
        if(st == null) return false;
        st.putBool(key, val);
        return true;
    } catch(e){ return false; }
}

function applyRevealFields(){
    var ok = mi2PutBool("drevealInventory", false);
    try {
        var cls = findModClass("mi2u.graphics.RendererExt");
        if(cls != null){
            try { cls.getField("drevealInventory").setBoolean(null, false); } catch(e){}
            if(lowMode){
                mi2PutBool("drevealBridge", false);
                mi2PutBool("drevealJunction", false);
                mi2PutBool("enDistributionReveal", false);
                try { cls.getField("drevealBridge").setBoolean(null, false); } catch(e){}
                try { cls.getField("drevealJunction").setBoolean(null, false); } catch(e){}
                try { cls.getField("enDistributionReveal").setBoolean(null, false); } catch(e){}
            }
            ok = true;
        }
    } catch(e){}
    return ok;
}

function getInventoryGroup(){
    try {
        var cls = findModClass("mi2u.ui.BuildingInventory");
        if(cls == null) return null;
        return cls.getField("group").get(null);
    } catch(e){ return null; }
}

function disableRevealViaLoader(widget){
    if(applyRevealFields()) return;
    try {
        var cl = widget.getClass().getClassLoader();
        if(cl == null) return;
        var cls = cl.loadClass("mi2u.graphics.RendererExt");
        if(cls == null) return;
        try { cls.getField("drevealInventory").setBoolean(null, false); } catch(e){}
        if(lowMode){
            try { cls.getField("drevealBridge").setBoolean(null, false); } catch(e){}
            try { cls.getField("drevealJunction").setBoolean(null, false); } catch(e){}
            try { cls.getField("enDistributionReveal").setBoolean(null, false); } catch(e){}
        }
    } catch(e){}
}

function widgetAt(seq, i){
    try { return seq.get(i); } catch(e){}
    try { return seq.items[i]; } catch(e2){ return null; }
}

function hideInventoryWidgets(){
    var found = false;
    try {
        var hud = Vars.ui.hudGroup;
        if(hud == null) return false;
        var kids = hud.getChildren();
        if(kids == null) return false;
        var n = 0;
        try { n = kids.size; } catch(e){ n = 0; }
        for(var i = 0; i < n; i++){
            var ch = widgetAt(kids, i);
            if(ch == null) continue;
            var cn = "";
            try { cn = ch.getClass().getName(); } catch(e){}
            if(cn.indexOf("BuildingInventory") >= 0){
                try { ch.visible = false; } catch(e){}
                disableRevealViaLoader(ch);
                found = true;
                continue;
            }
            try {
                var sub = ch.getChildren();
                if(sub == null) continue;
                var m = 0;
                try { m = sub.size; } catch(e){ m = 0; }
                var subFound = false;
                for(var j = 0; j < m; j++){
                    var sc = widgetAt(sub, j);
                    if(sc == null) continue;
                    var sn = "";
                    try { sn = sc.getClass().getName(); } catch(e){}
                    if(sn.indexOf("BuildingInventory") >= 0){
                        try { sc.visible = false; } catch(e){}
                        disableRevealViaLoader(sc);
                        subFound = true;
                        found = true;
                    }
                }
                if(subFound){
                    try { ch.visible = false; } catch(e){}
                }
            } catch(e2){}
        }
    } catch(e){}
    return found;
}

function disableInventoryLabels(permanent){
    var ok = mi2PutBool("drevealInventory", false);
    if(permanent || lowMode){
        ok = mi2PutBool("enDistributionReveal", false) || ok;
        mi2PutBool("drevealBridge", false);
        mi2PutBool("drevealJunction", false);
    }
    try {
        var RE = Packages.mi2u.graphics.RendererExt;
        if(RE != null){
            try { RE.drevealInventory = false; } catch(e){}
            try { RE.drevealBridge = false; } catch(e){}
            try { RE.drevealJunction = false; } catch(e){}
            if(permanent || lowMode){
                try { RE.enDistributionReveal = false; } catch(e){}
            }
        }
    } catch(e){}
    if(applyRevealFields()) ok = true;
    try {
        var BI = Packages.mi2u.ui.BuildingInventory;
        if(BI != null && BI.group != null){
            try { BI.group.visible = false; } catch(e){}
        }
    } catch(e){}
    try {
        var g = getInventoryGroup();
        if(g != null){
            try { g.visible = false; } catch(e){}
        }
    } catch(e){}
    if(hideInventoryWidgets()) ok = true;
    if(ok) overlayDisabled = true;
}

function checkExternalOverlays(dt){
    overlayTimer += dt;
    if(overlayTimer < 0.5) return;
    overlayTimer = 0;
    if(lowMode){
        disableInventoryLabels(false);
    } else if(!overlayDisabled){
        hideInventoryWidgets();
        try {
            var g = getInventoryGroup();
            if(g == null){
                var BI = Packages.mi2u.ui.BuildingInventory;
                if(BI != null) g = BI.group;
            }
            if(g != null){
                var kids = g.getChildren();
                var n = 0;
                if(kids != null){ try { n = kids.size; } catch(e){ n = 0; } }
                if(n > 28){
                    // 屏幕上同时显示的建筑库存/物品数量标签过多：关闭 MI2U 配给库存标签，避免每帧大量文字与布局开销
                    disableInventoryLabels(false);
                }
            }
        } catch(e){}
    }
}

function capEffects(dt){
    effectTimer += dt;
    var interval = lowMode ? 0.25 : 0.5;
    if(effectTimer < interval) return;
    effectTimer = 0;
    try {
        var grp = null;
        try { grp = Groups.effect; } catch(e){ grp = null; }
        if(grp == null){ try { grp = Groups.draw; } catch(e){ grp = null; } }
        if(grp == null) return;
        var seq = grp.array;
        if(seq == null) return;
        var items = seq.items;
        var n = seq.size;
        if(items == null || n <= 0) return;
        var limit = lowMode ? 140 : 320;
        var seen = 0;
        var extra = [];
        for(var i = 0; i < n; i++){
            var e = items[i];
            if(e == null) continue;
            try {
                var cn = e.getClass().getName();
                if(cn.indexOf("EffectState") >= 0){
                    seen++;
                    if(seen > limit) extra.push(e);
                }
            } catch(e2){}
        }
        for(var j = 0; j < extra.length; j++){
            try { extra[j].remove(); } catch(e3){}
        }
    } catch(e){}
}

try {
    var updateFn = function(){
        try {
            var state = Vars.state;
            if(state == null || !state.isGame() || state.isPaused()){
                if(lowMode) setHostLow(false);
                lastNs = 0;
                lowTimer = 0;
                highTimer = 0;
                return;
            }
            var now = nowSeconds();
            if(now <= 0){
                // 无法读取时钟时仍执行特效上限/标签检查
                capEffects(0.5);
                checkExternalOverlays(0.5);
                return;
            }
            if(lastNs <= 0){ lastNs = now; return; }
            var dt = now - lastNs;
            lastNs = now;
            if(dt <= 0 || dt > 1.2) return;
            var fps = 1.0 / dt;
            smoothedFps = smoothedFps * 0.9 + fps * 0.1;

            if(smoothedFps < 38.0){
                lowTimer += dt;
                highTimer = 0;
                if(!lowMode && lowTimer > 2.5){
                    setHostLow(true);
                    disableInventoryLabels(false);
                }
            } else {
                lowTimer = 0;
                if(lowMode){
                    if(smoothedFps > 52.0){
                        highTimer += dt;
                        if(highTimer > 8.0){
                            setHostLow(false);
                            highTimer = 0;
                        }
                    } else {
                        highTimer = 0;
                    }
                }
            }
            capEffects(dt);
            checkExternalOverlays(dt);
        } catch(err){
            // 出错时保持静默，避免每帧弹提示
        }
    };
    try { Events.run(Trigger.update, run(updateFn)); }
    catch(e1){ Events.run(Trigger.update, updateFn); }
} catch(e){
    // 极旧版本若不支持 Trigger.update 则直接跳过，不影响游戏启动
}
