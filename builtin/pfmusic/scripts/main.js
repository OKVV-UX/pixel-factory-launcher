// 像素工厂启动器内置音乐播放器：游戏内原生弹窗（使用游戏自身 UI 风格，不修改游戏 APK）
// 音乐目录与启动器共享：/storage/emulated/0/Android/data/com.dsh.mindustrylauncher/files/kf
var musicDialog = null;
var playlist = [];
var currentIndex = -1;
var player = null;
var wantPlaying = false;
var shuffleMode = false;
var repeatMode = 0; // 0=列表循环(顺序) 1=单曲循环
var modeDialog = null;
var gameMusicMuted = false;
var savedGameMusicVol = -1;
var gameMusicMarkerChecked = false;
var GAME_MUSIC_MARKER = ".pfmusic_musicvol";
var musicVolume = 1.0;
var lastStartMs = 0;
var lastTickMs = 0;
var mainMenuAdded = false;
var ui = null;


// ---------- 播放模式持久化（重进游戏后保持随机/循环选择） ----------
var modeLoaded = false;
function modeFile(){
    return new Packages.java.io.File(kfDir(), ".pfmusic_mode");
}
function applyMode(mode){
    if(mode == "shuffle"){ shuffleMode = true; repeatMode = 0; }
    else if(mode == "single"){ shuffleMode = false; repeatMode = 1; }
    else { shuffleMode = false; repeatMode = 0; }
}
function currentMode(){
    if(shuffleMode) return "shuffle";
    return repeatMode == 1 ? "single" : "order";
}
function loadMode(){
    if(modeLoaded) return;
    modeLoaded = true;
    try {
        var f = modeFile();
        if(f.isFile()){
            var reader = new Packages.java.io.BufferedReader(new Packages.java.io.InputStreamReader(new Packages.java.io.FileInputStream(f), "UTF-8"));
            var line = reader.readLine();
            reader.close();
            if(line != null){
                var txt = String(line).replace(/\s/g, "");
                if(txt == "order" || txt == "single" || txt == "shuffle"){
                    applyMode(txt);
                } else {
                    var parts = txt.split(",");
                    if(parts.length >= 2){
                        applyMode(parts[0] == "1" ? "shuffle" : (parts[1] == "1" ? "single" : "order"));
                    }
                }
            }
        }
    } catch(e){}
}
function saveMode(){
    try {
        var dir = kfDir();
        if(!dir.exists()) dir.mkdirs();
        var writer = new Packages.java.io.OutputStreamWriter(new Packages.java.io.FileOutputStream(modeFile()), "UTF-8");
        writer.write(currentMode());
        writer.close();
    } catch(e){}
}

// ---------- 游戏内播放本地音乐时暂停游戏自带音乐（临时将 musicvol 置 0，停止后恢复） ----------
function gameMusicMarkerFile(){
    return new Packages.java.io.File(kfDir(), GAME_MUSIC_MARKER);
}
function readGameMusicMarker(){
    try {
        var f = gameMusicMarkerFile();
        if(!f.isFile()) return -1;
        var r = new Packages.java.io.BufferedReader(new Packages.java.io.InputStreamReader(new Packages.java.io.FileInputStream(f), "UTF-8"));
        var line = r.readLine();
        r.close();
        var v = parseInt(String(line).replace(/\s/g, ""), 10);
        return (!isNaN(v) && v >= 0 && v <= 100) ? v : -1;
    } catch(e){ return -1; }
}
function writeGameMusicMarker(v){
    try {
        var dir = kfDir();
        if(!dir.exists()) dir.mkdirs();
        var w = new Packages.java.io.OutputStreamWriter(new Packages.java.io.FileOutputStream(gameMusicMarkerFile()), "UTF-8");
        w.write(String(v));
        w.close();
    } catch(e){}
}
function deleteGameMusicMarker(){
    try { var f = gameMusicMarkerFile(); if(f.isFile()) f.delete(); } catch(e){}
}
function restoreGameMusicMarkerOnce(){
    if(gameMusicMarkerChecked) return;
    try {
        var st = Packages.arc.Core.settings;
        if(st == null) return;
        gameMusicMarkerChecked = true;
        var v = readGameMusicMarker();
        if(v >= 0){
            st.put("musicvol", Packages.java.lang.Integer.valueOf(v));
            deleteGameMusicMarker();
        }
    } catch(e){}
}
function muteGameMusic(){
    if(gameMusicMuted) return;
    try {
        var st = Packages.arc.Core.settings;
        if(st == null) return;
        var cur = st.getInt("musicvol", 100);
        savedGameMusicVol = cur;
        if(cur > 0){
            writeGameMusicMarker(cur);
            st.put("musicvol", Packages.java.lang.Integer.valueOf(0));
        }
        gameMusicMuted = true;
        try {
            if(Vars.control != null && Vars.control.sound != null) Vars.control.sound.stop();
        } catch(e2){}
    } catch(e){}
}
function unmuteGameMusic(){
    if(!gameMusicMuted) return;
    gameMusicMuted = false;
    try {
        var v = savedGameMusicVol;
        if(v < 0) v = readGameMusicMarker();
        if(v >= 0){
            Packages.arc.Core.settings.put("musicvol", Packages.java.lang.Integer.valueOf(v));
            deleteGameMusicMarker();
        }
    } catch(e){}
    savedGameMusicVol = -1;
}
function syncGameMusic(){
    if(wantPlaying) muteGameMusic();
    else unmuteGameMusic();
}

function toast(msg){
    try { Vars.ui.showInfoToast(String(msg), 2); } catch(e){}
}

function kfDir(){
    try {
        var root = Packages.android.os.Environment.getExternalStorageDirectory();
        return new Packages.java.io.File(root, "Android/data/com.dsh.mindustrylauncher/files/kf");
    } catch(e){
        return new Packages.java.io.File("/storage/emulated/0/Android/data/com.dsh.mindustrylauncher/files/kf");
    }
}

function isMusicFile(name){
    var n = String(name).toLowerCase();
    return /\.(mp3|flac|wav|ogg|m4a|aac|opus)$/.test(n);
}

function sortFiles(arr){
    for(var i = 1; i < arr.length; i++){
        var key = arr[i];
        var keyName = String(key.getName()).toLowerCase();
        var j = i - 1;
        while(j >= 0 && String(arr[j].getName()).toLowerCase() > keyName){
            arr[j + 1] = arr[j];
            j--;
        }
        arr[j + 1] = key;
    }
}

function scanFiles(){
    var arr = [];
    try {
        var dir = kfDir();
        if(!dir.exists()){ try { dir.mkdirs(); } catch(e){} }
        var files = dir.listFiles();
        if(files != null){
            for(var i = 0; i < files.length; i++){
                try {
                    var f = files[i];
                    if(f == null) continue;
                    if(f.isDirectory()) continue;
                    if(isMusicFile(f.getName())) arr.push(f);
                } catch(e){}
            }
        }
    } catch(e){}
    sortFiles(arr);
    return arr;
}

function fmtTime(ms){
    if(ms == null || isNaN(ms) || ms < 0) ms = 0;
    var total = Math.floor(ms / 1000);
    var m = Math.floor(total / 60);
    var s = total % 60;
    return (m < 10 ? "0" : "") + m + ":" + (s < 10 ? "0" : "") + s;
}

function getPlayer(){
    if(player == null){
        try { player = new Packages.android.media.MediaPlayer(); }
        catch(e){ player = null; }
    }
    return player;
}

function setPlayerVolume(){
    if(player != null){
        try { player.setVolume(musicVolume, musicVolume); } catch(e){}
    }
}

function playIndex(idx){
    if(idx < 0 || idx >= playlist.length){
        toast("没有可播放的音乐");
        return;
    }
    var p = getPlayer();
    if(p == null){
        toast("无法初始化播放器");
        return;
    }
    currentIndex = idx;
    try {
        try { p.reset(); } catch(e){}
        p.setDataSource(String(playlist[idx].getAbsolutePath()));
        p.prepare();
        try { p.setLooping(repeatMode == 1); } catch(e){}
        p.setVolume(musicVolume, musicVolume);
        p.start();
        wantPlaying = true;
        lastStartMs = Packages.java.lang.System.currentTimeMillis();
    } catch(e){
        wantPlaying = false;
        try { p.reset(); } catch(e2){}
        toast("无法播放: " + playlist[idx].getName());
    }
    refreshUI();
}

function togglePlay(){
    if(wantPlaying && player != null){
        try {
            player.pause();
            wantPlaying = false;
            refreshUI();
            return;
        } catch(e){}
    }
    if(player != null && currentIndex >= 0 && currentIndex < playlist.length){
        try {
            player.start();
            wantPlaying = true;
            lastStartMs = Packages.java.lang.System.currentTimeMillis();
            refreshUI();
            return;
        } catch(e){
            playIndex(currentIndex);
            return;
        }
    }
    if(currentIndex < 0 || currentIndex >= playlist.length){
        refreshPlaylistSilent();
        if(playlist.length == 0){
            toast("kf 目录没有音乐文件");
            refreshUI();
            return;
        }
        currentIndex = 0;
    }
    playIndex(currentIndex);
}

function nextIndex(auto){
    if(playlist.length == 0) return -1;
    if(shuffleMode && playlist.length > 1){
        var n = Math.floor(Math.random() * (playlist.length - 1));
        if(n >= currentIndex) n++;
        return n;
    }
    var i = currentIndex + 1;
    if(i >= playlist.length) i = 0;
    if(i < 0) i = 0;
    return i;
}

function nextTrack(){
    if(playlist.length == 0){ toast("kf 目录没有音乐文件"); return; }
    var n = nextIndex(false);
    if(n >= 0) playIndex(n);
}

function prevTrack(){
    if(playlist.length == 0){ toast("kf 目录没有音乐文件"); return; }
    var n = currentIndex - 1;
    if(n < 0) n = playlist.length - 1;
    playIndex(n);
}

function stopPlayback(){
    wantPlaying = false;
    if(player != null){
        try { player.pause(); } catch(e){}
        try { player.seekTo(0); } catch(e){}
    }
    refreshUI();
}

function seekBy(deltaMs){
    if(player == null || currentIndex < 0) return;
    try {
        var dur = player.getDuration();
        var pos = player.getCurrentPosition();
        var np = pos + deltaMs;
        if(np < 0) np = 0;
        if(dur > 0 && np > dur - 500) np = Math.max(0, dur - 500);
        player.seekTo(np);
        refreshUI();
    } catch(e){}
}

function changeVolume(delta){
    musicVolume += delta;
    if(musicVolume < 0) musicVolume = 0;
    if(musicVolume > 1) musicVolume = 1;
    setPlayerVolume();
    refreshUI();
}

function modeTitle(mode){
    if(mode == "single") return "单曲循环";
    if(mode == "shuffle") return "随机播放";
    return "顺序播放";
}
function setPlayMode(mode){
    applyMode(mode);
    saveMode();
    if(player != null){
        try { player.setLooping(repeatMode == 1); } catch(e){}
    }
    refreshUI();
}
function ensureModeDialog(){
    if(modeDialog != null) return modeDialog;
    var D = Packages.mindustry.ui.dialogs.BaseDialog;
    modeDialog = new D("播放模式");
    var mc = modeDialog.cont;
    ui.modeBtns = {};
    var modes = ["order", "single", "shuffle"];
    for(var i = 0; i < modes.length; i++){
        (function(m){
            var b = makeButton(modeTitle(m), function(){
                setPlayMode(m);
                updateModeButtons();
                try { modeDialog.hide(); } catch(e){}
            }, 300, 44, 1);
            mc.add(b).size(300, 44).pad(6).row();
            ui.modeBtns[m] = b;
        })(modes[i]);
    }
    try { modeDialog.addCloseButton(); } catch(e){}
    return modeDialog;
}
function updateModeButtons(){
    if(ui == null || ui.modeBtns == null) return;
    var cur = currentMode();
    var modes = ["order", "single", "shuffle"];
    for(var i = 0; i < modes.length; i++){
        try {
            var m = modes[i];
            ui.modeBtns[m].getLabel().setColor(m == cur ? Packages.mindustry.graphics.Pal.accent : Packages.arc.graphics.Color.white);
        } catch(e){}
    }
}
function openModeDialog(){
    try {
        ensureModeDialog();
        updateModeButtons();
        modeDialog.show();
    } catch(e){
        toast("打开播放模式失败: " + e);
    }
}

function makeButton(text, fn, w, h, scale){
    var b = new Packages.arc.scene.ui.TextButton(text, Packages.mindustry.ui.Styles.defaultt);
    try {
        if(scale != null && scale != 1) b.getLabel().setFontScale(scale);
        b.getLabel().setEllipsis(true);
    } catch(e){}
    try { b.clicked(run(fn)); } catch(e){
        try { b.clicked(run(function(){ fn(); })); } catch(e2){}
    }
    return b;
}

function rebuildTrackList(){
    if(ui == null) return;
    try { ui.listTable.clearChildren(); } catch(e){}
    ui.trackLabels = [];
    if(playlist.length == 0){
        var empty = new Packages.arc.scene.ui.Label("kf 目录没有音乐文件，请把音乐放入 kf 后点“刷新”");
        empty.setWrap(true);
        empty.setColor(Packages.mindustry.graphics.Pal.gray);
        try { empty.setAlignment(1); } catch(e){}
        ui.listTable.add(empty).width(470).pad(8).row();
    } else {
        for(var i = 0; i < playlist.length; i++){
            (function(idx){
                var name = String(playlist[idx].getName());
                var b = new Packages.arc.scene.ui.TextButton((idx + 1) + ". " + name, Packages.mindustry.ui.Styles.defaultt);
                try { b.getLabel().setEllipsis(true); b.getLabel().setFontScale(0.9); } catch(e){}
                try { b.clicked(run(function(){ playIndex(idx); })); } catch(e){}
                ui.listTable.add(b).width(466).height(38).pad(2).row();
                ui.trackLabels.push(b.getLabel());
            })(i);
        }
    }
    if(ui.head != null) ui.head.setText("本地目录 kf · 共 " + playlist.length + " 首");
}

function refreshPlaylistSilent(){
    var curPath = null;
    if(currentIndex >= 0 && currentIndex < playlist.length){
        try { curPath = String(playlist[currentIndex].getAbsolutePath()); } catch(e){}
    }
    playlist = scanFiles();
    var found = -1;
    if(curPath != null){
        for(var i = 0; i < playlist.length; i++){
            var pth = "";
            try { pth = String(playlist[i].getAbsolutePath()); } catch(e){}
            if(pth == curPath){ found = i; break; }
        }
    }
    if(curPath != null && found < 0){
        // 当前曲目被删除
        if(player != null){
            try { player.pause(); } catch(e){}
            try { player.seekTo(0); } catch(e){}
        }
        wantPlaying = false;
        currentIndex = -1;
    } else if(found >= 0){
        currentIndex = found;
    } else if(currentIndex >= playlist.length){
        currentIndex = -1;
    }
}

function refreshPlaylist(){
    refreshPlaylistSilent();
    rebuildTrackList();
    refreshUI();
}

function buildDialog(){
    if(musicDialog != null) return musicDialog;
    ui = {};
    ui.trackLabels = [];
    var D = Packages.mindustry.ui.dialogs.BaseDialog;
    musicDialog = new D("音乐播放器");
    var cont = musicDialog.cont;

    ui.now = new Packages.arc.scene.ui.Label("未播放");
    try { ui.now.setEllipsis(true); ui.now.setColor(Packages.mindustry.graphics.Pal.accent); } catch(e){}
    cont.add(ui.now).width(510).pad(4).row();

    ui.time = new Packages.arc.scene.ui.Label("00:00 / 00:00   音量 100%");
    try { ui.time.setColor(Packages.mindustry.graphics.Pal.lightishGray); } catch(e){}
    cont.add(ui.time).padBottom(3).row();

    var row1 = new Packages.arc.scene.ui.layout.Table();
    ui.btnBack15 = makeButton("«15秒", function(){ seekBy(-15000); }, 78, 42, 0.9);
    ui.btnPrev = makeButton("上一首", function(){ prevTrack(); }, 88, 42, 1);
    ui.btnPlay = makeButton("播放", function(){ togglePlay(); }, 104, 42, 1);
    ui.btnNext = makeButton("下一首", function(){ nextTrack(); }, 88, 42, 1);
    ui.btnFwd15 = makeButton("15秒»", function(){ seekBy(15000); }, 78, 42, 0.9);
    row1.add(ui.btnBack15).size(78, 42).pad(2);
    row1.add(ui.btnPrev).size(88, 42).pad(2);
    row1.add(ui.btnPlay).size(104, 42).pad(2);
    row1.add(ui.btnNext).size(88, 42).pad(2);
    row1.add(ui.btnFwd15).size(78, 42).pad(2);
    cont.add(row1).pad(2).row();

    var row2 = new Packages.arc.scene.ui.layout.Table();
    ui.btnMode = makeButton("顺序播放", function(){ openModeDialog(); }, 128, 38, 0.9);
    ui.btnVolDown = makeButton("音量-", function(){ changeVolume(-0.1); }, 78, 38, 0.85);
    ui.btnVolUp = makeButton("音量+", function(){ changeVolume(0.1); }, 78, 38, 0.85);
    ui.btnStop = makeButton("停止", function(){ stopPlayback(); }, 72, 38, 0.85);
    row2.add(ui.btnMode).size(128, 38).pad(2);
    row2.add(ui.btnVolDown).size(78, 38).pad(2);
    row2.add(ui.btnVolUp).size(78, 38).pad(2);
    row2.add(ui.btnStop).size(72, 38).pad(2);
    cont.add(row2).pad(2).row();

    ui.head = new Packages.arc.scene.ui.Label("本地目录 kf · 共 0 首");
    try { ui.head.setColor(Packages.mindustry.graphics.Pal.lightishGray); ui.head.setFontScale(0.9); } catch(e){}
    cont.add(ui.head).left().padLeft(6).padTop(4).padBottom(2).row();

    ui.listTable = new Packages.arc.scene.ui.layout.Table();
    ui.listTable.top();
    try { ui.listTable.defaults().pad(2); } catch(e){}
    cont.pane(ui.listTable).width(492).height(132).pad(4).row();

    ui.btnRefresh = makeButton("刷新列表", function(){ refreshPlaylist(); }, 140, 38, 0.9);
    var row3 = new Packages.arc.scene.ui.layout.Table();
    row3.add(ui.btnRefresh).size(140, 38).pad(2);
    cont.add(row3).padTop(2).row();

    try { musicDialog.addCloseButton(); } catch(e){}
    return musicDialog;
}

function refreshUI(){
    if(ui == null || musicDialog == null) return;
    var name = "未播放";
    var pos = 0, dur = 0;
    if(currentIndex >= 0 && currentIndex < playlist.length){
        try { name = String(playlist[currentIndex].getName()); } catch(e){}
        if(player != null){
            try { pos = player.getCurrentPosition(); } catch(e){}
            try { dur = player.getDuration(); } catch(e){}
            if(dur < 0) dur = 0;
        }
    }
    try { ui.now.setText(name); } catch(e){}
    try { ui.time.setText(fmtTime(pos) + " / " + fmtTime(dur) + "   音量 " + Math.round(musicVolume * 100) + "%"); } catch(e){}
    try { ui.btnPlay.setText(wantPlaying ? "暂停" : "播放"); } catch(e){}
    try { ui.btnMode.setText(modeTitle(currentMode())); } catch(e){}
    try { updateModeButtons(); } catch(e){}
    if(ui.trackLabels != null){
        for(var i = 0; i < ui.trackLabels.length; i++){
            try {
                ui.trackLabels[i].setColor(i == currentIndex ? Packages.mindustry.graphics.Pal.accent : Packages.arc.graphics.Color.white);
            } catch(e){}
        }
    }
}

function updateTimeUI(){
    if(ui == null || player == null || currentIndex < 0 || currentIndex >= playlist.length) return;
    var pos = 0, dur = 0;
    try { pos = player.getCurrentPosition(); } catch(e){}
    try { dur = player.getDuration(); } catch(e){}
    if(dur < 0) dur = 0;
    try {
        ui.time.setText(fmtTime(pos) + " / " + fmtTime(dur) + "   音量 " + Math.round(musicVolume * 100) + "%");
    } catch(e){}
}

function checkCompletion(){
    if(!wantPlaying || player == null) return;
    if(currentIndex < 0 || currentIndex >= playlist.length) return;
    var now = Packages.java.lang.System.currentTimeMillis();
    if(now - lastStartMs < 800) return;
    var playing = false;
    try { playing = player.isPlaying(); } catch(e){ return; }
    if(playing) return;
    if(repeatMode == 1){
        try { player.start(); lastStartMs = now; } catch(e){}
        return;
    }
    var n = nextIndex(true);
    if(n >= 0){
        playIndex(n);
    } else {
        wantPlaying = false;
        try { player.seekTo(0); } catch(e){}
        refreshUI();
    }
}

function openMusicDialog(){
    try {
        if(musicDialog == null) buildDialog();
        refreshPlaylist();
        musicDialog.show();
        refreshUI();
    } catch(e){
        toast("打开音乐播放器失败: " + e);
    }
}

function hasMusicButton(cont){
    try {
        var cells = cont.getCells();
        var n = 0;
        try { n = cells.size; } catch(e){ n = 0; }
        for(var i = 0; i < n; i++){
            try {
                var cell = cells.get(i);
                if(cell == null) continue;
                var w = cell.get();
                if(w == null) continue;
                var txt = null;
                try { txt = w.getText(); } catch(e){}
                if(txt != null && String(txt.toString()).indexOf("音乐") >= 0) return true;
            } catch(e2){}
        }
    } catch(e){}
    return false;
}

function rebuildMainMenu(){
    try {
        var mf = Vars.ui.menufrag;
        var methodName = Vars.mobile ? "buildMobile" : "buildDesktop";
        var cls = mf.getClass();
        var methods = cls.getDeclaredMethods();
        for(var i = 0; i < methods.length; i++){
            var mm = methods[i];
            if(String(mm.getName()) == methodName){
                mm.setAccessible(true);
                try {
                    var empty = Packages.java.lang.reflect.Array.newInstance(Packages.java.lang.Object, 0);
                    mm.invoke(mf, empty);
                } catch(e1){
                    mm.invoke(mf, null);
                }
                return true;
            }
        }
    } catch(e){}
    try {
        var ec = Packages.java.lang.Class.forName("mindustry.game.EventType$ResizeEvent");
        Events.fire(ec, ec.newInstance());
        return true;
    } catch(e2){}
    return false;
}

function ensureMainMenuButton(){
    if(mainMenuAdded) return;
    try {
        var mf = Vars.ui.menufrag;
        if(mf == null) return;
        mf.addButton("音乐", Packages.mindustry.gen.Icon.play, run(function(){ openMusicDialog(); }));
        mainMenuAdded = true;
        rebuildMainMenu();
    } catch(e){
        mainMenuAdded = true;
    }
}

function ensurePauseButton(){
    try {
        var paused = Vars.ui.paused;
        if(paused == null) return;
        if(!paused.isShown()) return;
        var cont = paused.cont;
        if(cont == null) return;
        if(hasMusicButton(cont)) return;
        cont.row();
        try {
            cont.button("音乐", Packages.mindustry.ui.Styles.defaultt, run(function(){ openMusicDialog(); }));
        } catch(e){
            try { cont.button("音乐", run(function(){ openMusicDialog(); })); } catch(e2){}
        }
    } catch(e){}
}

var tickFn = function(){
    try { ensureMainMenuButton(); } catch(e){}
    try { ensurePauseButton(); } catch(e){}
    try { restoreGameMusicMarkerOnce(); } catch(e){}
    try { syncGameMusic(); } catch(e){}
    var now = 0;
    try { now = Packages.java.lang.System.currentTimeMillis(); } catch(e){}
    if(now - lastTickMs < 200) return;
    lastTickMs = now;
    try { checkCompletion(); } catch(e){}
    try {
        if(musicDialog != null && musicDialog.isShown()) updateTimeUI();
    } catch(e){}
};

try { loadMode(); } catch(e){}
try { Events.run(Trigger.update, run(tickFn)); } catch(e){ try { Events.run(Trigger.update, tickFn); } catch(e2){} }
try { Events.run(Trigger.uiDrawBegin, run(tickFn)); } catch(e){ try { Events.run(Trigger.uiDrawBegin, tickFn); } catch(e2){} }
