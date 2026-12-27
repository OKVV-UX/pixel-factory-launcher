package com.dsh.mindustrylauncher.pc;

import javax.swing.*;
import javax.swing.border.*;
import java.awt.*;
import java.awt.event.*;
import java.util.*;

/** Custom dark-styled modal dialogs (no native system dialogs). */
public class Dialogs{
    public static boolean confirm(Component parent, String title, String message, String confirmText){
        final boolean[] result = {false};
        final JDialog d = createDialog(parent, title);
        JPanel root = rootPanel();
        root.add(header(title, d), BorderLayout.NORTH);
        JPanel body = messageBody(message);
        root.add(body, BorderLayout.CENTER);
        JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        btns.setOpaque(false);
        btns.setBorder(new EmptyBorder(10, 18, 16, 18));
        Ui.FlatButton cancel = Ui.button("取消").small();
        cancel.addActionListener(e -> d.dispose());
        Ui.FlatButton ok = Ui.primaryButton(confirmText == null ? "确定" : confirmText).small();
        ok.addActionListener(e -> { result[0] = true; d.dispose(); });
        btns.add(cancel);
        btns.add(ok);
        root.add(btns, BorderLayout.SOUTH);
        d.setContentPane(root);
        d.pack();
        d.setSize(Math.max(d.getWidth(), 460), Math.max(d.getHeight(), 160));
        d.setLocationRelativeTo(parent);
        bindEsc(d);
        d.setVisible(true);
        return result[0];
    }

    public static void message(Component parent, String title, String message){
        final JDialog d = createDialog(parent, title);
        JPanel root = rootPanel();
        root.add(header(title, d), BorderLayout.NORTH);
        JPanel body = messageBody(message);
        root.add(body, BorderLayout.CENTER);
        JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        btns.setOpaque(false);
        btns.setBorder(new EmptyBorder(10, 18, 16, 18));
        Ui.FlatButton ok = Ui.primaryButton("知道了").small();
        ok.addActionListener(e -> d.dispose());
        btns.add(ok);
        root.add(btns, BorderLayout.SOUTH);
        d.setContentPane(root);
        d.pack();
        d.setSize(Math.max(d.getWidth(), 460), Math.max(d.getHeight(), 160));
        d.setLocationRelativeTo(parent);
        bindEsc(d);
        d.setVisible(true);
    }

    public static String input(Component parent, String title, String label, String def){
        final String[] result = {null};
        final JDialog d = createDialog(parent, title);
        JPanel root = rootPanel();
        root.add(header(title, d), BorderLayout.NORTH);
        JPanel body = new JPanel(new BorderLayout(0, 8));
        body.setOpaque(false);
        body.setBorder(new EmptyBorder(14, 18, 8, 18));
        if(label != null && !label.isEmpty()) body.add(Ui.label(label), BorderLayout.NORTH);
        JTextField tf = Ui.textField(def == null ? "" : def);
        body.add(tf, BorderLayout.CENTER);
        root.add(body, BorderLayout.CENTER);
        JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        btns.setOpaque(false);
        btns.setBorder(new EmptyBorder(10, 18, 16, 18));
        Ui.FlatButton cancel = Ui.button("取消").small();
        cancel.addActionListener(e -> d.dispose());
        Ui.FlatButton ok = Ui.primaryButton("确定").small();
        ok.addActionListener(e -> { result[0] = tf.getText(); d.dispose(); });
        btns.add(cancel);
        btns.add(ok);
        root.add(btns, BorderLayout.SOUTH);
        d.setContentPane(root);
        d.pack();
        d.setSize(Math.max(d.getWidth(), 420), d.getHeight());
        d.setLocationRelativeTo(parent);
        bindEsc(d);
        tf.addActionListener(e -> { result[0] = tf.getText(); d.dispose(); });
        d.getRootPane().setDefaultButton(ok);
        d.addWindowListener(new WindowAdapter(){
            public void windowOpened(WindowEvent e){
                tf.requestFocusInWindow();
                tf.selectAll();
            }
        });
        d.setVisible(true);
        return result[0];
    }

    public static int choose(Component parent, String title, String[] keys, String[] labels, String[] subs, int selected){
        final int[] result = {-1};
        final JDialog d = createDialog(parent, title);
        JPanel root = rootPanel();
        root.add(header(title, d), BorderLayout.NORTH);
        JPanel list = new JPanel();
        list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
        list.setBackground(Ui.BG);
        list.setBorder(new EmptyBorder(10, 10, 10, 10));
        if(keys == null || keys.length == 0){
            JLabel empty = Ui.subLabel("没有可选项目");
            empty.setBorder(new EmptyBorder(20, 20, 20, 20));
            list.add(empty);
        }else{
            for(int i = 0; i < keys.length; i++){
                final int idx = i;
                boolean sel = i == selected;
                JPanel row = new JPanel(new BorderLayout(10, 0));
                row.setOpaque(true);
                row.setBackground(sel ? Ui.PANEL2 : Ui.PANEL);
                row.setBorder(new CompoundBorder(
                    new LineBorder(sel ? Ui.ACCENT : Ui.BORDER, sel ? 1 : 1, true),
                    new EmptyBorder(9, 12, 9, 12)
                ));
                row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 62));
                JLabel name = Ui.label(labels != null && i < labels.length && labels[i] != null ? labels[i] : keys[i], 13.5f, sel);
                row.add(name, BorderLayout.CENTER);
                if(subs != null && i < subs.length && subs[i] != null && !subs[i].isEmpty()){
                    JLabel sub = Ui.subLabel(subs[i]);
                    row.add(sub, BorderLayout.SOUTH);
                }
                if(sel){
                    JLabel cur = Ui.badge("当前", Ui.ACCENT);
                    JPanel wrap = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
                    wrap.setOpaque(false);
                    wrap.add(cur);
                    row.add(wrap, BorderLayout.EAST);
                }
                row.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                row.addMouseListener(new MouseAdapter(){
                    public void mouseClicked(MouseEvent e){ result[0] = idx; d.dispose(); }
                    public void mouseEntered(MouseEvent e){ if(!sel) row.setBackground(Ui.PANEL2); }
                    public void mouseExited(MouseEvent e){ if(!sel) row.setBackground(Ui.PANEL); }
                });
                JPanel gap = new JPanel();
                gap.setOpaque(false);
                gap.setPreferredSize(new Dimension(1, 6));
                gap.setMaximumSize(new Dimension(Integer.MAX_VALUE, 6));
                list.add(row);
                list.add(gap);
            }
        }
        JScrollPane sp = Ui.scroll(list);
        sp.setPreferredSize(new Dimension(440, Math.min(400, Math.max(120, keys == null ? 120 : keys.length * 74))));
        root.add(sp, BorderLayout.CENTER);
        JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        btns.setOpaque(false);
        btns.setBorder(new EmptyBorder(8, 18, 16, 18));
        Ui.FlatButton cancel = Ui.button("取消").small();
        cancel.addActionListener(e -> d.dispose());
        btns.add(cancel);
        root.add(btns, BorderLayout.SOUTH);
        d.setContentPane(root);
        d.pack();
        d.setSize(Math.max(d.getWidth(), 460), d.getHeight());
        d.setLocationRelativeTo(parent);
        bindEsc(d);
        d.setVisible(true);
        return result[0];
    }

    /** Wrapped message body with correctly measured height (JTextArea wrapping needs a fixed width before pack). */
    private static JPanel messageBody(String message){
        JPanel body = new JPanel(new BorderLayout());
        body.setOpaque(false);
        body.setBorder(new EmptyBorder(14, 18, 10, 18));
        JTextArea ta = Ui.textArea(message, true, false, null);
        ta.setFont(Ui.font(13.5f, false));
        ta.setSize(new Dimension(422, Short.MAX_VALUE));
        Dimension pref = ta.getPreferredSize();
        ta.setPreferredSize(new Dimension(422, pref.height));
        body.add(ta, BorderLayout.CENTER);
        return body;
    }

    private static JDialog createDialog(Component parent, String title){
        Window w = parent == null ? null : SwingUtilities.getWindowAncestor(parent);
        JDialog d;
        if(w instanceof Frame) d = new JDialog((Frame)w, title == null ? "" : title, Dialog.ModalityType.APPLICATION_MODAL);
        else if(w instanceof Dialog) d = new JDialog((Dialog)w, title == null ? "" : title, Dialog.ModalityType.APPLICATION_MODAL);
        else d = new JDialog((Frame)null, title == null ? "" : title, Dialog.ModalityType.APPLICATION_MODAL);
        d.setUndecorated(true);
        d.setResizable(false);
        d.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        return d;
    }

    private static JPanel rootPanel(){
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Ui.PANEL);
        root.setBorder(new LineBorder(Ui.BORDER, 1));
        return root;
    }

    private static JPanel header(String title, final JDialog d){
        JPanel h = new JPanel(new BorderLayout());
        h.setOpaque(false);
        h.setBorder(new CompoundBorder(new MatteBorder(0, 0, 1, 0, Ui.BORDER), new EmptyBorder(12, 18, 12, 12)));
        JLabel t = Ui.label(title == null ? "" : title, 16, true);
        h.add(t, BorderLayout.CENTER);
        Ui.FlatButton close = new Ui.FlatButton("×", Ui.PANEL, Ui.TEXT, null);
        close.setFont(Ui.font(18, true));
        close.padX = 8; close.padY = 2;
        close.addActionListener(e -> d.dispose());
        h.add(close, BorderLayout.EAST);
        return h;
    }

    private static void bindEsc(final JDialog d){
        d.getRootPane().registerKeyboardAction(e -> d.dispose(),
            KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
            JComponent.WHEN_IN_FOCUSED_WINDOW);
    }
}
