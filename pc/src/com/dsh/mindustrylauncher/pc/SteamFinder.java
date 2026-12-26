package com.dsh.mindustrylauncher.pc;

import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Locates Mindustry desktop jars installed via Steam (supports custom library folders). */
public class SteamFinder{
    public static class Result{
        public File jar;
        public File mindustryDir;
        public File steamRoot;
        public final List<String> searched = new ArrayList<>();
    }

    public static Result find(){
        Result res = new Result();
        Set<File> roots = new LinkedHashSet<>();
        String override = System.getenv("PIXEL_FACTORY_STEAM_ROOTS");
        if(override != null && !override.trim().isEmpty()){
            for(String p : override.split(Pattern.quote(File.pathSeparator))){
                if(!p.trim().isEmpty()) roots.add(new File(p.trim()));
            }
        }else{
            roots.addAll(steamRoots());
        }
        Set<File> libraries = new LinkedHashSet<>();
        for(File root : roots){
            if(root == null) continue;
            if(root.isDirectory()) libraries.add(root);
            libraries.addAll(readLibraryFolders(new File(root, "steamapps/libraryfolders.vdf")));
        }
        Set<File> commonDirs = new LinkedHashSet<>();
        for(File root : roots){
            if(root == null) continue;
            commonDirs.add(new File(root, "steamapps/common/Mindustry"));
        }
        for(File lib : libraries){
            commonDirs.add(new File(lib, "steamapps/common/Mindustry"));
            commonDirs.add(new File(lib, "common/Mindustry"));
        }

        for(File dir : commonDirs){
            res.searched.add(dir.getAbsolutePath());
            if(!dir.isDirectory()) continue;
            if(res.mindustryDir == null){
                res.mindustryDir = dir;
                // find steam root (parent of steamapps)
                File p = dir.getParentFile(); // common
                if(p != null && p.getParentFile() != null){
                    File sa = p.getParentFile(); // steamapps
                    if(sa.getParentFile() != null) res.steamRoot = sa.getParentFile();
                }
            }
            File jar = findJarIn(dir);
            if(jar != null && res.jar == null){
                res.jar = jar;
                res.mindustryDir = dir;
                break;
            }
        }
        return res;
    }

    public static Set<File> steamRoots(){
        Set<File> roots = new LinkedHashSet<>();
        String home = System.getProperty("user.home", "");
        if(Util.isWindows()){
            String pf = System.getenv("ProgramFiles");
            String pf86 = System.getenv("ProgramFiles(x86)");
            List<File> base = new ArrayList<>();
            if(pf != null) base.add(new File(pf, "Steam"));
            if(pf86 != null) base.add(new File(pf86, "Steam"));
            base.add(new File("C:/Program Files (x86)/Steam"));
            base.add(new File("C:/Program Files/Steam"));
            base.add(new File("C:/Steam"));
            base.add(new File("C:/SteamLibrary"));
            // registry
            String reg = queryRegistry("HKCU\\Software\\Valve\\Steam", "SteamPath");
            if(reg != null && !reg.trim().isEmpty()) base.add(new File(reg.trim().replace('/', '\\')));
            String reg2 = queryRegistry("HKLM\\SOFTWARE\\WOW6432Node\\Valve\\Steam", "InstallPath");
            if(reg2 != null && !reg2.trim().isEmpty()) base.add(new File(reg2.trim().replace('/', '\\')));
            // common drive letters
            for(char c = 'D'; c <= 'Z'; c++){
                String d = c + ":/";
                base.add(new File(d + "Steam"));
                base.add(new File(d + "SteamLibrary"));
                base.add(new File(d + "Program Files (x86)/Steam"));
                base.add(new File(d + "Program Files/Steam"));
                base.add(new File(d + "Games/Steam"));
                base.add(new File(d + "Games/SteamLibrary"));
            }
            for(File f : base){
                if(f != null && f.isDirectory()) roots.add(f);
            }
        }else if(Util.isMac()){
            roots.add(new File(home, "Library/Application Support/Steam"));
            roots.add(new File("/Applications/Steam.app/Contents/MacOS/Steam"));
        }else{
            roots.add(new File(home, ".steam/steam"));
            roots.add(new File(home, ".steam/root"));
            roots.add(new File(home, ".local/share/Steam"));
            roots.add(new File(home, ".var/app/com.valvesoftware.Steam/.local/share/Steam"));
            roots.add(new File(home, "snap/steam/common/.local/share/Steam"));
            // keep only existing ones, but still allow nonexistent for vdf checks? filtered for dirs
            Set<File> existing = new LinkedHashSet<>();
            for(File f : roots){
                if(f.isDirectory()) existing.add(f);
            }
            roots = existing;
        }
        return roots;
    }

    private static String queryRegistry(String key, String valueName){
        if(!Util.isWindows()) return null;
        Process p = null;
        try{
            ProcessBuilder pb = new ProcessBuilder("reg", "query", key, "/v", valueName);
            pb.redirectErrorStream(true);
            p = pb.start();
            byte[] buf = new byte[8192];
            StringBuilder sb = new StringBuilder();
            try(InputStream in = p.getInputStream()){
                int r;
                while((r = in.read(buf)) > 0) sb.append(new String(buf, 0, r, StandardCharsets.UTF_8));
            }
            p.waitFor();
            String out = sb.toString();
            for(String line : out.split("\\r?\\n")){
                if(line.contains(valueName) && line.contains("REG_SZ")){
                    int idx = line.indexOf("REG_SZ");
                    String v = line.substring(idx + "REG_SZ".length()).trim();
                    if(!v.isEmpty()) return v;
                }
            }
        }catch(Throwable ignored){
        }finally{
            if(p != null) try{ p.destroy(); }catch(Throwable ignored){}
        }
        return null;
    }

    /** Parse Steam's libraryfolders.vdf to get library root paths. */
    public static List<File> readLibraryFolders(File vdf){
        List<File> out = new ArrayList<>();
        if(vdf == null || !vdf.isFile()) return out;
        try{
            String text = Util.readText(vdf, 512 * 1024);
            for(String rawLine : text.split("\\r?\\n")){
                String line = rawLine.trim();
                if(!line.startsWith("\"")) continue;
                int k1 = line.indexOf('"', 1);
                if(k1 < 0) continue;
                String key = line.substring(1, k1);
                if(!(key.equalsIgnoreCase("path") || key.matches("\\d+") || key.equalsIgnoreCase("base"))) continue;
                int q1 = line.indexOf('"', k1 + 1);
                if(q1 < 0) continue;
                int q2 = line.indexOf('"', q1 + 1);
                if(q2 < 0) continue;
                String val = line.substring(q1 + 1, q2);
                val = unescapeVdf(val);
                if(val.isEmpty()) continue;
                // older vdf "1" entries may be "D:\\SteamLibrary"; ignore non-path values
                if(key.matches("\\d+") && !(val.contains("/") || val.contains("\\") || val.matches("^[A-Za-z]:.*"))) continue;
                File f = new File(val);
                if(!out.contains(f)) out.add(f);
            }
        }catch(Throwable ignored){}
        return out;
    }

    public static String unescapeVdf(String s){
        StringBuilder sb = new StringBuilder();
        for(int i = 0; i < s.length(); i++){
            char c = s.charAt(i);
            if(c == '\\' && i + 1 < s.length()){
                char n = s.charAt(i + 1);
                if(n == '\\' || n == '"'){
                    sb.append(n);
                    i++;
                    continue;
                }
            }
            sb.append(c);
        }
        return sb.toString();
    }

    public static File findJarIn(File dir){
        if(dir == null || !dir.isDirectory()) return null;
        File[] list = dir.listFiles();
        if(list == null) return null;
        List<File> jars = new ArrayList<>();
        for(File f : list){
            if(f.isFile() && f.getName().toLowerCase(Locale.ROOT).endsWith(".jar")){
                jars.add(f);
            }
        }
        // 1) exact Mindustry.jar (case-insensitive)
        for(File f : jars){
            if(f.getName().equalsIgnoreCase("Mindustry.jar")) return f;
        }
        // 2) name contains mindustry and looks like a game jar
        for(File f : jars){
            if(f.getName().toLowerCase(Locale.ROOT).contains("mindustry") && LauncherStore.looksLikeMindustryJar(f)) return f;
        }
        // 3) any jar that looks like the game jar
        for(File f : jars){
            if(LauncherStore.looksLikeMindustryJar(f)) return f;
        }
        return null;
    }
}
