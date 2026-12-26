package com.dsh.mindustrylauncher.pc;

import java.io.*;
import java.util.*;

/** Graphics settings editing for the Mindustry settings.bin file. */
public class GameSettings{
    public static class Def{
        public String key;
        public String label;
        public String type; // "bool" or "int"
        public int min, max, step;
        public String note;
        public Object def;
        public Def(String key, String label, String type, Object def){
            this.key = key; this.label = label; this.type = type; this.def = def;
        }
        public Def(String key, String label, String type, Object def, int min, int max, int step, String note){
            this(key, label, type, def);
            this.min = min; this.max = max; this.step = step; this.note = note;
        }
    }

    public static final List<Def> DEFS = new ArrayList<>();
    public static final Map<String, Def> DEF_MAP = new LinkedHashMap<>();

    private static void add(Def d){
        DEFS.add(d);
        DEF_MAP.put(d.key, d);
    }

    static{
        add(new Def("fpscap", "最大帧数（帧/秒）", "int", 240, 0, 245, 5, "240 以上视为不限制"));
        add(new Def("uiscale", "界面缩放 (%)", "int", 100, 25, 300, 25, ""));
        add(new Def("screenshake", "屏幕抖动", "int", 4, 0, 8, 1, ""));
        add(new Def("chatopacity", "聊天界面不透明度", "int", 100, 0, 100, 5, ""));
        add(new Def("lasersopacity", "电力连接线不透明度", "int", 100, 0, 100, 5, ""));
        add(new Def("bridgeopacity", "桥梁不透明度", "int", 100, 0, 100, 5, ""));
        add(new Def("bloom", "特效泛光", "bool", true));
        add(new Def("effects", "粒子特效", "bool", true));
        add(new Def("atmosphere", "行星大气层", "bool", false));
        add(new Def("animatedwater", "动态液体", "bool", true));
        add(new Def("animatedshields", "动态力场", "bool", false));
        add(new Def("showweather", "天气效果", "bool", true));
        add(new Def("linear", "抗锯齿", "bool", false));
        add(new Def("pixelate", "像素画面", "bool", false));
        add(new Def("landscape", "锁定横屏", "bool", false));
        add(new Def("destroyedblocks", "显示已摧毁建筑", "bool", true));
        add(new Def("blockstatus", "显示建筑状态", "bool", false));
        add(new Def("minimap", "小地图", "bool", false));
        add(new Def("smoothcamera", "平滑镜头", "bool", true));
        add(new Def("position", "显示玩家坐标", "bool", false));
        add(new Def("fps", "显示帧数和网络延迟", "bool", false));
        add(new Def("playerindicators", "玩家指示器", "bool", true));
        add(new Def("indicators", "敌人指示器", "bool", true));
        add(new Def("playerchat", "显示玩家聊天气泡", "bool", true));
        add(new Def("coreitems", "显示核心物资", "bool", true));
        add(new Def("skipcoreanimation", "跳过核心发射与着陆动画", "bool", false));
        add(new Def("nh_effectdetail", "新视界额外特效细节", "bool", true));
        add(new Def("alwaysshowgravitytrapfields", "一直绘制重力井场范围（新视界）", "bool", false));
        add(new Def("nh_alwaysshowgravitytrapfields", "一直绘制重力井场范围（新视界）", "bool", false));
    }

    public static File settingsFile(File dataDir){
        return new File(dataDir, "settings.bin");
    }

    public static LinkedHashMap<String, SettingsBin.Val> readMap(File dataDir) throws IOException{
        File f = settingsFile(dataDir);
        if(!f.isFile()) return new LinkedHashMap<>();
        return SettingsBin.read(f);
    }

    /** Values shown in the graphics UI: defaults overlaid by actual settings.bin values. */
    public static LinkedHashMap<String, Object> mergedValues(File dataDir) throws IOException{
        LinkedHashMap<String, SettingsBin.Val> map = readMap(dataDir);
        LinkedHashMap<String, Object> vals = new LinkedHashMap<>();
        for(Def d : DEFS){
            vals.put(d.key, d.def);
        }
        for(Map.Entry<String, SettingsBin.Val> e : map.entrySet()){
            Object v = e.getValue().value;
            if(v instanceof Boolean || v instanceof Integer || v instanceof Long || v instanceof Float || v instanceof Double){
                if(DEF_MAP.containsKey(e.getKey())){
                    vals.put(e.getKey(), v);
                }
            }
        }
        return vals;
    }

    /** Writes changes into settings.bin, backing up the original first (settings.bin.pc.bak). */
    public static void writeChanges(File dataDir, Map<String, Object> changes) throws IOException{
        if(dataDir == null) throw new IOException("没有数据目录");
        dataDir.mkdirs();
        File f = settingsFile(dataDir);
        LinkedHashMap<String, SettingsBin.Val> map;
        if(f.isFile()){
            map = SettingsBin.read(f);
        }else{
            map = new LinkedHashMap<>();
        }
        for(Map.Entry<String, Object> e : changes.entrySet()){
            String k = e.getKey();
            Object v = e.getValue();
            if(v == null) continue;
            SettingsBin.Val old = map.get(k);
            SettingsBin.Val nv = old == null ? SettingsBin.fromObject(v) : new SettingsBin.Val(old.type, SettingsBin.coerce(old, v));
            if(nv != null) map.put(k, nv);
        }
        if(f.isFile()){
            File bak = new File(dataDir, "settings.bin.pc.bak");
            if(!bak.exists()){
                try{
                    Util.copyTree(f, bak);
                }catch(Throwable ignored){}
            }
        }
        SettingsBin.write(f, map);
    }

    public static LinkedHashMap<String, Object> preset(String name){
        LinkedHashMap<String, Object> m = new LinkedHashMap<>();
        if("smooth".equals(name)){
            m.put("fpscap", 60);
            m.put("bloom", false);
            m.put("effects", false);
            m.put("atmosphere", false);
            m.put("animatedwater", false);
            m.put("animatedshields", false);
            m.put("showweather", false);
            m.put("linear", false);
            m.put("pixelate", false);
            m.put("destroyedblocks", false);
            m.put("blockstatus", false);
            m.put("minimap", false);
            m.put("screenshake", 4);
            m.put("nh_effectdetail", false);
        }else if("balanced".equals(name)){
            m.put("fpscap", 60);
            m.put("bloom", false);
            m.put("effects", true);
            m.put("atmosphere", false);
            m.put("animatedwater", true);
            m.put("animatedshields", false);
            m.put("showweather", true);
            m.put("linear", false);
            m.put("pixelate", false);
            m.put("destroyedblocks", true);
            m.put("blockstatus", false);
            m.put("minimap", false);
            m.put("screenshake", 4);
            m.put("nh_effectdetail", false);
        }else if("default".equals(name)){
            for(Def d : DEFS){
                if(d.key.equals("uiscale")) continue;
                if(d.key.equals("landscape")) continue;
                m.put(d.key, d.def);
            }
        }
        return m;
    }
}
