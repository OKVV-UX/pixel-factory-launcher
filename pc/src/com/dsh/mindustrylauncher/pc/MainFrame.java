package com.dsh.mindustrylauncher.pc;

import javax.swing.*;
import javax.swing.border.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.*;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.util.*;
import java.util.List;
import java.util.TimerTask;

public class MainFrame extends JFrame{
    private final LauncherStore store;
    private final GameLauncher launcher;

    private final CardLayout cardLayout = new CardLayout();
    private final JPanel contentCards = new JPanel(cardLayout);
    private final Map<String, JScrollPane> pageScrolls = new HashMap<>();
    private final List<NavButton> navButtons = new ArrayList<>();
    private final String[] TAB_IDS = {"instances", "mods", "graphics", "diag", "settings"};
    private final String[] TAB_LABELS = {"实例", "模组", "图形", "诊断", "设置"};
    private int currentTab = 0;

    // toast
    private JPanel toastWrap;
    private JLabel toastLabel;
    private javax.swing.Timer toastTimer;

    // instances page
    private JPanel instBody;
    private JPanel instBodyWrap;
    private Ui.FlatButton currentInstanceBtn;
    private Ui.FlatButton launchBtn;
    private Ui.FlatButton stopBtn;

    // mods page
    private JPanel modsListPanel;
    private JLabel modsSubLabel;
    private JCheckBox isolationBoxMods;
    private final Set<String> expandedMods = new HashSet<>();

    // graphics page
    private JPanel graphicsBody;
    private final Map<String, Component> gfxControls = new LinkedHashMap<>();

    // diag page
    private JPanel diagBody;
    private JComboBox<String> diagCombo;
    private JTextArea diagLogArea;
    private final List<File> diagLogFiles = new ArrayList<>();
    private int diagLogSel = 0;
    private String diagReportText = "";

    // settings page
    private JTextField javaField;
    private JTextField memField;
    private JTextField jvmField;
    private JTextField gameArgsField;
    private JLabel javaHint;
    private JCheckBox useSystemBox;
    private JLabel dataDirLabel;
    private JCheckBox versionIsolationBox;

    private boolean wasRunning = false;
    private String lastActiveId = "";

    public MainFrame(){
        store = new LauncherStore();
        launcher = new GameLauncher(store);
        setTitle(Util.APP_NAME + " " + Util.APP_VERSION);
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        setSize(1180, 760);
        setMinimumSize(new Dimension(980, 640));
        setLocationRelativeTo(null);
        try{
            BufferedImage ico = Ui.loadResImage("/pc_res/icon.png");
            if(ico != null) setIconImage(ico);
        }catch(Throwable ignored){}
        addWindowListener(new WindowAdapter(){
            public void windowClosing(WindowEvent e){
                store.save();
                dispose();
                System.exit(0);
            }
        });

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Ui.BG);
        root.add(buildSidebar(), BorderLayout.WEST);

        JPanel right = new JPanel(new BorderLayout());
        right.setBackground(Ui.BG);
        contentCards.setBackground(Ui.BG);
        contentCards.add(buildInstancesPage(), TAB_IDS[0]);
        contentCards.add(buildModsPage(), TAB_IDS[1]);
        contentCards.add(buildGraphicsPage(), TAB_IDS[2]);
        contentCards.add(buildDiagPage(), TAB_IDS[3]);
        contentCards.add(buildSettingsPage(), TAB_IDS[4]);
        right.add(contentCards, BorderLayout.CENTER);
        right.add(buildToast(), BorderLayout.SOUTH);
        root.add(right, BorderLayout.CENTER);
        setContentPane(root);

        selectTab(0);

        javax.swing.Timer poll = new javax.swing.Timer(800, e -> pollRunningState());
        poll.setRepeats(true);
        poll.start();
    }

    // ---------- sidebar ----------

    private JPanel buildSidebar(){
        JPanel side = new JPanel(new BorderLayout());
        side.setBackground(Ui.PANEL);
        side.setPreferredSize(new Dimension(200, 0));
        side.setBorder(new MatteBorder(0, 0, 0, 1, Ui.BORDER));

        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        top.add(new BrandPanel(), BorderLayout.CENTER);
        side.add(top, BorderLayout.NORTH);

        JPanel nav = new JPanel();
        nav.setOpaque(false);
        nav.setLayout(new BoxLayout(nav, BoxLayout.Y_AXIS));
        nav.setBorder(new EmptyBorder(10, 10, 10, 10));
        for(int i = 0; i < TAB_LABELS.length; i++){
            final int idx = i;
            NavButton b = new NavButton(TAB_LABELS[i]);
            b.addActionListener(e -> selectTab(idx));
            nav.add(b);
            nav.add(Ui.vspace(6));
            navButtons.add(b);
        }
        side.add(nav, BorderLayout.CENTER);

        JLabel ver = Ui.subLabel("PC 版 " + Util.APP_VERSION);
        ver.setBorder(new EmptyBorder(0, 16, 14, 8));
        side.add(ver, BorderLayout.SOUTH);
        return side;
    }

    private static class NavButton extends JButton{
        boolean active;
        boolean hover;
        NavButton(String text){
            super(text);
            setOpaque(false);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setHorizontalAlignment(SwingConstants.LEFT);
            setFont(Ui.font(14.5f, false));
            setForeground(Ui.TEXT);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
            setPreferredSize(new Dimension(180, 42));
            setBorder(new EmptyBorder(0, 18, 0, 12));
            addMouseListener(new MouseAdapter(){
                public void mouseEntered(MouseEvent e){ hover = true; repaint(); }
                public void mouseExited(MouseEvent e){ hover = false; repaint(); }
            });
        }
        void setActive(boolean a){ active = a; setFont(Ui.font(14.5f, a)); repaint(); }
        protected void paintComponent(Graphics g){
            Graphics2D g2 = (Graphics2D)g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            if(active){
                g2.setColor(Ui.ACCENT);
                g2.fill(new RoundRectangle2D.Float(0, 0, w, h, 9, 9));
            }else if(hover){
                g2.setColor(Ui.PANEL2);
                g2.fill(new RoundRectangle2D.Float(0, 0, w, h, 9, 9));
            }
            g2.setColor(active ? Color.BLACK : Ui.TEXT);
            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            int ty = (h + fm.getAscent() - fm.getDescent()) / 2;
            g2.drawString(getText(), 18, ty);
            g2.dispose();
        }
    }

    private static class BrandPanel extends JComponent{
        final BufferedImage logo;
        BrandPanel(){
            logo = Ui.loadResImage("/pc_res/logo.png");
            setPreferredSize(new Dimension(200, 150));
        }
        protected void paintComponent(Graphics g){
            Graphics2D g2 = (Graphics2D)g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth();
            if(logo != null){
                int lw = 152;
                int lh = Math.max(1, logo.getHeight() * lw / Math.max(1, logo.getWidth()));
                if(lh > 92){
                    lh = 92;
                    lw = Math.max(1, logo.getWidth() * lh / Math.max(1, logo.getHeight()));
                }
                g2.drawImage(logo, (w - lw) / 2, 30 + (92 - lh) / 2, lw, lh, null);
            }
            String sub = "LAUNCHER";
            Font f = Ui.techFont(16);
            g2.setFont(f);
            FontMetrics fm = g2.getFontMetrics();
            int sw = fm.stringWidth(sub);
            int sx = (w - sw) / 2;
            int sy = 118;
            g2.setColor(new Color(0x20242a));
            g2.drawString(sub, sx, sy + 1);
            g2.setColor(Color.WHITE);
            g2.drawString(sub, sx, sy);
            g2.dispose();
        }
    }

    // ---------- toast ----------

    private JPanel buildToast(){
        toastWrap = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 6));
        toastWrap.setBackground(Ui.BG);
        toastWrap.setVisible(false);
        Ui.RoundedPanel pill = new Ui.RoundedPanel(new FlowLayout(FlowLayout.CENTER, 14, 7), Ui.PANEL2, Ui.BORDER, 18);
        toastLabel = Ui.label("", 13, false);
        pill.add(toastLabel);
        toastWrap.add(pill);
        return toastWrap;
    }

    public void toast(String msg){
        if(toastLabel == null) return;
        toastLabel.setText(msg == null ? "" : msg);
        toastWrap.setVisible(true);
        toastWrap.revalidate();
        if(toastTimer != null) toastTimer.stop();
        toastTimer = new javax.swing.Timer(2600, e -> {
            toastWrap.setVisible(false);
            toastWrap.revalidate();
        });
        toastTimer.setRepeats(false);
        toastTimer.start();
    }

    // ---------- tab handling ----------

    private void selectTab(int idx){
        currentTab = idx;
        cardLayout.show(contentCards, TAB_IDS[idx]);
        for(int i = 0; i < navButtons.size(); i++){
            navButtons.get(i).setActive(i == idx);
        }
        refreshPage(idx);
        final JScrollPane sp = pageScrolls.get(TAB_IDS[idx]);
        if(sp != null){
            SwingUtilities.invokeLater(new Runnable(){
                public void run(){ sp.getVerticalScrollBar().setValue(0); }
            });
        }
    }

    private void refreshPage(int idx){
        if(idx == 0){
            refreshInstancesBody();
            refreshInstanceFooter();
        }else if(idx == 1){
            refreshMods();
        }else if(idx == 2){
            refreshGraphics();
        }else if(idx == 3){
            refreshDiag();
        }else if(idx == 4){
            refreshSettings();
        }
    }

    private void refreshActivePage(){
        refreshPage(currentTab);
    }

    // ---------- instances page ----------

    private JPanel buildInstancesPage(){
        JPanel page = new JPanel(new BorderLayout());
        page.setBackground(Ui.BG);

        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.setBorder(new EmptyBorder(16, 20, 10, 20));
        header.add(Ui.titleLabel("实例"), BorderLayout.WEST);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        Ui.FlatButton steamBtn = Ui.button("自动检测 Steam 安装");
        steamBtn.addActionListener(e -> autoDetectSteam());
        Ui.FlatButton importBtn = Ui.primaryButton("导入游戏 JAR");
        importBtn.addActionListener(e -> importGameJar());
        actions.add(steamBtn);
        actions.add(importBtn);
        header.add(actions, BorderLayout.EAST);
        page.add(header, BorderLayout.NORTH);

        instBody = new JPanel();
        instBody.setLayout(new BoxLayout(instBody, BoxLayout.Y_AXIS));
        instBody.setBackground(Ui.BG);
        instBody.setBorder(new EmptyBorder(4, 20, 10, 20));
        instBodyWrap = new JPanel(new BorderLayout());
        instBodyWrap.setBackground(Ui.BG);
        instBodyWrap.add(instBody, BorderLayout.NORTH);
        JScrollPane sp = Ui.scroll(instBodyWrap);
        pageScrolls.put(TAB_IDS[0], sp);
        page.add(sp, BorderLayout.CENTER);

        JPanel bottom = new JPanel(new BorderLayout());
        bottom.setBackground(Ui.BG);
        bottom.setBorder(new CompoundBorder(new MatteBorder(1, 0, 0, 0, Ui.BORDER), new EmptyBorder(10, 20, 12, 20)));
        JPanel rightBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rightBtns.setOpaque(false);
        currentInstanceBtn = Ui.button("当前实例：无");
        currentInstanceBtn.addActionListener(e -> switchInstanceDialog());
        stopBtn = Ui.dangerButton("停止");
        stopBtn.setVisible(false);
        stopBtn.addActionListener(e -> stopActiveGame());
        launchBtn = Ui.primaryButton("启动");
        launchBtn.setFont(Ui.font(15, true));
        launchBtn.padX = 26;
        launchBtn.padY = 9;
        launchBtn.addActionListener(e -> launchActiveGame());
        rightBtns.add(currentInstanceBtn);
        rightBtns.add(stopBtn);
        rightBtns.add(launchBtn);
        bottom.add(rightBtns, BorderLayout.EAST);
        page.add(bottom, BorderLayout.SOUTH);

        return page;
    }

    private void refreshInstancesBody(){
        if(instBody == null) return;
        instBody.removeAll();
        LauncherStore.Instance ins = store.active();
        if(ins == null){
            Ui.RoundedPanel card = new Ui.RoundedPanel(new BorderLayout(), Ui.PANEL, Ui.BORDER, 10);
            card.setBorder(new EmptyBorder(26, 22, 26, 22));
            JPanel inner = new JPanel();
            inner.setOpaque(false);
            inner.setLayout(new BoxLayout(inner, BoxLayout.Y_AXIS));
            inner.add(Ui.label("还没有游戏实例", 17, true));
            inner.add(Ui.vspace(8));
            JTextArea ta = Ui.textArea("点击右上角“导入游戏 JAR”，选择 PC 版 Mindustry 的 .jar 文件（例如 Mindustry.jar）。\n也可以点击“自动检测 Steam 安装”，让启动器自动在常见 Steam 目录中查找 Mindustry。", true, false, null);
            ta.setFont(Ui.font(13.5f, false));
            inner.add(ta);
            inner.add(Ui.vspace(14));
            JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
            row.setOpaque(false);
            Ui.FlatButton b = Ui.primaryButton("导入游戏 JAR");
            b.addActionListener(e -> importGameJar());
            row.add(b);
            inner.add(row);
            card.add(inner, BorderLayout.CENTER);
            card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 240));
            card.setAlignmentX(Component.LEFT_ALIGNMENT);
            instBody.add(card);
            instBody.revalidate();
            instBody.repaint();
            return;
        }

        boolean running = launcher.isRunning(ins.id);
        File jar = ins.jarFile();
        boolean jarOk = jar.isFile();
        File dataDir = store.dataDir(ins);

        Ui.RoundedPanel card = new Ui.RoundedPanel(new BorderLayout(), Ui.PANEL, Ui.BORDER, 10);
        card.setBorder(new EmptyBorder(18, 20, 16, 20));
        JPanel inner = new JPanel();
        inner.setOpaque(false);
        inner.setLayout(new BoxLayout(inner, BoxLayout.Y_AXIS));

        JPanel titleRow = new JPanel(new BorderLayout());
        titleRow.setOpaque(false);
        JLabel name = Ui.label(ins.name == null || ins.name.isEmpty() ? ins.id : ins.name, 20, true);
        titleRow.add(name, BorderLayout.WEST);
        JPanel badges = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        badges.setOpaque(false);
        if(running){
            badges.add(Ui.badge("运行中", Ui.GREEN));
        }else if(!jarOk){
            badges.add(Ui.badge("JAR 缺失", Ui.RED));
        }else{
            badges.add(Ui.badge("就绪", Ui.BLUE));
        }
        badges.add(Ui.badge(ins.useSystemData ? "系统默认数据目录" : "实例隔离数据目录", Ui.BORDER));
        titleRow.add(badges, BorderLayout.CENTER);
        inner.add(titleRow);
        inner.add(Ui.vspace(14));

        inner.add(infoRow("游戏 JAR", jar.getAbsolutePath(), jarOk ? null : "文件不存在"));
        inner.add(infoRow("版本 / 构建", (ins.version == null || ins.version.isEmpty()) ? "未知（可点击下方“修改版本号”）" : ins.version, null));
        inner.add(infoRow("数据目录", dataDir.getAbsolutePath() + (dataDir.isDirectory() ? "" : "（尚未创建，启动时自动创建）"), null));
        inner.add(infoRow("运行状态", running ? "运行中" : "未运行", null));
        inner.add(Ui.vspace(12));
        inner.add(Ui.hline());
        inner.add(Ui.vspace(10));

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        actions.setOpaque(false);
        Ui.FlatButton rename = Ui.button("重命名").small();
        rename.addActionListener(e -> renameInstance(ins));
        Ui.FlatButton editVer = Ui.button("修改版本号").small();
        editVer.addActionListener(e -> editVersion(ins));
        Ui.FlatButton openJar = Ui.button("打开游戏目录").small();
        openJar.addActionListener(e -> openFolder(jar.getParentFile()));
        Ui.FlatButton openData = Ui.button("打开数据目录").small();
        openData.addActionListener(e -> openFolder(dataDir));
        Ui.FlatButton del = Ui.dangerButton("删除当前实例").small();
        del.addActionListener(e -> deleteInstance(ins));
        actions.add(rename);
        actions.add(editVer);
        actions.add(openJar);
        actions.add(openData);
        actions.add(del);
        inner.add(actions);

        card.add(inner, BorderLayout.CENTER);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 400));
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        instBody.add(card);
        instBody.revalidate();
        instBody.repaint();
    }

    private JPanel infoRow(String key, String value, String warn){
        JPanel row = new JPanel(new BorderLayout(10, 0));
        row.setOpaque(false);
        row.setBorder(new EmptyBorder(4, 0, 4, 0));
        JLabel k = Ui.subLabel(key);
        k.setPreferredSize(new Dimension(110, 20));
        row.add(k, BorderLayout.WEST);
        JLabel v = Ui.label(value == null ? "" : value, 13, false);
        v.setToolTipText(value);
        row.add(v, BorderLayout.CENTER);
        if(warn != null && !warn.isEmpty()){
            JPanel w = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
            w.setOpaque(false);
            w.add(Ui.badge(warn, Ui.RED));
            row.add(w, BorderLayout.EAST);
        }
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
        return row;
    }

    private void refreshInstanceFooter(){
        if(currentInstanceBtn == null) return;
        LauncherStore.Instance ins = store.active();
        boolean running = ins != null && launcher.isRunning(ins.id);
        currentInstanceBtn.setText("当前实例：" + (ins == null ? "无" : ins.name));
        currentInstanceBtn.setEnabled(ins != null);
        launchBtn.setEnabled(ins != null && !running);
        launchBtn.setText(running ? "运行中…" : "启动");
        stopBtn.setVisible(running);
        if(!wasRunning && running){
            refreshInstancesBody();
        }
        if(wasRunning && !running){
            Integer code = launcher.pollExit(ins == null ? lastActiveId : ins.id);
            toast("游戏已退出" + (code == null ? "" : "，退出码: " + code));
            refreshInstancesBody();
        }
        wasRunning = running;
        lastActiveId = ins == null ? "" : ins.id;
    }

    private void pollRunningState(){
        if(currentTab == 0){
            LauncherStore.Instance ins = store.active();
            boolean running = ins != null && launcher.isRunning(ins.id);
            if(running != wasRunning || (ins != null && !ins.id.equals(lastActiveId))){
                refreshInstanceFooter();
            }else if(running){
                // still running, keep button state fresh
                if(launchBtn != null && launchBtn.isEnabled()) refreshInstanceFooter();
            }
        }else{
            // Detect exit while on other pages; toasts only
            LauncherStore.Instance ins = store.active();
            boolean running = ins != null && launcher.isRunning(ins.id);
            if(wasRunning && !running){
                Integer code = launcher.pollExit(ins == null ? lastActiveId : ins.id);
                toast("游戏已退出" + (code == null ? "" : "，退出码: " + code));
                wasRunning = false;
            }
        }
    }

    private void importGameJar(){
        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle("选择 Mindustry 游戏 JAR");
        fc.setFileFilter(new FileNameExtensionFilter("Mindustry JAR (*.jar)", "jar"));
        File last = store.active() == null ? null : store.active().jarFile().getParentFile();
        if(last != null && last.isDirectory()) fc.setCurrentDirectory(last);
        if(fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        File f = fc.getSelectedFile();
        if(!f.isFile()) return;
        if(!LauncherStore.looksLikeMindustryJar(f)){
            boolean ok = Dialogs.confirm(this, "确认导入", "这个文件看起来不像 PC 版 Mindustry 的 JAR（未找到 mindustry 相关类）。\n仍然要导入吗？", "仍然导入");
            if(!ok) return;
        }
        try{
            LauncherStore.Instance ins = store.addInstance(f);
            toast("已导入实例：" + ins.name);
            refreshPage(0);
        }catch(IOException ex){
            Dialogs.message(this, "导入失败", String.valueOf(ex.getMessage()));
        }
    }

    private void autoDetectSteam(){
        List<File> candidates = new ArrayList<>();
        String home = System.getProperty("user.home", "");
        if(Util.isWindows()){
            String pf = System.getenv("ProgramFiles");
            String pf86 = System.getenv("ProgramFiles(x86)");
            String[] bases = {pf, pf86, "C:\\Program Files", "C:\\Program Files (x86)"};
            for(String b : bases){
                if(b == null) continue;
                candidates.add(new File(b, "Steam/steamapps/common/Mindustry"));
                candidates.add(new File(b, "SteamLibrary/steamapps/common/Mindustry"));
            }
        }else if(Util.isMac()){
            candidates.add(new File(home, "Library/Application Support/Steam/steamapps/common/Mindustry"));
        }else{
            candidates.add(new File(home, ".steam/steam/steamapps/common/Mindustry"));
            candidates.add(new File(home, ".local/share/Steam/steamapps/common/Mindustry"));
            candidates.add(new File(home, ".var/app/com.valvesoftware.Steam/.local/share/Steam/steamapps/common/Mindustry"));
        }
        File found = null;
        for(File dir : candidates){
            if(dir == null || !dir.isDirectory()) continue;
            File jar = new File(dir, "Mindustry.jar");
            if(jar.isFile()){ found = jar; break; }
            File[] list = dir.listFiles();
            if(list != null){
                for(File f : list){
                    String ln = f.getName().toLowerCase(Locale.ROOT);
                    if(f.isFile() && ln.endsWith(".jar") && LauncherStore.looksLikeMindustryJar(f)){
                        found = f;
                        break;
                    }
                }
            }
            if(found != null) break;
        }
        if(found == null){
            Dialogs.message(this, "自动检测", "未在常见 Steam 目录中找到 Mindustry。\n请点击“导入游戏 JAR”手动选择 Mindustry.jar（通常在 Steam 的 steamapps/common/Mindustry 目录）。");
            return;
        }
        try{
            LauncherStore.Instance ins = store.addInstance(found);
            toast("已自动检测并导入：" + ins.name);
            refreshPage(0);
        }catch(IOException ex){
            Dialogs.message(this, "导入失败", String.valueOf(ex.getMessage()));
        }
    }

    private void renameInstance(LauncherStore.Instance ins){
        String v = Dialogs.input(this, "重命名实例", "实例名称：", ins.name);
        if(v == null) return;
        v = v.trim();
        if(v.isEmpty()){
            Dialogs.message(this, "提示", "实例名称不能为空");
            return;
        }
        ins.name = v;
        store.save();
        refreshPage(0);
    }

    private void editVersion(LauncherStore.Instance ins){
        String v = Dialogs.input(this, "修改版本号", "游戏版本 / 构建号（例如 135.2、146、153、160.7，用于模组版本隔离）：", ins.version);
        if(v == null) return;
        ins.version = v.trim();
        store.save();
        toast("版本号已更新为：" + (ins.version.isEmpty() ? "未知" : ins.version));
        refreshPage(0);
    }

    private void deleteInstance(LauncherStore.Instance ins){
        boolean ok = Dialogs.confirm(this, "删除实例", "确定要删除实例“" + ins.name + "”吗？\n\n将删除启动器里记录的实例和它的隔离数据目录；不会删除原始游戏 JAR。" + (launcher.isRunning(ins.id) ? "\n\n注意：游戏正在运行中，建议先停止游戏。" : ""), "删除");
        if(!ok) return;
        if(launcher.isRunning(ins.id)) launcher.stop(ins.id);
        store.removeInstance(ins.id);
        expandedMods.clear();
        toast("已删除实例：" + ins.name);
        refreshPage(0);
    }

    private void switchInstanceDialog(){
        List<LauncherStore.Instance> list = store.instances;
        if(list.isEmpty()){
            Dialogs.message(this, "切换实例", "还没有实例，请先导入游戏 JAR。");
            return;
        }
        String[] keys = new String[list.size()];
        String[] labels = new String[list.size()];
        String[] subs = new String[list.size()];
        int selected = -1;
        for(int i = 0; i < list.size(); i++){
            LauncherStore.Instance ins = list.get(i);
            keys[i] = ins.id;
            labels[i] = ins.name;
            String ver = ins.version == null || ins.version.isEmpty() ? "版本未知" : "版本 " + ins.version;
            subs[i] = ver + " · " + ins.jar;
            if(ins.id.equals(store.activeId)) selected = i;
        }
        int idx = Dialogs.choose(this, "切换当前实例", keys, labels, subs, selected);
        if(idx < 0) return;
        LauncherStore.Instance ins = list.get(idx);
        store.setActive(ins.id);
        expandedMods.clear();
        wasRunning = launcher.isRunning(ins.id);
        lastActiveId = ins.id;
        toast("已切换到实例：" + ins.name);
        refreshPage(0);
    }

    private void launchActiveGame(){
        LauncherStore.Instance ins = store.active();
        if(ins == null){
            Dialogs.message(this, "启动", "还没有实例，请先导入游戏 JAR。");
            return;
        }
        if(launcher.isRunning(ins.id)){
            toast("游戏已经在运行中");
            return;
        }
        try{
            launcher.launch(ins);
            wasRunning = true;
            lastActiveId = ins.id;
            toast("已启动：" + ins.name + "（" + (ins.useSystemData ? "系统默认数据目录" : "实例隔离数据目录") + "）");
            refreshPage(0);
        }catch(Throwable t){
            Dialogs.message(this, "启动失败", "无法启动游戏：\n" + t.getMessage() + "\n\n请检查：\n1. 游戏 JAR 是否存在\n2. Java 路径是否正确（设置页可修改）\n3. 如使用隔离数据目录，是否有写入权限");
        }
    }

    private void stopActiveGame(){
        LauncherStore.Instance ins = store.active();
        if(ins == null) return;
        if(!launcher.isRunning(ins.id)) return;
        boolean ok = Dialogs.confirm(this, "停止游戏", "确定要强制停止正在运行的游戏“" + ins.name + "”吗？\n未保存的游戏进度可能会丢失。", "停止游戏");
        if(!ok) return;
        launcher.stop(ins.id);
        toast("已停止游戏");
        wasRunning = false;
        launcher.pollExit(ins.id);
        refreshPage(0);
    }

    // ---------- mods page ----------

    private JPanel buildModsPage(){
        JPanel page = new JPanel(new BorderLayout());
        page.setBackground(Ui.BG);

        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.setBorder(new EmptyBorder(16, 20, 10, 20));
        JPanel left = new JPanel();
        left.setOpaque(false);
        left.setLayout(new BoxLayout(left, BoxLayout.Y_AXIS));
        left.add(Ui.titleLabel("模组"));
        modsSubLabel = Ui.subLabel("");
        left.add(Ui.vspace(4));
        left.add(modsSubLabel);
        header.add(left, BorderLayout.WEST);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        isolationBoxMods = Ui.checkBox("版本隔离", store.versionIsolation);
        isolationBoxMods.addActionListener(e -> {
            store.versionIsolation = isolationBoxMods.isSelected();
            store.save();
            refreshMods();
        });
        Ui.FlatButton refreshBtn = Ui.button("刷新");
        refreshBtn.addActionListener(e -> refreshMods());
        Ui.FlatButton openBtn = Ui.button("打开模组目录");
        openBtn.addActionListener(e -> {
            LauncherStore.Instance ins = store.active();
            if(ins == null) return;
            openFolder(ModManager.modsDir(store.dataDir(ins)));
        });
        Ui.FlatButton importBtn = Ui.primaryButton("导入模组");
        importBtn.addActionListener(e -> importModsDialog());
        actions.add(isolationBoxMods);
        actions.add(openBtn);
        actions.add(refreshBtn);
        actions.add(importBtn);
        header.add(actions, BorderLayout.EAST);
        page.add(header, BorderLayout.NORTH);

        modsListPanel = new JPanel();
        modsListPanel.setLayout(new BoxLayout(modsListPanel, BoxLayout.Y_AXIS));
        modsListPanel.setBackground(Ui.BG);
        modsListPanel.setBorder(new EmptyBorder(4, 20, 16, 20));
        JPanel wrap = new JPanel(new BorderLayout());
        wrap.setBackground(Ui.BG);
        wrap.add(modsListPanel, BorderLayout.NORTH);
        JScrollPane msp = Ui.scroll(wrap);
        pageScrolls.put(TAB_IDS[1], msp);
        page.add(msp, BorderLayout.CENTER);
        return page;
    }

    private void refreshMods(){
        if(modsListPanel == null) return;
        modsListPanel.removeAll();
        LauncherStore.Instance ins = store.active();
        if(isolationBoxMods != null) isolationBoxMods.setSelected(store.versionIsolation);
        if(ins == null){
            modsSubLabel.setText("请先在“实例”页导入并选择一个实例");
            modsListPanel.add(emptyCard("还没有实例", "请先在“实例”页导入游戏 JAR。"));
            modsListPanel.revalidate();
            modsListPanel.repaint();
            return;
        }
        File dataDir = store.dataDir(ins);
        File modsDir = ModManager.modsDir(dataDir);
        modsSubLabel.setText("实例：" + ins.name + " · 版本：" + (ins.version == null || ins.version.isEmpty() ? "未知" : ins.version) + " · 模组目录：" + modsDir.getAbsolutePath());
        modsSubLabel.setToolTipText(modsDir.getAbsolutePath());
        int[] hidden = {0};
        List<ModManager.ModInfo> mods = ModManager.list(dataDir, ins.version, store.versionIsolation, hidden);
        if(hidden[0] > 0){
            JLabel note = Ui.subLabel("版本隔离已开启，隐藏了 " + hidden[0] + " 个不兼容当前实例版本的模组（可在右上角关闭“版本隔离”）。");
            note.setBorder(new EmptyBorder(0, 0, 8, 0));
            note.setAlignmentX(Component.LEFT_ALIGNMENT);
            modsListPanel.add(note);
        }
        if(mods.isEmpty()){
            modsListPanel.add(emptyCard("模组目录为空", "点击右上角“导入模组”，把 .zip / .jar 模组文件复制到当前实例的模组目录。\n也可以手动把模组放进上面的目录后点“刷新”。"));
        }else{
            for(ModManager.ModInfo m : mods){
                modsListPanel.add(buildModCard(dataDir, ins, m));
                modsListPanel.add(Ui.vspace(8));
            }
        }
        modsListPanel.revalidate();
        modsListPanel.repaint();
    }

    private JPanel emptyCard(String title, String body){
        Ui.RoundedPanel card = new Ui.RoundedPanel(new BorderLayout(), Ui.PANEL, Ui.BORDER, 10);
        card.setBorder(new EmptyBorder(20, 18, 20, 18));
        JPanel inner = new JPanel();
        inner.setOpaque(false);
        inner.setLayout(new BoxLayout(inner, BoxLayout.Y_AXIS));
        inner.add(Ui.label(title, 15, true));
        inner.add(Ui.vspace(6));
        inner.add(Ui.subLabel(body.replace("\n", "<br>")));
        JTextArea ta = Ui.textArea(body, true, false, null);
        ta.setFont(Ui.font(13, false));
        inner.add(ta);
        card.add(inner, BorderLayout.CENTER);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 160));
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        return card;
    }

    private JPanel buildModCard(File dataDir, LauncherStore.Instance ins, final ModManager.ModInfo m){
        final String key = m.fileName;
        final boolean expanded = expandedMods.contains(key);
        Ui.RoundedPanel card = new Ui.RoundedPanel(new BorderLayout(), Ui.PANEL, expanded ? Ui.ACCENT : Ui.BORDER, 10);
        card.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel body = new JPanel();
        body.setOpaque(false);
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));

        JPanel top = new JPanel(new BorderLayout(10, 0));
        top.setOpaque(false);
        top.setBorder(new EmptyBorder(12, 12, 10, 12));
        top.add(Ui.avatar(m.iconBytes, m.cleanName(), 48), BorderLayout.WEST);

        JPanel center = new JPanel();
        center.setOpaque(false);
        center.setLayout(new BoxLayout(center, BoxLayout.Y_AXIS));
        JPanel nameRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        nameRow.setOpaque(false);
        nameRow.add(Ui.label(m.cleanName(), 14.5f, true));
        if(m.version != null && !m.version.isEmpty()){
            JPanel badgeWrap = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
            badgeWrap.setOpaque(false);
            badgeWrap.add(Ui.badge("v" + m.version, Ui.BORDER));
            badgeWrap.add(Ui.badge(m.java ? "代码模组" : "脚本/内容模组", Ui.BORDER));
            if(!m.compatible) badgeWrap.add(Ui.badge("不兼容", Ui.RED));
            if(!m.effectiveEnabled()) badgeWrap.add(Ui.badge("已禁用", Ui.ACCENT));
            nameRow.add(badgeWrap);
        }else{
            JPanel badgeWrap = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
            badgeWrap.setOpaque(false);
            badgeWrap.add(Ui.badge(m.java ? "代码模组" : "脚本/内容模组", Ui.BORDER));
            if(!m.compatible) badgeWrap.add(Ui.badge("不兼容", Ui.RED));
            if(!m.effectiveEnabled()) badgeWrap.add(Ui.badge("已禁用", Ui.ACCENT));
            nameRow.add(badgeWrap);
        }
        center.add(nameRow);
        String author = Util.cleanMcText(m.author == null || m.author.isEmpty() ? "未知" : m.author);
        center.add(Ui.subLabel("作者：" + author + " · 文件：" + m.fileName + " · " + Util.fmtBytes(m.size)));
        top.add(center, BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        actions.setOpaque(false);
        Ui.FlatButton detailBtn = Ui.button(expanded ? "收起" : "详情").small();
        detailBtn.addActionListener(e -> {
            if(expanded) expandedMods.remove(key);
            else expandedMods.add(key);
            refreshMods();
        });
        final boolean enabled = m.effectiveEnabled();
        Ui.FlatButton toggleBtn;
        if(enabled){
            toggleBtn = Ui.button("禁用").small();
        }else{
            toggleBtn = Ui.primaryButton("启用").small();
        }
        toggleBtn.addActionListener(e -> toggleMod(dataDir, m, !enabled));
        Ui.FlatButton delBtn = Ui.dangerButton("删除").small();
        delBtn.addActionListener(e -> deleteMod(dataDir, m));
        actions.add(detailBtn);
        actions.add(toggleBtn);
        actions.add(delBtn);
        top.add(actions, BorderLayout.EAST);
        body.add(top);

        if(expanded){
            JPanel details = new JPanel();
            details.setOpaque(false);
            details.setLayout(new BoxLayout(details, BoxLayout.Y_AXIS));
            details.setBorder(new EmptyBorder(0, 14, 12, 14));
            details.add(Ui.hline());
            details.add(Ui.vspace(8));
            String desc = Util.cleanMcText(m.description == null ? "" : m.description).trim();
            JTextArea descArea = Ui.textArea(desc.isEmpty() ? "（无简介）" : desc, true, false, null);
            descArea.setFont(Ui.font(13, false));
            descArea.setAlignmentX(Component.LEFT_ALIGNMENT);
            details.add(descArea);
            details.add(Ui.vspace(8));
            details.add(detailLine("作者", Util.cleanMcText(m.author == null || m.author.isEmpty() ? "未知" : m.author)));
            details.add(detailLine("版本", m.version == null || m.version.isEmpty() ? "未知" : m.version));
            details.add(detailLine("类型", m.java ? "代码模组（Java / 类模组）" : "脚本或内容模组"));
            details.add(detailLine("最低游戏版本", m.minGameVersion == null || m.minGameVersion.trim().isEmpty() ? "未声明" : m.minGameVersion));
            details.add(detailLine("当前实例版本", ins.version == null || ins.version.isEmpty() ? "未知" : ins.version));
            details.add(detailLine("兼容", !m.compatible ? "不兼容（最低游戏版本高于当前实例）" : (ins.version == null || ins.version.isEmpty() ? "未知（实例版本未填写）" : "兼容")));
            details.add(detailLine("入口类", m.main == null || m.main.isEmpty() ? "无" : m.main));
            details.add(detailLine("仓库", m.repo == null || m.repo.isEmpty() ? "无" : Util.cleanMcText(m.repo)));
            details.add(detailLine("文件位置", (m.fileDisabled ? "mods-disabled/" : "mods/") + m.fileName));
            details.add(detailLine("游戏内启用键", settingDesc(m)));
            if(m.parseError != null && !m.parseError.isEmpty()){
                details.add(detailLine("解析警告", m.parseError));
            }
            body.add(details);
        }

        card.add(body, BorderLayout.CENTER);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, expanded ? 10000 : 84));
        return card;
    }

    private String settingDesc(ModManager.ModInfo m){
        if(m.name == null || m.name.isEmpty()) return "无（模组未声明名称）";
        String key = ModManager.settingKey(m.name);
        return m.gameEnabled ? key + " = true" : key + " = false（游戏内被禁用）";
    }

    private JPanel detailLine(String k, String v){
        JPanel row = new JPanel(new BorderLayout(10, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.setBorder(new EmptyBorder(2, 0, 2, 0));
        JLabel kl = Ui.subLabel(k);
        kl.setPreferredSize(new Dimension(96, 20));
        row.add(kl, BorderLayout.WEST);
        JLabel vl = Ui.label(v == null ? "" : v, 12.5f, false);
        vl.setToolTipText(v);
        row.add(vl, BorderLayout.CENTER);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        return row;
    }

    private void toggleMod(File dataDir, ModManager.ModInfo m, boolean enable){
        try{
            if(launcher.isRunning(store.activeId)){
                boolean ok = Dialogs.confirm(this, "提示", "游戏正在运行，修改模组后需要重启游戏才会生效。继续吗？", "继续");
                if(!ok) return;
            }
            ModManager.toggle(dataDir, m, enable);
            toast((enable ? "已启用：" : "已禁用：") + m.cleanName() + "（重启游戏生效）");
            refreshMods();
        }catch(Throwable t){
            Dialogs.message(this, "操作失败", String.valueOf(t.getMessage()));
        }
    }

    private void deleteMod(File dataDir, ModManager.ModInfo m){
        boolean ok = Dialogs.confirm(this, "删除模组", "确定要删除模组“" + m.cleanName() + "”吗？\n文件：" + m.fileName + "\n\n此操作会删除模组文件，无法恢复。", "删除");
        if(!ok) return;
        try{
            ModManager.delete(dataDir, m);
            expandedMods.remove(m.fileName);
            toast("已删除模组：" + m.cleanName());
            refreshMods();
        }catch(Throwable t){
            Dialogs.message(this, "删除失败", String.valueOf(t.getMessage()));
        }
    }

    private void importModsDialog(){
        LauncherStore.Instance ins = store.active();
        if(ins == null){
            Dialogs.message(this, "导入模组", "请先在“实例”页导入并选择一个实例。");
            return;
        }
        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle("选择模组文件（可多选 .zip / .jar）");
        fc.setMultiSelectionEnabled(true);
        fc.setFileFilter(new FileNameExtensionFilter("Mindustry 模组 (*.zip, *.jar)", "zip", "jar"));
        if(fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        File[] files = fc.getSelectedFiles();
        if(files == null || files.length == 0) return;
        File dataDir = store.dataDir(ins);
        int okCount = 0;
        StringBuilder err = new StringBuilder();
        for(File f : files){
            try{
                ModManager.importFile(dataDir, f);
                okCount++;
            }catch(Throwable t){
                err.append(f.getName()).append(": ").append(t.getMessage()).append("\n");
            }
        }
        if(okCount > 0) toast("已导入 " + okCount + " 个模组到当前实例（重启游戏生效）");
        if(err.length() > 0) Dialogs.message(this, "部分导入失败", err.toString());
        refreshMods();
    }

    // ---------- graphics page ----------

    private JPanel buildGraphicsPage(){
        JPanel page = new JPanel(new BorderLayout());
        page.setBackground(Ui.BG);
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.setBorder(new EmptyBorder(16, 20, 10, 20));
        JPanel left = new JPanel();
        left.setOpaque(false);
        left.setLayout(new BoxLayout(left, BoxLayout.Y_AXIS));
        left.add(Ui.titleLabel("图形"));
        left.add(Ui.vspace(4));
        left.add(Ui.subLabel("与游戏“图形”设置对应，直接读写当前实例的 settings.bin"));
        header.add(left, BorderLayout.WEST);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        Ui.FlatButton refresh = Ui.button("刷新");
        refresh.addActionListener(e -> refreshGraphics());
        Ui.FlatButton saveTop = Ui.primaryButton("保存");
        saveTop.addActionListener(e -> {
            LauncherStore.Instance ins = store.active();
            if(ins == null){ toast("还没有实例"); return; }
            saveGraphics(store.dataDir(ins));
        });
        actions.add(saveTop);
        actions.add(refresh);
        header.add(actions, BorderLayout.EAST);
        page.add(header, BorderLayout.NORTH);

        graphicsBody = new JPanel();
        graphicsBody.setLayout(new BoxLayout(graphicsBody, BoxLayout.Y_AXIS));
        graphicsBody.setBackground(Ui.BG);
        graphicsBody.setBorder(new EmptyBorder(4, 20, 16, 20));
        JPanel wrap = new JPanel(new BorderLayout());
        wrap.setBackground(Ui.BG);
        wrap.add(graphicsBody, BorderLayout.NORTH);
        JScrollPane gsp = Ui.scroll(wrap);
        pageScrolls.put(TAB_IDS[2], gsp);
        page.add(gsp, BorderLayout.CENTER);
        return page;
    }

    private void refreshGraphics(){
        if(graphicsBody == null) return;
        graphicsBody.removeAll();
        gfxControls.clear();
        LauncherStore.Instance ins = store.active();
        if(ins == null){
            graphicsBody.add(emptyCard("还没有实例", "请先在“实例”页导入并选择一个实例。"));
            graphicsBody.revalidate();
            graphicsBody.repaint();
            return;
        }
        File dataDir = store.dataDir(ins);
        File f = GameSettings.settingsFile(dataDir);
        LinkedHashMap<String, Object> values;
        try{
            values = GameSettings.mergedValues(dataDir);
        }catch(Throwable t){
            graphicsBody.add(emptyCard("设置文件解析失败", "无法读取 " + f.getAbsolutePath() + "\n" + t.getMessage()));
            graphicsBody.revalidate();
            graphicsBody.repaint();
            return;
        }

        JLabel note = Ui.subLabel("实例：" + ins.name + " · 设置文件：" + f.getAbsolutePath() + (f.isFile() ? "" : "（不存在，保存时新建）"));
        note.setAlignmentX(Component.LEFT_ALIGNMENT);
        note.setBorder(new EmptyBorder(0, 0, 4, 0));
        graphicsBody.add(note);
        JTextArea note2 = Ui.textArea("修改前请完全退出游戏；游戏运行中修改可能被内存里的旧值覆盖。首次修改前会自动备份原文件为 settings.bin.pc.bak。", true, false, null);
        note2.setFont(Ui.font(12.5f, false));
        note2.setAlignmentX(Component.LEFT_ALIGNMENT);
        note2.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        graphicsBody.add(note2);
        graphicsBody.add(Ui.vspace(8));

        JPanel presetRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        presetRow.setOpaque(false);
        presetRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        presetRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        Ui.FlatButton smooth = Ui.primaryButton("流畅优先");
        smooth.addActionListener(e -> applyGraphicsPreset("smooth"));
        Ui.FlatButton balanced = Ui.blueButton("均衡");
        balanced.addActionListener(e -> applyGraphicsPreset("balanced"));
        Ui.FlatButton def = Ui.button("原版默认");
        def.addActionListener(e -> applyGraphicsPreset("default"));
        presetRow.add(smooth);
        presetRow.add(balanced);
        presetRow.add(def);
        graphicsBody.add(presetRow);
        graphicsBody.add(Ui.vspace(8));

        Ui.RoundedPanel card = new Ui.RoundedPanel(new BorderLayout(), Ui.PANEL, Ui.BORDER, 10);
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        JPanel rows = new JPanel();
        rows.setOpaque(false);
        rows.setLayout(new BoxLayout(rows, BoxLayout.Y_AXIS));
        rows.setBorder(new EmptyBorder(4, 14, 4, 14));
        for(GameSettings.Def d : GameSettings.DEFS){
            if(d.key.equals("landscape")) continue; // PC 不需要锁定横屏
            Object val = values.get(d.key);
            if(val == null) val = d.def;
            rows.add(buildGraphicsRow(d, val));
        }
        card.add(rows, BorderLayout.CENTER);
        graphicsBody.add(card);
        graphicsBody.add(Ui.vspace(10));

        JPanel saveRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        saveRow.setOpaque(false);
        saveRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        saveRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        Ui.FlatButton save = Ui.primaryButton("保存自定义设置");
        save.padX = 20;
        save.padY = 8;
        save.addActionListener(e -> saveGraphics(dataDir));
        saveRow.add(save);
        graphicsBody.add(saveRow);

        graphicsBody.revalidate();
        graphicsBody.repaint();
    }

    private JPanel buildGraphicsRow(GameSettings.Def d, Object val){
        JPanel row = new JPanel(new BorderLayout(10, 0));
        row.setOpaque(false);
        row.setBorder(new CompoundBorder(new MatteBorder(0, 0, 1, 0, new Color(0x202836)), new EmptyBorder(8, 0, 8, 0)));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 54));
        JPanel left = new JPanel();
        left.setOpaque(false);
        left.setLayout(new BoxLayout(left, BoxLayout.Y_AXIS));
        left.add(Ui.label(d.label, 13.5f, false));
        if(d.note != null && !d.note.isEmpty()) left.add(Ui.subLabel(d.note));
        row.add(left, BorderLayout.CENTER);
        if("bool".equals(d.type)){
            boolean b = val instanceof Boolean ? (Boolean)val : Boolean.TRUE.equals(val);
            JCheckBox cb = Ui.checkBox("", b);
            gfxControls.put(d.key, cb);
            JPanel wrap = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
            wrap.setOpaque(false);
            wrap.add(cb);
            row.add(wrap, BorderLayout.EAST);
        }else{
            int n;
            if(val instanceof Number) n = ((Number)val).intValue();
            else{
                try{ n = Integer.parseInt(String.valueOf(val).trim()); }catch(Throwable t){ n = 0; }
            }
            JTextField tf = Ui.textField(String.valueOf(n));
            tf.setHorizontalAlignment(JTextField.RIGHT);
            tf.setPreferredSize(new Dimension(78, 32));
            gfxControls.put(d.key, tf);
            JPanel wrap = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
            wrap.setOpaque(false);
            wrap.add(tf);
            row.add(wrap, BorderLayout.EAST);
        }
        return row;
    }

    private void applyGraphicsPreset(String preset){
        LauncherStore.Instance ins = store.active();
        if(ins == null) return;
        String label = "smooth".equals(preset) ? "流畅优先" : ("balanced".equals(preset) ? "均衡" : "原版默认");
        boolean ok = Dialogs.confirm(this, "应用预设", "将“" + label + "”预设写入当前实例的设置文件（修改前会备份为 settings.bin.pc.bak）。\n\n建议先退出游戏。继续吗？", "应用");
        if(!ok) return;
        try{
            GameSettings.writeChanges(store.dataDir(ins), GameSettings.preset(preset));
            toast("已应用预设：" + label + "（重启游戏生效）");
            refreshGraphics();
        }catch(Throwable t){
            Dialogs.message(this, "应用失败", String.valueOf(t.getMessage()));
        }
    }

    private void saveGraphics(File dataDir){
        LinkedHashMap<String, Object> changes = new LinkedHashMap<>();
        for(GameSettings.Def d : GameSettings.DEFS){
            if(d.key.equals("landscape")) continue;
            Component c = gfxControls.get(d.key);
            if(c == null) continue;
            if(c instanceof JCheckBox){
                changes.put(d.key, ((JCheckBox)c).isSelected());
            }else if(c instanceof JTextField){
                String s = ((JTextField)c).getText().trim();
                int n;
                try{
                    n = Math.round(Float.parseFloat(s));
                }catch(Throwable t){
                    Dialogs.message(this, "输入有误", "“" + d.label + "”不是有效的数字：" + s);
                    return;
                }
                if(d.max > d.min){
                    n = Math.max(d.min, Math.min(d.max, n));
                }
                changes.put(d.key, n);
            }
        }
        try{
            GameSettings.writeChanges(dataDir, changes);
            toast("设置已保存到 settings.bin（重启游戏生效）");
            refreshGraphics();
        }catch(Throwable t){
            Dialogs.message(this, "保存失败", String.valueOf(t.getMessage()));
        }
    }

    // ---------- diagnostics page ----------

    private JPanel buildDiagPage(){
        JPanel page = new JPanel(new BorderLayout());
        page.setBackground(Ui.BG);
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.setBorder(new EmptyBorder(16, 20, 10, 20));
        header.add(Ui.titleLabel("诊断"), BorderLayout.WEST);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        Ui.FlatButton refresh = Ui.button("刷新");
        refresh.addActionListener(e -> refreshDiag());
        Ui.FlatButton openData = Ui.button("打开数据目录");
        openData.addActionListener(e -> {
            LauncherStore.Instance ins = store.active();
            if(ins == null){
                toast("还没有实例");
                return;
            }
            openFolder(store.dataDir(ins));
        });
        Ui.FlatButton copy = Ui.primaryButton("复制诊断报告");
        copy.addActionListener(e -> copyDiagReport());
        actions.add(openData);
        actions.add(refresh);
        actions.add(copy);
        header.add(actions, BorderLayout.EAST);
        page.add(header, BorderLayout.NORTH);

        diagBody = new JPanel();
        diagBody.setLayout(new BoxLayout(diagBody, BoxLayout.Y_AXIS));
        diagBody.setBackground(Ui.BG);
        diagBody.setBorder(new EmptyBorder(4, 20, 16, 20));
        JPanel wrap = new JPanel(new BorderLayout());
        wrap.setBackground(Ui.BG);
        wrap.add(diagBody, BorderLayout.NORTH);
        JScrollPane dsp = Ui.scroll(wrap);
        pageScrolls.put(TAB_IDS[3], dsp);
        page.add(dsp, BorderLayout.CENTER);
        return page;
    }

    private JPanel diagCard(String title, Component content){
        Ui.RoundedPanel card = new Ui.RoundedPanel(new BorderLayout(), Ui.PANEL, Ui.BORDER, 10);
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.setBorder(new EmptyBorder(12, 14, 12, 14));
        JPanel inner = new JPanel();
        inner.setOpaque(false);
        inner.setLayout(new BoxLayout(inner, BoxLayout.Y_AXIS));
        JLabel t = Ui.label(title, 14.5f, true);
        t.setAlignmentX(Component.LEFT_ALIGNMENT);
        inner.add(t);
        inner.add(Ui.vspace(8));
        if(content instanceof JComponent) ((JComponent)content).setAlignmentX(Component.LEFT_ALIGNMENT);
        inner.add(content);
        card.add(inner, BorderLayout.CENTER);
        return card;
    }

    private void refreshDiag(){
        if(diagBody == null) return;
        diagBody.removeAll();
        LauncherStore.Instance ins = store.active();

        StringBuilder sys = new StringBuilder();
        sys.append("启动器: ").append(Util.APP_NAME).append(" ").append(Util.APP_VERSION).append("\n");
        sys.append("操作系统: ").append(Util.osArch()).append("\n");
        sys.append("Java 版本: ").append(Util.javaVersion()).append("\n");
        sys.append("Java 可执行文件: ").append(launcher.effectiveJava()).append("\n");
        sys.append("CPU 核心: ").append(Runtime.getRuntime().availableProcessors()).append("\n");
        sys.append("当前堆内存上限: ").append(Runtime.getRuntime().maxMemory() / (1024 * 1024)).append(" MB\n");
        sys.append("启动器配置目录: ").append(store.homeDir.getAbsolutePath()).append("\n");
        sys.append("实例数量: ").append(store.instances.size()).append("\n");
        sys.append("系统默认数据目录: ").append(store.systemDataDir().getAbsolutePath()).append("\n");

        StringBuilder instS = new StringBuilder();
        if(ins == null){
            instS.append("当前没有实例。\n");
        }else{
            File dataDir = store.dataDir(ins);
            File jar = ins.jarFile();
            boolean running = launcher.isRunning(ins.id);
            instS.append("名称: ").append(ins.name).append("\n");
            instS.append("实例 ID: ").append(ins.id).append("\n");
            instS.append("游戏 JAR: ").append(ins.jar).append(jar.isFile() ? "（存在）" : "（缺失）").append("\n");
            instS.append("版本/构建: ").append(ins.version == null || ins.version.isEmpty() ? "未知" : ins.version).append("\n");
            instS.append("数据目录模式: ").append(ins.useSystemData ? "系统默认" : "实例隔离").append("\n");
            instS.append("数据目录: ").append(dataDir.getAbsolutePath()).append(dataDir.isDirectory() ? "（存在）" : "（不存在）").append("\n");
            instS.append("设置文件: ").append(GameSettings.settingsFile(dataDir).getAbsolutePath()).append(GameSettings.settingsFile(dataDir).isFile() ? "（存在）" : "（不存在）").append("\n");
            instS.append("运行状态: ").append(running ? "运行中" : "未运行").append("\n");
            try{
                List<String> cmd = launcher.buildCommand(ins);
                instS.append("启动命令: ").append(joinList(cmd)).append("\n");
            }catch(Throwable ignored){}
        }

        StringBuilder usage = new StringBuilder();
        if(ins != null){
            File dataDir = store.dataDir(ins);
            usage.append("数据目录: ").append(dataDir.getAbsolutePath()).append("\n");
            usage.append("数据目录总大小: ").append(Util.fmtBytes(Util.dirSize(dataDir))).append("\n");
            usage.append("模组目录 (mods): ").append(countChildren(ModManager.modsDir(dataDir))).append(" 项\n");
            usage.append("已禁用模组目录 (mods-disabled): ").append(countChildren(ModManager.disabledDir(dataDir))).append(" 项\n");
            usage.append("存档 (saves): ").append(countChildren(new File(dataDir, "saves"))).append(" 项\n");
            usage.append("蓝图 (schematics): ").append(countChildren(new File(dataDir, "schematics"))).append(" 项\n");
            usage.append("崩溃日志 (crashes): ").append(countChildren(new File(dataDir, "crashes"))).append(" 项\n");
            int[] hidden = {0};
            int modCount = ModManager.list(dataDir, ins.version, false, hidden).size();
            usage.append("模组总数: ").append(modCount).append("\n");
            long free = dataDir.exists() ? dataDir.getUsableSpace() : new File(System.getProperty("user.home", ".")).getUsableSpace();
            usage.append("磁盘可用空间: ").append(Util.fmtBytes(free)).append("\n");
        }else{
            usage.append("无实例\n");
        }

        diagBody.add(diagCard("系统信息", textBox(sys.toString(), 190)));
        diagBody.add(Ui.vspace(10));
        diagBody.add(diagCard("当前实例", textBox(instS.toString(), 230)));
        diagBody.add(Ui.vspace(10));
        diagBody.add(diagCard("数据占用", textBox(usage.toString(), 200)));
        diagBody.add(Ui.vspace(10));

        // log card
        diagLogFiles.clear();
        diagLogFiles.add(diagDummy()); // placeholder replaced below
        diagLogFiles.clear();
        List<String> logNames = new ArrayList<>();
        File dataDir = ins == null ? null : store.dataDir(ins);
        if(ins != null){
            File lastLog = new File(dataDir, "last_log.txt");
            diagLogFiles.add(lastLog);
            logNames.add("游戏最后日志 (last_log.txt)");
            File launchLog = new File(store.instanceRoot(ins.id), "launch.log");
            diagLogFiles.add(launchLog);
            logNames.add("启动器启动日志 (launch.log)");
            File crashes = new File(dataDir, "crashes");
            File[] cf = crashes.listFiles();
            if(cf != null){
                Arrays.sort(cf, new Comparator<File>(){
                    public int compare(File a, File b){ return b.getName().compareToIgnoreCase(a.getName()); }
                });
                for(File f : cf){
                    if(f.isFile()){
                        diagLogFiles.add(f);
                        logNames.add("崩溃日志: " + f.getName());
                    }
                }
            }
        }
        JPanel logPanel = new JPanel();
        logPanel.setOpaque(false);
        logPanel.setLayout(new BoxLayout(logPanel, BoxLayout.Y_AXIS));
        if(diagLogFiles.isEmpty()){
            logPanel.add(Ui.subLabel("还没有实例，暂无日志。"));
        }else{
            JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
            row.setOpaque(false);
            row.setAlignmentX(Component.LEFT_ALIGNMENT);
            diagCombo = new JComboBox<>(logNames.toArray(new String[0]));
            diagCombo.setBackground(Ui.PANEL2);
            diagCombo.setForeground(Ui.TEXT);
            diagCombo.setFont(Ui.font(13, false));
            if(diagLogSel >= diagLogFiles.size()) diagLogSel = 0;
            diagCombo.setSelectedIndex(diagLogSel);
            diagCombo.addActionListener(e -> {
                diagLogSel = diagCombo.getSelectedIndex();
                loadDiagLog();
            });
            Ui.FlatButton reload = Ui.button("重新加载").small();
            reload.addActionListener(e -> loadDiagLog());
            row.add(Ui.subLabel("日志文件："));
            row.add(diagCombo);
            row.add(reload);
            logPanel.add(row);
            logPanel.add(Ui.vspace(8));
            diagLogArea = Ui.textArea("", false, true, Ui.LOGBG);
            diagLogArea.setRows(14);
            JScrollPane osp = new JScrollPane(diagLogArea);
            osp.setBorder(null);
            osp.getViewport().setBackground(Ui.LOGBG);
            osp.getVerticalScrollBar().setUI(new Ui.DarkScrollBarUI());
            osp.getVerticalScrollBar().setPreferredSize(new Dimension(10, 0));
            osp.setPreferredSize(new Dimension(800, 320));
            osp.setAlignmentX(Component.LEFT_ALIGNMENT);
            logPanel.add(osp);
            loadDiagLog();
        }
        diagBody.add(diagCard("日志", logPanel));
        diagBody.add(Ui.vspace(10));

        diagReportText = "===== 像素工厂启动器 PC 诊断报告 =====\n\n【系统信息】\n" + sys + "\n【当前实例】\n" + instS + "\n【数据占用】\n" + usage + "\n【日志】\n" + (diagLogArea == null ? "（无）" : diagLogArea.getText()) + "\n";

        diagBody.revalidate();
        diagBody.repaint();
    }

    private File diagDummy(){
        return new File(System.getProperty("java.io.tmpdir", "."), "none");
    }

    private JTextArea textBox(String text, int height){
        JTextArea ta = Ui.textArea(text, false, false, null);
        ta.setFont(Ui.font(13, false));
        ta.setRows(Math.max(3, height / 20));
        ta.setAlignmentX(Component.LEFT_ALIGNMENT);
        return ta;
    }

    private int countChildren(File dir){
        File[] l = dir == null ? null : dir.listFiles();
        return l == null ? 0 : l.length;
    }

    private String joinList(List<String> list){
        StringBuilder sb = new StringBuilder();
        for(String s : list){
            if(sb.length() > 0) sb.append(' ');
            if(s.indexOf(' ') >= 0) sb.append('"').append(s).append('"');
            else sb.append(s);
        }
        return sb.toString();
    }

    private void loadDiagLog(){
        if(diagLogArea == null || diagCombo == null) return;
        int idx = diagCombo.getSelectedIndex();
        if(idx < 0 || idx >= diagLogFiles.size()){
            diagLogArea.setText("（无日志）");
            return;
        }
        File f = diagLogFiles.get(idx);
        if(f == null || !f.isFile()){
            diagLogArea.setText("（文件不存在）\n" + (f == null ? "" : f.getAbsolutePath()));
            return;
        }
        String text = Util.tailText(f, 64 * 1024);
        if(text.isEmpty()) text = "（文件为空）";
        diagLogArea.setText(text);
        diagLogArea.setCaretPosition(0);
    }

    private void copyDiagReport(){
        try{
            if(diagLogArea != null){
                // capture currently loaded log into report
                String base = diagReportText;
                int pos = base.indexOf("【日志】\n");
                if(pos >= 0) base = base.substring(0, pos);
                diagReportText = base + "【日志】\n" + diagLogArea.getText() + "\n";
            }
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(diagReportText == null ? "" : diagReportText), null);
            toast("诊断报告已复制到剪贴板");
        }catch(Throwable t){
            Dialogs.message(this, "复制失败", "无法写入剪贴板：" + t.getMessage());
        }
    }

    // ---------- settings page ----------

    private JPanel buildSettingsPage(){
        JPanel page = new JPanel(new BorderLayout());
        page.setBackground(Ui.BG);
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.setBorder(new EmptyBorder(16, 20, 10, 20));
        header.add(Ui.titleLabel("设置"), BorderLayout.WEST);
        page.add(header, BorderLayout.NORTH);

        JPanel body = new JPanel();
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.setBackground(Ui.BG);
        body.setBorder(new EmptyBorder(4, 20, 16, 20));

        // --- launch settings card ---
        JPanel launch = new JPanel();
        launch.setOpaque(false);
        launch.setLayout(new BoxLayout(launch, BoxLayout.Y_AXIS));
        launch.add(settingRow("Java 可执行文件", "留空 = 使用当前运行启动器的 Java", javaField = Ui.textField(store.javaPath), "浏览", e -> browseJava()));
        launch.add(Ui.vspace(6));
        javaHint = Ui.subLabel("当前 Java：" + Util.currentJavaExe());
        javaHint.setAlignmentX(Component.LEFT_ALIGNMENT);
        launch.add(javaHint);
        launch.add(Ui.vspace(8));
        launch.add(settingRow("最大内存 (MB)", "传给启动游戏的 -Xmx 参数，例如 2048 / 4096", memField = Ui.textField(String.valueOf(store.maxMem)), null, null));
        launch.add(Ui.vspace(8));
        launch.add(settingRow("JVM 附加参数（可选）", "例如：-XX:+UseG1GC", jvmField = Ui.textField(store.jvmArgs), null, null));
        launch.add(Ui.vspace(8));
        launch.add(settingRow("游戏附加参数（可选）", "附加在 -jar 之后，一般留空", gameArgsField = Ui.textField(store.gameArgs), null, null));
        launch.add(Ui.vspace(12));
        JPanel saveRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        saveRow.setOpaque(false);
        Ui.FlatButton saveBtn = Ui.primaryButton("保存启动设置");
        saveBtn.addActionListener(e -> saveLaunchSettings());
        saveRow.add(saveBtn);
        launch.add(saveRow);
        JPanel launchCard = diagCard("启动环境", launch);
        body.add(launchCard);
        body.add(Ui.vspace(10));

        // --- data dir card ---
        JPanel dataPanel = new JPanel();
        dataPanel.setOpaque(false);
        dataPanel.setLayout(new BoxLayout(dataPanel, BoxLayout.Y_AXIS));
        useSystemBox = Ui.checkBox("使用系统默认 Mindustry 数据目录（共享现有存档与模组）", true);
        useSystemBox.setAlignmentX(Component.LEFT_ALIGNMENT);
        useSystemBox.addActionListener(e -> {
            LauncherStore.Instance ins = store.active();
            if(ins == null){ refreshSettings(); return; }
            ins.useSystemData = useSystemBox.isSelected();
            store.save();
            refreshSettings();
            toast("已切换数据目录模式，重新启动游戏后生效");
        });
        dataPanel.add(useSystemBox);
        dataPanel.add(Ui.vspace(8));
        dataDirLabel = Ui.label("");
        dataDirLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        dataPanel.add(dataDirLabel);
        dataPanel.add(Ui.vspace(6));
        JTextArea dataNote = Ui.textArea("勾选 = 使用系统默认 Mindustry 数据目录。\n取消勾选 = 使用实例隔离目录：启动时通过环境变量隔离 settings.bin / mods / saves，不同实例互不干扰。\n切换后需要重新启动游戏才会生效；已有数据可用下方按钮复制。", true, false, null);
        dataNote.setFont(Ui.font(12.5f, false));
        dataNote.setAlignmentX(Component.LEFT_ALIGNMENT);
        dataPanel.add(dataNote);
        dataPanel.add(Ui.vspace(10));
        JPanel dataBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        dataBtns.setOpaque(false);
        dataBtns.setAlignmentX(Component.LEFT_ALIGNMENT);
        Ui.FlatButton copySys = Ui.blueButton("复制系统数据到隔离目录");
        copySys.addActionListener(e -> copySystemDataToIsolated());
        Ui.FlatButton openData = Ui.button("打开数据目录");
        openData.addActionListener(e -> {
            LauncherStore.Instance ins = store.active();
            if(ins == null) return;
            openFolder(store.dataDir(ins));
        });
        dataBtns.add(copySys);
        dataBtns.add(openData);
        dataPanel.add(dataBtns);
        body.add(diagCard("当前实例数据目录", dataPanel));
        body.add(Ui.vspace(10));

        // --- mods settings card ---
        JPanel modPanel = new JPanel();
        modPanel.setOpaque(false);
        modPanel.setLayout(new BoxLayout(modPanel, BoxLayout.Y_AXIS));
        versionIsolationBox = Ui.checkBox("版本隔离（只显示兼容当前实例版本的模组）", store.versionIsolation);
        versionIsolationBox.setAlignmentX(Component.LEFT_ALIGNMENT);
        versionIsolationBox.addActionListener(e -> {
            store.versionIsolation = versionIsolationBox.isSelected();
            store.save();
            toast(store.versionIsolation ? "已开启版本隔离" : "已关闭版本隔离");
        });
        modPanel.add(versionIsolationBox);
        JLabel modNote = Ui.subLabel("按“模组最低游戏版本 ≤ 当前实例版本”过滤；实例版本未知时不过滤。");
        modNote.setAlignmentX(Component.LEFT_ALIGNMENT);
        modPanel.add(Ui.vspace(4));
        modPanel.add(modNote);
        body.add(diagCard("模组显示", modPanel));
        body.add(Ui.vspace(10));

        // --- about card ---
        JPanel about = new JPanel();
        about.setOpaque(false);
        about.setLayout(new BoxLayout(about, BoxLayout.Y_AXIS));
        JLabel a1 = Ui.label(Util.APP_NAME + " " + Util.APP_VERSION, 14.5f, true);
        a1.setAlignmentX(Component.LEFT_ALIGNMENT);
        about.add(a1);
        about.add(Ui.vspace(6));
        JTextArea aDesc = Ui.textArea("专门用于在电脑上玩 Mindustry 的配套启动器：管理多个游戏 JAR 实例、隔离数据目录、模组启用/禁用与版本隔离、图形设置预设、启动与诊断日志。\n配套 Android 版 8.7 与本 PC 版同仓库发布：" + Util.PROJECT_URL + "\n\n本工具仅供学习与个人使用，与 Mindustry 官方无关；不包含游戏本体，请使用你合法持有的游戏 JAR。", true, false, null);
        aDesc.setFont(Ui.font(12.5f, false));
        aDesc.setAlignmentX(Component.LEFT_ALIGNMENT);
        about.add(aDesc);
        about.add(Ui.vspace(10));
        JPanel aboutBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        aboutBtns.setOpaque(false);
        aboutBtns.setAlignmentX(Component.LEFT_ALIGNMENT);
        Ui.FlatButton link = Ui.blueButton("打开项目主页");
        link.addActionListener(e -> openUri(Util.PROJECT_URL));
        Ui.FlatButton openHome = Ui.button("打开启动器目录");
        openHome.addActionListener(e -> openFolder(store.homeDir));
        aboutBtns.add(link);
        aboutBtns.add(openHome);
        about.add(aboutBtns);
        body.add(diagCard("关于", about));
        body.add(Ui.vspace(10));

        JPanel wrap = new JPanel(new BorderLayout());
        wrap.setBackground(Ui.BG);
        wrap.add(body, BorderLayout.NORTH);
        JScrollPane ssp = Ui.scroll(wrap);
        pageScrolls.put(TAB_IDS[4], ssp);
        page.add(ssp, BorderLayout.CENTER);
        return page;
    }

    private JPanel settingRow(String label, String hint, JTextField field, String btnText, ActionListener btnAction){
        JPanel row = new JPanel(new BorderLayout(10, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.setBorder(new EmptyBorder(4, 0, 4, 0));
        JPanel left = new JPanel();
        left.setOpaque(false);
        left.setLayout(new BoxLayout(left, BoxLayout.Y_AXIS));
        left.setPreferredSize(new Dimension(200, 46));
        left.add(Ui.label(label, 13.5f, false));
        if(hint != null && !hint.isEmpty()) left.add(Ui.subLabel(hint));
        row.add(left, BorderLayout.WEST);
        JPanel right = new JPanel(new BorderLayout(6, 0));
        right.setOpaque(false);
        right.add(field, BorderLayout.CENTER);
        if(btnText != null && btnAction != null){
            Ui.FlatButton b = Ui.button(btnText).small();
            b.addActionListener(btnAction);
            right.add(b, BorderLayout.EAST);
        }
        row.add(right, BorderLayout.CENTER);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 58));
        return row;
    }

    private void refreshSettings(){
        if(javaField == null) return;
        javaField.setText(store.javaPath == null ? "" : store.javaPath);
        memField.setText(String.valueOf(store.maxMem));
        jvmField.setText(store.jvmArgs == null ? "" : store.jvmArgs);
        gameArgsField.setText(store.gameArgs == null ? "" : store.gameArgs);
        javaHint.setText("当前 Java：" + Util.currentJavaExe());
        if(versionIsolationBox != null) versionIsolationBox.setSelected(store.versionIsolation);
        LauncherStore.Instance ins = store.active();
        if(ins == null){
            useSystemBox.setEnabled(false);
            useSystemBox.setSelected(true);
            dataDirLabel.setText("系统默认数据目录：" + store.systemDataDir().getAbsolutePath());
        }else{
            useSystemBox.setEnabled(true);
            useSystemBox.setSelected(ins.useSystemData);
            File dataDir = store.dataDir(ins);
            dataDirLabel.setText((ins.useSystemData ? "系统默认" : "实例隔离") + "数据目录：" + dataDir.getAbsolutePath() + (dataDir.isDirectory() ? "" : "（尚未创建）"));
        }
    }

    private void browseJava(){
        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle("选择 Java 可执行文件");
        String cur = javaField.getText().trim();
        if(!cur.isEmpty()){
            File f = new File(cur);
            if(f.getParentFile() != null && f.getParentFile().isDirectory()) fc.setCurrentDirectory(f.getParentFile());
        }
        if(fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        javaField.setText(fc.getSelectedFile().getAbsolutePath());
    }

    private void saveLaunchSettings(){
        String memText = memField.getText().trim();
        int mem;
        try{
            mem = Integer.parseInt(memText);
        }catch(Throwable t){
            Dialogs.message(this, "输入有误", "最大内存必须是整数（MB），例如 2048");
            return;
        }
        if(mem < 0 || mem > 131072){
            Dialogs.message(this, "输入有误", "最大内存范围应为 0～131072 MB（0 表示不传 -Xmx）");
            return;
        }
        store.javaPath = javaField.getText().trim();
        store.maxMem = mem;
        store.jvmArgs = jvmField.getText().trim();
        store.gameArgs = gameArgsField.getText().trim();
        store.save();
        javaHint.setText("当前 Java：" + Util.currentJavaExe());
        toast("启动设置已保存");
    }

    private void copySystemDataToIsolated(){
        LauncherStore.Instance ins = store.active();
        if(ins == null){
            Dialogs.message(this, "复制系统数据", "请先选择实例。");
            return;
        }
        if(ins.useSystemData){
            Dialogs.message(this, "复制系统数据", "当前实例正在使用系统默认数据目录，无需复制。\n如需隔离，请先取消勾选“使用系统默认 Mindustry 数据目录”。");
            return;
        }
        File src = store.systemDataDir();
        File dst = store.isolatedDataDir(ins.id);
        if(!src.isDirectory()){
            Dialogs.message(this, "复制系统数据", "系统默认数据目录不存在：\n" + src.getAbsolutePath());
            return;
        }
        boolean ok = Dialogs.confirm(this, "复制系统数据", "将系统默认数据目录中的以下内容复制到当前实例隔离目录（同名文件会被覆盖，不会删除原目录）：\n\nmods / mods-disabled / saves / schematics / maps / settings.bin\n\n源目录：" + src.getAbsolutePath() + "\n目标目录：" + dst.getAbsolutePath() + "\n\n继续吗？", "复制");
        if(!ok) return;
        int count = 0;
        StringBuilder err = new StringBuilder();
        for(String name : new String[]{"mods", "mods-disabled", "saves", "schematics", "maps", "settings.bin"}){
            File s = new File(src, name);
            if(!s.exists()) continue;
            try{
                count += Util.copyTree(s, new File(dst, name));
            }catch(Throwable t){
                err.append(name).append(": ").append(t.getMessage()).append("\n");
            }
        }
        if(err.length() > 0) Dialogs.message(this, "部分文件复制失败", err.toString());
        toast("已复制 " + count + " 个文件到隔离目录");
        refreshSettings();
    }

    // ---------- misc helpers ----------

    private void openFolder(File dir){
        if(dir == null) return;
        try{
            if(!dir.exists()) dir.mkdirs();
            if(Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)){
                Desktop.getDesktop().open(dir);
            }else{
                Dialogs.message(this, "打开目录", "无法自动打开文件夹，请手动打开：\n" + dir.getAbsolutePath());
            }
        }catch(Throwable t){
            Dialogs.message(this, "打开目录失败", "请手动打开：\n" + dir.getAbsolutePath() + "\n\n" + t.getMessage());
        }
    }

    private void openUri(String url){
        try{
            if(Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)){
                Desktop.getDesktop().browse(new URI(url));
            }else{
                Dialogs.message(this, "打开链接", url);
            }
        }catch(Throwable t){
            Dialogs.message(this, "打开链接失败", url + "\n" + t.getMessage());
        }
    }
}
