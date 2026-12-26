package com.dsh.mindustrylauncher.pc;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.jar.Attributes;
import java.util.jar.JarFile;
import java.util.jar.Manifest;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Launcher configuration and instance list (config.properties). */
public class LauncherStore{
    public static class Instance{
        public String id = "";
        public String name = "";
        public String jar = "";
        public String version = "";
        public boolean useSystemData = true;

        public File jarFile(){
            return new File(jar);
        }
    }

    public final File homeDir;
    public final File configFile;
    public String activeId = "";
    public final List<Instance> instances = new ArrayList<>();
    public String javaPath = "";
    public int maxMem = 2048;
    public String jvmArgs = "";
    public String gameArgs = "";
    public boolean versionIsolation = true;

    public LauncherStore(){
        String env = System.getenv("PIXEL_FACTORY_HOME");
        if(env != null && !env.trim().isEmpty()){
            homeDir = new File(env.trim());
        }else{
            homeDir = new File(System.getProperty("user.home", "."), ".pixel-factory-launcher");
        }
        homeDir.mkdirs();
        configFile = new File(homeDir, "config.properties");
        load();
    }

    public Properties props(){
        return new Properties();
    }

    public void load(){
        instances.clear();
        activeId = "";
        if(!configFile.isFile()) return;
        Properties p = new Properties();
        try(InputStream in = new FileInputStream(configFile)){
            p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        }catch(Throwable ignored){}
        javaPath = p.getProperty("javaPath", "");
        try{ maxMem = Integer.parseInt(p.getProperty("maxMem", "2048").trim()); }catch(Throwable ignored){ maxMem = 2048; }
        jvmArgs = p.getProperty("jvmArgs", "");
        gameArgs = p.getProperty("gameArgs", "");
        versionIsolation = !"false".equalsIgnoreCase(p.getProperty("versionIsolation", "true"));
        String list = p.getProperty("instances", "");
        if(!list.trim().isEmpty()){
            for(String id : list.split(",")){
                id = id.trim();
                if(id.isEmpty()) continue;
                Instance ins = new Instance();
                ins.id = id;
                ins.name = p.getProperty("inst." + id + ".name", id);
                ins.jar = p.getProperty("inst." + id + ".jar", "");
                ins.version = p.getProperty("inst." + id + ".version", "");
                ins.useSystemData = !"false".equalsIgnoreCase(p.getProperty("inst." + id + ".useSystemData", "true"));
                if(!ins.jar.isEmpty()) instances.add(ins);
            }
        }
        activeId = p.getProperty("active", "");
        if(find(activeId) == null){
            activeId = instances.isEmpty() ? "" : instances.get(0).id;
        }
    }

    public void save(){
        Properties p = new Properties();
        p.setProperty("javaPath", javaPath == null ? "" : javaPath);
        p.setProperty("maxMem", String.valueOf(maxMem));
        p.setProperty("jvmArgs", jvmArgs == null ? "" : jvmArgs);
        p.setProperty("gameArgs", gameArgs == null ? "" : gameArgs);
        p.setProperty("versionIsolation", String.valueOf(versionIsolation));
        p.setProperty("active", activeId == null ? "" : activeId);
        StringBuilder ids = new StringBuilder();
        for(Instance ins : instances){
            if(ids.length() > 0) ids.append(',');
            ids.append(ins.id);
            p.setProperty("inst." + ins.id + ".name", ins.name == null ? "" : ins.name);
            p.setProperty("inst." + ins.id + ".jar", ins.jar == null ? "" : ins.jar);
            p.setProperty("inst." + ins.id + ".version", ins.version == null ? "" : ins.version);
            p.setProperty("inst." + ins.id + ".useSystemData", String.valueOf(ins.useSystemData));
        }
        p.setProperty("instances", ids.toString());
        try{
            homeDir.mkdirs();
            try(OutputStream out = new FileOutputStream(configFile)){
                p.store(new OutputStreamWriter(out, StandardCharsets.UTF_8), "Pixel Factory Launcher PC " + Util.APP_VERSION);
            }
        }catch(Throwable ignored){}
    }

    public Instance find(String id){
        if(id == null) return null;
        for(Instance ins : instances){
            if(id.equals(ins.id)) return ins;
        }
        return null;
    }

    public Instance active(){
        Instance ins = find(activeId);
        if(ins == null && !instances.isEmpty()) ins = instances.get(0);
        return ins;
    }

    public void setActive(String id){
        if(find(id) != null){
            activeId = id;
            save();
        }
    }

    /** Adds an instance for the given game jar; returns existing instance if already added. */
    public Instance addInstance(File jar) throws IOException{
        File canon = jar.getCanonicalFile();
        if(!canon.isFile()) throw new IOException("文件不存在: " + canon);
        String id = "inst-" + Util.sha1Hex(canon.getAbsolutePath());
        Instance existing = find(id);
        if(existing != null){
            existing.jar = canon.getAbsolutePath();
            existing.name = Util.stripExt(canon.getName());
            existing.version = guessVersion(canon);
            activeId = id;
            save();
            return existing;
        }
        Instance ins = new Instance();
        ins.id = id;
        ins.jar = canon.getAbsolutePath();
        ins.name = Util.stripExt(canon.getName());
        ins.version = guessVersion(canon);
        ins.useSystemData = true;
        instances.add(ins);
        activeId = id;
        save();
        return ins;
    }

    public void removeInstance(String id){
        Instance ins = find(id);
        if(ins == null) return;
        instances.remove(ins);
        if(id.equals(activeId)){
            activeId = instances.isEmpty() ? "" : instances.get(0).id;
        }
        // also delete isolated data folder if it belongs to this instance
        try{
            File root = instanceRoot(id);
            if(root.exists()) Util.deleteRecursive(root);
        }catch(Throwable ignored){}
        save();
    }

    public File instanceRoot(String id){
        return new File(new File(homeDir, "instances"), id);
    }

    /** Parent of "Mindustry" data folder used for isolation env vars. */
    public File dataRoot(String id){
        return new File(instanceRoot(id), "data");
    }

    public File systemDataDir(){
        if(Util.isWindows()){
            String base = System.getenv("APPDATA");
            if(base == null || base.trim().isEmpty()) base = new File(System.getProperty("user.home", "."), "AppData/Roaming").getAbsolutePath();
            return new File(base, "Mindustry");
        }else if(Util.isMac()){
            return new File(System.getProperty("user.home", ".") + "/Library/Application Support", "Mindustry");
        }else{
            String base = System.getenv("XDG_DATA_HOME");
            if(base == null || base.trim().isEmpty()) base = new File(System.getProperty("user.home", "."), ".local/share").getAbsolutePath();
            return new File(base, "Mindustry");
        }
    }

    public File isolatedDataDir(String id){
        File root = dataRoot(id);
        if(Util.isMac()){
            return new File(root, "Library/Application Support/Mindustry");
        }
        return new File(root, "Mindustry");
    }

    /** Actual game data directory (contains settings.bin, mods/, saves/). */
    public File dataDir(Instance ins){
        if(ins == null) return systemDataDir();
        return ins.useSystemData ? systemDataDir() : isolatedDataDir(ins.id);
    }

    /** Try to detect the Mindustry build/version from jar manifest or filename. Returns "" if unknown. */
    public static String guessVersion(File jar){
        if(jar == null || !jar.isFile()) return "";
        try(JarFile jf = new JarFile(jar)){
            Manifest mf = jf.getManifest();
            if(mf != null){
                Attributes a = mf.getMainAttributes();
                String[] keys = {"Mindustry-Version", "Implementation-Version", "Specification-Version", "Build-Number", "Build", "Game-Version"};
                for(String k : keys){
                    String v = a.getValue(k);
                    String found = versionFromString(v);
                    if(!found.isEmpty()) return found;
                }
            }
        }catch(Throwable ignored){}
        return versionFromString(Util.stripExt(jar.getName()));
    }

    public static String versionFromString(String s){
        if(s == null || s.trim().isEmpty()) return "";
        int[] v = Util.parseVersion(s);
        if(v != null && v[0] >= 90){
            return Util.versionStr(v);
        }
        return "";
    }

    /** True if file is a Mindustry desktop jar (contains desktop launcher or mindustry classes). */
    public static boolean looksLikeMindustryJar(File f){
        if(f == null || !f.isFile() || !f.getName().toLowerCase(Locale.ROOT).endsWith(".jar")) return false;
        try(JarFile jf = new JarFile(f)){
            try{
                Manifest mf = jf.getManifest();
                if(mf != null){
                    String mc = mf.getMainAttributes().getValue("Main-Class");
                    if(mc != null && mc.toLowerCase(Locale.ROOT).contains("mindustry")) return true;
                }
            }catch(Throwable ignored){}
            Enumeration<java.util.jar.JarEntry> en = jf.entries();
            boolean hasMindustry = false;
            while(en.hasMoreElements()){
                String n = en.nextElement().getName();
                if(n.equals("mindustry/desktop/DesktopLauncher.class")) return true;
                if(n.endsWith("mindustry/Vars.class") || n.equals("mindustry/Vars.class")) return true;
                if(n.startsWith("mindustry/")) hasMindustry = true;
            }
            return hasMindustry;
        }catch(Throwable t){
            return false;
        }
    }
}
