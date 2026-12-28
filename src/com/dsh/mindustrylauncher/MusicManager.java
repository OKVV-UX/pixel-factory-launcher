package com.dsh.mindustrylauncher;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.media.MediaPlayer;
import android.net.Uri;
import android.provider.OpenableColumns;
import org.json.*;

import java.io.*;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/** 本地音乐播放管理（主进程单例，退出播放器界面后继续播放）。 */
public class MusicManager{
    private static final MusicManager INSTANCE = new MusicManager();
    public static MusicManager get(){ return INSTANCE; }

    private final List<String> playlist = new ArrayList<>();
    private MediaPlayer player;
    private String currentPath = "";
    private int index = -1;
    private boolean shuffle = false;
    private int repeat = 0; // 0 顺序, 1 列表循环, 2 单曲循环
    private float volume = 1f;
    private boolean completed = false;
    private final Random random = new Random();
    private SharedPreferences prefs;

    private MusicManager(){}

    /** 读取并持久化播放模式（随机/循环），重进启动器后保持上次选择。 */
    public synchronized void initPrefs(Context ctx){
        if(prefs != null) return;
        try{
            prefs = ctx.getSharedPreferences("launcher", Context.MODE_PRIVATE);
            shuffle = prefs.getBoolean("music_shuffle", false);
            int r = prefs.getInt("music_repeat", 1);
            if(r == 0) r = 1; // 旧版“顺序停止”统一为“顺序播放（列表循环）”
            repeat = r < 0 ? 1 : (r > 2 ? 2 : r);
            String savedPath = prefs.getString("music_path", "");
            if(savedPath != null && !savedPath.isEmpty() && new File(savedPath).isFile()){
                currentPath = savedPath;
            }
        }catch(Throwable ignored){}
    }

    private void savePrefs(){
        try{
            if(prefs != null) prefs.edit()
                .putBoolean("music_shuffle", shuffle)
                .putInt("music_repeat", repeat)
                .putString("music_path", currentPath == null ? "" : currentPath)
                .apply();
        }catch(Throwable ignored){}
    }

    public static String queryDisplayName(Context ctx, Uri uri){
        Cursor c = null;
        try{
            c = ctx.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
            if(c != null && c.moveToFirst()){
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if(idx >= 0){
                    String n = c.getString(idx);
                    if(n != null && !n.trim().isEmpty()) return n.trim();
                }
            }
        }catch(Throwable ignored){
        }finally{
            try{ if(c != null) c.close(); }catch(Throwable ignored){}
        }
        String last = uri.getLastPathSegment();
        if(last == null || last.trim().isEmpty()) last = "music_" + System.currentTimeMillis() + ".mp3";
        int slash = last.lastIndexOf('/');
        if(slash >= 0) last = last.substring(slash + 1);
        return last;
    }

    public static File uniqueFile(File dir, String name){
        String safe = name.replaceAll("[\\\\/:*?\"<>|\\x00-\\x1F]", "_");
        if(safe.isEmpty()) safe = "music_" + System.currentTimeMillis() + ".mp3";
        File f = new File(dir, safe);
        if(!f.exists()) return f;
        int dot = safe.lastIndexOf('.');
        String stem = dot > 0 ? safe.substring(0, dot) : safe;
        String ext = dot > 0 ? safe.substring(dot) : "";
        for(int i = 1; i < 10000; i++){
            File t = new File(dir, stem + " (" + i + ")" + ext);
            if(!t.exists()) return t;
        }
        return new File(dir, stem + "_" + System.currentTimeMillis() + ext);
    }

    public static boolean copyUriToKf(Context ctx, Uri uri){
        InputStream in = null;
        OutputStream out = null;
        try{
            File dir = kfDir(ctx);
            in = ctx.getContentResolver().openInputStream(uri);
            if(in == null) return false;
            File dst = uniqueFile(dir, queryDisplayName(ctx, uri));
            out = new FileOutputStream(dst);
            byte[] buf = new byte[65536];
            int r;
            while((r = in.read(buf)) > 0) out.write(buf, 0, r);
            out.flush();
            return dst.length() > 0;
        }catch(Throwable t){
            return false;
        }finally{
            try{ if(in != null) in.close(); }catch(Throwable ignored){}
            try{ if(out != null) out.close(); }catch(Throwable ignored){}
        }
    }

    public static File kfDir(android.content.Context ctx){
        File base = ctx.getExternalFilesDir(null);
        if(base == null) base = new File("/storage/emulated/0/Android/data/com.dsh.mindustrylauncher/files");
        File dir = new File(base, "kf");
        if(!dir.exists()) dir.mkdirs();
        return dir;
    }

    private static boolean isAudio(String name){
        String n = name.toLowerCase(Locale.ROOT);
        return n.endsWith(".mp3") || n.endsWith(".flac") || n.endsWith(".wav") || n.endsWith(".ogg")
            || n.endsWith(".m4a") || n.endsWith(".aac") || n.endsWith(".opus") || n.endsWith(".wma");
    }

    public synchronized JSONArray listTracks(android.content.Context ctx){
        JSONArray arr = new JSONArray();
        File dir = kfDir(ctx);
        File[] files = dir.listFiles();
        List<File> list = new ArrayList<>();
        if(files != null){
            for(File f : files){
                if(f.isFile() && isAudio(f.getName())) list.add(f);
            }
        }
        Collections.sort(list, new Comparator<File>(){
            public int compare(File a, File b){ return a.getName().compareToIgnoreCase(b.getName()); }
        });
        for(File f : list){
            try{
                JSONObject o = new JSONObject();
                o.put("path", f.getAbsolutePath());
                o.put("name", f.getName());
                o.put("size", f.length());
                arr.put(o);
            }catch(Throwable ignored){}
        }
        return arr;
    }

    public synchronized String getKfPath(android.content.Context ctx){
        return kfDir(ctx).getAbsolutePath();
    }

    public synchronized void setPlaylist(JSONArray arr){
        playlist.clear();
        if(arr != null){
            for(int i = 0; i < arr.length(); i++){
                String p = arr.optString(i, "");
                if(!p.isEmpty()) playlist.add(p);
            }
        }
        index = playlist.indexOf(currentPath);
    }

    private void releasePlayer(){
        try{
            if(player != null){
                try{ player.stop(); }catch(Throwable ignored){}
                try{ player.release(); }catch(Throwable ignored){}
            }
        }catch(Throwable ignored){}
        player = null;
    }

    public synchronized String play(String path){
        if(path == null || path.isEmpty()) return "路径为空";
        File f = new File(path);
        if(!f.isFile()) return "文件不存在";
        if(!playlist.contains(path)) playlist.add(path);
        int idx = playlist.indexOf(path);
        return playIndex(idx);
    }

    private String playIndex(int idx){
        if(playlist.isEmpty()) return "播放列表为空";
        if(idx < 0) idx = 0;
        if(idx >= playlist.size()) idx = 0;
        String path = playlist.get(idx);
        File f = new File(path);
        if(!f.isFile()) return "文件不存在: " + f.getName();
        releasePlayer();
        try{
            MediaPlayer mp = new MediaPlayer();
            mp.setDataSource(path);
            mp.setVolume(volume, volume);
            mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener(){
                public void onCompletion(MediaPlayer m){
                    synchronized(MusicManager.this){
                        completed = true;
                        if(repeat == 2){
                            try{ m.seekTo(0); m.start(); completed = false; }catch(Throwable ignored){}
                        }else if(repeat == 1 || shuffle || nextIndexInternal(false) >= 0){
                            int ni = nextIndexInternal(false);
                            if(ni >= 0) playIndex(ni);
                        }
                    }
                }
            });
            mp.setOnErrorListener(new MediaPlayer.OnErrorListener(){
                public boolean onError(MediaPlayer m, int what, int extra){
                    synchronized(MusicManager.this){
                        releasePlayer();
                    }
                    return true;
                }
            });
            mp.prepare();
            mp.start();
            player = mp;
            currentPath = path;
            index = idx;
            completed = false;
            savePrefs();
            return "";
        }catch(Throwable t){
            releasePlayer();
            return "无法播放: " + (t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage());
        }
    }

    private int nextIndexInternal(boolean manualNext){
        if(playlist.isEmpty()) return -1;
        if(shuffle && playlist.size() > 1){
            int n = index;
            for(int tries = 0; tries < 6 && n == index; tries++) n = random.nextInt(playlist.size());
            return n;
        }
        int n = index + 1;
        if(n >= playlist.size()) n = repeat == 1 || manualNext ? 0 : -1;
        if(n < 0 && manualNext) n = 0;
        return n;
    }

    /** 进入游戏前停止启动器音乐，避免游戏内播放器与启动器同时出声。 */
    public synchronized void stopForGame(){
        try{
            if(player != null && player.isPlaying()) player.pause();
        }catch(Throwable ignored){}
    }

    public synchronized void toggle(){
        if(player == null){
            if(currentPath != null && !currentPath.isEmpty()) play(currentPath);
            return;
        }
        try{
            if(player.isPlaying()) player.pause();
            else player.start();
        }catch(Throwable ignored){}
    }

    public synchronized void next(){
        if(playlist.isEmpty()) return;
        int ni = nextIndexInternal(true);
        if(ni >= 0) playIndex(ni);
    }

    public synchronized void prev(){
        if(playlist.isEmpty()) return;
        try{
            if(player != null && player.getCurrentPosition() > 3000){
                player.seekTo(0);
                return;
            }
        }catch(Throwable ignored){}
        int ni = index - 1;
        if(ni < 0) ni = playlist.size() - 1;
        playIndex(ni);
    }

    public synchronized void seek(int ms){
        try{ if(player != null) player.seekTo(Math.max(0, ms)); }catch(Throwable ignored){}
    }

    public synchronized void setVolume(float v){
        if(v < 0f) v = 0f; if(v > 1f) v = 1f;
        volume = v;
        try{ if(player != null) player.setVolume(volume, volume); }catch(Throwable ignored){}
    }

    public synchronized void setShuffle(boolean on){ shuffle = on; savePrefs(); }
    public synchronized void setRepeat(int mode){ repeat = mode < 0 ? 0 : (mode > 2 ? 2 : mode); savePrefs(); }

    public synchronized JSONObject state(){
        JSONObject o = new JSONObject();
        try{
            o.put("ok", true);
            o.put("path", currentPath == null ? "" : currentPath);
            o.put("playing", player != null && player.isPlaying());
            int pos = 0, dur = 0;
            try{ if(player != null) pos = player.getCurrentPosition(); }catch(Throwable ignored){}
            try{ if(player != null) dur = player.getDuration(); }catch(Throwable ignored){}
            if(dur < 0) dur = 0;
            o.put("position", pos);
            o.put("duration", dur);
            o.put("volume", volume);
            o.put("shuffle", shuffle);
            o.put("repeat", repeat);
            o.put("completed", completed);
            o.put("index", index);
        }catch(Throwable t){
            try{ o.put("ok", false); o.put("error", String.valueOf(t)); }catch(Throwable ignored){}
        }
        return o;
    }
}
