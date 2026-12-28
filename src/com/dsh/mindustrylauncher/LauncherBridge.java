package com.dsh.mindustrylauncher;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.PendingIntent;
import android.content.*;
import android.database.Cursor;
import android.content.pm.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.widget.Toast;

import org.json.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;

public class LauncherBridge{
    private final Activity act;
    private final WebView web;
    private final File baseDir;
    private static final String PREFS = "launcher";
    private final Map<String, ModBrowser.Job> jobs = Collections.synchronizedMap(new LinkedHashMap<String, ModBrowser.Job>());
    private long jobSeq = 0;
    private String modListCache = null;

    public LauncherBridge(Activity act, WebView web){
        this.act = act;
        this.web = web;
        this.baseDir = new File(Environment.getExternalStorageDirectory(), "像素工厂");
        Fs.init(act, act.getSharedPreferences(PREFS, Context.MODE_PRIVATE));
        try{ MusicManager.get().initPrefs(act); }catch(Throwable ignored){}
        migrateDefaults();
    }

    /** 6.6 起默认开启自研优化；旧版本升级时迁移一次，之后尊重用户在界面里的选择。 */
    private void migrateDefaults(){
        try{
            SharedPreferences sp = prefs();
            if(sp.getInt("defaults_rev", 0) < 3){
                if(!sp.contains("gl_cache")) sp.edit().putBoolean("gl_cache", true).apply();
                if(!sp.contains("batch_opt")) sp.edit().putBoolean("batch_opt", true).apply();
                sp.edit().putInt("defaults_rev", 3).apply();
            }
            if(!sp.contains("builtin_opt")) sp.edit().putBoolean("builtin_opt", true).apply();
        }catch(Throwable ignored){}
    }

    // ---------- helpers ----------

    private JSONObject obj(){
        JSONObject o = new JSONObject();
        try{ o.put("ok", true); }catch(JSONException ignored){}
        return o;
    }

    private String err(String code, String msg){
        try{
            return new JSONObject().put("ok", false).put("code", code).put("error", msg).toString();
        }catch(JSONException e){
            return "{\"ok\":false,\"error\":\"数据格式错误\"}";
        }
    }

    private boolean hasStorage(){
        if(Build.VERSION.SDK_INT >= 30){
            return Environment.isExternalStorageManager();
        }
        return act.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    private String needStorage(){
        return err("NEED_ALL_FILES", "需要开启“所有文件访问权限”才能管理游戏数据");
    }

    private String needDataAccess(){
        return err("NEED_DATA_ACCESS", "无法访问 Android/data 下的游戏数据。请点“授权数据目录”，在系统选择器里选择 Android 文件夹并允许访问。");
    }

    private String normPath(String p){
        return Fs.normalize(p);
    }

    private boolean ensureDataDir(String pkg, JSONObject out){
        File files = filesDir(pkg);
        String fp = files.getAbsolutePath();
        if(Fs.exists(fp)) return true;
        if(!Fs.safReady()){
            if(out == null) return false;
        }
        return false;
    }

    private JSONArray listNames(List<Fs.Entry> list){
        JSONArray a = new JSONArray();
        if(list != null){
            int n = 0;
            for(Fs.Entry e : list){
                if(n++ >= 200) break;
                a.put(e.name + (e.dir ? "/" : ""));
            }
        }
        return a;
    }

    @JavascriptInterface
    public String debugPaths(String pkg){
        try{
            JSONObject o = obj();
            o.put("storageOk", hasStorage());
            o.put("authorized", Fs.safReady());
            o.put("treeRoot", Fs.getTreeRoot());
            o.put("treeUri", Fs.getTreeUriString());
            o.put("treeDocId", Fs.getTreeDocId());
            String root = Environment.getExternalStorageDirectory().getAbsolutePath();
            o.put("extRoot", root);
            try{ o.put("androidList", listNames(Fs.list(root + "/Android"))); }catch(Throwable t){ o.put("androidErr", String.valueOf(t)); }
            try{ o.put("dataList", listNames(Fs.list(root + "/Android/data"))); }catch(Throwable t){ o.put("dataErr", String.valueOf(t)); }
            JSONArray found = new JSONArray();
            try{
                for(Fs.Entry e : Fs.list(root + "/Android/data")){
                    String ln = e.name.toLowerCase(Locale.US);
                    if(ln.contains("mindustry") || ln.contains("anuke")){
                        String dp = root + "/Android/data/" + e.name + "/files";
                        JSONObject it = new JSONObject();
                        it.put("pkg", e.name);
                        it.put("dir", e.dir);
                        it.put("filesExists", Fs.exists(dp));
                        it.put("mods", listNames(Fs.list(dp + "/mods")));
                        it.put("saves", listNames(Fs.list(dp + "/saves")));
                        found.put(it);
                    }
                }
            }catch(Throwable t){ o.put("scanErr", String.valueOf(t)); }
            o.put("found", found);
            String realPkg = actualPackage(pkg);
            if(pkg != null && !pkg.isEmpty()){
                File slot = carrierSlotDir(pkg);
                o.put("carrierSlot", slot.getAbsolutePath());
                o.put("carrierSlotExists", slot.exists());
                o.put("carrierSlotFiles", listNames(Fs.list(slot.getAbsolutePath())));
            }
            o.put("realPkg", realPkg);
            JSONArray cand = new JSONArray();
            String[] paths = {
                root + "/Android/data/" + realPkg,
                root + "/Android/data/" + realPkg + "/files",
                root + "/Android/data/" + realPkg + "/files/mods",
                root + "/Android/data/" + realPkg + "/files/saves",
                root + "/Android/media/" + realPkg,
                root + "/" + realPkg,
                root + "/Mindustry",
                root + "/像素工厂",
                root + "/像素工厂/模组"
            };
            for(String p : paths){
                JSONObject it = new JSONObject();
                it.put("path", p);
                it.put("exists", Fs.exists(p));
                it.put("dir", Fs.isDir(p));
                try{ it.put("entries", listNames(Fs.list(p))); }catch(Throwable t){ it.put("error", String.valueOf(t)); }
                cand.put(it);
            }
            o.put("candidates", cand);
            return o.toString();
        }catch(Throwable t){
            return err("ERROR", String.valueOf(t));
        }
    }

    @JavascriptInterface
    public String getStorageStatus(String pkg){
        try{
            JSONObject o = obj();
            boolean auth = Fs.safReady();
            o.put("authorized", auth);
            o.put("root", Fs.getTreeRoot());
            o.put("uri", Fs.getTreeUriString());
            if(pkg != null && !pkg.isEmpty()){
                o.put("filesOk", Fs.exists(filesDir(pkg).getAbsolutePath()));
                o.put("modsOk", Fs.exists(modsDir(pkg).getAbsolutePath()));
            }
            return o.toString();
        }catch(Throwable t){ return err("ERROR", String.valueOf(t)); }
    }

    @JavascriptInterface
    public String requestDataAccess(){
        try{
            act.runOnUiThread(() -> {
                try{
                    String target = "\u200bAndroid";
                    String docId = "primary:" + target;
                    Uri initial = new Uri.Builder().scheme("content")
                        .authority("com.android.externalstorage.documents")
                        .appendPath("tree").appendPath(docId)
                        .appendPath("document").appendPath(docId).build();
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
                    i.putExtra("android.content.extra.SHOW_ADVANCED", true);
                    i.putExtra("android.provider.extra.INITIAL_URI", initial);
                    act.startActivityForResult(i, 4101);
                }catch(Throwable t){
                    toast("无法打开目录选择器: " + t.getMessage());
                }
            });
            return obj().toString();
        }catch(Throwable t){ return err("ERROR", String.valueOf(t)); }
    }

    @JavascriptInterface
    public String clearDataAccess(){
        try{
            Fs.clearTree();
            return obj().toString();
        }catch(Throwable t){ return err("ERROR", String.valueOf(t)); }
    }

    public void onActivityResult(int requestCode, int resultCode, Intent data){
        if(requestCode == 4101){
            if(resultCode == Activity.RESULT_OK && data != null && data.getData() != null){
                Uri uri = data.getData();
                try{
                    Fs.setTree(uri);
                    toast("数据目录访问授权成功");
                }catch(Throwable t){
                    toast("授权失败: " + t.getMessage());
                }
            }else{
                toast("未授权数据目录访问");
            }
            notifyWebResume();
        }else if(requestCode == 4202){
            if(resultCode == Activity.RESULT_OK && data != null && data.getData() != null){
                try{
                    importApkUri(data.getData());
                }catch(Throwable t){
                    toast("导入失败: " + t.getMessage());
                }
            }else{
                toast("已取消导入");
            }
            notifyWebResume();
        }else if(requestCode == 4303){
            if(resultCode == Activity.RESULT_OK && data != null && data.getData() != null){
                try{
                    setBackgroundFromUri(data.getData());
                    toast("背景已更新");
                }catch(Throwable t){
                    toast("背景设置失败: " + t.getMessage());
                }
            }else{
                toast("已取消选择背景");
            }
            notifyWebResume();
        }else if(requestCode == 4505){
            int count = 0;
            try{
                if(resultCode == Activity.RESULT_OK && data != null){
                    if(data.getClipData() != null){
                        int n = data.getClipData().getItemCount();
                        for(int i = 0; i < n; i++){
                            Uri uri = data.getClipData().getItemAt(i).getUri();
                            if(uri != null && MusicManager.copyUriToKf(act, uri)) count++;
                        }
                    }else if(data.getData() != null){
                        if(MusicManager.copyUriToKf(act, data.getData())) count++;
                    }
                }
            }catch(Throwable ignored){}
            final int copiedCount = count;
            web.post(new Runnable(){
                public void run(){
                    try{ web.evaluateJavascript("window.__onMusicImported && window.__onMusicImported(" + copiedCount + ")", null); }catch(Throwable ignored){}
                }
            });
            toast(count > 0 ? ("已导入 " + count + " 首到 kf") : "未导入音乐");
        }else if(requestCode == 4404){
            String aid = prefs().getString("pending_avatar_id", "");
            prefs().edit().remove("pending_avatar_id").apply();
            if(resultCode == Activity.RESULT_OK && data != null && data.getData() != null && aid != null && !aid.isEmpty()){
                try{
                    setInstanceAvatarFromUri(aid, data.getData());
                    toast("头像已更新（仅启动器显示）");
                }catch(Throwable t){
                    toast("头像设置失败: " + t.getMessage());
                }
            }else{
                toast("已取消选择头像");
            }
            notifyWebResume();
        }
    }

    private File customBackgroundFile(){
        return new File(act.getFilesDir(), "custom_bg.jpg");
    }

    @JavascriptInterface
    public void pickBackground(){
        act.runOnUiThread(() -> {
            // 优先系统相册/照片选择器（可看缩略图），最后才回退文件选择器
            if(Build.VERSION.SDK_INT >= 33){
                try{
                    Intent i = new Intent("android.provider.action.PICK_IMAGES");
                    i.setType("image/*");
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    act.startActivityForResult(i, 4303);
                    return;
                }catch(Throwable ignored){}
            }
            try{
                Intent i = new Intent(Intent.ACTION_PICK);
                i.setDataAndType(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "image/*");
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                act.startActivityForResult(i, 4303);
            }catch(Throwable t){
                try{
                    Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                    i.setType("image/*");
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    act.startActivityForResult(i, 4303);
                }catch(Throwable t2){
                    try{
                        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                        i.addCategory(Intent.CATEGORY_OPENABLE);
                        i.setType("image/*");
                        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        act.startActivityForResult(i, 4303);
                    }catch(Throwable t3){
                        toast("无法打开图片选择器: " + t3.getMessage());
                    }
                }
            }
        });
    }

    @JavascriptInterface
    public String clearBackground(){
        try{
            File f = customBackgroundFile();
            if(f.exists()) f.delete();
            prefs().edit().putInt("custom_bg_ver", prefs().getInt("custom_bg_ver", 0) + 1).apply();
            notifyWebResume();
            return obj().toString();
        }catch(Throwable t){ return err("ERROR", String.valueOf(t)); }
    }

    @JavascriptInterface
    public String getCustomBackground(){
        try{
            File f = customBackgroundFile();
            if(!f.isFile()) return obj().put("data", "").toString();
            if(f.length() > 6L * 1024 * 1024) return err("TOO_BIG", "背景图片过大");
            byte[] data = new byte[(int)f.length()];
            try(InputStream in = new FileInputStream(f)){
                int off = 0;
                while(off < data.length){
                    int n = in.read(data, off, data.length - off);
                    if(n < 0) break;
                    off += n;
                }
            }
            String b64 = Base64.encodeToString(data, Base64.NO_WRAP);
            return obj().put("data", "data:image/jpeg;base64," + b64).toString();
        }catch(Throwable t){ return err("ERROR", String.valueOf(t)); }
    }

    private void setBackgroundFromUri(Uri uri) throws Exception{
        File tmp = new File(act.getCacheDir(), "bg_pick_tmp");
        try(InputStream in = act.getContentResolver().openInputStream(uri); OutputStream out = new FileOutputStream(tmp)){
            if(in == null) throw new IOException("无法读取图片");
            Fs.copy(in, out);
        }
        android.graphics.BitmapFactory.Options bounds = new android.graphics.BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        android.graphics.BitmapFactory.decodeFile(tmp.getAbsolutePath(), bounds);
        if(bounds.outWidth <= 0 || bounds.outHeight <= 0){
            tmp.delete();
            throw new IOException("无法解析图片");
        }
        int maxDim = 1920;
        int sample = 1;
        while(Math.max(bounds.outWidth, bounds.outHeight) / sample > maxDim * 2) sample *= 2;
        android.graphics.BitmapFactory.Options opts = new android.graphics.BitmapFactory.Options();
        opts.inSampleSize = sample;
        android.graphics.Bitmap bmp = android.graphics.BitmapFactory.decodeFile(tmp.getAbsolutePath(), opts);
        if(bmp == null){
            tmp.delete();
            throw new IOException("图片解码失败");
        }
        int rot = 0;
        try{
            android.media.ExifInterface exif = new android.media.ExifInterface(tmp.getAbsolutePath());
            int orient = exif.getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, android.media.ExifInterface.ORIENTATION_NORMAL);
            if(orient == android.media.ExifInterface.ORIENTATION_ROTATE_90) rot = 90;
            else if(orient == android.media.ExifInterface.ORIENTATION_ROTATE_180) rot = 180;
            else if(orient == android.media.ExifInterface.ORIENTATION_ROTATE_270) rot = 270;
        }catch(Throwable ignored){}
        if(rot != 0){
            android.graphics.Matrix m = new android.graphics.Matrix();
            m.postRotate(rot);
            android.graphics.Bitmap r = android.graphics.Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
            if(r != bmp) bmp.recycle();
            bmp = r;
        }
        int w = bmp.getWidth(), h = bmp.getHeight();
        int maxSide = Math.max(w, h);
        if(maxSide > maxDim){
            float sc = maxDim / (float)maxSide;
            int nw = Math.max(1, Math.round(w * sc));
            int nh = Math.max(1, Math.round(h * sc));
            android.graphics.Bitmap r = android.graphics.Bitmap.createScaledBitmap(bmp, nw, nh, true);
            if(r != bmp) bmp.recycle();
            bmp = r;
        }
        File dst = customBackgroundFile();
        File tmpOut = new File(act.getFilesDir(), "custom_bg_tmp.jpg");
        try(OutputStream os = new FileOutputStream(tmpOut)){
            if(!bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 86, os)) throw new IOException("保存失败");
        }
        bmp.recycle();
        tmp.delete();
        if(dst.exists()) dst.delete();
        if(!tmpOut.renameTo(dst)){
            try(InputStream in = new FileInputStream(tmpOut); OutputStream out = new FileOutputStream(dst)){
                Fs.copy(in, out);
            }
            tmpOut.delete();
        }
        prefs().edit().putInt("custom_bg_ver", prefs().getInt("custom_bg_ver", 0) + 1).apply();
    }

    private void notifyWebResume(){
        act.runOnUiThread(() -> {
            if(web != null) web.evaluateJavascript("window.__onResume && window.__onResume();", null);
        });
    }

    private String instanceId(File apk){
        try{
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-1");
            byte[] d = md.digest(apk.getName().getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder("inst-");
            for(int i = 0; i < 8; i++) sb.append(String.format(Locale.US, "%02x", d[i] & 0xff));
            return sb.toString();
        }catch(Throwable t){
            return "inst-" + Integer.toHexString(apk.getName().hashCode());
        }
    }

    private File instanceApk(String key){
        if(key == null || key.isEmpty()) return null;
        if(key.startsWith("inst-")){
            File[] list = instancesDir().listFiles();
            if(list != null){
                for(File f : list){
                    if(f.isFile() && f.getName().toLowerCase(Locale.US).endsWith(".apk") && instanceId(f).equals(key)) return f;
                }
            }
            return null;
        }
        if(prefs().getBoolean("carrier::" + key, false)){
            File[] list = instancesDir().listFiles();
            if(list != null){
                Arrays.sort(list, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
                for(File f : list){
                    if(!f.isFile() || !f.getName().toLowerCase(Locale.US).endsWith(".apk")) continue;
                    try{
                        JSONObject info = parseApk(f);
                        if(key.equals(info.optString("pkg", ""))) return f;
                    }catch(Throwable ignored){}
                }
            }
        }
        return null;
    }

    private JSONObject parseApk(File apk){
        JSONObject it = new JSONObject();
        try{
            String instanceKey = instanceId(apk);
            it.put("id", instanceKey);
            it.put("path", apk.getAbsolutePath());
            it.put("fileName", apk.getName());
            it.put("size", apk.length());
            it.put("mtime", apk.lastModified());
            PackageManager pm = act.getPackageManager();
            PackageInfo pi = pm.getPackageArchiveInfo(apk.getAbsolutePath(), PackageManager.GET_ACTIVITIES);
            if(pi == null){
                it.put("error", "无法解析安装包");
                return it;
            }
            long code = Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
            it.put("pkg", pi.packageName == null ? "" : pi.packageName);
            it.put("versionName", pi.versionName == null ? "" : pi.versionName);
            it.put("versionCode", code);
            it.put("gameVersion", versionStr(parseVersion(pi.versionName)));
            String label = "";
            try{ label = String.valueOf(pm.getApplicationLabel(pi.applicationInfo)); }catch(Throwable ignored){}
            label = label.replace("Mindustry", "像素工厂");
            it.put("label", label.isEmpty() ? (pi.packageName == null ? apk.getName() : pi.packageName) : label);
            String launchActivity = "";
            try{
                if(pi.activities != null && pi.activities.length > 0){
                    launchActivity = pi.activities[0].name == null ? "" : pi.activities[0].name;
                    for(ActivityInfo ai : pi.activities){
                        if(ai.name != null && ai.name.endsWith("AndroidLauncher")){ launchActivity = ai.name; break; }
                    }
                }
            }catch(Throwable ignored){}
            it.put("launchActivity", launchActivity);
            if(pi.packageName != null && !pi.packageName.isEmpty()){
                prefs().edit().putBoolean("carrier::" + pi.packageName, true).putBoolean("carrier::" + instanceId(apk), true).apply();
            }
            boolean installed = false;
            long installedCode = -1;
            String installedName = "";
            try{
                PackageInfo cur = pm.getPackageInfo(pi.packageName, 0);
                installed = true;
                installedCode = Build.VERSION.SDK_INT >= 28 ? cur.getLongVersionCode() : cur.versionCode;
                installedName = cur.versionName == null ? "" : cur.versionName;
            }catch(Throwable ignored){}
            it.put("installed", installed);
            it.put("installedVersionCode", installedCode);
            it.put("installedVersionName", installedName);
            it.put("upToDate", installed && installedCode >= code);
            String customName = prefs().getString("inst_label::" + instanceKey, "");
            if(customName == null) customName = "";
            String baseLabel = it.optString("label", "");
            it.put("customName", customName);
            it.put("displayName", customName.isEmpty() ? baseLabel : customName);
            it.put("avatar", instanceAvatarDataUrl(instanceKey));
        }catch(Throwable t){
            try{ it.put("error", String.valueOf(t.getMessage())); }catch(Throwable ignored){}
        }
        return it;
    }

    // ---------- instance display info (launcher-only, does not touch APK/game data) ----------
    private String safeInstanceId(String id){
        if(id == null) return "";
        id = id.trim();
        if(id.isEmpty() || id.length() > 80) return "";
        for(int i = 0; i < id.length(); i++){
            char c = id.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '.' || c == '_' || c == '-';
            if(!ok) return "";
        }
        return id;
    }

    private File instanceAvatarFile(String id){
        File d = new File(act.getFilesDir(), "instance_avatars");
        if(!d.exists()) d.mkdirs();
        return new File(d, safeInstanceId(id) + ".jpg");
    }

    private String instanceAvatarDataUrl(String id){
        try{
            String sid = safeInstanceId(id);
            if(sid.isEmpty()) return "";
            File f = instanceAvatarFile(sid);
            if(!f.isFile() || f.length() <= 0 || f.length() > 1024 * 1024) return "";
            byte[] data = new byte[(int)f.length()];
            try(InputStream in = new FileInputStream(f)){
                int off = 0;
                while(off < data.length){
                    int n = in.read(data, off, data.length - off);
                    if(n < 0) break;
                    off += n;
                }
            }
            return "data:image/jpeg;base64," + Base64.encodeToString(data, Base64.NO_WRAP);
        }catch(Throwable t){
            return "";
        }
    }

    @JavascriptInterface
    public String saveInstanceInfo(String id, String name){
        try{
            String sid = safeInstanceId(id);
            if(sid.isEmpty()) return err("BAD_ID", "实例标识无效");
            if(name == null) name = "";
            name = name.trim();
            if(name.length() > 40) name = name.substring(0, 40);
            prefs().edit().putString("inst_label::" + sid, name).remove("inst_note::" + sid).apply();
            return obj().put("customName", name).toString();
        }catch(Throwable t){
            return err("ERROR", String.valueOf(t));
        }
    }

    @JavascriptInterface
    public String clearInstanceAvatar(String id){
        try{
            String sid = safeInstanceId(id);
            if(sid.isEmpty()) return err("BAD_ID", "实例标识无效");
            File f = instanceAvatarFile(sid);
            if(f.exists()) f.delete();
            prefs().edit().remove("inst_avatar_ver::" + sid).apply();
            return obj().toString();
        }catch(Throwable t){
            return err("ERROR", String.valueOf(t));
        }
    }

    @JavascriptInterface
    public void pickInstanceAvatar(final String id){
        final String sid = safeInstanceId(id);
        if(sid.isEmpty()){ toast("实例标识无效"); return; }
        prefs().edit().putString("pending_avatar_id", sid).apply();
        act.runOnUiThread(() -> {
            try{
                if(Build.VERSION.SDK_INT >= 33){
                    try{
                        Intent i = new Intent("android.provider.action.PICK_IMAGES");
                        i.setType("image/*");
                        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        act.startActivityForResult(i, 4404);
                        return;
                    }catch(Throwable ignored){}
                }
                try{
                    Intent i = new Intent(Intent.ACTION_PICK);
                    i.setDataAndType(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "image/*");
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    act.startActivityForResult(i, 4404);
                }catch(Throwable t){
                    try{
                        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                        i.setType("image/*");
                        i.addCategory(Intent.CATEGORY_OPENABLE);
                        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        act.startActivityForResult(i, 4404);
                    }catch(Throwable t2){
                        try{
                            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                            i.addCategory(Intent.CATEGORY_OPENABLE);
                            i.setType("image/*");
                            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            act.startActivityForResult(i, 4404);
                        }catch(Throwable t3){
                            toast("无法打开图片选择器: " + t3.getMessage());
                        }
                    }
                }
            }catch(Throwable t){
                toast("无法打开图片选择器: " + t.getMessage());
            }
        });
    }

    private void setInstanceAvatarFromUri(String id, Uri uri) throws Exception{
        String sid = safeInstanceId(id);
        if(sid.isEmpty()) throw new IOException("实例标识无效");
        File tmp = new File(act.getCacheDir(), "avatar_pick_tmp");
        try(InputStream in = act.getContentResolver().openInputStream(uri); OutputStream out = new FileOutputStream(tmp)){
            if(in == null) throw new IOException("无法读取图片");
            Fs.copy(in, out);
        }
        android.graphics.BitmapFactory.Options bounds = new android.graphics.BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        android.graphics.BitmapFactory.decodeFile(tmp.getAbsolutePath(), bounds);
        if(bounds.outWidth <= 0 || bounds.outHeight <= 0){
            tmp.delete();
            throw new IOException("无法解析图片");
        }
        int sample = 1;
        while(Math.max(bounds.outWidth, bounds.outHeight) / sample > 640) sample *= 2;
        android.graphics.BitmapFactory.Options opts = new android.graphics.BitmapFactory.Options();
        opts.inSampleSize = sample;
        android.graphics.Bitmap bmp = android.graphics.BitmapFactory.decodeFile(tmp.getAbsolutePath(), opts);
        if(bmp == null){
            tmp.delete();
            throw new IOException("图片解码失败");
        }
        int rot = 0;
        try{
            android.media.ExifInterface exif = new android.media.ExifInterface(tmp.getAbsolutePath());
            int orient = exif.getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, android.media.ExifInterface.ORIENTATION_NORMAL);
            if(orient == android.media.ExifInterface.ORIENTATION_ROTATE_90) rot = 90;
            else if(orient == android.media.ExifInterface.ORIENTATION_ROTATE_180) rot = 180;
            else if(orient == android.media.ExifInterface.ORIENTATION_ROTATE_270) rot = 270;
        }catch(Throwable ignored){}
        tmp.delete();
        if(rot != 0){
            android.graphics.Matrix m = new android.graphics.Matrix();
            m.postRotate(rot);
            android.graphics.Bitmap rotated = android.graphics.Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
            if(rotated != bmp) bmp.recycle();
            bmp = rotated;
        }
        int w = bmp.getWidth(), h = bmp.getHeight();
        int side = Math.min(w, h);
        int sx = (w - side) / 2, sy = (h - side) / 2;
        android.graphics.Bitmap square = android.graphics.Bitmap.createBitmap(bmp, sx, sy, side, side);
        if(square != bmp) bmp.recycle();
        if(side > 256){
            android.graphics.Bitmap scaled = android.graphics.Bitmap.createScaledBitmap(square, 256, 256, true);
            if(scaled != square) square.recycle();
            square = scaled;
        }
        File dst = instanceAvatarFile(sid);
        File tmpOut = new File(dst.getParentFile(), sid + ".tmp");
        try(OutputStream out = new FileOutputStream(tmpOut)){
            if(!square.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, out)) throw new IOException("保存头像失败");
        }finally{
            square.recycle();
        }
        if(dst.exists()) dst.delete();
        if(!tmpOut.renameTo(dst)){
            try(InputStream in = new FileInputStream(tmpOut); OutputStream out = new FileOutputStream(dst)){
                Fs.copy(in, out);
            }
            tmpOut.delete();
        }
        prefs().edit().putInt("inst_avatar_ver::" + sid, prefs().getInt("inst_avatar_ver::" + sid, 0) + 1).apply();
    }

    @JavascriptInterface
    public String listApkInstances(){
        try{
            JSONArray arr = new JSONArray();
            File[] list = instancesDir().listFiles();
            if(list != null){
                Arrays.sort(list, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
                for(File f : list){
                    if(!f.isFile() || !f.getName().toLowerCase(Locale.US).endsWith(".apk")) continue;
                    arr.put(parseApk(f));
                }
            }
            JSONObject o = obj();
            o.put("instances", arr);
            o.put("selected", prefs().getString("selected", ""));
            o.put("dir", instancesDir().getAbsolutePath());
            return o.toString();
        }catch(Throwable t){ return err("ERROR", String.valueOf(t)); }
    }

    @JavascriptInterface
    public String importApk(){
        try{
            act.runOnUiThread(() -> {
                try{
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("application/vnd.android.package-archive");
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    act.startActivityForResult(i, 4202);
                }catch(Throwable t){
                    try{
                        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                        i.addCategory(Intent.CATEGORY_OPENABLE);
                        i.setType("*/*");
                        act.startActivityForResult(i, 4202);
                    }catch(Throwable t2){
                        toast("无法打开文件选择器: " + t2.getMessage());
                    }
                }
            });
            return obj().toString();
        }catch(Throwable t){ return err("ERROR", String.valueOf(t)); }
    }

    private void importApkUri(Uri uri) throws IOException{
        String display = "导入安装包.apk";
        try(Cursor c = act.getContentResolver().query(uri, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)){
            if(c != null && c.moveToFirst()){
                String n = c.getString(0);
                if(n != null && !n.trim().isEmpty()) display = n.trim();
            }
        }catch(Throwable ignored){}
        if(!display.toLowerCase(Locale.US).endsWith(".apk")) display = display + ".apk";
        String safe = display.replace('/', '_').replace('\\', '_');
        File dir = instancesDir();
        File dst = new File(dir, safe);
        int n = 1;
        while(dst.exists()){
            String stem = safe.substring(0, Math.max(0, safe.length() - 4));
            dst = new File(dir, stem + " (" + n + ").apk");
            n++;
        }
        try(InputStream in = act.getContentResolver().openInputStream(uri); OutputStream out = new FileOutputStream(dst)){
            if(in == null) throw new IOException("无法读取文件");
            Fs.copy(in, out);
        }catch(Throwable t){
            dst.delete();
            throw t instanceof IOException ? (IOException)t : new IOException(t);
        }
        JSONObject info = parseApk(dst);
        if(info.has("error")){
            dst.delete();
            throw new IOException(String.valueOf(info.optString("error")));
        }
        String pkg = info.optString("pkg", "");
        String id = info.optString("id", "");
        if(!id.isEmpty()){
            prefs().edit().putString("selected", id).putBoolean("carrier::" + id, true).apply();
        }else if(!pkg.isEmpty()){
            prefs().edit().putString("selected", pkg).putBoolean("carrier::" + pkg, true).apply();
        }
        if(!pkg.isEmpty()){
            String newId = info.optString("id", "");
            if(!newId.isEmpty()) ensurePerfDefaults(newId);
        }
        toast("已导入：" + info.optString("label", dst.getName()));
    }

    @JavascriptInterface
    public String deleteApkInstance(String path){
        try{
            File dir = instancesDir().getCanonicalFile();
            File f = new File(path).getCanonicalFile();
            if(!f.getAbsolutePath().startsWith(dir.getAbsolutePath() + File.separator)) return err("BAD_PATH", "只能删除启动器内部保存的安装包");
            if(!f.isFile()) return err("NOT_FOUND", "安装包不存在");
            String key = instanceId(f);
            if(!f.delete()) return err("IO", "删除失败");
            try{
                File av = instanceAvatarFile(key);
                if(av.exists()) av.delete();
                prefs().edit().remove("inst_label::" + key).remove("inst_note::" + key).remove("inst_avatar_ver::" + key).apply();
            }catch(Throwable ignored){}
            return obj().toString();
        }catch(Throwable t){ return err("ERROR", String.valueOf(t)); }
    }

    private void launchInstalled(String pkg){
        try{
            MusicManager.get().stopForGame();
            Intent i = act.getPackageManager().getLaunchIntentForPackage(pkg);
            if(i == null){ toast("找不到可启动的入口: " + pkg); return; }
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            act.startActivity(i);
        }catch(Throwable t){ toast("启动失败: " + t.getMessage()); }
    }

    @JavascriptInterface
    public void checkPendingLaunch(){
        String pkg = prefs().getString("pendingPkg", "");
        if(pkg == null || pkg.isEmpty()) return;
        long code = prefs().getLong("pendingCode", 0);
        try{
            PackageInfo pi = act.getPackageManager().getPackageInfo(pkg, 0);
            long vc = Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
            if(vc >= code){
                prefs().edit().remove("pendingPkg").remove("pendingCode").apply();
                launchInstalled(pkg);
            }
        }catch(Throwable ignored){}
    }

    @JavascriptInterface
    public String launchInstance(String path){
        try{
            File dir = instancesDir().getCanonicalFile();
            File f = new File(path).getCanonicalFile();
            if(!f.getAbsolutePath().startsWith(dir.getAbsolutePath() + File.separator)) return err("BAD_PATH", "只能启动启动器内部导入的安装包");
            if(!f.isFile()) return err("NOT_FOUND", "安装包不存在");
            JSONObject info = parseApk(f);
            if(info.has("error")) return err("PARSE", String.valueOf(info.optString("error")));
            String pkg = info.optString("pkg", "");
            String instId = info.optString("id", pkg);
            prefs().edit().putString("selected", instId).putBoolean("carrier::" + instId, true).apply();
            filesDir(instId);
            ensurePerfDefaults(instId);
            applyBuiltinOptimizer(instId);
            prepareCarrierLaunch(instId);
            final boolean glCache = prefs().getBoolean("gl_cache", true);
            final boolean batchOpt = prefs().getBoolean("batch_opt", true);
            final boolean fast = isCarrierFastEnabled(instId);
            final boolean bigcore = isBigCoreEnabled(instId);
            final boolean builtinOpt = prefs().getBoolean("builtin_opt", true);
            int mask = 1; // 始终注入 Renderer/Effect 覆盖层：视觉粒子特效跟随游戏“建筑特效”设置，音效保留
            if(glCache) mask |= 2;
            if(batchOpt) mask |= 4;
            final int ovrMask = mask;
            final String apkPath = f.getAbsolutePath();
            try{ MusicManager.get().stopForGame(); }catch(Throwable ignored){}
            act.runOnUiThread(() -> {
                try{
                    Intent i = new Intent();
                    i.setClassName(act, "com.dsh.mindustrylauncher.CarrierActivity");
                    i.putExtra("apk_path", apkPath);
                    String lc = info.optString("launchActivity", "");
                    if(lc != null && !lc.isEmpty()) i.putExtra("activity_class", lc);
                    i.putExtra("target_version", info.optString("gameVersion", ""));
                    i.putExtra("target_pkg", pkg);
                    i.putExtra("aspect_ratio", prefs().getString("aspect_ratio", "16:9"));
                    i.putExtra("pin_bigcore", bigcore);
                    i.putExtra("gl_cache", glCache);
                    i.putExtra("ovr_mask", ovrMask);
                    i.putExtra("carrier_fast", fast);
                    i.putExtra("builtin_opt", builtinOpt);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    act.startActivity(i);
                }catch(Throwable t){
                    toast("载体启动失败: " + t.getMessage());
                }
            });
            return obj().put("action", "carrier").put("pkg", pkg).put("id", instId).toString();
        }catch(Throwable t){ return err("ERROR", String.valueOf(t)); }
    }

    private void ensurePerfDefaults(String key){
        try{
            String sp = new File(filesDir(key), "settings.bin").getAbsolutePath();
            LinkedHashMap<String, SettingsBin.Val> map = new LinkedHashMap<>();
            if(Fs.exists(sp)){
                try(InputStream in = Fs.openIn(sp)){ map = SettingsBin.read(in); }
            }
            boolean changed = false;
            if(!map.containsKey("carrier_fast")){
                map.put("carrier_fast", new SettingsBin.Val(SettingsBin.TYPE_BOOL, Boolean.TRUE));
                changed = true;
            }
            if(!map.containsKey("rust_bigcore")){
                map.put("rust_bigcore", new SettingsBin.Val(SettingsBin.TYPE_BOOL, Boolean.TRUE));
                changed = true;
            }
            if(changed){
                try(OutputStream out = Fs.openOut(sp)){ SettingsBin.write(out, map); }
                markCarrierDirty(key);
            }
        }catch(Throwable ignored){}
    }

    private boolean readSettingsBool(String pkg, String key, boolean def){
        try{
            File f = new File(filesDir(pkg), "settings.bin");
            if(!Fs.exists(f.getAbsolutePath())) return def;
            LinkedHashMap<String, SettingsBin.Val> map;
            try(InputStream in = Fs.openIn(f.getAbsolutePath())){
                map = SettingsBin.read(in);
            }
            SettingsBin.Val v = map.get(key);
            return v != null && v.value instanceof Boolean ? (Boolean)v.value : def;
        }catch(Throwable t){
            return def;
        }
    }

    private boolean isBigCoreEnabled(String pkg){
        return readSettingsBool(pkg, "rust_bigcore", true);
    }

    private boolean isCarrierFastEnabled(String pkg){
        return readSettingsBool(pkg, "carrier_fast", false);
    }

    private File filesDir(String pkg){
        File apk = instanceApk(pkg);
        if(apk != null){
            String id = instanceId(apk);
            File slot = carrierSlotDir(id);
            if(!hasChildren(slot)){
                try{
                    JSONObject info = parseApk(apk);
                    String realPkg = info.optString("pkg", "");
                    if(!realPkg.isEmpty() && !prefs().getBoolean("slotMigrated::" + realPkg, false)){
                        prefs().edit().putBoolean("slotMigrated::" + realPkg, true).apply();
                        File legacy = carrierSlotDir(realPkg);
                        if(legacy.exists() && hasChildren(legacy)) mirrorTree(legacy, slot, true);
                    }
                }catch(Throwable ignored){}
            }
            return slot;
        }
        if(pkg != null && !pkg.isEmpty() && act.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("carrier::" + pkg, false)){
            return carrierSlotDir(pkg);
        }
        File ext = Environment.getExternalStorageDirectory();
        return new File(ext, "Android/data/" + pkg + "/files");
    }

    private File carrierSlotDir(String pkg){
        String safe = pkg == null ? "unknown" : pkg.replaceAll("[^A-Za-z0-9._-]", "_");
        return new File(new File(act.getFilesDir(), "carrier_slots"), safe);
    }

    private File hostFiles(){
        File d = act.getExternalFilesDir(null);
        if(d == null){
            d = new File(Environment.getExternalStorageDirectory(), "Android/data/" + act.getPackageName() + "/files");
        }
        if(!d.exists()) d.mkdirs();
        return d;
    }

    private boolean hasChildren(File dir){
        if(dir == null || !dir.isDirectory()) return false;
        File[] l = dir.listFiles();
        return l != null && l.length > 0;
    }

    private void clearTree(File dir){
        if(dir == null || !dir.exists()) return;
        File[] l = dir.listFiles();
        if(l != null){
            for(File f : l){
                if(f.getName().equals("carrier_error.txt") || f.getName().equals("kf")) continue;
                deleteFileTree(f);
            }
        }
    }

    private void deleteFileTree(File f){
        if(f == null || !f.exists()) return;
        if(f.isDirectory()){
            File[] l = f.listFiles();
            if(l != null) for(File c : l) deleteFileTree(c);
        }
        f.delete();
    }

    private void mirrorTree(File src, File dst, boolean deleteExtras){
        mirrorTreeImpl(src, dst, deleteExtras, true);
    }

    private void mirrorTreeImpl(File src, File dst, boolean deleteExtras, boolean top){
        if(src == null || !src.isDirectory()) return;
        if(!dst.exists()) dst.mkdirs();
        File[] list = src.listFiles();
        if(list == null) return;
        java.util.Set<String> names = new java.util.HashSet<>();
        for(File f : list){
            String nm = f.getName();
            if(nm.equals("carrier_error.txt") || nm.equals("cache") || (top && nm.equals("kf"))) continue;
            names.add(nm);
            File target = new File(dst, nm);
            if(f.isDirectory()){
                mirrorTreeImpl(f, target, deleteExtras, false);
            }else{
                try{
                    if(target.exists() && target.length() == f.length() && target.lastModified() >= f.lastModified()) continue;
                    File parent = target.getParentFile();
                    if(parent != null) parent.mkdirs();
                    try(InputStream in = new FileInputStream(f); OutputStream out = new FileOutputStream(target)){
                        Fs.copy(in, out);
                    }
                    target.setLastModified(f.lastModified());
                }catch(Throwable ignored){}
            }
        }
        if(deleteExtras){
            File[] old = dst.listFiles();
            if(old != null){
                for(File f : old){
                    if(top && f.getName().equals("kf")) continue; // kf 为全实例共享目录，不随槽位同步删除
                    if(!names.contains(f.getName())) deleteFileTree(f);
                }
            }
        }
    }

    /** 把旧版本残留在各实例槽位里的 kf 音乐合并到共享 kf 目录（只补缺失文件，不覆盖），之后不再随实例切换。 */
    private boolean kfMigrated = false;
    private synchronized void migrateSharedKf(){
        if(kfMigrated) return;
        kfMigrated = true;
        try{
            File host = hostFiles();
            if(!host.exists()) host.mkdirs();
            File hostKf = new File(host, "kf");
            if(!hostKf.exists()) hostKf.mkdirs();
            File slotsRoot = new File(act.getFilesDir(), "carrier_slots");
            File[] slots = slotsRoot.listFiles();
            if(slots == null) return;
            for(File slot : slots){
                if(slot == null || !slot.isDirectory()) continue;
                File sk = new File(slot, "kf");
                if(!sk.isDirectory()) continue;
                boolean ok = mergeDir(sk, hostKf);
                if(ok) deleteFileTree(sk);
            }
        }catch(Throwable ignored){}
    }

    private boolean mergeDir(File src, File dst){
        if(src == null || !src.isDirectory()) return true;
        try{ if(!dst.exists()) dst.mkdirs(); }catch(Throwable ignored){}
        File[] list = src.listFiles();
        if(list == null) return true;
        boolean ok = true;
        for(File f : list){
            File t = new File(dst, f.getName());
            if(f.isDirectory()){
                if(!mergeDir(f, t)) ok = false;
            }else{
                try{
                    if(!t.exists()){
                        try(InputStream in = new FileInputStream(f); OutputStream out = new FileOutputStream(t)){
                            Fs.copy(in, out);
                        }
                    }
                }catch(Throwable e){ ok = false; }
            }
        }
        return ok;
    }

    private void markCarrierDirty(String pkg){
        if(pkg == null || pkg.isEmpty()) return;
        if(!prefs().getBoolean("carrier::" + pkg, false)) return;
        // 只有修改当前正在与宿主外部目录同步的实例时才需要标脏；
        // 修改其它实例的槽位不影响宿主目录里当前实例的数据，避免误清空其最新存档。
        String active = prefs().getString("activeCarrierPkg", "");
        if(active != null && active.equals(pkg)){
            prefs().edit().putBoolean("carrierDirty", true).apply();
        }
    }

    private boolean gameProcessAlive(){
        try{
            ActivityManager am = (ActivityManager)act.getSystemService(Context.ACTIVITY_SERVICE);
            List<ActivityManager.RunningAppProcessInfo> ps = am.getRunningAppProcesses();
            if(ps != null){
                for(ActivityManager.RunningAppProcessInfo pi : ps){
                    if(pi.processName != null && pi.processName.endsWith(":game")) return true;
                }
            }
        }catch(Throwable ignored){}
        return false;
    }

    private void killGameProcess(){
        try{
            ActivityManager am = (ActivityManager)act.getSystemService(Context.ACTIVITY_SERVICE);
            List<ActivityManager.RunningAppProcessInfo> ps = am.getRunningAppProcesses();
            if(ps != null){
                for(ActivityManager.RunningAppProcessInfo pi : ps){
                    if(pi.processName != null && pi.processName.endsWith(":game")){
                        android.os.Process.killProcess(pi.pid);
                    }
                }
            }
        }catch(Throwable ignored){}
    }

    @JavascriptInterface
    public String syncCarrierData(){
        try{
            migrateSharedKf();
            String active = prefs().getString("activeCarrierPkg", "");
            if(active == null || active.isEmpty()) return obj().toString();
            if(prefs().getBoolean("carrierDirty", false)) return obj().toString();
            // 启动器回到前台时游戏已暂停/退出，直接同步宿主外部目录回槽位，
            // 不依赖 :game 进程是否已被系统回收，避免存档/设置页读到旧数据。
            mirrorTree(hostFiles(), carrierSlotDir(active), true);
            return obj().toString();
        }catch(Throwable t){ return err("ERROR", String.valueOf(t)); }
    }

    private synchronized void prepareCarrierLaunch(String pkg){
        migrateSharedKf();
        File host = hostFiles();
        File slot = carrierSlotDir(pkg);
        if(!slot.exists()) slot.mkdirs();
        String active = prefs().getString("activeCarrierPkg", "");
        boolean dirty = prefs().getBoolean("carrierDirty", false);
        if(active != null && !active.isEmpty() && !active.equals(pkg)){
            mirrorTree(host, carrierSlotDir(active), true);
            clearTree(host);
            dirty = true;
        }else if(active == null || active.isEmpty()){
            if(!hasChildren(slot) && hasChildren(host)){
                mirrorTree(host, slot, true);
            }
            dirty = true;
        }
        if(dirty){
            clearTree(host);
            mirrorTree(slot, host, true);
        }
        prefs().edit().putString("activeCarrierPkg", pkg).putBoolean("carrierDirty", false).apply();
        killGameProcess();
        try{ Thread.sleep(180); }catch(Throwable ignored){}
    }

    private File instancesDir(){
        File d = new File(act.getFilesDir(), "instances");
        if(!d.exists()) d.mkdirs();
        return d;
    }

    private SharedPreferences prefs(){
        return act.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private File storedPath(String key, File def){
        String v = prefs().getString(key, "");
        if(v == null || v.trim().isEmpty()) return def;
        File f = new File(v.trim());
        if(!f.isAbsolute()) f = new File(Environment.getExternalStorageDirectory(), v.trim());
        return f;
    }

    private File modsDir(String pkg){
        return storedPath("modsDir::" + pkg, new File(filesDir(pkg), "mods"));
    }

    private File disabledModsDir(String pkg){
        File md = modsDir(pkg);
        return storedPath("modsDisabledDir::" + pkg, new File(md.getParentFile(), md.getName() + "-disabled"));
    }

    private File savesDir(String pkg){
        return storedPath("savesDir::" + pkg, new File(filesDir(pkg), "saves"));
    }

    private File defaultSourceModsDir(){
        File dir = new File(baseDir, "启动器/mods");
        if(dir.exists()) return dir;
        return new File(baseDir, "模组");
    }

    private File sourceModsDir(){
        return storedPath("sourceModsDir", defaultSourceModsDir());
    }

    private File backupDir(){
        return storedPath("backupDir", new File(baseDir, "启动器/备份"));
    }

    private JSONObject pathsJson(String pkg){
        JSONObject p = new JSONObject();
        try{
            p.put("modsDir", modsDir(pkg).getAbsolutePath());
            p.put("defaultModsDir", new File(filesDir(pkg), "mods").getAbsolutePath());
            p.put("disabledDir", disabledModsDir(pkg).getAbsolutePath());
            p.put("savesDir", savesDir(pkg).getAbsolutePath());
            p.put("defaultSavesDir", new File(filesDir(pkg), "saves").getAbsolutePath());
            p.put("modSourceDir", sourceModsDir().getAbsolutePath());
            p.put("defaultModSourceDir", defaultSourceModsDir().getAbsolutePath());
            p.put("backupDir", backupDir().getAbsolutePath());
            p.put("defaultBackupDir", new File(baseDir, "启动器/备份").getAbsolutePath());
        }catch(Throwable ignored){}
        return p;
    }

    @JavascriptInterface
    public String getCustomPaths(String pkg){
        try{
            if(!hasStorage()) return needStorage();
            JSONObject o = obj();
            o.put("paths", pathsJson(pkg));
            return o.toString();
        }catch(Throwable t){
            return err("ERROR", String.valueOf(t));
        }
    }

    private String setPathPref(String key, String value){
        String v = value == null ? "" : value.trim();
        if(v.isEmpty()){
            prefs().edit().remove(key).apply();
            return "";
        }
        File f = new File(v);
        if(!f.isAbsolute()) f = new File(Environment.getExternalStorageDirectory(), v);
        try{
            String canon = f.getCanonicalPath();
            prefs().edit().putString(key, canon).apply();
            return canon;
        }catch(Throwable t){
            prefs().edit().putString(key, v).apply();
            return v;
        }
    }

    @JavascriptInterface
    public String setCustomPaths(String pkg, String json){
        try{
            if(!hasStorage()) return needStorage();
            JSONObject o = new JSONObject(json == null ? "{}" : json);
            if(o.has("modsDir")) setPathPref("modsDir::" + pkg, o.optString("modsDir", ""));
            if(o.has("modsDisabledDir")) setPathPref("modsDisabledDir::" + pkg, o.optString("modsDisabledDir", ""));
            if(o.has("savesDir")) setPathPref("savesDir::" + pkg, o.optString("savesDir", ""));
            if(o.has("modSourceDir")) setPathPref("sourceModsDir", o.optString("modSourceDir", ""));
            if(o.has("backupDir")) setPathPref("backupDir", o.optString("backupDir", ""));
            JSONObject res = obj();
            res.put("paths", pathsJson(pkg));
            return res.toString();
        }catch(Throwable t){
            return err("ERROR", String.valueOf(t));
        }
    }

    private File safeChild(File parent, String name){
        if(name == null || name.indexOf('/') >= 0 || name.indexOf('\\') >= 0 || name.equals(".") || name.equals("..")) return null;
        return new File(parent, name);
    }

    private static void copyStream(InputStream in, OutputStream out) throws IOException{
        byte[] buf = new byte[64 * 1024];
        int n;
        while((n = in.read(buf)) > 0) out.write(buf, 0, n);
    }

    private static String readText(File f, int maxBytes) throws IOException{
        if(!f.exists()) return "";
        long len = Math.min(f.length(), maxBytes);
        byte[] data = new byte[(int)len];
        try(FileInputStream in = new FileInputStream(f)){
            int off = 0;
            while(off < data.length){
                int n = in.read(data, off, data.length - off);
                if(n < 0) break;
                off += n;
            }
        }
        return new String(data, 0, (int)Math.min(len, 1024 * 1024), StandardCharsets.UTF_8);
    }

    private String gameVersionName(String pkg){
        try{
            File apk = instanceApk(pkg);
            if(apk != null){
                PackageInfo pi = act.getPackageManager().getPackageArchiveInfo(apk.getAbsolutePath(), 0);
                if(pi != null && pi.versionName != null) return pi.versionName;
                return "";
            }
            return act.getPackageManager().getPackageInfo(pkg, 0).versionName;
        }catch(Throwable t){
            return "";
        }
    }

    /** returns [major, minor] of a Mindustry build version, or null */
    private int[] parseVersion(String s){
        if(s == null) return null;
        // 第三方改版可能带 bp146 / build146 之类基座构建号，优先取它
        int[] bpBest = null;
        Matcher bm = Pattern.compile("(?i)(?:bp|build)[-_ ]?(\\d{2,4})(?:\\.(\\d+))?").matcher(s);
        while(bm.find()){
            try{
                int maj = Integer.parseInt(bm.group(1));
                int min = 0;
                if(bm.group(2) != null){ try{ min = Integer.parseInt(bm.group(2)); }catch(Throwable ignored){} }
                if(maj >= 90) bpBest = new int[]{maj, min};
            }catch(Throwable ignored){}
        }
        if(bpBest != null) return bpBest;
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

    private int[] gameVersion(String pkg){
        return parseVersion(gameVersionName(pkg));
    }

    private String versionStr(int[] v){
        return v == null ? "" : (v[0] + (v[1] > 0 ? "." + v[1] : ""));
    }

    private boolean compatible(int[] game, String minGameVersion){
        if(game == null || minGameVersion == null || minGameVersion.trim().isEmpty()) return true;
        int[] mv = parseVersion(minGameVersion);
        if(mv == null) return true;
        return game[0] > mv[0] || (game[0] == mv[0] && game[1] >= mv[1]);
    }

    private void toast(String msg){
        act.runOnUiThread(() -> {
            try{
                if(web != null){
                    web.evaluateJavascript("window.__showToast && window.__showToast(" + JSONObject.quote(msg) + ");", null);
                    return;
                }
            }catch(Throwable ignored){}
            Toast.makeText(act, msg, Toast.LENGTH_SHORT).show();
        });
    }

    // ---------- device / status / permissions ----------

    @JavascriptInterface
    public String getInfo(){
        try{
            JSONObject o = obj();
            o.put("model", Build.MANUFACTURER + " " + Build.MODEL);
            o.put("android", Build.VERSION.RELEASE);
            o.put("sdk", Build.VERSION.SDK_INT);
            o.put("storageOk", hasStorage());
            boolean installOk = true;
            if(Build.VERSION.SDK_INT >= 26){
                installOk = act.getPackageManager().canRequestPackageInstalls();
            }
            o.put("installOk", installOk);
            o.put("baseDir", baseDir.getAbsolutePath());
            o.put("versionDir", new File(baseDir, "版本").getAbsolutePath());
            o.put("modSourceDir", sourceModsDir().getAbsolutePath());
            o.put("backupDir", backupDir().getAbsolutePath());
            o.put("package", act.getPackageName());
            o.put("dataAccessOk", Fs.safReady());
            SharedPreferences sp = act.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            o.put("selected", sp.getString("selected", ""));
            o.put("landscape", sp.getBoolean("landscape", false));
            o.put("aspectRatio", sp.getString("aspect_ratio", "16:9"));
            o.put("glCache", sp.getBoolean("gl_cache", true));
            o.put("batchOpt", sp.getBoolean("batch_opt", true));
            o.put("builtinOpt", sp.getBoolean("builtin_opt", true));
            File bgFile = new File(act.getFilesDir(), "custom_bg.jpg");
            o.put("customBgVer", sp.getInt("custom_bg_ver", 0));
            o.put("hasCustomBg", bgFile.isFile());
            return o.toString();
        }catch(Throwable t){
            return err("ERROR", String.valueOf(t));
        }
    }

    @JavascriptInterface
    public String setBuiltinOpt(boolean on){
        try{
            prefs().edit().putBoolean("builtin_opt", on).apply();
            return obj().put("builtinOpt", on).toString();
        }catch(Throwable t){ return err("ERROR", String.valueOf(t)); }
    }

    @JavascriptInterface
    public String setGlCache(boolean on){
        try{
            prefs().edit().putBoolean("gl_cache", on).apply();
            return obj().put("glCache", on).toString();
        }catch(Throwable t){ return err("ERROR", String.valueOf(t)); }
    }

    @JavascriptInterface
    public String setBatchOpt(boolean on){
        try{
            prefs().edit().putBoolean("batch_opt", on).apply();
            return obj().put("batchOpt", on).toString();
        }catch(Throwable t){ return err("ERROR", String.valueOf(t)); }
    }

    @JavascriptInterface
    public String setAspectRatio(String value){
        try{
            String v = "16:9".equals(value) ? "16:9" : "screen";
            prefs().edit().putString("aspect_ratio", v).apply();
            return obj().put("aspectRatio", v).toString();
        }catch(Throwable t){ return err("ERROR", String.valueOf(t)); }
    }

    @JavascriptInterface
    public String setLandscape(boolean on){
        try{
            prefs().edit().putBoolean("landscape", on).apply();
            act.runOnUiThread(() -> {
                try{
                    act.setRequestedOrientation(on
                        ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                        : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
                }catch(Throwable t){
                    toast("切换横竖屏失败: " + t.getMessage());
                }
            });
            return obj().put("landscape", on).toString();
        }catch(Throwable t){ return err("ERROR", String.valueOf(t)); }
    }

    @JavascriptInterface
    public void requestStorage(){
        act.runOnUiThread(() -> {
            try{
                if(Build.VERSION.SDK_INT >= 30){
                    Intent i;
                    try{
                        i = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + act.getPackageName()));
                    }catch(Throwable t){
                        i = new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION);
                    }
                    act.startActivity(i);
                }else{
                    act.requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, 100);
                }
            }catch(Throwable t){
                toast("无法打开权限设置: " + t.getMessage());
            }
        });
    }

    @JavascriptInterface
    public void requestInstallPermission(){
        act.runOnUiThread(() -> {
            try{
                if(Build.VERSION.SDK_INT >= 26){
                    Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + act.getPackageName()));
                    act.startActivity(i);
                }
            }catch(Throwable t){
                toast("无法打开安装权限设置: " + t.getMessage());
            }
        });
    }

    @JavascriptInterface
    public void setSelected(String pkg){
        act.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("selected", pkg == null ? "" : pkg).apply();
        try{
            if(pkg != null && !pkg.isEmpty() && (pkg.startsWith("inst-") || prefs().getBoolean("carrier::" + pkg, false))){
                applyBuiltinOptimizer(pkg);
            }
        }catch(Throwable ignored){}
    }

    @JavascriptInterface
    public String getSelected(){
        try{
            return obj().put("pkg", act.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("selected", "")).toString();
        }catch(Throwable t){ return err("ERROR", String.valueOf(t)); }
    }

    // ---------- instances ----------

    @JavascriptInterface
    public String listInstances(){
        try{
            JSONObject o = obj();
            JSONArray arr = new JSONArray();
            PackageManager pm = act.getPackageManager();
            List<PackageInfo> all;
            try{ all = pm.getInstalledPackages(0); }catch(Throwable t){ all = new ArrayList<>(); }
            for(PackageInfo pi : all){
                ApplicationInfo ai = pi.applicationInfo;
                if(ai == null) continue;
                if(pi.packageName.equals(act.getPackageName())) continue;
                String label = "";
                try{ label = String.valueOf(pm.getApplicationLabel(ai)); }catch(Throwable ignored){}
                label = label.replace("Mindustry", "像素工厂");
                String pn = pi.packageName.toLowerCase();
                String ln = label.toLowerCase();
                boolean match = pn.contains("mindustry") || pn.contains("anuke") || ln.contains("mindustry") || label.contains("像素工厂") || label.contains("M工业");
                if(!match) continue;
                if(pm.getLaunchIntentForPackage(pi.packageName) == null) continue;
                JSONObject it = new JSONObject();
                it.put("pkg", pi.packageName);
                it.put("label", label.isEmpty() ? pi.packageName : label);
                it.put("versionName", pi.versionName == null ? "" : pi.versionName);
                it.put("versionCode", Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode);
                it.put("gameVersion", versionStr(parseVersion(pi.versionName)));
                File fd = filesDir(pi.packageName);
                it.put("dataDir", fd.getAbsolutePath());
                it.put("dataExists", hasStorage() && Fs.exists(fd.getAbsolutePath()));
                it.put("system", (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0);
                arr.put(it);
            }
            o.put("instances", arr);
            o.put("storageOk", hasStorage());
            return o.toString();
        }catch(Throwable t){
            return err("ERROR", String.valueOf(t));
        }
    }

    @JavascriptInterface
    public void launchApp(final String pkg){
        try{ MusicManager.get().stopForGame(); }catch(Throwable ignored){}
        act.runOnUiThread(() -> {
            try{
                Intent i = act.getPackageManager().getLaunchIntentForPackage(pkg);
                if(i == null){ toast("找不到可启动的包: " + pkg); return; }
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                act.startActivity(i);
            }catch(Throwable t){
                toast("启动失败: " + t.getMessage());
            }
        });
    }

    // ---------- APK versions ----------

    private void scanApks(File dir, List<File> out, int depth){
        if(dir == null || !dir.isDirectory() || depth > 3) return;
        File[] list = dir.listFiles();
        if(list == null) return;
        for(File f : list){
            if(f.isDirectory()){
                String n = f.getName();
                if(n.startsWith(".") || n.equals("Android") || n.equals("启动器")) continue;
                scanApks(f, out, depth + 1);
            }else if(f.getName().toLowerCase(Locale.US).endsWith(".apk")){
                out.add(f);
            }
        }
    }

    @JavascriptInterface
    public String listVersions(){
        try{
            if(!hasStorage()) return needStorage();
            List<File> files = new ArrayList<>();
            scanApks(new File(baseDir, "版本"), files, 0);
            scanApks(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), files, 0);
            PackageManager pm = act.getPackageManager();
            JSONArray arr = new JSONArray();
            for(File f : files){
                JSONObject it = new JSONObject();
                it.put("fileName", f.getName());
                it.put("path", f.getAbsolutePath());
                it.put("dir", f.getParentFile().getAbsolutePath());
                it.put("size", f.length());
                it.put("mtime", f.lastModified());
                try{
                    PackageInfo pi = pm.getPackageArchiveInfo(f.getAbsolutePath(), 0);
                    if(pi != null){
                        it.put("pkg", pi.packageName == null ? "" : pi.packageName);
                        it.put("versionName", pi.versionName == null ? "" : pi.versionName);
                        it.put("versionCode", Build.VERSION.SDK_INT >= 28 && pi.getLongVersionCode() > 0 ? pi.getLongVersionCode() : pi.versionCode);
                        String label = "";
                        try{ label = String.valueOf(pm.getApplicationLabel(pi.applicationInfo)); }catch(Throwable ignored){}
                        it.put("label", label);
                        it.put("gameVersion", versionStr(parseVersion(pi.versionName)));
                    }else{
                        it.put("error", "无法解析安装包");
                    }
                }catch(Throwable t){
                    it.put("error", "安装包解析失败: " + t.getMessage());
                }
                arr.put(it);
            }
            JSONObject o = obj();
            o.put("apks", arr);
            return o.toString();
        }catch(Throwable t){
            return err("ERROR", String.valueOf(t));
        }
    }

    private void doInstall(final String path, final String launchPkg){
        try{
            File apk = new File(path);
            if(!apk.exists() || !apk.getName().toLowerCase(Locale.US).endsWith(".apk")){
                toast("安装包文件不存在");
                return;
            }
            if(Build.VERSION.SDK_INT >= 26 && !act.getPackageManager().canRequestPackageInstalls()){
                toast("请先允许“安装未知应用”");
                return;
            }
            PackageInstaller installer = act.getPackageManager().getPackageInstaller();
            PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            params.setSize(apk.length());
            int id = installer.createSession(params);
            try(PackageInstaller.Session session = installer.openSession(id);
                InputStream in = new FileInputStream(apk);
                OutputStream out = session.openWrite("base.apk", 0, apk.length())){
                Fs.copy(in, out);
                session.fsync(out);
                Intent intent = new Intent(act, InstallResultReceiver.class);
                if(launchPkg != null && !launchPkg.isEmpty()){
                    intent.putExtra("launch_pkg", launchPkg);
                }
                int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? 0x02000000 : 0);
                PendingIntent pending = PendingIntent.getBroadcast(act, id, intent, flags);
                session.commit(pending.getIntentSender());
            }
            toast("已交给系统安装器，请在弹窗中确认");
        }catch(Throwable t){
            toast("安装失败: " + t.getMessage());
        }
    }

    @JavascriptInterface
    public void installApk(final String path){
        act.runOnUiThread(() -> doInstall(path, null));
    }

    // ---------- mods ----------

        private JSONObject readModMeta(String path, String fileName, long fileSize, long fileMtime, int[] game){
        JSONObject it = new JSONObject();
        String name = "", display = "", version = "", minVer = "", main = "", author = "", desc = "", repo = "";
        boolean isJava = fileName.toLowerCase(Locale.US).endsWith(".jar");
        boolean hasClass = false;
        boolean hasMeta = false;
        byte[] iconBytes = null;
        try(InputStream raw = Fs.openIn(path); ZipInputStream zis = new ZipInputStream(new BufferedInputStream(raw))){
            ZipEntry e;
            while((e = zis.getNextEntry()) != null){
                if(e.isDirectory()) continue;
                String n = e.getName();
                String base = n.substring(n.lastIndexOf('/') + 1);
                if(n.endsWith(".class") || base.equals("classes.dex")) hasClass = true;
                if(base.equals("icon.png") && iconBytes == null && e.getSize() <= 512 * 1024){
                    ByteArrayOutputStream ib = new ByteArrayOutputStream();
                    byte[] buf = new byte[8192];
                    int r, total = 0;
                    while((r = zis.read(buf)) > 0 && total < 512 * 1024){
                        int w = Math.min(r, 512 * 1024 - total);
                        ib.write(buf, 0, w);
                        total += w;
                    }
                    if(total > 0) iconBytes = ib.toByteArray();
                    continue;
                }
                if(!(base.equals("mod.json") || base.equals("mod.hjson") || base.equals("plugin.json"))) continue;
                if(e.getSize() > 512 * 1024) continue;
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] mbuf = new byte[8192];
                int mr, mtotal = 0;
                while((mr = zis.read(mbuf)) > 0 && mtotal < 512 * 1024){
                    int w = Math.min(mr, 512 * 1024 - mtotal);
                    bos.write(mbuf, 0, w);
                    mtotal += w;
                }
                String text = new String(bos.toByteArray(), StandardCharsets.UTF_8);
                if(text.startsWith("\uFEFF")) text = text.substring(1);
                text = text.trim();
                hasMeta = true;
                boolean parsedJson = false;
                if(text.startsWith("{")){
                    try{
                        JSONObject j = new JSONObject(text);
                        name = j.optString("name", "");
                        display = j.optString("displayName", "");
                        version = String.valueOf(j.opt("version") == null ? "" : j.opt("version"));
                        minVer = String.valueOf(j.opt("minGameVersion") == null ? "" : j.opt("minGameVersion"));
                        main = j.optString("main", "");
                        author = j.optString("author", "");
                        desc = j.optString("description", "");
                        repo = j.optString("repo", "");
                        isJava = isJava || j.optBoolean("java", false);
                        parsedJson = true;
                    }catch(Throwable ignored){}
                }
                if(!parsedJson){
                    name = hjson(text, "name", name);
                    display = hjson(text, "displayName", display);
                    version = hjson(text, "version", version);
                    minVer = hjson(text, "minGameVersion", minVer);
                    main = hjson(text, "main", main);
                    author = hjson(text, "author", author);
                    desc = hjson(text, "description", desc);
                    repo = hjson(text, "repo", repo);
                    if(hjson(text, "java", "").equals("true")) isJava = true;
                }
                if(iconBytes != null) break;
            }
        }catch(Throwable t){
            try{ it.put("parseError", String.valueOf(t.getMessage())); }catch(Throwable ignored){}
        }
        if(hasClass || (main != null && !main.isEmpty())) isJava = true;
        try{
            it.put("fileName", fileName);
            it.put("path", path);
            it.put("size", fileSize);
            it.put("mtime", fileMtime);
            it.put("name", name);
            it.put("displayName", display.isEmpty() ? name : display);
            it.put("version", version);
            it.put("minGameVersion", minVer);
            it.put("main", main);
            it.put("author", author);
            it.put("description", desc);
            it.put("repo", repo);
            it.put("java", isJava);
            it.put("hasMeta", hasMeta);
            if(iconBytes != null){
                it.put("icon", "data:image/png;base64," + Base64.encodeToString(iconBytes, Base64.NO_WRAP));
            }else{
                it.put("icon", "");
            }
            if(game != null){
                it.put("gameVersion", versionStr(game));
                it.put("compatible", compatible(game, minVer));
            }else{
                it.put("compatible", JSONObject.NULL);
            }
        }catch(Throwable ignored){}
        return it;
    }

    private JSONObject readDirModMeta(String path, String dirName, long fileSize, long fileMtime, int[] game){
        JSONObject it = new JSONObject();
        String name = "", display = "", version = "", minVer = "", main = "", author = "", desc = "", repo = "";
        boolean isJava = false;
        boolean hasMeta = false;
        try{
            for(String mf : new String[]{"mod.json", "mod.hjson", "plugin.json"}){
                String mp = path + "/" + mf;
                if(!Fs.exists(mp)) continue;
                String text = Fs.readText(mp, 512 * 1024);
                if(text.startsWith("\uFEFF")) text = text.substring(1);
                text = text.trim();
                hasMeta = true;
                boolean parsedJson = false;
                if(text.startsWith("{")){
                    try{
                        JSONObject j = new JSONObject(text);
                        name = j.optString("name", "");
                        display = j.optString("displayName", "");
                        version = String.valueOf(j.opt("version") == null ? "" : j.opt("version"));
                        minVer = String.valueOf(j.opt("minGameVersion") == null ? "" : j.opt("minGameVersion"));
                        main = j.optString("main", "");
                        author = j.optString("author", "");
                        desc = j.optString("description", "");
                        repo = j.optString("repo", "");
                        isJava = j.optBoolean("java", false);
                        parsedJson = true;
                    }catch(Throwable ignored){}
                }
                if(!parsedJson){
                    name = hjson(text, "name", name);
                    display = hjson(text, "displayName", display);
                    version = hjson(text, "version", version);
                    minVer = hjson(text, "minGameVersion", minVer);
                    main = hjson(text, "main", main);
                    author = hjson(text, "author", author);
                    desc = hjson(text, "description", desc);
                    repo = hjson(text, "repo", repo);
                    if(hjson(text, "java", "").equals("true")) isJava = true;
                }
                break;
            }
        }catch(Throwable t){
            try{ it.put("parseError", String.valueOf(t.getMessage())); }catch(Throwable ignored){}
        }
        byte[] iconBytes = null;
        try{
            String ip = path + "/icon.png";
            if(Fs.exists(ip)){
                try(InputStream in = Fs.openIn(ip)){
                    ByteArrayOutputStream ib = new ByteArrayOutputStream();
                    byte[] buf = new byte[8192];
                    int r, total = 0;
                    while((r = in.read(buf)) > 0 && total < 512 * 1024){
                        int w = Math.min(r, 512 * 1024 - total);
                        ib.write(buf, 0, w);
                        total += w;
                    }
                    if(total > 0) iconBytes = ib.toByteArray();
                }
            }
        }catch(Throwable ignored){}
        try{
            if((main != null && !main.isEmpty()) || Fs.exists(path + "/classes.dex") || Fs.exists(path + "/classes.jar")) isJava = true;
            it.put("fileName", dirName);
            it.put("path", path);
            it.put("size", fileSize);
            it.put("mtime", fileMtime);
            it.put("name", name);
            it.put("displayName", display.isEmpty() ? name : display);
            it.put("version", version);
            it.put("minGameVersion", minVer);
            it.put("main", main);
            it.put("author", author);
            it.put("description", desc);
            it.put("repo", repo);
            it.put("java", isJava);
            it.put("hasMeta", hasMeta);
            it.put("directory", true);
            if(iconBytes != null) it.put("icon", "data:image/png;base64," + Base64.encodeToString(iconBytes, Base64.NO_WRAP));
            else it.put("icon", "");
            if(game != null){
                it.put("gameVersion", versionStr(game));
                it.put("compatible", compatible(game, minVer));
            }else{
                it.put("compatible", JSONObject.NULL);
            }
        }catch(Throwable ignored){}
        return it;
    }

    private String hjson(String text, String key, String def){
        try{
            // 先匹配带引号的完整字符串值，允许值里包含颜色标记 #、逗号等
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

    @JavascriptInterface
    public String listMods(String pkg){
        try{
            if(!hasStorage()) return needStorage();
            try{
                if(pkg != null && !pkg.isEmpty() && (pkg.startsWith("inst-") || prefs().getBoolean("carrier::" + pkg, false))){
                    applyBuiltinOptimizer(pkg);
                }
            }catch(Throwable ignored){}
            String filesPath = filesDir(pkg).getAbsolutePath();
            String modsPath = modsDir(pkg).getAbsolutePath();
            if(!Fs.exists(modsPath) && !Fs.exists(disabledModsDir(pkg).getAbsolutePath())){
                if(!Fs.exists(filesPath)) return Fs.safReady() ? err("NO_DATA", "数据目录不存在: " + filesPath + "；模组目录也不存在: " + modsPath) : needDataAccess();
            }
            int[] game = gameVersion(pkg);
            JSONArray arr = new JSONArray();
            LinkedHashMap<String, SettingsBin.Val> sMap = new LinkedHashMap<>();
            try{
                String sp = filesPath + "/settings.bin";
                if(Fs.exists(sp)){
                    try(InputStream in = Fs.openIn(sp)){ sMap = SettingsBin.read(in); }
                }
            }catch(Throwable ignored){}
            for(int di = 0; di < 2; di++){
                File dir = di == 0 ? modsDir(pkg) : disabledModsDir(pkg);
                String dirPath = dir.getAbsolutePath();
                List<Fs.Entry> list;
                try{ list = Fs.list(dirPath); }catch(Throwable t){ continue; }
                list.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
                for(Fs.Entry en : list){
                    String childPath = dirPath + "/" + en.name;
                    JSONObject it;
                    String ln = en.name.toLowerCase(Locale.US);
                    if(en.dir){
                        // 目录形式模组：mods/<目录>/mod.json 或 mod.hjson
                        boolean isDirMod = Fs.exists(childPath + "/mod.json") || Fs.exists(childPath + "/mod.hjson");
                        if(!isDirMod) continue;
                        it = readDirModMeta(childPath, en.name, Fs.dirSize(childPath), en.mtime, game);
                    }else{
                        if(!(ln.endsWith(".zip") || ln.endsWith(".jar"))) continue;
                        it = readModMeta(childPath, en.name, en.size, en.mtime, game);
                    }
                    it.put("enabled", di == 0);
                    String mn = it.optString("name", "");
                    if(mn != null && !mn.isEmpty()){
                        String key = "mod-" + mn.toLowerCase(Locale.ROOT).replace(" ", "-") + "-enabled";
                        boolean ge = true;
                        SettingsBin.Val v = sMap.get(key);
                        if(v != null && v.value instanceof Boolean) ge = (Boolean)v.value;
                        it.put("gameEnabled", ge);
                    }else{
                        it.put("gameEnabled", true);
                    }
                    arr.put(it);
                }
            }
            JSONObject o = obj();
            o.put("mods", arr);
            o.put("modsDir", modsDir(pkg).getAbsolutePath());
            o.put("disabledDir", disabledModsDir(pkg).getAbsolutePath());
            o.put("paths", pathsJson(pkg));
            o.put("gameVersion", versionStr(game));
            return o.toString();
        }catch(Throwable t){
            return err("ERROR", String.valueOf(t));
        }
    }


    @JavascriptInterface
    public String toggleMod(String pkg, String name, boolean enable, String modName){
        try{
            if(!hasStorage()) return needStorage();
            if(name == null || name.contains("/") || name.contains("\\") || name.equals(".") || name.equals("..")) return err("BAD_NAME", "非法文件名");
            File from = new File(enable ? disabledModsDir(pkg) : modsDir(pkg), name);
            File to = new File(enable ? modsDir(pkg) : disabledModsDir(pkg), name);
            if(!Fs.exists(from.getAbsolutePath())) return err("NOT_FOUND", "找不到文件: " + from.getAbsolutePath());
            if(Fs.exists(to.getAbsolutePath())) return err("EXISTS", "目标位置已存在同名文件");
            if(!Fs.rename(from.getAbsolutePath(), to.getAbsolutePath())) return err("IO", "移动失败");
            if(enable && modName != null && !modName.isEmpty()){
                // 若游戏内曾经用“禁用模组”关了它，需要把设置键改回 true，否则游戏仍不会加载
                String filesPath = filesDir(pkg).getAbsolutePath();
                String sp = filesPath + "/settings.bin";
                try{
                    LinkedHashMap<String, SettingsBin.Val> map;
                    if(Fs.exists(sp)){
                        try(InputStream in = Fs.openIn(sp)){ map = SettingsBin.read(in); }
                    }else{
                        map = new LinkedHashMap<>();
                    }
                    String key = "mod-" + modName.toLowerCase(Locale.ROOT).replace(" ", "-") + "-enabled";
                    map.put(key, new SettingsBin.Val(SettingsBin.TYPE_BOOL, Boolean.TRUE));
                    try(OutputStream out = Fs.openOut(sp)){ SettingsBin.write(out, map); }
                }catch(Throwable ignored){}
            }
            markCarrierDirty(pkg);
            return obj().put("enabled", enable).put("fileName", name).toString();
        }catch(Throwable t){
            return err("ERROR", String.valueOf(t));
        }
    }

    @JavascriptInterface
    public String deleteMod(String pkg, String name, boolean disabled){
        try{
            if(!hasStorage()) return needStorage();
            if(name == null || name.contains("/") || name.contains("\\") || name.equals(".") || name.equals("..")) return err("BAD_NAME", "非法文件名");
            File f = new File(disabled ? disabledModsDir(pkg) : modsDir(pkg), name);
            if(!Fs.exists(f.getAbsolutePath())) return err("NOT_FOUND", "文件不存在");
            if(!Fs.delete(f.getAbsolutePath())) return err("IO", "删除失败");
            markCarrierDirty(pkg);
            return obj().put("deleted", name).toString();
        }catch(Throwable t){
            return err("ERROR", String.valueOf(t));
        }
    }


    @JavascriptInterface
    public String listSourceMods(String pkg){
        try{
            if(!hasStorage()) return needStorage();
            int[] game = gameVersion(pkg);
            File src = sourceModsDir();
            String srcPath = src.getAbsolutePath();
            JSONArray arr = new JSONArray();
            List<Fs.Entry> list;
            try{ list = Fs.list(srcPath); }catch(Throwable t){ list = new ArrayList<>(); }
            list.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
            for(Fs.Entry en : list){
                if(en.dir) continue;
                String ln = en.name.toLowerCase(Locale.US);
                if(!(ln.endsWith(".zip") || ln.endsWith(".jar"))) continue;
                arr.put(readModMeta(srcPath + "/" + en.name, en.name, en.size, en.mtime, game));
            }
            JSONObject o = obj();
            o.put("mods", arr);
            o.put("sourceDir", srcPath);
            o.put("paths", pathsJson(pkg));
            o.put("gameVersion", versionStr(game));
            return o.toString();
        }catch(Throwable t){
            return err("ERROR", String.valueOf(t));
        }
    }


    @JavascriptInterface
    public String importMod(String pkg, String srcPath){
        try{
            if(!hasStorage()) return needStorage();
            String srcRoot = normPath(sourceModsDir().getAbsolutePath());
            String src = normPath(new File(srcPath).getAbsolutePath());
            if(!src.startsWith(srcRoot + "/")) return err("BAD_PATH", "来源模组必须位于导入来源目录中");
            if(!Fs.exists(src)) return err("NOT_FOUND", "源文件不存在");
            String ln = src.toLowerCase(Locale.US);
            if(!(ln.endsWith(".zip") || ln.endsWith(".jar"))) return err("BAD_FILE", "只支持 .zip / .jar 模组");
            String modsPath = modsDir(pkg).getAbsolutePath();
            if(!Fs.mkdirs(modsPath)) return err("IO", "无法创建模组目录");
            String fileName = src.substring(src.lastIndexOf('/') + 1);
            String dstPath = modsPath + "/" + fileName;
            int n = 1;
            while(Fs.exists(dstPath)){
                int dot = fileName.lastIndexOf('.');
                String stem = dot > 0 ? fileName.substring(0, dot) : fileName;
                String ext = dot > 0 ? fileName.substring(dot) : "";
                dstPath = modsPath + "/" + stem + " (" + n + ")" + ext;
                n++;
            }
            try(InputStream in = Fs.openIn(src); OutputStream out = Fs.openOut(dstPath)){
                Fs.copy(in, out);
            }
            markCarrierDirty(pkg);
            return obj().put("fileName", dstPath.substring(dstPath.lastIndexOf('/') + 1)).put("size", Fs.size(dstPath)).toString();
        }catch(Throwable t){
            return err("ERROR", String.valueOf(t));
        }
    }


    // ---------- saves / backups ----------

    @JavascriptInterface
    public String listSaves(String pkg){
        try{
            if(!hasStorage()) return needStorage();
            String filesPath = filesDir(pkg).getAbsolutePath();
            if(!Fs.exists(filesPath)) return Fs.safReady() ? err("NO_DATA", "数据目录不存在: " + filesPath) : needDataAccess();
            File dir = savesDir(pkg);
            String dirPath = dir.getAbsolutePath();
            JSONArray arr = new JSONArray();
            List<Fs.Entry> list;
            try{ list = Fs.list(dirPath); }catch(Throwable t){ list = new ArrayList<>(); }
            for(Fs.Entry en : list){
                if(en.dir) continue;
                String n = en.name.toLowerCase(Locale.US);
                if(!n.endsWith(".msav")) continue;
                arr.put(new JSONObject().put("name", en.name).put("size", en.size).put("mtime", en.mtime));
            }
            JSONObject o = obj();
            o.put("saves", arr);
            o.put("savesDir", dirPath);
            o.put("paths", pathsJson(pkg));
            return o.toString();
        }catch(Throwable t){
            return err("ERROR", String.valueOf(t));
        }
    }


        private long dirSize(File f){
        return Fs.dirSize(f == null ? "" : f.getAbsolutePath());
    }


        private void zipTree(String dirPath, ZipOutputStream zos, String prefix, Set<String> skipTop) throws IOException{
        List<Fs.Entry> list;
        try{ list = Fs.list(dirPath); }catch(Throwable t){ return; }
        for(Fs.Entry en : list){
            if(skipTop != null && skipTop.contains(en.name)) continue;
            String rel = prefix + en.name;
            String child = dirPath + "/" + en.name;
            if(en.dir){
                if(en.name.equals("cache")) continue;
                zipTree(child, zos, rel + "/", null);
            }else{
                if(en.size > 512L * 1024 * 1024) continue;
                ZipEntry ze = new ZipEntry(rel);
                ze.setTime(en.mtime);
                zos.putNextEntry(ze);
                try(InputStream in = Fs.openIn(child)){
                    Fs.copy(in, zos);
                }
                zos.closeEntry();
            }
        }
    }


        private String actualPackage(String key){
        try{
            File apk = instanceApk(key);
            if(apk != null){
                JSONObject info = parseApk(apk);
                String p = info.optString("pkg", "");
                if(!p.isEmpty()) return p;
            }
        }catch(Throwable ignored){}
        return key;
    }

        private String backupInternal(String pkg, String tag) throws Exception{
        String filesPath = filesDir(pkg).getAbsolutePath();
        if(!Fs.exists(filesPath)) throw new IOException(Fs.safReady() ? "数据目录不存在" : "无法访问游戏数据目录，请先授权数据目录");
        File bdir = backupDir();
        String backupPath = bdir.getAbsolutePath();
        if(!Fs.mkdirs(backupPath)) throw new IOException("无法创建备份目录");
        String ts = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
        File out = new File(bdir, pkg + "_" + tag + "_" + ts + ".zip");
        int n = 1;
        while(Fs.exists(out.getAbsolutePath())){
            out = new File(bdir, pkg + "_" + tag + "_" + ts + "_" + n + ".zip");
            n++;
        }
        try(OutputStream rawOut = Fs.openOut(out.getAbsolutePath()); ZipOutputStream zos = new ZipOutputStream(new BufferedOutputStream(rawOut))){
            JSONObject info = new JSONObject();
            info.put("pkg", pkg);
            info.put("realPkg", actualPackage(pkg));
            info.put("tag", tag);
            info.put("versionName", gameVersionName(pkg));
            info.put("time", System.currentTimeMillis());
            ZipEntry ie = new ZipEntry("backup-info.json");
            zos.putNextEntry(ie);
            zos.write(info.toString().getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            Set<String> skip = new HashSet<>(Arrays.asList("saves", "mods", "mods-disabled"));
            zipTree(filesPath, zos, "", skip);
            zipTree(savesDir(pkg).getAbsolutePath(), zos, "saves/", null);
            zipTree(modsDir(pkg).getAbsolutePath(), zos, "mods/", null);
            zipTree(disabledModsDir(pkg).getAbsolutePath(), zos, "mods-disabled/", null);
        }
        return out.getAbsolutePath();
    }


    @JavascriptInterface
    public String backupData(String pkg){
        try{
            if(!hasStorage()) return needStorage();
            String path = backupInternal(pkg, "manual");
            return obj().put("path", path).put("size", Fs.size(path)).toString();
        }catch(Throwable t){
            return err("ERROR", String.valueOf(t));
        }
    }


    @JavascriptInterface
    public String listBackups(){
        try{
            if(!hasStorage()) return needStorage();
            File dir = backupDir();
            String dirPath = dir.getAbsolutePath();
            if(!Fs.exists(dirPath)) Fs.mkdirs(dirPath);
            JSONArray arr = new JSONArray();
            List<Fs.Entry> list;
            try{ list = Fs.list(dirPath); }catch(Throwable t){ list = new ArrayList<>(); }
            list.sort((a, b) -> Long.compare(b.mtime, a.mtime));
            for(Fs.Entry en : list){
                if(en.dir || !en.name.endsWith(".zip")) continue;
                String path = dirPath + "/" + en.name;
                JSONObject it = new JSONObject();
                it.put("name", en.name);
                it.put("path", path);
                it.put("size", en.size);
                it.put("mtime", en.mtime);
                try(InputStream raw = Fs.openIn(path); ZipInputStream zin = new ZipInputStream(new BufferedInputStream(raw))){
                    ZipEntry ze;
                    while((ze = zin.getNextEntry()) != null){
                        if(ze.isDirectory()) continue;
                        if(ze.getName().equals("backup-info.json")){
                            ByteArrayOutputStream bos = new ByteArrayOutputStream();
                            byte[] bbuf = new byte[4096];
                            int br, btotal = 0;
                            while((br = zin.read(bbuf)) > 0 && btotal < 64 * 1024){
                                int w = Math.min(br, 64 * 1024 - btotal);
                                bos.write(bbuf, 0, w);
                                btotal += w;
                            }
                            JSONObject info = new JSONObject(new String(bos.toByteArray(), StandardCharsets.UTF_8));
                            it.put("pkg", info.optString("pkg", ""));
                            it.put("realPkg", info.optString("realPkg", ""));
                            it.put("tag", info.optString("tag", ""));
                            it.put("versionName", info.optString("versionName", ""));
                            break;
                        }
                    }
                }catch(Throwable ignored){}
                arr.put(it);
            }
            return obj().put("backups", arr).put("backupDir", dirPath).toString();
        }catch(Throwable t){
            return err("ERROR", String.valueOf(t));
        }
    }


    @JavascriptInterface
    public String restoreBackup(String pkg, String backupPath){
        try{
            if(!hasStorage()) return needStorage();
            String backupRoot = normPath(backupDir().getAbsolutePath());
            String zip = normPath(new File(backupPath).getAbsolutePath());
            if(!zip.startsWith(backupRoot + "/")) return err("BAD_PATH", "只能恢复备份目录里的文件");
            if(!Fs.exists(zip)) return err("NOT_FOUND", "备份文件不存在");
            String infoPkg = null;
            String infoRealPkg = null;
            try(InputStream raw = Fs.openIn(zip); ZipInputStream zin = new ZipInputStream(new BufferedInputStream(raw))){
                ZipEntry e;
                while((e = zin.getNextEntry()) != null){
                    if(e.getName().equals("backup-info.json")){
                        ByteArrayOutputStream bos = new ByteArrayOutputStream();
                        byte[] bbuf = new byte[4096];
                        int br, btotal = 0;
                        while((br = zin.read(bbuf)) > 0 && btotal < 64 * 1024){
                            int w = Math.min(br, 64 * 1024 - btotal);
                            bos.write(bbuf, 0, w);
                            btotal += w;
                        }
                        JSONObject bi = new JSONObject(new String(bos.toByteArray(), StandardCharsets.UTF_8));
                        infoPkg = bi.optString("pkg", "");
                        infoRealPkg = bi.optString("realPkg", "");
                        break;
                    }
                }
            }
            String curRealPkg = actualPackage(pkg);
            boolean same = infoPkg == null || infoPkg.isEmpty() || infoPkg.equals(pkg)
                || infoPkg.equals(curRealPkg)
                || (infoRealPkg != null && !infoRealPkg.isEmpty() && infoRealPkg.equals(curRealPkg));
            if(!same){
                return err("PKG_MISMATCH", "这个备份属于 " + infoPkg + "，当前实例是 " + curRealPkg + "，已拒绝恢复");
            }
            String filesRoot = filesDir(pkg).getAbsolutePath();
            Fs.mkdirs(filesRoot);
            String auto = backupInternal(pkg, "auto-before-restore");
            String savesRoot = savesDir(pkg).getAbsolutePath();
            String modsRoot = modsDir(pkg).getAbsolutePath();
            String disRoot = disabledModsDir(pkg).getAbsolutePath();
            Fs.mkdirs(savesRoot); Fs.mkdirs(modsRoot); Fs.mkdirs(disRoot);
            int restored = 0;
            try(InputStream raw = Fs.openIn(zip); ZipInputStream zin = new ZipInputStream(new BufferedInputStream(raw))){
                ZipEntry e;
                while((e = zin.getNextEntry()) != null){
                    String name = e.getName();
                    if(name.equals("backup-info.json") || e.isDirectory()) continue;
                    if(name.startsWith("/") || name.contains("..")) continue;
                    String targetRoot = filesRoot;
                    String rel = name;
                    if(name.startsWith("saves/")){ targetRoot = savesRoot; rel = name.substring(6); }
                    else if(name.startsWith("mods-disabled/")){ targetRoot = disRoot; rel = name.substring(14); }
                    else if(name.startsWith("mods/")){ targetRoot = modsRoot; rel = name.substring(5); }
                    if(rel.isEmpty()) continue;
                    String outPath = normPath(targetRoot + "/" + rel);
                    if(!outPath.startsWith(normPath(targetRoot) + "/")) continue;
                    try(OutputStream os = Fs.openOut(outPath)){
                        Fs.copy(zin, os);
                    }
                    restored++;
                }
            }
            return obj().put("restored", restored).put("autoBackup", auto).toString();
        }catch(Throwable t){
            return err("ERROR", String.valueOf(t));
        }
    }


    @JavascriptInterface
    public String deleteBackup(String backupPath){
        try{
            if(!hasStorage()) return needStorage();
            String backupRoot = normPath(backupDir().getAbsolutePath());
            String f = normPath(new File(backupPath).getAbsolutePath());
            if(!f.startsWith(backupRoot + "/")) return err("BAD_PATH", "非法路径");
            if(!Fs.exists(f)) return err("NOT_FOUND", "备份不存在");
            if(!Fs.delete(f)) return err("IO", "删除失败");
            return obj().toString();
        }catch(Throwable t){
            return err("ERROR", String.valueOf(t));
        }
    }


    // ---------- settings / graphics presets ----------
    // ---------- mod browser download (GitHub + mirrors + auto Chinese localization) ----------

    private static String jobErr(Throwable t){
        if(t == null) return "未知错误";
        String m = t.getMessage();
        return m == null || m.isEmpty() ? t.getClass().getSimpleName() : m;
    }

    private void pruneJobs(){
        try{
            synchronized(jobs){
                if(jobs.size() <= 40) return;
                Iterator<Map.Entry<String, ModBrowser.Job>> it = jobs.entrySet().iterator();
                while(it.hasNext() && jobs.size() > 20){
                    ModBrowser.Job j = it.next().getValue();
                    if(j != null && !"running".equals(j.state)) it.remove();
                }
            }
        }catch(Throwable ignored){}
    }

    @JavascriptInterface
    public String startBrowserModsLoad(final boolean force){
        try{
            final String id = "job-" + (++jobSeq) + "-" + System.currentTimeMillis();
            final ModBrowser.Job job = new ModBrowser.Job(id);
            jobs.put(id, job);
            pruneJobs();
            if(!force && modListCache != null){
                job.result = modListCache;
                job.message = "已使用缓存";
                job.progress = 100;
                job.state = "done";
                return obj().put("job", id).toString();
            }
            new Thread(new Runnable(){
                public void run(){
                    try{
                        ModBrowser.FetchResult fr = ModBrowser.fetchModsList();
                        if(fr == null || fr.text == null || fr.text.trim().isEmpty()){
                            throw new IOException("无法获取模组列表：GitHub 与镜像源均不可用");
                        }
                        modListCache = fr.text;
                        job.result = fr.text;
                        job.message = fr.mirror == null ? "已加载" : ("已加载 · " + fr.mirror);
                        job.progress = 100;
                        job.state = "done";
                    }catch(Throwable t){
                        job.error = jobErr(t);
                        job.state = "error";
                    }
                }
            }, "modbrowser-list").start();
            return obj().put("job", id).toString();
        }catch(Throwable t){
            return err("ERROR", String.valueOf(t));
        }
    }

    @JavascriptInterface
    public String getJob(String id){
        try{
            ModBrowser.Job job = jobs.get(id);
            if(job == null) return err("NOT_FOUND", "任务不存在");
            JSONObject o = obj();
            o.put("state", job.state);
            o.put("message", job.message == null ? "" : job.message);
            o.put("progress", job.progress);
            o.put("bytesDone", job.bytesDone);
            o.put("bytesTotal", job.bytesTotal);
            if("done".equals(job.state)) o.put("result", job.result == null ? "" : job.result);
            if(job.error != null && !job.error.isEmpty()) o.put("error", job.error);
            return o.toString();
        }catch(Throwable t){
            return err("ERROR", String.valueOf(t));
        }
    }

    // ---------- on-demand plain text translation (mod descriptions in launcher UI) ----------

    private static final String TR_PREFS = "mod_translate_cache";

    private String trCacheKey(String text){
        return "t_" + Integer.toHexString(text.hashCode()) + "_" + text.length();
    }

    private String trCacheGet(String text){
        try{
            if(text == null || text.isEmpty()) return "";
            String v = act.getSharedPreferences(TR_PREFS, Context.MODE_PRIVATE).getString(trCacheKey(text), "");
            return v == null ? "" : v;
        }catch(Throwable t){ return ""; }
    }

    private void trCachePut(String text, String translated){
        try{
            if(text == null || text.isEmpty() || translated == null || translated.isEmpty()) return;
            act.getSharedPreferences(TR_PREFS, Context.MODE_PRIVATE).edit().putString(trCacheKey(text), translated).apply();
        }catch(Throwable ignored){}
    }

    @JavascriptInterface
    public String getCachedTranslation(String text){
        try{
            if(text == null || text.trim().isEmpty()) return obj().put("text", "").toString();
            if(ModBrowser.containsCjk(text) || !text.matches("(?s).*[A-Za-z].*")) return obj().put("text", "").toString();
            return obj().put("text", trCacheGet(text)).toString();
        }catch(Throwable t){
            return err("ERROR", String.valueOf(t));
        }
    }

    @JavascriptInterface
    public String startTranslateText(final String text){
        try{
            if(text == null || text.trim().isEmpty()) return err("BAD_TEXT", "没有可翻译的文本");
            final String id = "job-" + (++jobSeq) + "-" + System.currentTimeMillis();
            final ModBrowser.Job job = new ModBrowser.Job(id);
            jobs.put(id, job);
            pruneJobs();
            new Thread(new Runnable(){
                public void run(){
                    try{
                        String cached = trCacheGet(text);
                        if(cached != null && !cached.isEmpty()){
                            JSONObject res = new JSONObject();
                            res.put("text", cached);
                            job.result = res.toString();
                            job.message = "翻译完成（缓存）";
                            job.progress = 100;
                            job.state = "done";
                            return;
                        }
                        job.message = "正在翻译简介...";
                        String translated = ModBrowser.translatePlainText(text, job);
                        if(translated == null || translated.trim().isEmpty() || translated.equals(text)){
                            job.error = "翻译接口暂时不可用";
                            job.state = "error";
                            return;
                        }
                        trCachePut(text, translated);
                        JSONObject res = new JSONObject();
                        res.put("text", translated);
                        job.result = res.toString();
                        job.message = "翻译完成";
                        job.progress = 100;
                        job.state = "done";
                    }catch(Throwable t){
                        job.error = jobErr(t);
                        job.state = "error";
                    }
                }
            }, "mod-translate-text").start();
            return obj().put("job", id).toString();
        }catch(Throwable t){
            return err("ERROR", String.valueOf(t));
        }
    }

    @JavascriptInterface
    public String startTranslateTexts(final String jsonArray){
        try{
            final JSONArray arr = new JSONArray(jsonArray == null ? "[]" : jsonArray);
            final List<String> srcs = new ArrayList<>();
            for(int i = 0; i < arr.length(); i++) srcs.add(arr.optString(i, ""));
            final String id = "job-" + (++jobSeq) + "-" + System.currentTimeMillis();
            final ModBrowser.Job job = new ModBrowser.Job(id);
            jobs.put(id, job);
            pruneJobs();
            new Thread(new Runnable(){
                public void run(){
                    try{
                        JSONArray out = new JSONArray();
                        List<String> todo = new ArrayList<>();
                        List<Integer> todoIdx = new ArrayList<>();
                        String[] results = new String[srcs.size()];
                        for(int i = 0; i < srcs.size(); i++){
                            String src = srcs.get(i);
                            String cached = trCacheGet(src);
                            if(cached != null && !cached.isEmpty()){
                                results[i] = cached;
                            }else if(src == null || src.trim().isEmpty() || ModBrowser.containsCjk(src) || !src.matches("(?s).*[A-Za-z].*")){
                                results[i] = src == null ? "" : src;
                            }else{
                                todo.add(src);
                                todoIdx.add(i);
                            }
                        }
                        if(!todo.isEmpty()){
                            job.message = "正在翻译模组名称...";
                            List<String> translated = ModBrowser.translateTextBatch(todo, job);
                            for(int k = 0; k < todo.size(); k++){
                                String src = todo.get(k);
                                String t = (translated != null && k < translated.size()) ? translated.get(k) : null;
                                int idx = todoIdx.get(k);
                                if(t != null && !t.trim().isEmpty() && !t.equals(src)){
                                    trCachePut(src, t);
                                    results[idx] = t;
                                }else{
                                    results[idx] = src;
                                }
                            }
                        }
                        for(int i = 0; i < results.length; i++) out.put(results[i] == null ? "" : results[i]);
                        job.result = out.toString();
                        job.message = "翻译完成";
                        job.progress = 100;
                        job.state = "done";
                    }catch(Throwable t){
                        job.error = jobErr(t);
                        job.state = "error";
                    }
                }
            }, "mod-translate-batch").start();
            return obj().put("job", id).toString();
        }catch(Throwable t){
            return err("ERROR", String.valueOf(t));
        }
    }

    // ---------- launcher built-in music player (same kf directory / MusicManager) ----------

    @JavascriptInterface
    public String musicKfPath(){
        try{ return MusicManager.get().getKfPath(act); }catch(Throwable t){ return ""; }
    }

    @JavascriptInterface
    public String musicList(){
        try{ return MusicManager.get().listTracks(act).toString(); }catch(Throwable t){ return "[]"; }
    }

    @JavascriptInterface
    public String musicState(){
        try{ return MusicManager.get().state().toString(); }catch(Throwable t){ return "{\"ok\":false}"; }
    }

    @JavascriptInterface
    public String musicSetPlaylist(String json){
        try{ MusicManager.get().setPlaylist(new JSONArray(json == null ? "[]" : json)); return obj().toString(); }catch(Throwable t){ return err("ERROR", String.valueOf(t)); }
    }

    @JavascriptInterface
    public String musicPlay(String path){
        try{ String e = MusicManager.get().play(path); return e == null || e.isEmpty() ? obj().toString() : err("PLAY", e); }catch(Throwable t){ return err("ERROR", String.valueOf(t)); }
    }

    @JavascriptInterface
    public String musicToggle(){
        try{ MusicManager.get().toggle(); return obj().toString(); }catch(Throwable t){ return err("ERROR", String.valueOf(t)); }
    }

    @JavascriptInterface
    public String musicNext(){
        try{ MusicManager.get().next(); return obj().toString(); }catch(Throwable t){ return err("ERROR", String.valueOf(t)); }
    }

    @JavascriptInterface
    public String musicPrev(){
        try{ MusicManager.get().prev(); return obj().toString(); }catch(Throwable t){ return err("ERROR", String.valueOf(t)); }
    }

    @JavascriptInterface
    public String musicSeek(int ms){
        try{ MusicManager.get().seek(ms); return obj().toString(); }catch(Throwable t){ return err("ERROR", String.valueOf(t)); }
    }

    @JavascriptInterface
    public String musicVolume(float v){
        try{ MusicManager.get().setVolume(v); return obj().toString(); }catch(Throwable t){ return err("ERROR", String.valueOf(t)); }
    }

    @JavascriptInterface
    public String musicShuffle(boolean on){
        try{ MusicManager.get().setShuffle(on); return obj().toString(); }catch(Throwable t){ return err("ERROR", String.valueOf(t)); }
    }

    @JavascriptInterface
    public String musicRepeat(int mode){
        try{ MusicManager.get().setRepeat(mode); return obj().toString(); }catch(Throwable t){ return err("ERROR", String.valueOf(t)); }
    }

    @JavascriptInterface
    public String musicPickFiles(){
        try{
            act.runOnUiThread(() -> {
                try{
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("*/*");
                    i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"audio/*", "audio/mpeg", "audio/flac", "audio/wav", "audio/ogg", "audio/mp4", "audio/aac"});
                    i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    try{
                        if(Build.VERSION.SDK_INT >= 26){
                            Uri kfUri = android.provider.DocumentsContract.buildDocumentUri(
                                "com.android.externalstorage.documents",
                                "primary:Android/data/com.dsh.mindustrylauncher/files/kf");
                            i.putExtra("android.provider.extra.INITIAL_URI", kfUri);
                        }
                    }catch(Throwable ignored){}
                    act.startActivityForResult(i, 4505);
                }catch(Throwable t){
                    toast("无法打开文件选择器");
                }
            });
            return obj().toString();
        }catch(Throwable t){ return err("ERROR", String.valueOf(t)); }
    }

    @JavascriptInterface
    public void musicOpenFull(){
        try{
            act.runOnUiThread(() -> {
                try{ act.startActivity(new Intent(act, MusicActivity.class)); }catch(Throwable ignored){}
            });
        }catch(Throwable ignored){}
    }

    /** 向实例模组槽位安装/移除启动器内置性能优化模组（全版本通用 JS 模组）。 */
    private void applyBuiltinOptimizer(String pkg){
        try{
            boolean enabled = prefs().getBoolean("builtin_opt", true);
            File mods = modsDir(pkg);
            File disabled = disabledModsDir(pkg);
            File dst = new File(mods, "pfoptimizer.zip");
            File dis = new File(disabled, "pfoptimizer.zip");
            boolean changed = false;
            // 内置音乐播放器模组始终安装并启用（主菜单/暂停菜单“音乐”按钮，游戏内原生弹窗）
            try{
                mods.mkdirs();
                File musicDst = new File(mods, "pfmusic.zip");
                File musicDis = new File(disabled, "pfmusic.zip");
                if(writeBuiltinAssetZip("builtin/pfmusic.zip", musicDst, builtinMinVersion(pkg))){
                    changed = true;
                }
                if(musicDis.exists()){ try{ musicDis.delete(); changed = true; }catch(Throwable ignored){} }
                if(writeModEnabledTrue(pkg, "pfmusic")) changed = true;
            }catch(Throwable ignored){}
            if(enabled){
                mods.mkdirs();
                if(writeBuiltinAssetZip("builtin/pfoptimizer.zip", dst, builtinMinVersion(pkg))){
                    changed = true;
                }
                if(dis.exists()){ try{ dis.delete(); changed = true; }catch(Throwable ignored){} }
                if(writeModEnabledTrue(pkg, "pfoptimizer")) changed = true;
            }else{
                if(dst.exists()){ try{ dst.delete(); changed = true; }catch(Throwable ignored){} }
                if(dis.exists()){ try{ dis.delete(); changed = true; }catch(Throwable ignored){} }
            }
            if(changed) markCarrierDirty(pkg);
        }catch(Throwable ignored){}
    }

    private boolean writeModEnabledTrue(String pkg, String modName){
        if(modName == null || modName.trim().isEmpty()) return false;
        try{
            File dataDir = filesDir(pkg);
            File sp = new File(dataDir, "settings.bin");
            LinkedHashMap<String, SettingsBin.Val> map;
            if(Fs.exists(sp.getAbsolutePath())){
                try(InputStream in = Fs.openIn(sp.getAbsolutePath())){ map = SettingsBin.read(in); }
            }else{
                map = new LinkedHashMap<>();
            }
            String key = "mod-" + modName.toLowerCase(Locale.ROOT).replace(" ", "-") + "-enabled";
            SettingsBin.Val cur = map.get(key);
            if(cur != null && cur.value instanceof Boolean && (Boolean)cur.value) return false;
            map.put(key, new SettingsBin.Val(SettingsBin.TYPE_BOOL, Boolean.TRUE));
            try(OutputStream out = Fs.openOut(sp.getAbsolutePath())){ SettingsBin.write(out, map); }
            return true;
        }catch(Throwable ignored){ return false; }
    }

    /** 内置模组最低游戏版本自动适配：135.x 写 135，146 起写 136（146 的 isOutdated 阈值）。 */
    private String builtinMinVersion(String pkg){
        try{
            int[] gv = gameVersion(pkg);
            if(gv != null && gv.length > 0 && gv[0] <= 135) return "135";
        }catch(Throwable ignored){}
        return "136";
    }

    private byte[] buildBuiltinModBytes(String assetPath, String minVer) throws Exception{
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try(InputStream in = act.getAssets().open(assetPath); ZipInputStream zin = new ZipInputStream(in); ZipOutputStream zout = new ZipOutputStream(bos)){
            ZipEntry e;
            while((e = zin.getNextEntry()) != null){
                String name = e.getName();
                if(e.isDirectory()){
                    zout.putNextEntry(new ZipEntry(name));
                    zout.closeEntry();
                    continue;
                }
                ByteArrayOutputStream b = new ByteArrayOutputStream();
                Fs.copy(zin, b);
                byte[] data = b.toByteArray();
                if("mod.json".equals(name)){
                    JSONObject o = new JSONObject(new String(data, StandardCharsets.UTF_8));
                    o.put("minGameVersion", minVer);
                    if(!o.has("legacyCompatible")) o.put("legacyCompatible", true);
                    data = o.toString().getBytes(StandardCharsets.UTF_8);
                }
                ZipEntry ne = new ZipEntry(name);
                if(e.getTime() >= 0) ne.setTime(e.getTime());
                zout.putNextEntry(ne);
                zout.write(data);
                zout.closeEntry();
            }
        }
        return bos.toByteArray();
    }

    private boolean writeBuiltinAssetZip(String assetPath, File dst, String minVer){
        try{
            byte[] data = buildBuiltinModBytes(assetPath, minVer);
            if(dst.isFile()){
                byte[] old = null;
                try(InputStream in = new FileInputStream(dst); ByteArrayOutputStream b = new ByteArrayOutputStream()){
                    Fs.copy(in, b);
                    old = b.toByteArray();
                }
                if(old != null && Arrays.equals(old, data)) return false;
            }
            try(OutputStream out = Fs.openOut(dst.getAbsolutePath())){ out.write(data); }
            return true;
        }catch(Throwable t){
            return false;
        }
    }

    private boolean sameAsset(String assetPath, File dst){
        if(dst == null || !dst.isFile()) return false;
        try(InputStream a = act.getAssets().open(assetPath); InputStream b = new FileInputStream(dst)){
            byte[] ba = new byte[8192];
            byte[] bb = new byte[8192];
            while(true){
                int ra = a.read(ba);
                int rb = b.read(bb);
                if(ra != rb) return false;
                if(ra <= 0) return true;
                for(int i = 0; i < ra; i++){ if(ba[i] != bb[i]) return false; }
            }
        }catch(Throwable t){ return false; }
    }

    @JavascriptInterface
    public String startModDownload(final String pkg, final String repo, final boolean hasJava, final boolean translate){
        try{
            if(!hasStorage()) return needStorage();
            if(pkg == null || pkg.trim().isEmpty()) return err("BAD_PKG", "没有选中实例");
            if(repo == null || !repo.matches("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")) return err("BAD_REPO", "模组仓库地址无效");
            final String id = "job-" + (++jobSeq) + "-" + System.currentTimeMillis();
            final ModBrowser.Job job = new ModBrowser.Job(id);
            jobs.put(id, job);
            pruneJobs();
            new Thread(new Runnable(){
                public void run(){
                    File tmp = null;
                    try{
                        File cache = act.getCacheDir();
                        cache.mkdirs();
                        tmp = new File(cache, "modbrowser_" + id + (hasJava ? ".jar" : ".zip"));
                        job.message = "准备下载...";
                        job.bytesDone = 0;
                        job.bytesTotal = -1;
                        job.progress = -1;
                        String mirror = ModBrowser.downloadModFile(repo, hasJava, tmp, job);
                        job.bytesDone = tmp.length();
                        job.bytesTotal = tmp.length();
                        ModBrowser.TranslateResult tr = null;
                        if(translate){
                            job.message = "正在检测并汉化...";
                            job.progress = -1;
                            try{
                                tr = ModBrowser.translateModZip(tmp, job);
                            }catch(Throwable tt){
                                tr = new ModBrowser.TranslateResult();
                                tr.warnings.add("汉化失败: " + jobErr(tt));
                            }
                        }
                        job.message = "正在安装模组...";
                        job.progress = -1;
                        File dataDir = filesDir(pkg);
                        File modsDir = modsDir(pkg);
                        modsDir.mkdirs();
                        String tail = repo;
                        int slash = tail.lastIndexOf('/');
                        if(slash >= 0) tail = tail.substring(slash + 1);
                        tail = tail.replaceAll("[^A-Za-z0-9._-]", "_");
                        if(tail.isEmpty()) tail = "mod";
                        String fileName = tail + (hasJava ? ".jar" : ".zip");
                        File dest = new File(modsDir, fileName);
                        File disabled = new File(disabledModsDir(pkg), fileName);
                        try{ if(disabled.exists()) disabled.delete(); }catch(Throwable ignored){}
                        if(dest.exists() && !dest.delete()) throw new IOException("无法覆盖已有模组文件: " + fileName);
                        try(InputStream in = new FileInputStream(tmp); OutputStream out = new FileOutputStream(dest)){
                            Fs.copy(in, out);
                        }
                        tmp.delete();
                        tmp = null;

                        String modName = "";
                        try{
                            JSONObject meta = readModMeta(dest.getAbsolutePath(), dest.getName(), dest.length(), dest.lastModified(), gameVersion(pkg));
                            modName = meta.optString("name", "");
                        }catch(Throwable ignored){}
                        if(modName != null && !modName.isEmpty()){
                            writeModEnabledTrue(pkg, modName);
                        }
                        markCarrierDirty(pkg);

                        JSONObject res = new JSONObject();
                        res.put("fileName", dest.getName());
                        res.put("size", dest.length());
                        res.put("modName", modName == null ? "" : modName);
                        res.put("mirror", mirror == null ? "" : mirror);
                        res.put("translated", translate);
                        if(tr != null){
                            res.put("translate", tr.summary());
                            res.put("bundleHadChinese", tr.bundleHadChinese);
                            res.put("translatedBundle", tr.translatedBundleCount);
                            res.put("translatedMeta", tr.translatedMetaCount);
                            JSONArray wa = new JSONArray();
                            for(String w : tr.warnings) wa.put(w);
                            res.put("warnings", wa);
                        }
                        job.result = res.toString();
                        job.message = "已安装：" + dest.getName() + (tr != null ? "（" + tr.summary() + "）" : "");
                        job.progress = 100;
                        job.state = "done";
                    }catch(Throwable t){
                        job.error = jobErr(t);
                        job.state = "error";
                    }finally{
                        try{ if(tmp != null && tmp.exists()) tmp.delete(); }catch(Throwable ignored){}
                    }
                }
            }, "modbrowser-download").start();
            return obj().put("job", id).toString();
        }catch(Throwable t){
            return err("ERROR", String.valueOf(t));
        }
    }



    private final LinkedHashMap<String, Object> defaultSettings = new LinkedHashMap<>();
    {
        defaultSettings.put("fpscap", 240);
        defaultSettings.put("uiscale", 100);
        defaultSettings.put("screenshake", 4);
        defaultSettings.put("chatopacity", 100);
        defaultSettings.put("lasersopacity", 100);
        defaultSettings.put("bridgeopacity", 100);
        defaultSettings.put("landscape", false);
        defaultSettings.put("bloom", true);
        defaultSettings.put("effects", true);
        defaultSettings.put("atmosphere", false);
        defaultSettings.put("animatedwater", true);
        defaultSettings.put("animatedshields", false);
        defaultSettings.put("showweather", true);
        defaultSettings.put("linear", false);
        defaultSettings.put("pixelate", false);
        defaultSettings.put("destroyedblocks", true);
        defaultSettings.put("blockstatus", false);
        defaultSettings.put("minimap", false);
        defaultSettings.put("smoothcamera", true);
        defaultSettings.put("playerindicators", true);
        defaultSettings.put("indicators", true);
        defaultSettings.put("fps", false);
        defaultSettings.put("playerchat", true);
        defaultSettings.put("position", false);
        defaultSettings.put("coreitems", true);
        defaultSettings.put("skipcoreanimation", false);
        defaultSettings.put("nh_effectdetail", true);
        defaultSettings.put("alwaysshowgravitytrapfields", false);
        defaultSettings.put("nh_alwaysshowgravitytrapfields", false);
    }

    private JSONObject settingsJson(String pkg, LinkedHashMap<String, SettingsBin.Val> map){
        JSONObject vals = new JSONObject();
        // 先放入设置文件里实际存在的所有布尔/数值项（包括游戏或模组新增的自定义键）
        for(Map.Entry<String, SettingsBin.Val> e : map.entrySet()){
            Object v = e.getValue().value;
            if(v instanceof Boolean || v instanceof Integer || v instanceof Long || v instanceof Float || v instanceof Double){
                try{ vals.put(e.getKey(), v); }catch(Throwable ignored){}
            }
        }
        // 再补上游戏/启动器已知但文件里尚未写入的默认项
        for(String k : defaultSettings.keySet()){
            if(vals.has(k)) continue;
            Object v = defaultSettings.get(k);
            try{ vals.put(k, v); }catch(Throwable ignored){}
        }
        JSONObject o = new JSONObject();
        try{
            o.put("ok", true);
            o.put("values", vals);
            JSONObject defs = new JSONObject();
            for(Map.Entry<String, Object> e : defaultSettings.entrySet()) defs.put(e.getKey(), e.getValue());
            o.put("defaults", defs);
            o.put("settingsFile", new File(filesDir(pkg), "settings.bin").getAbsolutePath());
            o.put("exists", Fs.exists(new File(filesDir(pkg), "settings.bin").getAbsolutePath()));
        }catch(Throwable ignored){}
        return o;
    }

    @JavascriptInterface
    public String getSettings(String pkg){
        try{
            if(!hasStorage()) return needStorage();
            File f = new File(filesDir(pkg), "settings.bin");
            String path = f.getAbsolutePath();
            if(!Fs.exists(filesDir(pkg).getAbsolutePath()) && !Fs.safReady()) return needDataAccess();
            LinkedHashMap<String, SettingsBin.Val> map;
            if(Fs.exists(path)){
                try(InputStream in = Fs.openIn(path)){
                    map = SettingsBin.read(in);
                }catch(Throwable t){
                    return err("PARSE", "设置文件解析失败: " + t.getMessage());
                }
            }else{
                map = new LinkedHashMap<>();
            }
            return settingsJson(pkg, map).toString();
        }catch(Throwable t){
            return err("ERROR", String.valueOf(t));
        }
    }


        private String writeSettings(String pkg, Map<String, Object> changes){
        File files = filesDir(pkg);
        String filesPath = files.getAbsolutePath();
        if(!Fs.exists(filesPath)) return Fs.safReady() ? err("NO_DATA", "数据目录不存在，请先启动一次游戏") : needDataAccess();
        File f = new File(files, "settings.bin");
        String path = f.getAbsolutePath();
        LinkedHashMap<String, SettingsBin.Val> map;
        try{
            if(Fs.exists(path)){
                try(InputStream in = Fs.openIn(path)){
                    map = SettingsBin.read(in);
                }
            }else{
                map = new LinkedHashMap<>();
            }
        }catch(Throwable t){
            return err("PARSE", "设置文件解析失败，未修改: " + t.getMessage());
        }
        for(Map.Entry<String, Object> e : changes.entrySet()){
            String k = e.getKey();
            Object v = e.getValue();
            if(v == null) continue;
            SettingsBin.Val old = map.get(k);
            SettingsBin.Val nv = old == null ? SettingsBin.fromObject(v) : new SettingsBin.Val(old.type, SettingsBin.coerce(old, v));
            if(nv == null) continue;
            map.put(k, nv);
        }
        try{
            if(Fs.exists(path)){
                String bakPath = filesPath + "/settings.bin.launcher.bak";
                if(!Fs.exists(bakPath)){
                    try(InputStream in = Fs.openIn(path); OutputStream out = Fs.openOut(bakPath)){
                        Fs.copy(in, out);
                    }
                }
            }
            try(OutputStream out = Fs.openOut(path)){
                SettingsBin.write(out, map);
            }
        }catch(Throwable t){
            return err("IO", "写入设置文件失败: " + t.getMessage());
        }
        markCarrierDirty(pkg);
        return settingsJson(pkg, map).toString();
    }


    @JavascriptInterface
    public String applyPreset(String pkg, String preset){
        try{
            if(!hasStorage()) return needStorage();
            Map<String, Object> m = new LinkedHashMap<>();
            if("smooth".equals(preset)){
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
                m.put("carrier_fast", true);
            }else if("balanced".equals(preset)){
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
                m.put("carrier_fast", false);
            }else if("default".equals(preset)){
                for(Map.Entry<String, Object> e : defaultSettings.entrySet()){
                    if(!e.getKey().equals("uiscale")) m.put(e.getKey(), e.getValue());
                }
                m.put("carrier_fast", false);
            }else{
                return err("BAD_PRESET", "未知预设: " + preset);
            }
            return writeSettings(pkg, m);
        }catch(Throwable t){
            return err("ERROR", String.valueOf(t));
        }
    }

    @JavascriptInterface
    public String setSettings(String pkg, String json){
        try{
            if(!hasStorage()) return needStorage();
            JSONObject o = new JSONObject(json == null ? "{}" : json);
            Map<String, Object> m = new LinkedHashMap<>();
            Iterator<String> it = o.keys();
            while(it.hasNext()){
                String k = it.next();
                Object v = o.get(k);
                if(v == null || v == JSONObject.NULL) continue;
                m.put(k, v);
            }
            return writeSettings(pkg, m);
        }catch(Throwable t){
            return err("ERROR", String.valueOf(t));
        }
    }

    // ---------- diagnostics ----------

    @JavascriptInterface
    public String dataUsage(String pkg){
        try{
            if(!hasStorage()) return needStorage();
            String filesPath = filesDir(pkg).getAbsolutePath();
            long total = Fs.dirSize(filesPath);
            JSONObject parts = new JSONObject();
            String sd = savesDir(pkg).getAbsolutePath(), md = modsDir(pkg).getAbsolutePath(), dd = disabledModsDir(pkg).getAbsolutePath();
            parts.put("saves", Fs.dirSize(sd));
            parts.put("mods", Fs.dirSize(md));
            parts.put("mods-disabled", Fs.dirSize(dd));
            String[] names = {"maps", "schematics", "crashes", "cache"};
            for(String n : names) parts.put(n, Fs.dirSize(filesPath + "/" + n));
            String fr = normPath(filesPath);
            for(String extra : new String[]{sd, md, dd}){
                String er = normPath(extra);
                if(!er.startsWith(fr + "/") && !er.equals(fr)) total += Fs.dirSize(extra);
            }
            JSONObject o = obj();
            o.put("total", total);
            o.put("parts", parts);
            o.put("exists", Fs.exists(filesPath));
            return o.toString();
        }catch(Throwable t){
            return err("ERROR", String.valueOf(t));
        }
    }


    @JavascriptInterface
    public String cleanCache(String pkg){
        try{
            if(!hasStorage()) return needStorage();
            String cachePath = filesDir(pkg).getAbsolutePath() + "/cache";
            long freed = Fs.dirSize(cachePath);
            Fs.delete(cachePath);
            markCarrierDirty(pkg);
            return obj().put("freed", freed).toString();
        }catch(Throwable t){
            return err("ERROR", String.valueOf(t));
        }
    }


    private void deleteTree(File f){
        if(f == null || !f.exists()) return;
        if(f.isDirectory()){
            File[] list = f.listFiles();
            if(list != null){ for(File c : list) deleteTree(c); }
        }
        f.delete();
    }

    @JavascriptInterface
    public String getCrashLogs(String pkg){
        try{
            if(!hasStorage()) return needStorage();
            String dirPath = filesDir(pkg).getAbsolutePath() + "/crashes";
            JSONArray arr = new JSONArray();
            List<Fs.Entry> list;
            try{ list = Fs.list(dirPath); }catch(Throwable t){ list = new ArrayList<>(); }
            list.sort((a, b) -> Long.compare(b.mtime, a.mtime));
            int n = 0;
            for(Fs.Entry en : list){
                if(en.dir || n++ >= 8) continue;
                String path = dirPath + "/" + en.name;
                String text = "";
                try{ text = Fs.readText(path, 120 * 1024); }catch(Throwable ignored){}
                arr.put(new JSONObject().put("name", en.name).put("size", en.size).put("mtime", en.mtime).put("text", text));
            }
            String activeCarrier = prefs().getString("activeCarrierPkg", "");
            boolean isCarrierLogInstance = instanceApk(pkg) != null
                || prefs().getBoolean("carrier::" + pkg, false);
            boolean isActiveCarrier = activeCarrier == null || activeCarrier.isEmpty() || activeCarrier.equals(pkg);
            if(isCarrierLogInstance && isActiveCarrier){
                File ce = new File(hostFiles(), "carrier_error.txt");
                if(ce.isFile()){
                    String text = "";
                    try{ text = Fs.readText(ce.getAbsolutePath(), 120 * 1024); }catch(Throwable ignored){}
                    arr.put(new JSONObject().put("name", "载体错误日志").put("size", ce.length()).put("mtime", ce.lastModified()).put("text", text));
                }
                File pf = new File(hostFiles(), "carrier_perf.log");
                if(pf.isFile()){
                    String text = "";
                    try{ text = Fs.readText(pf.getAbsolutePath(), 120 * 1024); }catch(Throwable ignored){}
                    arr.put(new JSONObject().put("name", "载体性能探针日志").put("size", pf.length()).put("mtime", pf.lastModified()).put("text", text));
                }
            }
            return obj().put("logs", arr).put("crashesDir", dirPath).toString();
        }catch(Throwable t){
            return err("ERROR", String.valueOf(t));
        }
    }


    @JavascriptInterface
    public String deviceStats(){
        try{
            JSONObject o = obj();
            ActivityManager am = (ActivityManager)act.getSystemService(Context.ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            if(am != null) am.getMemoryInfo(mi);
            o.put("memTotal", mi.totalMem);
            o.put("memAvail", mi.availMem);
            o.put("lowMemory", mi.lowMemory);
            DisplayMetrics dm = act.getResources().getDisplayMetrics();
            o.put("width", dm.widthPixels);
            o.put("height", dm.heightPixels);
            o.put("density", dm.density);
            try{
                StatFs sf = new StatFs(Environment.getExternalStorageDirectory().getAbsolutePath());
                o.put("storageTotal", Build.VERSION.SDK_INT >= 18 ? sf.getTotalBytes() : 0);
                o.put("storageFree", Build.VERSION.SDK_INT >= 18 ? sf.getAvailableBytes() : 0);
            }catch(Throwable ignored){}
            return o.toString();
        }catch(Throwable t){
            return err("ERROR", String.valueOf(t));
        }
    }

    @JavascriptInterface
    public String generateReport(String pkg){
        try{
            if(!hasStorage()) return needStorage();
            StringBuilder sb = new StringBuilder();
            sb.append("Mindustry 启动器诊断报告\n");
            sb.append("生成时间: ").append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date())).append("\n");
            sb.append("设备: ").append(Build.MANUFACTURER).append(" ").append(Build.MODEL).append("\n");
            sb.append("系统: Android ").append(Build.VERSION.RELEASE).append(" (SDK ").append(Build.VERSION.SDK_INT).append(")\n");
            SharedPreferences rsp = prefs();
            sb.append("优化: glCache=").append(rsp.getBoolean("gl_cache", true))
              .append(" batchOpt=").append(rsp.getBoolean("batch_opt", true))
              .append(" landscape=").append(rsp.getBoolean("landscape", false)).append("\n\n");
            sb.append("== 已导入实例 ==\n");
            JSONObject inst = new JSONObject(listApkInstances());
            JSONArray ia = inst.optJSONArray("instances");
            if(ia != null){
                for(int i = 0; i < ia.length(); i++){
                    JSONObject it = ia.getJSONObject(i);
                    sb.append(it.optString("id")).append(" | ").append(it.optString("label")).append(" | ")
                      .append(it.optString("pkg")).append(" | ").append(it.optString("versionName"))
                      .append(" | 构建=").append(it.optString("gameVersion"))
                      .append(" | 文件=").append(it.optString("fileName")).append("\n");
                }
            }
            if(pkg != null && !pkg.isEmpty()){
                sb.append("\n== 当前实例 ").append(pkg).append(" ==\n");
                sb.append("真实包名: ").append(actualPackage(pkg)).append("\n");
                sb.append("版本: ").append(gameVersionName(pkg)).append("\n");
                sb.append("数据目录: ").append(filesDir(pkg).getAbsolutePath()).append("\n");
                JSONObject usage = new JSONObject(dataUsage(pkg));
                sb.append("数据占用: ").append(usage.optLong("total")).append(" 字节\n");
                JSONObject mods = new JSONObject(listMods(pkg));
                JSONArray ma = mods.optJSONArray("mods");
                sb.append("\n-- 模组 (").append(ma == null ? 0 : ma.length()).append(") --\n");
                if(ma != null){
                    for(int i = 0; i < ma.length(); i++){
                        JSONObject m = ma.getJSONObject(i);
                        sb.append(m.optBoolean("enabled") ? "[启用] " : "[禁用] ").append(m.optString("fileName"))
                          .append(" | ").append(m.optString("displayName")).append(" | v").append(m.optString("version"))
                          .append(" | minGameVersion=").append(m.optString("minGameVersion"))
                          .append(" | 兼容=").append(m.isNull("compatible") ? "未知" : String.valueOf(m.optBoolean("compatible"))).append("\n");
                    }
                }
                JSONObject st = new JSONObject(getSettings(pkg));
                sb.append("\n-- 画质/性能设置 --\n");
                JSONObject vals = st.optJSONObject("values");
                if(vals != null){
                    Iterator<String> keys = vals.keys();
                    while(keys.hasNext()){
                        String k = keys.next();
                        sb.append(k).append("=").append(vals.opt(k)).append("\n");
                    }
                }
                sb.append("\n-- 崩溃日志 --\n");
                JSONObject logs = new JSONObject(getCrashLogs(pkg));
                JSONArray la = logs.optJSONArray("logs");
                sb.append("数量: ").append(la == null ? 0 : la.length()).append("\n");
                File ce = new File(hostFiles(), "carrier_error.txt");
                if(ce.isFile()){
                    sb.append("\n-- 载体错误日志 --\n");
                    try{ sb.append(readText(ce, 64 * 1024)); }catch(Throwable ignored){}
                    sb.append("\n");
                }
                File pf = new File(hostFiles(), "carrier_perf.log");
                if(pf.isFile()){
                    sb.append("\n-- 载体性能探针日志 --\n");
                    try{ sb.append(readText(pf, 64 * 1024)); }catch(Throwable ignored){}
                    sb.append("\n");
                }
            }
            File dir = new File(baseDir, "启动器/报告");
            if(!dir.exists()) dir.mkdirs();
            String ts = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
            File out = new File(dir, "report-" + ts + ".txt");
            try(Writer w = new OutputStreamWriter(new FileOutputStream(out), StandardCharsets.UTF_8)){
                w.write(sb.toString());
            }
            return obj().put("path", out.getAbsolutePath()).put("text", sb.toString()).toString();
        }catch(Throwable t){
            return err("ERROR", String.valueOf(t));
        }
    }

    @JavascriptInterface
    public void copyText(final String text){
        act.runOnUiThread(() -> {
            try{
                ClipboardManager cm = (ClipboardManager)act.getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("mindustry-launcher", text));
                toast("已复制到剪贴板");
            }catch(Throwable t){
                toast("复制失败: " + t.getMessage());
            }
        });
    }

    @JavascriptInterface
    public void openUrl(final String url){
        act.runOnUiThread(() -> {
            try{
                Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                act.startActivity(i);
            }catch(Throwable t){
                toast("无法打开链接: " + t.getMessage());
            }
        });
    }

    @JavascriptInterface
    public void toastMsg(final String msg){
        toast(msg);
    }
}
