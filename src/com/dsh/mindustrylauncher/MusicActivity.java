package com.dsh.mindustrylauncher;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import org.json.JSONArray;

import java.io.*;
import java.util.Locale;

/** 内置本地音乐播放器界面（WebView 控制台 + 原生 MediaPlayer 播放）。 */
public class MusicActivity extends Activity{
    private WebView web;
    private static final int REQ_PICK = 2107;

    @Override
    protected void onCreate(Bundle savedInstanceState){
        super.onCreate(savedInstanceState);
        try{ getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xFF10151E)); }catch(Throwable ignored){}
        web = new WebView(this);
        web.setBackgroundColor(0xFF10151E);
        web.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setTextZoom(100);
        web.setWebViewClient(new WebViewClient());
        web.addJavascriptInterface(new Bridge(), "AndroidMusic");
        setContentView(web);
        web.loadUrl("file:///android_asset/music/index.html");
        try{ MusicManager.kfDir(this).mkdirs(); }catch(Throwable ignored){}
        try{ MusicManager.get().initPrefs(this); }catch(Throwable ignored){}
    }

    @Override
    public void onBackPressed(){
        finish();
    }

    @Override
    protected void onDestroy(){
        try{
            if(web != null){
                web.removeJavascriptInterface("AndroidMusic");
                web.destroy();
            }
        }catch(Throwable ignored){}
        web = null;
        super.onDestroy();
    }

    private String queryName(Uri uri){
        Cursor c = null;
        try{
            c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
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

    private File uniqueFile(File dir, String name){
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

    private boolean copyUriToKf(Uri uri, File dir){
        InputStream in = null;
        OutputStream out = null;
        try{
            in = getContentResolver().openInputStream(uri);
            if(in == null) return false;
            File dst = uniqueFile(dir, queryName(uri));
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

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data){
        super.onActivityResult(requestCode, resultCode, data);
        if(requestCode != REQ_PICK || resultCode != RESULT_OK || data == null) return;
        try{
            File dir = MusicManager.kfDir(this);
            dir.mkdirs();
            int count = 0;
            if(data.getClipData() != null){
                int n = data.getClipData().getItemCount();
                for(int i = 0; i < n; i++){
                    Uri uri = data.getClipData().getItemAt(i).getUri();
                    if(uri != null && copyUriToKf(uri, dir)) count++;
                }
            }else if(data.getData() != null){
                if(copyUriToKf(data.getData(), dir)) count++;
            }
            final int copied = count;
            if(web != null){
                web.post(new Runnable(){
                    public void run(){
                        try{ web.evaluateJavascript("window.__onMusicImported && window.__onMusicImported(" + copied + ")", null); }catch(Throwable ignored){}
                    }
                });
            }
        }catch(Throwable ignored){}
    }

    private class Bridge{
        @JavascriptInterface
        public String listTracks(){
            try{ return MusicManager.get().listTracks(MusicActivity.this).toString(); }catch(Throwable t){ return "[]"; }
        }
        @JavascriptInterface
        public String getKfPath(){
            try{ return MusicManager.get().getKfPath(MusicActivity.this); }catch(Throwable t){ return ""; }
        }
        @JavascriptInterface
        public String getState(){
            try{ return MusicManager.get().state().toString(); }catch(Throwable t){ return "{\"ok\":false}"; }
        }
        @JavascriptInterface
        public void setPlaylist(String json){
            try{ MusicManager.get().setPlaylist(new JSONArray(json == null ? "[]" : json)); }catch(Throwable ignored){}
        }
        @JavascriptInterface
        public String play(String path){
            try{ return MusicManager.get().play(path); }catch(Throwable t){ return String.valueOf(t); }
        }
        @JavascriptInterface
        public void toggle(){ try{ MusicManager.get().toggle(); }catch(Throwable ignored){} }
        @JavascriptInterface
        public void next(){ try{ MusicManager.get().next(); }catch(Throwable ignored){} }
        @JavascriptInterface
        public void prev(){ try{ MusicManager.get().prev(); }catch(Throwable ignored){} }
        @JavascriptInterface
        public void seek(int ms){ try{ MusicManager.get().seek(ms); }catch(Throwable ignored){} }
        @JavascriptInterface
        public void setVolume(float v){ try{ MusicManager.get().setVolume(v); }catch(Throwable ignored){} }
        @JavascriptInterface
        public void setShuffle(boolean on){ try{ MusicManager.get().setShuffle(on); }catch(Throwable ignored){} }
        @JavascriptInterface
        public void setRepeat(int mode){ try{ MusicManager.get().setRepeat(mode); }catch(Throwable ignored){} }
        @JavascriptInterface
        public void pickFiles(){
            try{
                runOnUiThread(new Runnable(){
                    public void run(){
                        try{
                            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                            i.addCategory(Intent.CATEGORY_OPENABLE);
                            i.setType("*/*");
                            i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"audio/*", "audio/mpeg", "audio/flac", "audio/wav", "audio/ogg", "audio/mp4", "audio/aac"});
                            i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            startActivityForResult(i, REQ_PICK);
                        }catch(Throwable ignored){}
                    }
                });
            }catch(Throwable ignored){}
        }
        @JavascriptInterface
        public void close(){ try{ runOnUiThread(new Runnable(){ public void run(){ finish(); } }); }catch(Throwable ignored){} }
    }
}
