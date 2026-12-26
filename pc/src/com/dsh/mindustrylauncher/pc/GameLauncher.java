package com.dsh.mindustrylauncher.pc;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;

/** Launches Mindustry desktop jars with optional isolated data directories. */
public class GameLauncher{
    private final LauncherStore store;
    private final Map<String, Process> running = new HashMap<>();

    public GameLauncher(LauncherStore store){
        this.store = store;
    }

    public boolean isRunning(String id){
        Process p = running.get(id);
        return p != null && p.isAlive();
    }

    public Process getProcess(String id){
        return running.get(id);
    }

    /** Returns exit code once the process has ended (and forgets it), otherwise null. */
    public Integer pollExit(String id){
        Process p = running.get(id);
        if(p == null) return null;
        if(p.isAlive()) return null;
        running.remove(id);
        try{
            return p.exitValue();
        }catch(Throwable t){
            return -1;
        }
    }

    public void stop(String id){
        Process p = running.get(id);
        if(p == null) return;
        try{
            p.destroy();
            try{ p.waitFor(1500, java.util.concurrent.TimeUnit.MILLISECONDS); }catch(Throwable ignored){}
            if(p.isAlive()){
                try{ p.destroyForcibly(); }catch(Throwable ignored){}
            }
        }catch(Throwable ignored){}
    }

    public String effectiveJava(){
        String jp = store.javaPath == null ? "" : store.javaPath.trim();
        if(jp.isEmpty()){
            return Util.currentJavaExe();
        }
        return jp;
    }

    /** Effective Java for an instance: configured path > bundled JRE next to jar > current JVM. */
    public String effectiveJava(LauncherStore.Instance ins){
        String jp = store.javaPath == null ? "" : store.javaPath.trim();
        if(!jp.isEmpty()) return jp;
        if(ins != null){
            File dir = ins.jarFile().getParentFile();
            if(dir != null){
                String exe = Util.isWindows() ? "java.exe" : "java";
                File[] candidates = {
                    new File(dir, "jre/bin/" + exe),
                    new File(dir, "runtime/bin/" + exe),
                    new File(dir, "java/bin/" + exe)
                };
                for(File c : candidates){
                    if(c.isFile()) return c.getAbsolutePath();
                }
            }
        }
        return Util.currentJavaExe();
    }

    /** Contains the command line that would be used (for diagnostics). */
    public List<String> buildCommand(LauncherStore.Instance ins) throws IOException{
        File jar = ins.jarFile();
        if(!jar.isFile()) throw new IOException("找不到游戏 JAR 文件: " + ins.jar);
        String javaExe = effectiveJava(ins);
        File jf = new File(javaExe);
        if((javaExe.contains("/") || javaExe.contains("\\")) && !jf.isFile()){
            throw new IOException("找不到 Java 可执行文件: " + javaExe);
        }
        List<String> cmd = new ArrayList<>();
        cmd.add(javaExe);
        if(store.maxMem > 0){
            cmd.add("-Xmx" + store.maxMem + "m");
        }
        cmd.add("-Dfile.encoding=UTF-8");
        if(!ins.useSystemData && Util.isMac()){
            cmd.add("-Duser.home=" + store.dataRoot(ins.id).getAbsolutePath());
        }
        cmd.addAll(Util.splitArgs(store.jvmArgs));
        cmd.add("-jar");
        cmd.add(jar.getAbsolutePath());
        cmd.addAll(Util.splitArgs(store.gameArgs));
        return cmd;
    }

    public Process launch(LauncherStore.Instance ins) throws IOException{
        if(isRunning(ins.id)){
            throw new IOException("该实例已经在运行中");
        }
        List<String> cmd = buildCommand(ins);
        File jar = ins.jarFile();
        File dataDir = store.dataDir(ins);
        if(!dataDir.exists()) dataDir.mkdirs();
        File instRoot = store.instanceRoot(ins.id);
        instRoot.mkdirs();
        File log = new File(instRoot, "launch.log");
        try(OutputStreamWriter w = new OutputStreamWriter(new FileOutputStream(log, true), StandardCharsets.UTF_8)){
            w.write("\n===== 启动 " + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date()) + " =====\n");
            w.write("数据目录: " + dataDir.getAbsolutePath() + " (" + (ins.useSystemData ? "系统默认" : "实例隔离") + ")\n");
            w.write("命令: " + joinCmd(cmd) + "\n\n");
        }catch(Throwable ignored){}

        ProcessBuilder pb = new ProcessBuilder(cmd);
        File wd = jar.getParentFile();
        pb.directory(wd != null && wd.isDirectory() ? wd : store.homeDir);
        if(!ins.useSystemData){
            String root = store.dataRoot(ins.id).getAbsolutePath();
            if(Util.isWindows()){
                pb.environment().put("APPDATA", root);
                pb.environment().put("AppData", root);
            }else if(Util.isLinux()){
                pb.environment().put("XDG_DATA_HOME", root);
            }
        }
        pb.redirectErrorStream(true);
        pb.redirectOutput(ProcessBuilder.Redirect.appendTo(log));
        Process p = pb.start();
        running.put(ins.id, p);
        return p;
    }

    private static String joinCmd(List<String> cmd){
        StringBuilder sb = new StringBuilder();
        for(String s : cmd){
            if(sb.length() > 0) sb.append(' ');
            if(s.indexOf(' ') >= 0) sb.append('"').append(s).append('"');
            else sb.append(s);
        }
        return sb.toString();
    }
}
