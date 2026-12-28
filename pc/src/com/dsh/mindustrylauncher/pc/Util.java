package com.dsh.mindustrylauncher.pc;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.*;

public class Util{
    public static final String APP_NAME = "像素工厂启动器 PC 版";
    public static final String APP_VERSION = "10.12";
    public static final String PROJECT_URL = "https://github.com/OKVV-UX/pixel-factory-launcher";
    public static final String PROMO_URL = "https://github.com/OKVV-UX/pixel-factory-launcher/releases/download/v8.7/pixel-factory-launcher-promo-8.7.mp4";

    public static boolean isWindows(){
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    public static boolean isMac(){
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        return os.contains("mac") || os.contains("darwin");
    }

    public static boolean isLinux(){
        return !isWindows() && !isMac();
    }

    /** Parse a version like 135.2 / 146 / v160.7; prefers numbers >= 90. */
    public static int[] parseVersion(String s){
        if(s == null) return null;
        s = s.trim();
        if(s.isEmpty()) return null;
        try{
            Matcher bm = Pattern.compile("(?i)build\\s*(\\d{2,4})(?:\\.(\\d+))?").matcher(s);
            int[] bpBest = null;
            while(bm.find()){
                int maj = Integer.parseInt(bm.group(1));
                int min = bm.group(2) == null ? 0 : Integer.parseInt(bm.group(2));
                if(maj >= 90) bpBest = new int[]{maj, min};
            }
            if(bpBest != null) return bpBest;
        }catch(Throwable ignored){}
        int[] best = null;
        Matcher m = Pattern.compile("(\\d{2,4})(?:\\.(\\d+))?").matcher(s);
        while(m.find()){
            int maj;
            try{ maj = Integer.parseInt(m.group(1)); }catch(Throwable t){ continue; }
            int min = 0;
            if(m.group(2) != null){
                try{ min = Integer.parseInt(m.group(2)); }catch(Throwable ignored){}
            }
            if(maj >= 90) best = new int[]{maj, min};
        }
        if(best == null){
            Matcher m2 = Pattern.compile("(\\d+)(?:\\.(\\d+))?").matcher(s);
            while(m2.find()){
                try{
                    int maj = Integer.parseInt(m2.group(1));
                    int min = m2.group(2) == null ? 0 : Integer.parseInt(m2.group(2));
                    best = new int[]{maj, min};
                }catch(Throwable ignored){}
            }
        }
        return best;
    }

    public static String versionStr(int[] v){
        return v == null ? "" : (v[0] + (v[1] > 0 ? "." + v[1] : ""));
    }

    public static boolean compatible(int[] game, String minGameVersion){
        if(game == null || minGameVersion == null || minGameVersion.trim().isEmpty()) return true;
        int[] mv = parseVersion(minGameVersion);
        if(mv == null) return true;
        return game[0] > mv[0] || (game[0] == mv[0] && game[1] >= mv[1]);
    }

    /** Remove Mindustry color codes like [#000FF] / [green]. */
    public static String cleanMcText(String s){
        if(s == null) return "";
        s = s.replaceAll("\\[#[0-9a-fA-F]{3,8}\\]", "");
        s = s.replaceAll("\\[(?:red|orange|yellow|green|blue|purple|gray|grey|white|black|pink|cyan|accent|stat|neg|pos|info|royal|scarlet|sky|lightgray|darkgray)\\]", "");
        s = s.replace("[]", "");
        return s;
    }

    public static String fmtBytes(long n){
        if(n < 1024) return n + " B";
        if(n < 1024 * 1024) return String.format(Locale.ROOT, "%.1f KB", n / 1024.0);
        if(n < 1024L * 1024 * 1024) return String.format(Locale.ROOT, "%.2f MB", n / (1024.0 * 1024));
        return String.format(Locale.ROOT, "%.2f GB", n / (1024.0 * 1024 * 1024));
    }

    public static String htmlEsc(String s){
        if(s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    public static String readText(File f, int maxBytes){
        if(f == null || !f.isFile()) return "";
        byte[] data = new byte[maxBytes];
        int total = 0;
        try(InputStream in = new FileInputStream(f)){
            int r;
            while(total < maxBytes && (r = in.read(data, total, maxBytes - total)) > 0){
                total += r;
            }
        }catch(Throwable t){
            return "";
        }
        return new String(data, 0, total, StandardCharsets.UTF_8);
    }

    /** Returns the tail end of a text file (up to maxBytes). */
    public static String tailText(File f, int maxBytes){
        if(f == null || !f.isFile()) return "";
        long len = f.length();
        long start = Math.max(0, len - maxBytes);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try(RandomAccessFile raf = new RandomAccessFile(f, "r")){
            raf.seek(start);
            byte[] buf = new byte[8192];
            int r;
            while((r = raf.read(buf)) > 0) bos.write(buf, 0, r);
        }catch(Throwable t){
            return "";
        }
        return new String(bos.toByteArray(), StandardCharsets.UTF_8);
    }

    public static long dirSize(File f){
        if(f == null || !f.exists()) return 0;
        if(f.isFile()) return f.length();
        long total = 0;
        File[] list = f.listFiles();
        if(list != null){
            for(File c : list) total += dirSize(c);
        }
        return total;
    }

    public static boolean deleteRecursive(File f){
        if(f == null || !f.exists()) return false;
        if(f.isDirectory()){
            File[] list = f.listFiles();
            if(list != null){
                for(File c : list) deleteRecursive(c);
            }
        }
        return f.delete();
    }

    /** Copy directory tree; overwrite existing files. Returns copied file count. */
    public static int copyTree(File from, File to) throws IOException{
        if(from == null || !from.exists()) return 0;
        if(from.isDirectory()){
            if(!to.exists() && !to.mkdirs()) throw new IOException("无法创建目录: " + to);
            int count = 0;
            File[] list = from.listFiles();
            if(list != null){
                for(File c : list) count += copyTree(c, new File(to, c.getName()));
            }
            return count;
        }else{
            File parent = to.getParentFile();
            if(parent != null && !parent.exists()) parent.mkdirs();
            try(InputStream in = new FileInputStream(from); OutputStream out = new FileOutputStream(to)){
                byte[] buf = new byte[16384];
                int r;
                while((r = in.read(buf)) > 0) out.write(buf, 0, r);
            }
            return 1;
        }
    }

    public static String sha1Hex(String s){
        try{
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] d = md.digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for(int i = 0; i < Math.min(d.length, 8); i++) sb.append(String.format("%02x", d[i]));
            return sb.toString();
        }catch(Throwable t){
            return Integer.toHexString(s.hashCode());
        }
    }

    public static String fileExt(String name){
        int i = name.lastIndexOf('.');
        return i < 0 ? "" : name.substring(i + 1);
    }

    public static String stripExt(String name){
        int i = name.lastIndexOf('.');
        return i <= 0 ? name : name.substring(0, i);
    }

    public static String safeName(String s){
        if(s == null) return "";
        return s.replaceAll("[\\\\/:*?\"<>|\\r\\n\\t]", "_");
    }

    public static String osArch(){
        return System.getProperty("os.name", "?") + " " + System.getProperty("os.version", "") + " (" + System.getProperty("os.arch", "?") + ")";
    }

    public static String javaVersion(){
        return System.getProperty("java.version", "?") + " (" + System.getProperty("java.vendor", "?") + ")";
    }

    public static String currentJavaExe(){
        String exe = isWindows() ? "java.exe" : "java";
        return new File(System.getProperty("java.home", ""), "bin/" + exe).getAbsolutePath();
    }

    public static List<String> splitArgs(String s){
        List<String> out = new ArrayList<>();
        if(s == null) return out;
        StringBuilder cur = new StringBuilder();
        boolean quote = false;
        for(int i = 0; i < s.length(); i++){
            char c = s.charAt(i);
            if(c == '"'){
                quote = !quote;
            }else if(!quote && Character.isWhitespace(c)){
                if(cur.length() > 0){
                    out.add(cur.toString());
                    cur.setLength(0);
                }
            }else{
                cur.append(c);
            }
        }
        if(cur.length() > 0) out.add(cur.toString());
        return out;
    }
}
