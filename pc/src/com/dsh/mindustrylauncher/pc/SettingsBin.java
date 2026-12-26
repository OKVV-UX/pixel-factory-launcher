package com.dsh.mindustrylauncher.pc;

import java.io.*;
import java.util.*;

/** Reads/writes Arc framework settings.bin (DataOutputStream based format). */
public class SettingsBin{
    public static final int TYPE_BOOL = 0, TYPE_INT = 1, TYPE_LONG = 2, TYPE_FLOAT = 3, TYPE_STRING = 4, TYPE_BINARY = 5;

    public static class Val{
        public int type;
        public Object value;
        public Val(int type, Object value){ this.type = type; this.value = value; }
    }

    public static LinkedHashMap<String, Val> read(File file) throws IOException{
        if(!file.exists() || file.length() == 0) return new LinkedHashMap<>();
        try(InputStream fin = new FileInputStream(file)){
            return read(fin);
        }
    }

    public static LinkedHashMap<String, Val> read(InputStream fin) throws IOException{
        LinkedHashMap<String, Val> map = new LinkedHashMap<>();
        try(DataInputStream in = new DataInputStream(new BufferedInputStream(fin))){
            int count = in.readInt();
            if(count < 0 || count > 100000) throw new IOException("bad settings count: " + count);
            for(int i = 0; i < count; i++){
                String key = in.readUTF();
                int type = in.readUnsignedByte();
                Object v;
                switch(type){
                    case TYPE_BOOL: v = in.readBoolean(); break;
                    case TYPE_INT: v = in.readInt(); break;
                    case TYPE_LONG: v = in.readLong(); break;
                    case TYPE_FLOAT: v = in.readFloat(); break;
                    case TYPE_STRING: v = in.readUTF(); break;
                    case TYPE_BINARY: {
                        int len = in.readInt();
                        if(len < 0 || len > 64 * 1024 * 1024) throw new IOException("bad binary length");
                        byte[] b = new byte[len];
                        in.readFully(b);
                        v = b;
                        break;
                    }
                    default: throw new IOException("unknown setting type " + type + " for " + key);
                }
                map.put(key, new Val(type, v));
            }
        }
        return map;
    }

    public static void write(File file, LinkedHashMap<String, Val> map) throws IOException{
        File parent = file.getParentFile();
        if(parent != null) parent.mkdirs();
        try(OutputStream fos = new FileOutputStream(file)){
            write(fos, map);
        }
    }

    public static void write(OutputStream fos, LinkedHashMap<String, Val> map) throws IOException{
        try(DataOutputStream out = new DataOutputStream(new BufferedOutputStream(fos))){
            out.writeInt(map.size());
            for(Map.Entry<String, Val> e : map.entrySet()){
                out.writeUTF(e.getKey());
                Val v = e.getValue();
                out.writeByte(v.type);
                switch(v.type){
                    case TYPE_BOOL: out.writeBoolean((Boolean)v.value); break;
                    case TYPE_INT: out.writeInt((Integer)v.value); break;
                    case TYPE_LONG: out.writeLong((Long)v.value); break;
                    case TYPE_FLOAT: out.writeFloat((Float)v.value); break;
                    case TYPE_STRING: out.writeUTF((String)v.value); break;
                    case TYPE_BINARY: {
                        byte[] b = (byte[])v.value;
                        out.writeInt(b.length);
                        out.write(b);
                        break;
                    }
                    default: throw new IOException("unknown type " + v.type);
                }
            }
        }
    }

    public static Set<String> BOOL_KEYS = new HashSet<>(Arrays.asList(
        "bloom", "effects", "atmosphere", "destroyedblocks", "blockstatus", "playerchat", "coreitems",
        "minimap", "smoothcamera", "position", "fps", "playerindicators", "indicators", "showweather",
        "animatedwater", "animatedshields", "linear", "pixelate", "skipcoreanimation", "swapdiagonal",
        "landscape", "vsync", "fullscreen", "borderlesswindow", "autotarget", "keyboard", "touchscreen",
        "crashreport", "savecreate", "blockreplace", "conveyorpathfinding", "hints", "logichints",
        "backgroundpause", "buildautopause", "doubletapmine", "modcrashdisable", "publichost",
        "nh_effectdetail", "nh_overridecost", "nh_debugging", "nh_hide_starting_log", "nh_experimental",
        "alwaysshowgravitytrapfields", "nh_alwaysshowgravitytrapfields", "nh_alwaysshowgravitytrapfields",
        "showweather", "animatedshields"
    ));

    public static Set<String> INT_KEYS = new HashSet<>(Arrays.asList(
        "fpscap", "uiscale", "screenshake", "chatopacity", "lasersopacity", "bridgeopacity",
        "saveinterval", "playerlimit", "musicvol", "sfxvol", "ambientvol"
    ));

    public static Val fromObject(Object o){
        if(o instanceof Boolean) return new Val(TYPE_BOOL, o);
        if(o instanceof Integer) return new Val(TYPE_INT, o);
        if(o instanceof Long) return new Val(TYPE_LONG, o);
        if(o instanceof Float) return new Val(TYPE_FLOAT, o);
        if(o instanceof Double) return new Val(TYPE_FLOAT, ((Double)o).floatValue());
        if(o instanceof String) return new Val(TYPE_STRING, o);
        return null;
    }

    public static Object coerce(Val existing, Object incoming){
        if(incoming == null) return null;
        if(existing == null) return incoming;
        switch(existing.type){
            case TYPE_BOOL: return (incoming instanceof Boolean) ? incoming : Boolean.parseBoolean(String.valueOf(incoming));
            case TYPE_INT: return (incoming instanceof Number) ? ((Number)incoming).intValue() : Integer.parseInt(String.valueOf(incoming).trim());
            case TYPE_LONG: return (incoming instanceof Number) ? ((Number)incoming).longValue() : Long.parseLong(String.valueOf(incoming).trim());
            case TYPE_FLOAT: return (incoming instanceof Number) ? ((Number)incoming).floatValue() : Float.parseFloat(String.valueOf(incoming).trim());
            case TYPE_STRING: return String.valueOf(incoming);
            default: return incoming;
        }
    }
}
