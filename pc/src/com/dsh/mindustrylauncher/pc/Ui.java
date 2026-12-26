package com.dsh.mindustrylauncher.pc;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.border.*;
import javax.swing.plaf.basic.BasicScrollBarUI;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.*;
import java.util.List;

/** Shared colors, fonts, custom painted controls and small UI helpers. */
public class Ui{
    public static final Color BG = new Color(0x0d1117);
    public static final Color PANEL = new Color(0x161b22);
    public static final Color PANEL2 = new Color(0x1c2330);
    public static final Color BORDER = new Color(0x2b3445);
    public static final Color TEXT = Color.WHITE;
    public static final Color SUB = new Color(0xb6c2cf);
    public static final Color ACCENT = new Color(0xffd166);
    public static final Color BLUE = new Color(0x58a6ff);
    public static final Color GREEN = new Color(0x3fb950);
    public static final Color RED = new Color(0xf85149);
    public static final Color PURPLE = new Color(0xbc8cff);
    public static final Color LOGBG = new Color(0x0a0e14);

    private static final String UI_FAMILY;
    private static final Font BASE;
    private static final Font BASE_BOLD;
    private static Font tech;

    static{
        String[] candidates = {
            "Microsoft YaHei UI", "Microsoft YaHei", "PingFang SC", "Noto Sans CJK SC", "Noto Sans SC",
            "Source Han Sans SC", "WenQuanYi Micro Hei", "Droid Sans Fallback", "SimHei", "Dialog"
        };
        String chosen = "SansSerif";
        try{
            String[] avail = GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames(Locale.ROOT);
            Set<String> set = new HashSet<>(Arrays.asList(avail));
            for(String c : candidates){
                if(set.contains(c)){ chosen = c; break; }
            }
        }catch(Throwable ignored){}
        UI_FAMILY = chosen;
        BASE = new Font(chosen, Font.PLAIN, 14);
        BASE_BOLD = new Font(chosen, Font.BOLD, 14);
    }

    public static Font font(float size, boolean bold){
        return (bold ? BASE_BOLD : BASE).deriveFont(bold ? Font.BOLD : Font.PLAIN, size);
    }

    public static Font mono(float size){
        return new Font("Monospaced", Font.PLAIN, (int)size);
    }

    public static Font techFont(float size){
        if(tech == null){
            try(InputStream in = Ui.class.getResourceAsStream("/pc_res/tech.ttf")){
                if(in != null) tech = Font.createFont(Font.TRUETYPE_FONT, in);
            }catch(Throwable ignored){}
            if(tech == null) tech = new Font("SansSerif", Font.PLAIN, 12);
        }
        return tech.deriveFont(Font.PLAIN, size);
    }

    public static BufferedImage loadResImage(String path){
        try(InputStream in = Ui.class.getResourceAsStream(path)){
            if(in != null) return ImageIO.read(in);
        }catch(Throwable ignored){}
        return null;
    }

    public static BufferedImage decodeImage(byte[] data){
        if(data == null || data.length == 0) return null;
        try{
            return ImageIO.read(new ByteArrayInputStream(data));
        }catch(Throwable t){
            return null;
        }
    }

    public static Color blend(Color a, Color b, float f){
        return new Color(
            (int)(a.getRed() + (b.getRed() - a.getRed()) * f),
            (int)(a.getGreen() + (b.getGreen() - a.getGreen()) * f),
            (int)(a.getBlue() + (b.getBlue() - a.getBlue()) * f)
        );
    }

    public static JLabel label(String text){
        JLabel l = new JLabel(text == null ? "" : text);
        l.setForeground(TEXT);
        l.setFont(font(14, false));
        return l;
    }

    public static JLabel label(String text, float size, boolean bold){
        JLabel l = new JLabel(text == null ? "" : text);
        l.setForeground(TEXT);
        l.setFont(font(size, bold));
        return l;
    }

    public static JLabel subLabel(String text){
        JLabel l = new JLabel(text == null ? "" : text);
        l.setForeground(SUB);
        l.setFont(font(12.5f, false));
        return l;
    }

    public static JLabel titleLabel(String text){
        JLabel l = new JLabel(text == null ? "" : text);
        l.setForeground(TEXT);
        l.setFont(font(20, true));
        return l;
    }

    public static JLabel sectionLabel(String text){
        JLabel l = new JLabel(text == null ? "" : text);
        l.setForeground(TEXT);
        l.setFont(font(15, true));
        return l;
    }

    public static JLabel badge(String text, Color border){
        JLabel l = new JLabel(text == null ? "" : text);
        l.setForeground(TEXT);
        l.setFont(font(11, false));
        l.setBorder(new CompoundBorder(new LineBorder(border, 1, true), new EmptyBorder(2, 7, 2, 7)));
        l.setOpaque(false);
        return l;
    }

    public static JTextField textField(String text){
        JTextField tf = new JTextField(text == null ? "" : text);
        styleField(tf);
        return tf;
    }

    public static void styleField(JTextField tf){
        tf.setBackground(PANEL2);
        tf.setForeground(TEXT);
        tf.setCaretColor(TEXT);
        tf.setFont(font(13, false));
        tf.setBorder(new CompoundBorder(new LineBorder(BORDER, 1), new EmptyBorder(6, 8, 6, 8)));
        tf.setSelectionColor(new Color(0x2e5a8f));
        tf.setSelectedTextColor(TEXT);
    }

    public static JTextArea textArea(String text, boolean wrap, boolean monospace, Color bg){
        JTextArea ta = new JTextArea(text == null ? "" : text);
        ta.setEditable(false);
        ta.setLineWrap(wrap);
        ta.setWrapStyleWord(wrap);
        ta.setFont(monospace ? mono(12) : font(13, false));
        ta.setForeground(TEXT);
        ta.setCaretColor(TEXT);
        ta.setBackground(bg);
        ta.setSelectionColor(new Color(0x2e5a8f));
        ta.setSelectedTextColor(TEXT);
        if(bg != null && bg.equals(LOGBG)){
            ta.setBorder(new CompoundBorder(new LineBorder(BORDER, 1), new EmptyBorder(10, 10, 10, 10)));
        }else{
            ta.setBorder(new EmptyBorder(0, 0, 0, 0));
            ta.setOpaque(false);
        }
        return ta;
    }

    public static JCheckBox checkBox(String text, boolean selected){
        JCheckBox cb = new JCheckBox(text == null ? "" : text, selected);
        cb.setOpaque(false);
        cb.setForeground(TEXT);
        cb.setFont(font(13, false));
        cb.setFocusPainted(false);
        cb.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        cb.setIcon(new CheckIcon(false));
        cb.setSelectedIcon(new CheckIcon(true));
        cb.setIconTextGap(8);
        cb.setBorder(new EmptyBorder(4, 0, 4, 0));
        return cb;
    }

    static class CheckIcon implements Icon{
        final boolean on;
        CheckIcon(boolean on){ this.on = on; }
        public int getIconWidth(){ return 18; }
        public int getIconHeight(){ return 18; }
        public void paintIcon(Component c, Graphics g, int x, int y){
            Graphics2D g2 = (Graphics2D)g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if(on){
                g2.setColor(ACCENT);
                g2.fill(new RoundRectangle2D.Float(x, y, 18, 18, 5, 5));
                g2.setColor(Color.BLACK);
                g2.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.drawLine(x + 4, y + 9, x + 8, y + 13);
                g2.drawLine(x + 8, y + 13, x + 14, y + 5);
            }else{
                g2.setColor(PANEL2);
                g2.fill(new RoundRectangle2D.Float(x, y, 18, 18, 5, 5));
                g2.setColor(BORDER);
                g2.setStroke(new BasicStroke(1.2f));
                g2.draw(new RoundRectangle2D.Float(x + 0.5f, y + 0.5f, 17, 17, 5, 5));
            }
            g2.dispose();
        }
    }

    public static JScrollPane scroll(Component view){
        JScrollPane sp = new JScrollPane(view);
        sp.setBorder(null);
        sp.setBackground(BG);
        sp.getViewport().setBackground(BG);
        sp.getVerticalScrollBar().setUI(new DarkScrollBarUI());
        sp.getHorizontalScrollBar().setUI(new DarkScrollBarUI());
        sp.getVerticalScrollBar().setPreferredSize(new Dimension(10, 0));
        sp.getVerticalScrollBar().setUnitIncrement(18);
        sp.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        sp.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
        return sp;
    }

    public static JPanel hline(){
        JPanel p = new JPanel();
        p.setBackground(BORDER);
        p.setPreferredSize(new Dimension(10, 1));
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, 1));
        p.setMinimumSize(new Dimension(0, 1));
        return p;
    }

    public static JPanel vspace(int h){
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setPreferredSize(new Dimension(1, h));
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, h));
        return p;
    }

    public static JComponent avatar(byte[] iconBytes, String name, int size){
        BufferedImage img = decodeImage(iconBytes);
        return new Avatar(img, name, size);
    }

    public static class Avatar extends JComponent{
        final BufferedImage img;
        final String letter;
        final int size;
        Avatar(BufferedImage img, String name, int size){
            this.img = img;
            String s = name == null ? "?" : name.trim();
            this.letter = s.isEmpty() ? "?" : s.substring(0, 1).toUpperCase(Locale.ROOT);
            this.size = size;
            setPreferredSize(new Dimension(size, size));
            setMinimumSize(new Dimension(size, size));
            setMaximumSize(new Dimension(size, size));
        }
        protected void paintComponent(Graphics g){
            Graphics2D g2 = (Graphics2D)g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            RoundRectangle2D clip = new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), 10, 10);
            g2.setClip(clip);
            g2.setColor(LOGBG);
            g2.fillRect(0, 0, getWidth(), getHeight());
            if(img != null){
                double scale = Math.max(getWidth() / (double)img.getWidth(), getHeight() / (double)img.getHeight());
                int w = (int)Math.ceil(img.getWidth() * scale);
                int h = (int)Math.ceil(img.getHeight() * scale);
                g2.drawImage(img, (getWidth() - w) / 2, (getHeight() - h) / 2, w, h, null);
            }else{
                g2.setFont(font(size * 0.42f, true));
                FontMetrics fm = g2.getFontMetrics();
                String t = letter;
                int tw = fm.stringWidth(t);
                int th = fm.getAscent();
                g2.setColor(TEXT);
                g2.drawString(t, (getWidth() - tw) / 2, (getHeight() + th) / 2 - 3);
            }
            g2.dispose();
            Graphics2D b = (Graphics2D)g.create();
            b.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            b.setColor(BORDER);
            b.setStroke(new BasicStroke(1f));
            b.draw(new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1, getHeight() - 1, 10, 10));
            b.dispose();
        }
    }

    // ---------- custom controls ----------

    public static class RoundedPanel extends JPanel{
        public Color fill;
        public Color border;
        public int radius;

        public RoundedPanel(LayoutManager lm, Color fill, Color border, int radius){
            super(lm);
            this.fill = fill;
            this.border = border;
            this.radius = radius;
            setOpaque(false);
        }

        protected void paintComponent(Graphics g){
            Graphics2D g2 = (Graphics2D)g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            if(fill != null){
                g2.setColor(fill);
                g2.fill(new RoundRectangle2D.Float(0, 0, w, h, radius, radius));
            }
            if(border != null){
                g2.setColor(border);
                g2.setStroke(new BasicStroke(1f));
                g2.draw(new RoundRectangle2D.Float(0.5f, 0.5f, w - 1, h - 1, radius, radius));
            }
            g2.dispose();
            super.paintComponent(g);
        }
    }

    public static class FlatButton extends JButton{
        public Color bg, fg, border;
        public int radius = 8;
        public int padX = 12, padY = 7;
        public boolean small;

        public FlatButton(String text, Color bg, Color fg, Color border){
            super(text == null ? "" : text);
            this.bg = bg;
            this.fg = fg;
            this.border = border;
            setOpaque(false);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setFont(font(13, false));
            setForeground(fg);
            addMouseListener(new MouseAdapter(){
                public void mouseEntered(MouseEvent e){ repaint(); }
                public void mouseExited(MouseEvent e){ repaint(); }
            });
        }

        public FlatButton small(){
            this.small = true;
            this.padX = 10;
            this.padY = 5;
            this.radius = 7;
            setFont(font(12, false));
            return this;
        }

        public Dimension getPreferredSize(){
            FontMetrics fm = getFontMetrics(getFont());
            String t = getText() == null ? "" : getText();
            int w = fm.stringWidth(t) + padX * 2;
            int h = fm.getHeight() + padY * 2 - 2;
            return new Dimension(Math.max(w, 30), Math.max(h, 28));
        }

        public Dimension getMinimumSize(){ return getPreferredSize(); }

        protected void paintComponent(Graphics g){
            Graphics2D g2 = (Graphics2D)g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            Color fill = bg;
            if(getModel().isPressed()){
                fill = blend(bg, Color.BLACK, 0.22f);
            }else if(getModel().isRollover()){
                fill = bg.getRed() + bg.getGreen() + bg.getBlue() > 420 ? blend(bg, Color.WHITE, 0.14f) : blend(bg, Color.WHITE, 0.09f);
            }
            if(!isEnabled()){
                fill = blend(fill, BG, 0.55f);
            }
            g2.setColor(fill);
            g2.fill(new RoundRectangle2D.Float(0, 0, w, h, radius, radius));
            if(border != null){
                g2.setColor(isEnabled() ? border : BORDER);
                g2.setStroke(new BasicStroke(1f));
                g2.draw(new RoundRectangle2D.Float(0.5f, 0.5f, w - 1, h - 1, radius, radius));
            }
            Color textColor = isEnabled() ? fg : blend(fg, BG, 0.5f);
            g2.setColor(textColor);
            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            String t = getText() == null ? "" : getText();
            int tw = fm.stringWidth(t);
            int tx = (w - tw) / 2;
            int ty = (h + fm.getAscent() - fm.getDescent()) / 2;
            g2.drawString(t, tx, ty);
            g2.dispose();
        }
    }

    public static FlatButton button(String text){
        return new FlatButton(text, PANEL2, TEXT, BORDER);
    }

    public static FlatButton primaryButton(String text){
        FlatButton b = new FlatButton(text, ACCENT, Color.BLACK, ACCENT);
        b.setFont(font(13, true));
        return b;
    }

    public static FlatButton blueButton(String text){
        return new FlatButton(text, new Color(0x1f3a5f), TEXT, new Color(0x2e5a8f));
    }

    public static FlatButton dangerButton(String text){
        return new FlatButton(text, new Color(0x3a1d1d), TEXT, new Color(0x6b2323));
    }

    public static class DarkScrollBarUI extends BasicScrollBarUI{
        protected void configureScrollBarColors(){
            thumbColor = new Color(0x3a4558);
            trackColor = PANEL;
        }
        protected JButton createDecreaseButton(int orientation){ return zeroButton(); }
        protected JButton createIncreaseButton(int orientation){ return zeroButton(); }
        private JButton zeroButton(){
            JButton b = new JButton();
            b.setPreferredSize(new Dimension(0, 0));
            b.setMinimumSize(new Dimension(0, 0));
            b.setMaximumSize(new Dimension(0, 0));
            return b;
        }
        protected void paintThumb(Graphics g, JComponent c, Rectangle r){
            if(r.width <= 0 || r.height <= 0) return;
            Graphics2D g2 = (Graphics2D)g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(thumbColor);
            g2.fillRoundRect(r.x + 2, r.y + 2, r.width - 4, r.height - 4, 8, 8);
            g2.dispose();
        }
        protected void paintTrack(Graphics g, JComponent c, Rectangle r){
            g.setColor(trackColor);
            g.fillRect(r.x, r.y, r.width, r.height);
        }
    }

    public static void applyGlobalDefaults(){
        try{
            UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
        }catch(Throwable ignored){}
        UIManager.put("Panel.background", PANEL);
        UIManager.put("Label.foreground", TEXT);
        UIManager.put("Label.font", font(13, false));
        UIManager.put("TextField.background", PANEL2);
        UIManager.put("TextField.foreground", TEXT);
        UIManager.put("TextField.caretForeground", TEXT);
        UIManager.put("TextField.font", font(13, false));
        UIManager.put("TextArea.background", LOGBG);
        UIManager.put("TextArea.foreground", TEXT);
        UIManager.put("ComboBox.background", PANEL2);
        UIManager.put("ComboBox.foreground", TEXT);
        UIManager.put("ComboBox.selectionBackground", new Color(0x2e5a8f));
        UIManager.put("ComboBox.selectionForeground", TEXT);
        UIManager.put("List.background", PANEL);
        UIManager.put("List.foreground", TEXT);
        UIManager.put("List.selectionBackground", new Color(0x2e5a8f));
        UIManager.put("List.selectionForeground", TEXT);
        UIManager.put("ScrollPane.background", BG);
        UIManager.put("Viewport.background", BG);
        UIManager.put("OptionPane.background", PANEL);
        UIManager.put("OptionPane.messageForeground", TEXT);
        UIManager.put("Button.background", PANEL2);
        UIManager.put("Button.foreground", TEXT);
        UIManager.put("FileChooser.background", PANEL);
        UIManager.put("FileChooser.foreground", TEXT);
        UIManager.put("ToolTip.background", PANEL2);
        UIManager.put("ToolTip.foreground", TEXT);
    }
}
