package com.dsh.mindustrylauncher.pc;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.*;

/** Reads, imports, enables/disables and deletes Mindustry mods. */
public class ModManager{
    public static class ModInfo{
        public File file;
        public boolean directory;
        public boolean fileDisabled; // located in mods-disabled
        public String fileName = "";
        public long size;
        public long mtime;
        public String name = "";
        public String displayName = "";
        public String version = "";
        public String minGameVersion = "";
        public String main = "";
        public String author = "";
        public String description = "";
        public String repo = "";
        public boolean java;
        public boolean hasMeta;
        public boolean compatible = true;
        public boolean gameEnabled = true;
        public String parseError = "";
        public byte[] iconBytes;

        public boolean effectiveEnabled(){
            return !fileDisabled && gameEnabled;
        }

        public String cleanName(){
            String s = Util.cleanMcText(displayName == null || displayName.isEmpty() ? name : displayName);
            return s == null || s.trim().isEmpty() ? fileName : s;
        }
    }

    public static File modsDir(File dataDir){
        return new File(dataDir, "mods");
    }

    public static File disabledDir(File dataDir){
        return new File(dataDir, "mods-disabled");
    }

    public static LinkedHashMap<String, SettingsBin.Val> readSettings(File dataDir){
        try{
            return GameSettings.readMap(dataDir);
        }catch(Throwable t){
            return new LinkedHashMap<>();
        }
    }

    public static String settingKey(String modName){
        return "mod-" + modName.toLowerCase(Locale.ROOT).replace(" ", "-") + "-enabled";
    }

    public static List<ModInfo> list(File dataDir, String instanceVersion, boolean isolation, int[] hiddenOut){
        List<ModInfo> out = new ArrayList<>();
        int hidden = 0;
        LinkedHashMap<String, SettingsBin.Val> smap = readSettings(dataDir);
        int[] game = Util.parseVersion(instanceVersion);

        for(int di = 0; di < 2; di++){
            File dir = di == 0 ? modsDir(dataDir) : disabledDir(dataDir);
            File[] list = dir.listFiles();
            if(list == null) continue;
            Arrays.sort(list, new Comparator<File>(){
                public int compare(File a, File b){
                    return a.getName().compareToIgnoreCase(b.getName());
                }
            });
            for(File f : list){
                String ln = f.getName().toLowerCase(Locale.ROOT);
                ModInfo m;
                if(f.isDirectory()){
                    boolean isDirMod = new File(f, "mod.json").isFile() || new File(f, "mod.hjson").isFile() || new File(f, "plugin.json").isFile();
                    if(!isDirMod) continue;
                    m = readDirMod(f, di == 1);
                }else{
                    if(!(ln.endsWith(".zip") || ln.endsWith(".jar"))) continue;
                    m = readZipMod(f, di == 1);
                }
                m.gameEnabled = true;
                if(m.name != null && !m.name.isEmpty()){
                    String key = settingKey(m.name);
                    SettingsBin.Val v = smap.get(key);
                    if(v != null && v.value instanceof Boolean){
                        m.gameEnabled = (Boolean)v.value;
                    }
                }
                if(game == null){
                    m.compatible = true;
                }else{
                    m.compatible = Util.compatible(game, m.minGameVersion);
                }
                if(isolation && game != null && !m.compatible){
                    hidden++;
                    continue;
                }
                out.add(m);
            }
        }
        if(hiddenOut != null && hiddenOut.length > 0) hiddenOut[0] = hidden;
        return out;
    }

    private static void parseMetaText(String text, ModInfo m){
        if(text == null) return;
        if(text.startsWith("\uFEFF")) text = text.substring(1);
        text = text.trim();
        m.hasMeta = true;
        boolean parsed = false;
        if(text.startsWith("{")){
            Map<String, Object> j = MiniJson.parseObject(text);
            if(j != null){
                m.name = str(j.get("name"), m.name);
                m.displayName = str(j.get("displayName"), m.displayName);
                if(j.get("version") != null) m.version = String.valueOf(j.get("version"));
                if(j.get("minGameVersion") != null) m.minGameVersion = String.valueOf(j.get("minGameVersion"));
                m.main = str(j.get("main"), m.main);
                m.author = str(j.get("author"), m.author);
                m.description = str(j.get("description"), m.description);
                m.repo = str(j.get("repo"), m.repo);
                if(Boolean.TRUE.equals(j.get("java"))) m.java = true;
                parsed = true;
            }
        }
        if(!parsed){
            m.name = hjson(text, "name", m.name);
            m.displayName = hjson(text, "displayName", m.displayName);
            m.version = hjson(text, "version", m.version);
            m.minGameVersion = hjson(text, "minGameVersion", m.minGameVersion);
            m.main = hjson(text, "main", m.main);
            m.author = hjson(text, "author", m.author);
            m.description = hjson(text, "description", m.description);
            m.repo = hjson(text, "repo", m.repo);
            if("true".equalsIgnoreCase(hjson(text, "java", ""))) m.java = true;
        }
    }

    private static String str(Object o, String def){
        return o == null ? def : String.valueOf(o);
    }

    private static String hjson(String text, String key, String def){
        try{
            Matcher mq = Pattern.compile("(?m)^\\s*\"?" + Pattern.quote(key) + "\"?\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"").matcher(text);
            if(mq.find()){
                String v = mq.group(1);
                v = v.replace("\\n", "\n").replace("\\\"", "\"").replace("\\\\", "\\");
                return v.trim();
            }
            Matcher m = Pattern.compile("(?m)^\\s*\"?" + Pattern.quote(key) + "\"?\\s*:\\s*\"?([^\"\\n,#]*)").matcher(text);
            if(m.find()){
                String v = m.group(1).trim();
                if(v.endsWith(",")) v = v.substring(0, v.length() - 1).trim();
                return v;
            }
        }catch(Throwable ignored){}
        return def;
    }

    public static ModInfo readZipMod(File f, boolean disabled){
        ModInfo m = new ModInfo();
        m.file = f;
        m.directory = false;
        m.fileDisabled = disabled;
        m.fileName = f.getName();
        m.size = f.length();
        m.mtime = f.lastModified();
        m.java = f.getName().toLowerCase(Locale.ROOT).endsWith(".jar");
        boolean hasClass = false;
        byte[] icon = null;
        int limit = 512 * 1024;
        try(ZipInputStream zis = new ZipInputStream(new BufferedInputStream(new FileInputStream(f)))){
            ZipEntry e;
            while((e = zis.getNextEntry()) != null){
                if(e.isDirectory()) continue;
                String n = e.getName();
                String base = n.substring(n.lastIndexOf('/') + 1);
                if(n.endsWith(".class") || base.equals("classes.dex")) hasClass = true;
                if(base.equals("icon.png") && icon == null){
                    icon = readLimited(zis, limit);
                    continue;
                }
                if(base.equals("mod.json") || base.equals("mod.hjson") || base.equals("plugin.json")){
                    byte[] b = readLimited(zis, limit);
                    if(b != null && b.length > 0){
                        parseMetaText(new String(b, StandardCharsets.UTF_8), m);
                    }
                }
            }
        }catch(Throwable t){
            m.parseError = String.valueOf(t.getMessage());
        }
        if(icon != null && icon.length > 0) m.iconBytes = icon;
        if(hasClass || (m.main != null && !m.main.isEmpty())) m.java = true;
        if(m.displayName.isEmpty()) m.displayName = m.name;
        return m;
    }

    public static ModInfo readDirMod(File dir, boolean disabled){
        ModInfo m = new ModInfo();
        m.file = dir;
        m.directory = true;
        m.fileDisabled = disabled;
        m.fileName = dir.getName();
        m.size = Util.dirSize(dir);
        m.mtime = dir.lastModified();
        try{
            for(String mf : new String[]{"mod.json", "mod.hjson", "plugin.json"}){
                File f = new File(dir, mf);
                if(!f.isFile()) continue;
                String text = Util.readText(f, 512 * 1024);
                if(!text.trim().isEmpty()){
                    parseMetaText(text, m);
                    break;
                }
            }
        }catch(Throwable t){
            m.parseError = String.valueOf(t.getMessage());
        }
        File icon = new File(dir, "icon.png");
        if(icon.isFile()){
            try(InputStream in = new FileInputStream(icon)){
                m.iconBytes = readLimited(in, 512 * 1024);
            }catch(Throwable ignored){}
        }
        if((m.main != null && !m.main.isEmpty()) || new File(dir, "classes.dex").isFile() || new File(dir, "classes.jar").isFile()){
            m.java = true;
        }
        if(m.displayName.isEmpty()) m.displayName = m.name;
        return m;
    }

    private static byte[] readLimited(InputStream in, int limit) throws IOException{
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int total = 0;
        int r;
        while(total < limit && (r = in.read(buf, 0, Math.min(buf.length, limit - total))) > 0){
            bos.write(buf, 0, r);
            total += r;
        }
        return bos.toByteArray();
    }

    public static void toggle(File dataDir, ModInfo m, boolean enable) throws IOException{
        dataDir.mkdirs();
        File mods = modsDir(dataDir);
        File dis = disabledDir(dataDir);
        mods.mkdirs();
        if(enable){
            if(m.fileDisabled && m.file != null && m.file.exists()){
                File to = new File(mods, m.file.getName());
                if(to.exists()) throw new IOException("目标位置已存在同名文件: " + to.getName());
                dis.mkdirs();
                Files.move(m.file.toPath(), to.toPath());
                m.file = to;
                m.fileDisabled = false;
            }
            writeModSetting(dataDir, m.name, true);
        }else{
            if(!m.fileDisabled && m.file != null && m.file.exists()){
                File to = new File(dis, m.file.getName());
                if(to.exists()) throw new IOException("目标位置已存在同名文件: " + to.getName());
                dis.mkdirs();
                Files.move(m.file.toPath(), to.toPath());
                m.file = to;
                m.fileDisabled = true;
            }
            writeModSetting(dataDir, m.name, false);
        }
    }

    public static void writeModSetting(File dataDir, String modName, boolean enabled) throws IOException{
        if(modName == null || modName.trim().isEmpty()) return;
        dataDir.mkdirs();
        File f = new File(dataDir, "settings.bin");
        LinkedHashMap<String, SettingsBin.Val> map = f.isFile() ? SettingsBin.read(f) : new LinkedHashMap<>();
        if(f.isFile()){
            File bak = new File(dataDir, "settings.bin.pc.bak");
            if(!bak.exists()) Util.copyTree(f, bak);
        }
        map.put(settingKey(modName), new SettingsBin.Val(SettingsBin.TYPE_BOOL, Boolean.valueOf(enabled)));
        SettingsBin.write(f, map);
    }

    public static void delete(File dataDir, ModInfo m) throws IOException{
        if(m == null || m.file == null) return;
        File base = m.fileDisabled ? disabledDir(dataDir) : modsDir(dataDir);
        String basePath = base.getCanonicalPath();
        String targetPath = m.file.getCanonicalPath();
        if(!targetPath.startsWith(basePath + File.separator)){
            throw new IOException("拒绝删除模组目录之外的文件");
        }
        if(!Util.deleteRecursive(m.file)){
            throw new IOException("删除失败: " + m.file.getName());
        }
    }

    public static File importFile(File dataDir, File src) throws IOException{
        File mods = modsDir(dataDir);
        mods.mkdirs();
        String name = src.getName();
        String base = Util.stripExt(name);
        String ext = Util.fileExt(name);
        if(!ext.isEmpty()) ext = "." + ext;
        String finalName = name;
        int n = 1;
        File dest = new File(mods, finalName);
        while(dest.exists()){
            finalName = base + " (" + n + ")" + ext;
            dest = new File(mods, finalName);
            n++;
        }
        Util.copyTree(src, dest);
        return dest;
    }

    /** Extract zip file entries? (not needed) */
}
