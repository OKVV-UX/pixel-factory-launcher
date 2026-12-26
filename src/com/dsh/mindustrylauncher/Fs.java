package com.dsh.mindustrylauncher;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.provider.DocumentsContract;

import java.io.*;
import java.util.ArrayList;
import java.util.List;

/**
 * 统一文件访问层：普通路径走 java.io.File；Android/data 等被系统限制的路径
 * 在用户通过系统选择器授予 SAF 目录树后走 DocumentsProvider。
 */
public class Fs{
    public static class Entry{
        public String name;
        public boolean dir;
        public long size;
        public long mtime;
    }

    private static Context ctx;
    private static SharedPreferences sp;
    private static Uri treeUri;
    private static String treeDocId;
    private static String treeRoot;

    public static void init(Context context, SharedPreferences prefs){
        ctx = context.getApplicationContext();
        sp = prefs;
        String saved = sp.getString("safTreeUri", "");
        if(saved != null && !saved.isEmpty()){
            try{
                loadTree(Uri.parse(saved));
            }catch(Throwable ignored){
                treeUri = null; treeDocId = null; treeRoot = null;
                sp.edit().remove("safTreeUri").apply();
            }
        }
    }

    private static String norm(String p){
        if(p == null) return "";
        String s = p.replace('\\', '/');
        boolean abs = s.startsWith("/");
        java.util.ArrayList<String> parts = new java.util.ArrayList<>();
        for(String seg : s.split("/")){
            if(seg.isEmpty() || seg.equals(".")) continue;
            if(seg.equals("..")){
                if(!parts.isEmpty()) parts.remove(parts.size() - 1);
            }else{
                parts.add(seg);
            }
        }
        StringBuilder sb = new StringBuilder();
        if(abs) sb.append('/');
        for(int i = 0; i < parts.size(); i++){
            if(i > 0) sb.append('/');
            sb.append(parts.get(i));
        }
        if(sb.length() == 0) return abs ? "/" : "";
        return sb.toString();
    }

    private static String parentOf(String p){
        p = norm(p);
        int i = p.lastIndexOf('/');
        return i <= 0 ? "/" : p.substring(0, i);
    }

    private static String nameOf(String p){
        p = norm(p);
        int i = p.lastIndexOf('/');
        return i < 0 ? p : p.substring(i + 1);
    }

    public static void loadTree(Uri uri) throws Exception{
        String id = DocumentsContract.getTreeDocumentId(uri);
        if(id == null || id.isEmpty()) throw new Exception("无效的目录授权");
        int colon = id.indexOf(':');
        if(colon < 0) throw new Exception("不支持的授权类型");
        String volume = id.substring(0, colon);
        if(!volume.equals("primary")) throw new Exception("请选择内部存储（primary）中的 Android 目录");
        String real = id.substring(colon + 1).replace("\u200b", "");
        String root = norm(Environment.getExternalStorageDirectory().getAbsolutePath() + "/" + real);
        String androidRoot = norm(Environment.getExternalStorageDirectory().getAbsolutePath() + "/Android");
        String dataRoot = androidRoot + "/data";
        boolean ok = root.equals(androidRoot) || root.equals(dataRoot)
            || (root.startsWith(dataRoot + "/") && (root.endsWith("/files") || root.indexOf('/', dataRoot.length() + 1) < 0));
        if(!ok){
            throw new Exception("请选择内部存储根目录下的 Android 文件夹（或 Android/data、某个应用的数据文件夹），不要选 mods 等子文件夹");
        }
        treeUri = uri;
        treeDocId = id;
        treeRoot = root;
    }

    public static void setTree(Uri uri) throws Exception{
        loadTree(uri);
        if(ctx != null){
            ctx.getContentResolver().takePersistableUriPermission(uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION | android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        }
        if(sp != null) sp.edit().putString("safTreeUri", uri.toString()).apply();
    }

    public static void clearTree(){
        treeUri = null; treeDocId = null; treeRoot = null;
        if(sp != null) sp.edit().remove("safTreeUri").apply();
    }

    public static boolean safReady(){
        return treeUri != null && treeRoot != null && treeDocId != null;
    }

    public static String getTreeRoot(){
        return treeRoot == null ? "" : treeRoot;
    }

    public static String getTreeUriString(){
        return treeUri == null ? "" : treeUri.toString();
    }

    public static String getTreeDocId(){
        return treeDocId == null ? "" : treeDocId;
    }

    public static boolean covered(String path){
        if(!safReady() || path == null) return false;
        String p = norm(path);
        return p.equals(treeRoot) || p.startsWith(treeRoot + "/");
    }

    private static String docIdFor(String path) throws IOException{
        String p = norm(path);
        if(!safReady() || !covered(p)) throw new IOException("路径未被目录授权覆盖: " + path);
        if(p.equals(treeRoot)) return treeDocId;
        String rel = p.substring(treeRoot.length() + 1);
        if(rel.contains("..")) throw new IOException("非法路径");
        return treeDocId + "/" + rel;
    }

    private static Uri docUri(String path) throws IOException{
        return DocumentsContract.buildDocumentUriUsingTree(treeUri, docIdFor(path));
    }

    private static int[] queryDoc(String path){
        try{
            Cursor c = ctx.getContentResolver().query(docUri(path),
                new String[]{DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED},
                null, null, null);
            if(c == null) return null;
            try{
                if(!c.moveToFirst()) return null;
                return new int[]{0};
            }finally{
                c.close();
            }
        }catch(Throwable t){
            return null;
        }
    }

    private static boolean safExists(String path){
        if(!covered(path)) return false;
        try{
            Cursor c = ctx.getContentResolver().query(docUri(path),
                new String[]{DocumentsContract.Document.COLUMN_MIME_TYPE}, null, null, null);
            if(c == null) return false;
            try{ return c.moveToFirst(); }finally{ c.close(); }
        }catch(Throwable t){
            return false;
        }
    }

    private static boolean safIsDir(String path){
        if(!covered(path)) return false;
        try{
            Cursor c = ctx.getContentResolver().query(docUri(path),
                new String[]{DocumentsContract.Document.COLUMN_MIME_TYPE}, null, null, null);
            if(c == null) return false;
            try{
                return c.moveToFirst() && DocumentsContract.Document.MIME_TYPE_DIR.equals(c.getString(0));
            }finally{ c.close(); }
        }catch(Throwable t){
            return false;
        }
    }

    public static boolean exists(String path){
        path = norm(path);
        if(covered(path)) return safExists(path);
        return new File(path).exists();
    }

    public static boolean isDir(String path){
        path = norm(path);
        if(covered(path)) return safIsDir(path);
        return new File(path).isDirectory();
    }

    public static long size(String path){
        path = norm(path);
        if(covered(path)){
            try{
                Cursor c = ctx.getContentResolver().query(docUri(path),
                    new String[]{DocumentsContract.Document.COLUMN_SIZE}, null, null, null);
                if(c == null) return 0;
                try{
                    if(c.moveToFirst() && !c.isNull(0)) return c.getLong(0);
                    return 0;
                }finally{ c.close(); }
            }catch(Throwable t){ return 0; }
        }
        File f = new File(path);
        return f.isFile() ? f.length() : 0;
    }

    public static List<Entry> list(String path) throws IOException{
        path = norm(path);
        List<Entry> out = new ArrayList<>();
        if(covered(path)){
            if(!safExists(path)) return out;
            Uri child = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docIdFor(path));
            Cursor c = ctx.getContentResolver().query(child,
                new String[]{
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_SIZE,
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED
                }, null, null, null);
            if(c != null){
                try{
                    while(c.moveToNext()){
                        Entry e = new Entry();
                        e.name = c.getString(0);
                        e.dir = DocumentsContract.Document.MIME_TYPE_DIR.equals(c.getString(1));
                        e.size = c.isNull(2) ? 0 : c.getLong(2);
                        e.mtime = c.isNull(3) ? 0 : c.getLong(3);
                        if(e.name != null) out.add(e);
                    }
                }finally{ c.close(); }
            }
            return out;
        }
        File[] fs = new File(path).listFiles();
        if(fs != null){
            for(File f : fs){
                Entry e = new Entry();
                e.name = f.getName();
                e.dir = f.isDirectory();
                e.size = f.isFile() ? f.length() : 0;
                e.mtime = f.lastModified();
                out.add(e);
            }
        }
        return out;
    }

    public static InputStream openIn(String path) throws IOException{
        path = norm(path);
        if(covered(path)){
            InputStream in = ctx.getContentResolver().openInputStream(docUri(path));
            if(in == null) throw new IOException("无法打开: " + path);
            return in;
        }
        return new FileInputStream(path);
    }

    public static OutputStream openOut(String path) throws IOException{
        path = norm(path);
        if(covered(path)){
            String parent = parentOf(path);
            if(!safExists(parent) && !mkdirs(parent)) throw new IOException("目录不存在: " + parent);
            OutputStream out = null;
            if(safExists(path) && !safIsDir(path)){
                try{
                    out = ctx.getContentResolver().openOutputStream(docUri(path), "wt");
                }catch(Throwable ignored){}
            }
            if(out == null){
                if(safExists(path) && !safIsDir(path)){
                    try{ DocumentsContract.deleteDocument(ctx.getContentResolver(), docUri(path)); }catch(Throwable ignored){}
                }
                Uri created = DocumentsContract.createDocument(ctx.getContentResolver(), docUri(parent), "application/octet-stream", nameOf(path));
                if(created == null) throw new IOException("无法创建文件: " + path);
                out = ctx.getContentResolver().openOutputStream(created, "w");
            }
            if(out == null) throw new IOException("无法写入: " + path);
            return out;
        }
        File f = new File(path);
        File p = f.getParentFile();
        if(p != null) p.mkdirs();
        return new FileOutputStream(f);
    }

    public static boolean mkdirs(String path){
        path = norm(path);
        if(covered(path)){
            try{
                if(safExists(path)) return safIsDir(path);
                String cur = treeRoot;
                for(String seg : path.substring(treeRoot.length()).split("/")){
                    if(seg.isEmpty()) continue;
                    String next = cur + "/" + seg;
                    if(!safExists(next)){
                        Uri created = DocumentsContract.createDocument(ctx.getContentResolver(), docUri(cur), DocumentsContract.Document.MIME_TYPE_DIR, seg);
                        if(created == null) return false;
                    }
                    cur = next;
                }
                return safIsDir(cur);
            }catch(Throwable t){ return false; }
        }
        return new File(path).mkdirs() || new File(path).isDirectory();
    }

    public static long dirSize(String path){
        long n = 0;
        try{
            if(!exists(path)) return 0;
            if(!isDir(path)) return size(path);
            List<Entry> list = list(path);
            for(Entry e : list){
                String child = norm(path) + "/" + e.name;
                n += e.dir ? dirSize(child) : e.size;
            }
        }catch(Throwable ignored){}
        return n;
    }

    public static boolean delete(String path){
        path = norm(path);
        if(covered(path)){
            try{
                if(safIsDir(path)){
                    for(Entry e : list(path)) delete(path + "/" + e.name);
                }
                if(safExists(path) || safIsDir(path)){
                    DocumentsContract.deleteDocument(ctx.getContentResolver(), docUri(path));
                }
                return true;
            }catch(Throwable t){
                return false;
            }
        }
        return deleteFile(new File(path));
    }

    private static boolean deleteFile(File f){
        if(f == null || !f.exists()) return true;
        if(f.isDirectory()){
            File[] list = f.listFiles();
            if(list != null) for(File c : list) deleteFile(c);
        }
        return f.delete();
    }

    public static boolean rename(String from, String to){
        from = norm(from); to = norm(to);
        if(covered(from) || covered(to)){
            try{
                if(parentOf(from).equals(parentOf(to)) && covered(from) && covered(to)){
                    Uri u = DocumentsContract.renameDocument(ctx.getContentResolver(), docUri(from), nameOf(to));
                    if(u != null) return true;
                }
                // 跨目录：流复制后删除
                mkdirs(parentOf(to));
                try(InputStream in = openIn(from); OutputStream out = openOut(to)){
                    copy(in, out);
                }
                delete(from);
                return true;
            }catch(Throwable t){
                return false;
            }
        }
        File src = new File(from), dst = new File(to);
        File p = dst.getParentFile();
        if(p != null) p.mkdirs();
        if(dst.exists()) return false;
        return src.renameTo(dst);
    }

    public static String readText(String path, int maxBytes) throws IOException{
        try(InputStream in = openIn(path)){
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[64 * 1024];
            int n, total = 0;
            while((n = in.read(buf)) > 0 && total < maxBytes){
                int w = Math.min(n, maxBytes - total);
                bos.write(buf, 0, w);
                total += w;
            }
            return new String(bos.toByteArray(), "UTF-8");
        }
    }

    public static String normalize(String path){
        return norm(path);
    }

    public static void copy(InputStream in, OutputStream out) throws IOException{
        byte[] buf = new byte[64 * 1024];
        int n;
        while((n = in.read(buf)) > 0) out.write(buf, 0, n);
    }
}
