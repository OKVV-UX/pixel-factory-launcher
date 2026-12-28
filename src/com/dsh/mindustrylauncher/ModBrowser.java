package com.dsh.mindustrylauncher;

import org.json.*;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;

/**
 * Launcher mod browser helper:
 * - fetch Anuken/MindustryMods mods.json (with GitHub mirrors)
 * - download mods from GitHub (branch zip / release jar) with mirror fallback
 * - auto Chinese localization (bundles + mod description) during download
 */
public class ModBrowser{
    public static final String UA = "Mozilla/5.0 (Linux; Android) MindustryLauncher/10.12";

    public static class Job{
        public final String id;
        public volatile String state = "running";
        public volatile String message = "";
        public volatile int progress = -1;
        public volatile long bytesDone = -1;
        public volatile long bytesTotal = -1;
        public volatile String result = "";
        public volatile String error = "";
        public Job(String id){ this.id = id; }
    }

    public static class FetchResult{
        public String text;
        public String mirror;
    }

    public static class TranslateResult{
        public boolean foundBundleDir = false;
        public boolean bundleHadChinese = false;
        public int translatedBundleCount = 0;
        public int translatedMetaCount = 0;
        public final List<String> warnings = new ArrayList<>();

        public String summary(){
            List<String> parts = new ArrayList<>();
            if(bundleHadChinese){
                parts.add("检测到已有中文语言包，未改动");
            }else if(translatedBundleCount > 0){
                parts.add("已生成中文语言包（翻译 " + translatedBundleCount + " 条）");
            }else if(foundBundleDir){
                parts.add("语言包未翻译（接口不可用或无需翻译）");
            }
            if(translatedMetaCount > 0){
                parts.add("已翻译简介为中文");
            }
            if(!warnings.isEmpty()){
                parts.add("部分失败: " + warnings.size());
            }
            if(parts.isEmpty()) parts.add("无需汉化");
            return join(parts, "，");
        }
    }

    // ---------------- HTTP helpers ----------------

    private static HttpURLConnection openConn(String url, int connectMs, int readMs) throws IOException{
        HttpURLConnection c = (HttpURLConnection)new URL(url).openConnection();
        c.setInstanceFollowRedirects(true);
        c.setConnectTimeout(connectMs);
        c.setReadTimeout(readMs);
        c.setRequestProperty("User-Agent", UA);
        c.setRequestProperty("Accept-Encoding", "identity");
        return c;
    }

    public static String httpGetText(String url, int connectMs, int readMs, int maxBytes) throws IOException{
        HttpURLConnection c = openConn(url, connectMs, readMs);
        try{
            int code = c.getResponseCode();
            if(code < 200 || code >= 300) throw new IOException("HTTP " + code);
            try(InputStream in = c.getInputStream()){
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int r, total = 0;
                while((r = in.read(buf)) > 0){
                    total += r;
                    if(total > maxBytes) throw new IOException("响应过大");
                    bos.write(buf, 0, r);
                }
                return new String(bos.toByteArray(), StandardCharsets.UTF_8);
            }
        }finally{
            try{ c.disconnect(); }catch(Throwable ignored){}
        }
    }

    public static String mirrorName(String url){
        try{
            if(url.startsWith("https://ghproxy.net/")) return "ghproxy.net 镜像";
            if(url.startsWith("https://gh-proxy.com/")) return "gh-proxy.com 镜像";
            if(url.startsWith("https://ghfast.top/")) return "ghfast.top 镜像";
            if(url.startsWith("https://hub.gitmirror.com/")) return "gitmirror 镜像";
            if(url.startsWith("https://cdn.jsdelivr.net/")) return "jsDelivr 镜像";
            if(url.startsWith("https://fastly.jsdelivr.net/")) return "jsDelivr 镜像";
            if(url.startsWith("https://gcore.jsdelivr.net/")) return "jsDelivr 镜像";
            if(url.contains("github.com") || url.contains("githubusercontent.com")) return "GitHub 直连";
            return "网络";
        }catch(Throwable t){ return "网络"; }
    }

    private static List<String> githubCandidates(String url){
        List<String> out = new ArrayList<>();
        String rawPrefix = "https://raw.githubusercontent.com/";
        String ghPrefix = "https://github.com/";
        String apiPrefix = "https://api.github.com/";
        if(url.startsWith(rawPrefix)){
            String rest = url.substring(rawPrefix.length());
            out.add("https://ghproxy.net/https://raw.githubusercontent.com/" + rest);
            out.add("https://gh-proxy.com/https://raw.githubusercontent.com/" + rest);
            out.add(url);
            out.add("https://cdn.jsdelivr.net/gh/" + rest.replaceFirst("/master/", "@master/"));
        }else if(url.startsWith(ghPrefix)){
            String rest = url.substring(ghPrefix.length());
            out.add("https://ghproxy.net/https://github.com/" + rest);
            out.add("https://gh-proxy.com/https://github.com/" + rest);
            out.add(url);
        }else if(url.startsWith(apiPrefix)){
            String rest = url.substring(apiPrefix.length());
            out.add("https://gh-proxy.com/https://api.github.com/" + rest);
            out.add("https://ghproxy.net/https://api.github.com/" + rest);
            out.add(url);
            out.add("https://ghfast.top/https://api.github.com/" + rest);
        }else{
            out.add(url);
        }
        return out;
    }

    public static FetchResult fetchModsList(){
        String raw = "https://raw.githubusercontent.com/Anuken/MindustryMods/master/mods.json";
        List<String> urls = new ArrayList<>();
        urls.add("https://ghproxy.net/https://raw.githubusercontent.com/Anuken/MindustryMods/master/mods.json");
        urls.add("https://gh-proxy.com/https://raw.githubusercontent.com/Anuken/MindustryMods/master/mods.json");
        urls.add(raw);
        urls.add("https://cdn.jsdelivr.net/gh/Anuken/MindustryMods@master/mods.json");
        urls.add("https://fastly.jsdelivr.net/gh/Anuken/MindustryMods@master/mods.json");
        urls.add("https://gcore.jsdelivr.net/gh/Anuken/MindustryMods@master/mods.json");
        for(String u : urls){
            try{
                String text = httpGetText(u, 9000, 12000, 4 * 1024 * 1024);
                if(text != null && text.trim().startsWith("[")){
                    FetchResult r = new FetchResult();
                    r.text = text;
                    r.mirror = mirrorName(u);
                    return r;
                }
            }catch(Throwable ignored){}
        }
        return null;
    }

    // ---------------- repo metadata ----------------

    /** Returns {defaultBranch, language} or null. */
    public static String[] fetchRepoInfo(String repo) throws Exception{
        String api = "https://api.github.com/repos/" + repo;
        for(String u : githubCandidates(api)){
            try{
                String text = httpGetText(u, 8000, 10000, 1024 * 1024);
                JSONObject o = new JSONObject(text);
                String branch = o.optString("default_branch", "");
                String lang = o.optString("language", "");
                if(!branch.isEmpty()) return new String[]{branch, lang};
            }catch(Throwable ignored){}
        }
        // HTML fallback
        String page = "https://github.com/" + repo;
        Pattern p = Pattern.compile("\"(?:defaultBranch|default_branch)\"\\s*:\\s*\"([^\"]+)\"");
        for(String u : githubCandidates(page)){
            try{
                String html = httpGetText(u, 8000, 10000, 2 * 1024 * 1024);
                Matcher m = p.matcher(html);
                if(m.find()) return new String[]{m.group(1), ""};
            }catch(Throwable ignored){}
        }
        return null;
    }

    public static String resolveReleaseJarUrl(String repo) throws Exception{
        String api = "https://api.github.com/repos/" + repo + "/releases/latest";
        for(String u : githubCandidates(api)){
            try{
                String text = httpGetText(u, 8000, 10000, 2 * 1024 * 1024);
                JSONObject o = new JSONObject(text);
                JSONArray assets = o.optJSONArray("assets");
                if(assets == null) continue;
                String best = null, fallback = null;
                for(int i = 0; i < assets.length(); i++){
                    JSONObject a = assets.optJSONObject(i);
                    if(a == null) continue;
                    String name = a.optString("name", "");
                    String dl = a.optString("browser_download_url", "");
                    if(!name.toLowerCase(Locale.ROOT).endsWith(".jar") || dl.isEmpty()) continue;
                    if(name.toLowerCase(Locale.ROOT).startsWith("dexed")){ best = dl; break; }
                    if(fallback == null) fallback = dl;
                }
                if(best != null) return best;
                if(fallback != null) return fallback;
            }catch(Throwable ignored){}
        }
        // HTML fallback
        String page = "https://github.com/" + repo + "/releases/latest";
        Pattern p = Pattern.compile("href=\"([^\"]*?/releases/download/[^\"]*?\\.jar)\"");
        for(String u : githubCandidates(page)){
            try{
                String html = httpGetText(u, 8000, 10000, 2 * 1024 * 1024);
                Matcher m = p.matcher(html);
                String best = null, fallback = null;
                while(m.find()){
                    String href = m.group(1).replace("&amp;", "&");
                    if(href.startsWith("/")) href = "https://github.com" + href;
                    if(href.toLowerCase(Locale.ROOT).contains("dexed")){ best = href; break; }
                    if(fallback == null) fallback = href;
                }
                if(best != null) return best;
                if(fallback != null) return fallback;
            }catch(Throwable ignored){}
        }
        return null;
    }

    private static boolean isZipFile(File f){
        if(f == null || !f.isFile() || f.length() < 22) return false;
        try(InputStream in = new FileInputStream(f)){
            int a = in.read(), b = in.read();
            return a == 'P' && b == 'K';
        }catch(Throwable t){
            return false;
        }
    }

    public static String fmtSize(long bytes){
        if(bytes < 0) return "未知";
        if(bytes < 1024L * 1024L) return Math.max(0, Math.round(bytes / 1024.0)) + " KB";
        return String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0));
    }

    private static void downloadUrlToFile(String url, File dest, Job job) throws IOException{
        HttpURLConnection c = openConn(url, 10000, 20000);
        try{
            int code = c.getResponseCode();
            if(code < 200 || code >= 300) throw new IOException("HTTP " + code);
            long total = -1;
            try{ total = c.getContentLengthLong(); }catch(Throwable ignored){ total = c.getContentLength(); }
            if(job != null){
                job.bytesDone = 0;
                job.bytesTotal = total > 0 ? total : -1;
            }
            dest.getParentFile().mkdirs();
            long written = 0;
            try(InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(dest)){
                byte[] buf = new byte[16384];
                int r;
                long lastUpdate = 0;
                while((r = in.read(buf)) > 0){
                    out.write(buf, 0, r);
                    written += r;
                    if(written > 60L * 1024 * 1024) throw new IOException("文件过大");
                    if(job != null){
                        long now = System.currentTimeMillis();
                        if(now - lastUpdate > 250){
                            lastUpdate = now;
                            job.bytesDone = written;
                            if(job.bytesTotal <= 0 && total > 0) job.bytesTotal = total;
                            if(total > 0){
                                job.progress = (int)(written * 100 / total);
                                job.message = "正在下载 " + job.progress + "%（" + fmtSize(written) + " / " + fmtSize(total) + "）";
                            }else{
                                job.progress = -1;
                                job.message = "正在下载（已下载 " + fmtSize(written) + "）";
                            }
                        }
                    }
                }
            }
            if(job != null){
                job.bytesDone = written;
                if(job.bytesTotal <= 0) job.bytesTotal = written;
            }
            if(written <= 0) throw new IOException("下载内容为空");
        }finally{
            try{ c.disconnect(); }catch(Throwable ignored){}
        }
    }

    /** Download mod file into dest. Returns mirror name used. */
    public static String downloadModFile(String repo, boolean hasJava, File dest, Job job) throws Exception{
        List<String> candidates = new ArrayList<>();
        if(hasJava){
            String url = resolveReleaseJarUrl(repo);
            if(url == null) throw new IOException("该代码模组没有可下载的 jar Release（需要作者在 GitHub 发布 jar）");
            if(url.startsWith("https://github.com/")) candidates.addAll(githubCandidates(url));
            else candidates.add(url);
        }else{
            String branch = null;
            try{
                String[] info = fetchRepoInfo(repo);
                if(info != null && info[0] != null && !info[0].isEmpty()) branch = info[0];
            }catch(Throwable ignored){}
            LinkedHashSet<String> branches = new LinkedHashSet<>();
            if(branch != null) branches.add(branch);
            branches.add("master");
            branches.add("main");
            for(String b : branches){
                String url = "https://github.com/" + repo + "/archive/refs/heads/" + b + ".zip";
                candidates.addAll(githubCandidates(url));
            }
        }
        IOException last = null;
        for(String u : candidates){
            try{
                if(job != null){
                    job.message = "正在下载（" + mirrorName(u) + "）...";
                    job.progress = -1;
                    job.bytesDone = 0;
                    job.bytesTotal = -1;
                }
                downloadUrlToFile(u, dest, job);
                if(!isZipFile(dest)){
                    try{ dest.delete(); }catch(Throwable ignored){}
                    throw new IOException("下载内容不是有效的 zip/jar（可能被镜像拦截）");
                }
                return mirrorName(u);
            }catch(Throwable t){
                last = (t instanceof IOException) ? (IOException)t : new IOException(String.valueOf(t.getMessage()));
                try{ if(dest.exists()) dest.delete(); }catch(Throwable ignored){}
            }
        }
        throw new IOException("下载失败：GitHub 与镜像源均不可用" + (last == null ? "" : "（" + last.getMessage() + "）"));
    }

    // ---------------- translation ----------------

    private static final Pattern PROTECT_PATTERN = Pattern.compile(
        "\\[[^\\]]{0,40}\\]|\\{[^}]{0,32}\\}|%[0-9 .+\\-]*[sdif]|\\\\[nrt\\\\\"]|https?://[^\\s]+"
    );

    private static class ProtectedText{
        String text;
        final List<String> tokens = new ArrayList<>();
    }

    private static ProtectedText protectText(String s){
        ProtectedText p = new ProtectedText();
        if(s == null) s = "";
        Matcher m = PROTECT_PATTERN.matcher(s);
        StringBuffer sb = new StringBuffer();
        while(m.find()){
            int idx = p.tokens.size();
            p.tokens.add(m.group());
            m.appendReplacement(sb, Matcher.quoteReplacement("QXQ" + idx + "QXQ"));
        }
        m.appendTail(sb);
        p.text = sb.toString();
        return p;
    }

    private static String restoreTokens(String s, List<String> tokens){
        if(s == null) return null;
        String out = s;
        for(int i = 0; i < tokens.size(); i++){
            String tok = "QXQ" + i + "QXQ";
            if(!out.contains(tok)){
                // tolerate spaces inside token
                return null;
            }
            out = out.replace(tok, tokens.get(i));
        }
        return out;
    }

    public static boolean containsCjk(String s){
        if(s == null) return false;
        for(int i = 0; i < s.length(); i++){
            char c = s.charAt(i);
            if(c >= 0x4E00 && c <= 0x9FFF) return true;
            if(c >= 0x3400 && c <= 0x4DBF) return true;
        }
        return false;
    }

    private static boolean hasLatinLetter(String s){
        if(s == null) return false;
        for(int i = 0; i < s.length(); i++){
            char c = s.charAt(i);
            if((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')) return true;
        }
        return false;
    }

    private static String translateMyMemory(String text) throws Exception{
        String url = "https://api.mymemory.translated.net/get?q=" + URLEncoder.encode(text, "UTF-8") + "&langpair=en|zh-CN";
        String resp = httpGetText(url, 7000, 12000, 2 * 1024 * 1024);
        JSONObject o = new JSONObject(resp);
        int st = o.optInt("responseStatus", 0);
        if(st != 200) return null;
        JSONObject data = o.optJSONObject("responseData");
        if(data == null) return null;
        String t = data.optString("translatedText", "");
        if(t == null || t.trim().isEmpty()) return null;
        if(t.startsWith("QUERY LENGTH LIMIT") || t.startsWith("MYMEMORY WARNING") || t.startsWith("PLEASE SELECT")) return null;
        return t;
    }

    private static String translateGoogle(String text) throws Exception{
        String url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=zh-CN&dt=t&q=" + URLEncoder.encode(text, "UTF-8");
        String resp = httpGetText(url, 6000, 9000, 2 * 1024 * 1024);
        Object parsed = new JSONTokener(resp).nextValue();
        if(!(parsed instanceof JSONArray)) return null;
        JSONArray arr = (JSONArray)parsed;
        JSONArray segs = arr.optJSONArray(0);
        if(segs == null) return null;
        StringBuilder sb = new StringBuilder();
        for(int i = 0; i < segs.length(); i++){
            JSONArray seg = segs.optJSONArray(i);
            if(seg != null) sb.append(seg.optString(0, ""));
        }
        String t = sb.toString();
        return t.trim().isEmpty() ? null : t;
    }

    private static String translateYoudao(String text) throws Exception{
        String url = "https://fanyi.youdao.com/translate?doctype=json&type=EN2ZH_CN&i=" + URLEncoder.encode(text, "UTF-8");
        String resp = httpGetText(url, 6000, 9000, 2 * 1024 * 1024);
        JSONObject o = new JSONObject(resp);
        if(o.optInt("errorCode", 0) != 0) return null;
        JSONArray groups = o.optJSONArray("translateResult");
        if(groups == null) return null;
        StringBuilder sb = new StringBuilder();
        for(int i = 0; i < groups.length(); i++){
            JSONArray g = groups.optJSONArray(i);
            if(g == null) continue;
            for(int j = 0; j < g.length(); j++){
                JSONObject item = g.optJSONObject(j);
                if(item != null) sb.append(item.optString("tgt", ""));
            }
        }
        String t = sb.toString();
        return t.trim().isEmpty() ? null : t;
    }

    private static String translateOne(String text){
        if(text == null || text.trim().isEmpty()) return null;
        if(!hasLatinLetter(text) || containsCjk(text)) return null;
        try{
            String t = translateMyMemory(text);
            if(t != null && !t.trim().isEmpty()) return t;
        }catch(Throwable ignored){}
        try{
            String t = translateGoogle(text);
            if(t != null && !t.trim().isEmpty()) return t;
        }catch(Throwable ignored){}
        try{
            String t = translateYoudao(text);
            if(t != null && !t.trim().isEmpty()) return t;
        }catch(Throwable ignored){}
        return null;
    }

    private static String translateProtectedSingle(String text){
        if(text == null || text.trim().isEmpty()) return null;
        if(containsCjk(text) || !hasLatinLetter(text)) return null;
        ProtectedText p = protectText(text);
        String t = translateOne(p.text);
        if(t == null) return null;
        String restored = restoreTokens(t, p.tokens);
        if(restored == null) return null;
        restored = restored.trim();
        return restored.isEmpty() ? null : restored;
    }

    /** Split a long single line for translation API (max ~420 chars per request). */
    private static List<String> splitLineForTranslation(String line, int max){
        List<String> out = new ArrayList<>();
        int start = 0, n = line.length();
        while(start < n){
            int end = Math.min(n, start + max);
            if(end < n){
                int best = -1;
                for(int i = end; i > start + max / 3; i--){
                    char c = line.charAt(i - 1);
                    if(c == '.' || c == '!' || c == '?' || c == ';' || c == ',' || c == '，' || c == '。' || c == '；' || c == '！' || c == '？'){
                        best = i;
                        break;
                    }
                }
                if(best < 0){
                    for(int i = end; i > start + max / 3; i--){
                        if(Character.isWhitespace(line.charAt(i - 1))){ best = i; break; }
                    }
                }
                if(best < 0) best = end;
                end = best;
            }
            out.add(line.substring(start, end));
            start = end;
        }
        return out;
    }

    /** Translate plain text (mod browser / installed mod description) into Chinese, preserving punctuation and tokens. */
    public static String translatePlainText(String text, Job job){
        if(text == null) return null;
        String normalized = text.replace("\r\n", "\n").replace('\r', '\n');
        if(normalized.trim().isEmpty()) return null;
        if(!hasLatinLetter(normalized)) return null;
        String[] lines = normalized.split("\n", -1);
        StringBuilder out = new StringBuilder();
        int total = 0, done = 0;
        for(String line : lines){
            if(hasLatinLetter(line) && !containsCjk(line)){
                List<String> chunks = splitLineForTranslation(line, 420);
                total += chunks.size();
            }
        }
        if(total == 0) return null;
        for(int li = 0; li < lines.length; li++){
            String line = lines[li];
            if(!hasLatinLetter(line) || containsCjk(line)){
                out.append(line);
            }else{
                List<String> chunks = splitLineForTranslation(line, 420);
                for(int ci = 0; ci < chunks.size(); ci++){
                    String chunk = chunks.get(ci);
                    String translated = null;
                    if(!chunk.trim().isEmpty()){
                        ProtectedText p = protectText(chunk);
                        String t = translateOne(p.text);
                        if(t != null){
                            String restored = restoreTokens(t.trim(), p.tokens);
                            if(restored != null && !restored.trim().isEmpty()) translated = restored;
                        }
                    }
                    if(translated == null || translated.trim().isEmpty()){
                        out.append(chunk);
                    }else{
                        out.append(translated);
                        if(ci < chunks.size() - 1 && !Character.isWhitespace(chunk.charAt(chunk.length() - 1))){
                            char last = translated.charAt(translated.length() - 1);
                            boolean punct = last == '.' || last == '!' || last == '?' || last == ';' || last == ',' || last == '，' || last == '。' || last == '；' || last == '！' || last == '？';
                            if(!punct) out.append(' ');
                        }else if(ci < chunks.size() - 1){
                            out.append(' ');
                        }
                    }
                    done++;
                    if(job != null){
                        job.message = "正在翻译简介 " + done + "/" + total;
                        job.progress = Math.min(99, done * 100 / total);
                    }
                }
            }
            if(li < lines.length - 1) out.append('\n');
        }
        return out.toString();
    }


    /** Batch translate short strings (mod names/descriptions); result list same size (null = keep original). */
    public static List<String> translateTextBatch(List<String> values, Job job){
        if(values == null) return new ArrayList<>();
        List<String> clean = new ArrayList<>(values.size());
        for(String v : values) clean.add(v == null ? "" : v);
        return translateBatchValues(clean, job);
    }

    /** Translate list of strings line-by-line; returns list with same size (null = keep original). */
    private static List<String> translateBatchValues(List<String> values, Job job){
        List<String> out = new ArrayList<>();
        for(int i = 0; i < values.size(); i++) out.add(null);
        List<ProtectedText> prot = new ArrayList<>();
        for(String v : values) prot.add(protectText(v));
        int i = 0;
        while(i < values.size()){
            StringBuilder sb = new StringBuilder();
            List<Integer> idxs = new ArrayList<>();
            while(i < values.size()){
                String pt = prot.get(i).text;
                int add = pt.length() + (idxs.isEmpty() ? 0 : 1);
                if(!idxs.isEmpty() && sb.length() + add > 420) break;
                if(!idxs.isEmpty()) sb.append('\n');
                sb.append(pt);
                idxs.add(i);
                i++;
            }
            String joined = sb.toString();
            String trans = translateOne(joined);
            String[] lines = null;
            if(trans != null){
                lines = trans.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
            }
            boolean batchOk = lines != null && lines.length == idxs.size();
            if(batchOk){
                for(int k = 0; k < idxs.size(); k++){
                    int vi = idxs.get(k);
                    String restored = restoreTokens(lines[k], prot.get(vi).tokens);
                    if(restored != null && !restored.trim().isEmpty()) out.set(vi, restored.trim());
                }
            }else{
                for(int k = 0; k < idxs.size(); k++){
                    int vi = idxs.get(k);
                    String t = translateOne(prot.get(vi).text);
                    if(t != null){
                        String restored = restoreTokens(t.trim(), prot.get(vi).tokens);
                        if(restored != null && !restored.trim().isEmpty()) out.set(vi, restored.trim());
                    }
                }
            }
            if(job != null){
                job.message = "正在汉化语言包 " + Math.min(values.size(), i) + "/" + values.size();
                job.progress = values.isEmpty() ? 0 : Math.min(99, i * 100 / values.size());
            }
        }
        return out;
    }

    /** Translate bundles/*.properties values into a new zh_CN properties text. */
    private static String translateProperties(String source, TranslateResult res, Job job) throws Exception{
        String[] lines = source.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        List<Integer> lineIdxs = new ArrayList<>();
        List<String> prefixes = new ArrayList<>();
        List<String> values = new ArrayList<>();
        List<String> suffixes = new ArrayList<>();
        for(int li = 0; li < lines.length; li++){
            String line = lines[li];
            String tr = line.trim();
            if(tr.isEmpty() || tr.startsWith("#") || tr.startsWith("!")) continue;
            int[] se = splitPropLine(line);
            if(se == null) continue;
            String value = line.substring(se[0], se[1]);
            if(containsCjk(value) || !hasLatinLetter(value)) continue;
            lineIdxs.add(li);
            prefixes.add(line.substring(0, se[0]));
            values.add(value);
            suffixes.add(line.substring(se[1]));
        }
        if(values.isEmpty()) return null;
        List<String> translated = translateBatchValues(values, job);
        String[] outLines = lines.clone();
        int count = 0;
        for(int k = 0; k < lineIdxs.size(); k++){
            String t = translated.get(k);
            if(t == null || t.trim().isEmpty()) continue;
            if(t.equals(values.get(k))) continue;
            outLines[lineIdxs.get(k)] = prefixes.get(k) + t + suffixes.get(k);
            count++;
        }
        res.translatedBundleCount += count;
        if(count == 0) return null;
        return join(Arrays.asList(outLines), "\n");
    }

    private static int[] splitPropLine(String line){
        int n = line.length();
        boolean esc = false;
        int keyEnd = -1;
        for(int i = 0; i < n; i++){
            char c = line.charAt(i);
            if(esc){ esc = false; continue; }
            if(c == '\\'){ esc = true; continue; }
            if(c == '=' || c == ':' || c == ' ' || c == '\t'){
                keyEnd = i;
                break;
            }
        }
        if(keyEnd < 0) return null;
        int p = keyEnd;
        while(p < n && (line.charAt(p) == ' ' || line.charAt(p) == '\t')) p++;
        if(p < n && (line.charAt(p) == '=' || line.charAt(p) == ':')) p++;
        int vs = p;
        while(vs < n && (line.charAt(vs) == ' ' || line.charAt(vs) == '\t')) vs++;
        int ve = n;
        while(ve > vs && (line.charAt(ve - 1) == ' ' || line.charAt(ve - 1) == '\t')) ve--;
        if(ve <= vs) return null;
        return new int[]{vs, ve};
    }

    private static String unescapeJsonString(String s){
        StringBuilder sb = new StringBuilder();
        for(int i = 0; i < s.length(); i++){
            char c = s.charAt(i);
            if(c == '\\' && i + 1 < s.length()){
                char e = s.charAt(++i);
                switch(e){
                    case 'n': sb.append('\n'); break;
                    case 'r': sb.append('\r'); break;
                    case 't': sb.append('\t'); break;
                    case 'b': sb.append('\b'); break;
                    case 'f': sb.append('\f'); break;
                    case '"': sb.append('"'); break;
                    case '\'': sb.append('\''); break;
                    case '\\': sb.append('\\'); break;
                    case '/': sb.append('/'); break;
                    case 'u':
                        if(i + 4 < s.length()){
                            try{
                                sb.append((char)Integer.parseInt(s.substring(i + 1, i + 5), 16));
                                i += 4;
                            }catch(Throwable ignored){ sb.append("\\u"); }
                        }else sb.append("\\u");
                        break;
                    default: sb.append(e);
                }
            }else{
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private static String escapeJsonString(String s){
        StringBuilder sb = new StringBuilder();
        for(int i = 0; i < s.length(); i++){
            char c = s.charAt(i);
            switch(c){
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default: sb.append(c);
            }
        }
        return sb.toString();
    }

    private static String translateMetaDescription(String text, TranslateResult res, Job job, boolean json){
        if(text == null) return null;
        if(job != null) job.message = "正在汉化模组简介...";
        // triple single quoted hjson
        Pattern p3 = Pattern.compile("(^|\\n)([ \\t]*(?:\"description\"|description)[ \\t]*:[ \\t]*)'''([\\s\\S]*?)'''", Pattern.MULTILINE);
        Matcher m3 = p3.matcher(text);
        if(m3.find()){
            String val = m3.group(3);
            if(containsCjk(val) || !hasLatinLetter(val)) return null;
            String t = translateProtectedSingle(val);
            if(t == null) return null;
            String repl = m3.group(1) + m3.group(2) + "'''" + t + "'''";
            return text.substring(0, m3.start()) + repl + text.substring(m3.end());
        }
        // quoted string (json or hjson)
        Pattern p1 = Pattern.compile("(^|\\n)([ \\t]*(?:\"description\"|description)[ \\t]*:[ \\t]*)\"((?:\\\\.|[^\"\\\\])*)\"", Pattern.MULTILINE);
        Matcher m1 = p1.matcher(text);
        if(m1.find()){
            String val = unescapeJsonString(m1.group(3));
            if(containsCjk(val) || !hasLatinLetter(val)) return null;
            String t = translateProtectedSingle(val);
            if(t == null) return null;
            String repl = m1.group(1) + m1.group(2) + "\"" + escapeJsonString(t) + "\"";
            return text.substring(0, m1.start()) + repl + text.substring(m1.end());
        }
        if(json) return null;
        // unquoted hjson single line
        Pattern p2 = Pattern.compile("(^|\\n)([ \\t]*(?:\"description\"|description)[ \\t]*:[ \\t]*)([^\\r\\n#][^\\r\\n]*)$", Pattern.MULTILINE);
        Matcher m2 = p2.matcher(text);
        if(m2.find()){
            String raw = m2.group(3);
            String comment = "";
            int ci = raw.indexOf("//");
            int hi = raw.indexOf('#');
            int cut = -1;
            if(ci >= 0) cut = ci;
            if(hi >= 0 && (cut < 0 || hi < cut)) cut = hi;
            String val = raw;
            if(cut >= 0){
                comment = raw.substring(cut);
                val = raw.substring(0, cut);
            }
            if(containsCjk(val) || !hasLatinLetter(val)) return null;
            String t = translateProtectedSingle(val.trim());
            if(t == null) return null;
            String repl = m2.group(1) + m2.group(2) + "\"" + escapeJsonString(t) + "\"" + comment;
            return text.substring(0, m2.start()) + repl + text.substring(m2.end());
        }
        return null;
    }

    private static ZipEntry findEntry(ZipFile zf, String name){
        Enumeration<? extends ZipEntry> en = zf.entries();
        while(en.hasMoreElements()){
            ZipEntry e = en.nextElement();
            if(!e.isDirectory() && name.equalsIgnoreCase(e.getName())) return e;
        }
        return null;
    }

    private static String readZipEntryText(ZipFile zf, ZipEntry e) throws IOException{
        try(InputStream in = zf.getInputStream(e)){
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int r, total = 0;
            while((r = in.read(buf)) > 0){
                total += r;
                if(total > 1024 * 1024) throw new IOException("文件过大");
                bos.write(buf, 0, r);
            }
            String s = new String(bos.toByteArray(), StandardCharsets.UTF_8);
            if(s.startsWith("\uFEFF")) s = s.substring(1);
            return s;
        }
    }

    private static void copyFile(File from, File to) throws IOException{
        File parent = to.getParentFile();
        if(parent != null) parent.mkdirs();
        try(InputStream in = new FileInputStream(from); OutputStream out = new FileOutputStream(to)){
            byte[] buf = new byte[16384];
            int r;
            while((r = in.read(buf)) > 0) out.write(buf, 0, r);
        }
    }

    /** Translate zip in-place: bundles -> bundles/bundle_zh_CN.properties (if no Chinese bundle), mod description -> Chinese. */
    public static TranslateResult translateModZip(File zipFile, Job job) throws Exception{
        TranslateResult res = new TranslateResult();
        ZipFile zf;
        try{
            zf = new ZipFile(zipFile);
        }catch(Throwable t){
            res.warnings.add("无法读取压缩包: " + t.getMessage());
            return res;
        }
        try{
            List<ZipEntry> entries = new ArrayList<>();
            Enumeration<? extends ZipEntry> en = zf.entries();
            while(en.hasMoreElements()) entries.add(en.nextElement());

            // 支持两种模组结构：bundles/ 在根目录，或 GitHub archive zip 常见的一层根目录（例如 ExoGenesis-main/bundles/）
            String bundlePrefix = null; // 包含末尾斜杠，例如 "ExoGenesis-main/"
            String sourceBundle = null;
            String fallbackBundle = null;
            for(ZipEntry e : entries){
                if(e.isDirectory()) continue;
                String n = e.getName();
                String lower = n.toLowerCase(Locale.ROOT);
                String candPrefix = null;
                if(lower.startsWith("bundles/")){
                    candPrefix = "";
                }else{
                    int bi = lower.indexOf("/bundles/");
                    if(bi >= 0) candPrefix = n.substring(0, bi + 1);
                }
                if(candPrefix == null) continue;
                String rel = lower.substring(candPrefix.length());
                if(!(rel.endsWith(".properties") || rel.endsWith(".hjson"))) continue;
                res.foundBundleDir = true;
                // 优先选择层级最浅的 bundles 目录
                if(bundlePrefix == null || candPrefix.length() < bundlePrefix.length()) bundlePrefix = candPrefix;
                String base = lower.substring(lower.lastIndexOf('/') + 1);
                boolean zh = base.contains("zh_cn") || base.contains("zh_tw") || base.contains("zh_hk") || base.startsWith("bundle_zh") || base.contains("_zh.") || base.contains("_zh_");
                if(zh && e.getSize() != 0){
                    res.bundleHadChinese = true;
                }
                if(base.equals("bundle.properties")){
                    if(sourceBundle == null || candPrefix.length() < bundlePrefix.length()) sourceBundle = n;
                }else if(!zh && rel.endsWith(".properties") && fallbackBundle == null){
                    fallbackBundle = n;
                }
            }
            // 若同时存在根目录与其他目录的 bundles，确保 sourceBundle 必须位于选中的 bundlePrefix 下
            if(bundlePrefix != null && sourceBundle != null){
                String sl = sourceBundle.toLowerCase(Locale.ROOT);
                if(!sl.startsWith((bundlePrefix + "bundles/").toLowerCase(Locale.ROOT))){
                    sourceBundle = null;
                    for(ZipEntry e : entries){
                        if(e.isDirectory()) continue;
                        String n = e.getName(); String lower = n.toLowerCase(Locale.ROOT);
                        if(lower.equals((bundlePrefix + "bundles/bundle.properties").toLowerCase(Locale.ROOT))){
                            sourceBundle = n; break;
                        }
                    }
                }
            }
            if(sourceBundle == null) sourceBundle = fallbackBundle;

            Map<String, byte[]> modified = new LinkedHashMap<>();
            byte[] zhBundleBytes = null;

            if(!res.bundleHadChinese && sourceBundle != null){
                try{
                    String src = readZipEntryText(zf, zf.getEntry(sourceBundle));
                    String translated = translateProperties(src, res, job);
                    if(translated != null){
                        zhBundleBytes = translated.getBytes(StandardCharsets.UTF_8);
                    }
                }catch(Throwable t){
                    res.warnings.add("语言包失败: " + msg(t));
                }
            }

            // 元数据可以在根目录或一层根文件夹内（GitHub archive zip）
            List<ZipEntry> metaEntries = new ArrayList<>();
            int bestDepth = Integer.MAX_VALUE;
            for(ZipEntry e : entries){
                if(e.isDirectory()) continue;
                String n = e.getName();
                String lower = n.toLowerCase(Locale.ROOT);
                String base = lower.substring(lower.lastIndexOf('/') + 1);
                if(!(base.equals("mod.json") || base.equals("mod.hjson") || base.equals("plugin.json"))) continue;
                int depth = lower.length() - lower.replace("/", "").length();
                if(depth > 1) continue; // 仅根目录或一层文件夹
                if(depth < bestDepth){ bestDepth = depth; metaEntries.clear(); }
                if(depth == bestDepth) metaEntries.add(e);
            }
            for(ZipEntry me : metaEntries){
                try{
                    String text = readZipEntryText(zf, me);
                    String updated = translateMetaDescription(text, res, job, me.getName().toLowerCase(Locale.ROOT).endsWith(".json"));
                    if(updated != null && !updated.equals(text)){
                        modified.put(me.getName(), updated.getBytes(StandardCharsets.UTF_8));
                        res.translatedMetaCount++;
                    }
                }catch(Throwable t){
                    res.warnings.add(me.getName() + " 失败: " + msg(t));
                }
            }

            if(zhBundleBytes == null && modified.isEmpty()) return res;

            File out = new File(zipFile.getParentFile(), zipFile.getName() + ".zh.tmp");
            Set<String> written = new HashSet<>();
            try(ZipOutputStream zos = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(out)))){
                for(ZipEntry e : entries){
                    String name = e.getName();
                    if(written.contains(name)) continue;
                    written.add(name);
                    ZipEntry ne = new ZipEntry(name);
                    if(e.getTime() > 0) ne.setTime(e.getTime());
                    zos.putNextEntry(ne);
                    if(modified.containsKey(name)){
                        zos.write(modified.get(name));
                    }else if(!e.isDirectory()){
                        try(InputStream in = zf.getInputStream(e)){
                            byte[] buf = new byte[16384];
                            int r;
                            while((r = in.read(buf)) > 0) zos.write(buf, 0, r);
                        }
                    }
                    zos.closeEntry();
                }
                String zhBundlePath = (bundlePrefix == null ? "" : bundlePrefix) + "bundles/bundle_zh_CN.properties";
                if(zhBundleBytes != null && !written.contains(zhBundlePath)){
                    ZipEntry ne = new ZipEntry(zhBundlePath);
                    zos.putNextEntry(ne);
                    zos.write(zhBundleBytes);
                    zos.closeEntry();
                }
            }
            try{ zf.close(); }catch(Throwable ignored){}
            zf = null;
            if(!zipFile.delete()) throw new IOException("无法替换原文件");
            if(!out.renameTo(zipFile)){
                copyFile(out, zipFile);
                out.delete();
            }
            return res;
        }finally{
            if(zf != null) try{ zf.close(); }catch(Throwable ignored){}
        }
    }

    private static String msg(Throwable t){
        if(t == null) return "未知错误";
        String m = t.getMessage();
        return m == null || m.isEmpty() ? t.getClass().getSimpleName() : m;
    }

    private static String join(List<String> list, String sep){
        StringBuilder sb = new StringBuilder();
        for(String s : list){
            if(sb.length() > 0) sb.append(sep);
            sb.append(s);
        }
        return sb.toString();
    }
}
