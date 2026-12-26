package com.dsh.mindustrylauncher.pc;

import javax.swing.*;

public class Main{
    public static void main(final String[] args){
        try{
            System.setProperty("awt.useSystemAAFontSettings", "on");
            System.setProperty("swing.aatext", "true");
        }catch(Throwable ignored){}
        if(args != null){
            for(String a : args){
                if("--version".equals(a)){
                    System.out.println(Util.APP_NAME + " " + Util.APP_VERSION);
                    return;
                }
            }
        }
        SwingUtilities.invokeLater(new Runnable(){
            public void run(){
                try{
                    Ui.applyGlobalDefaults();
                    MainFrame frame = new MainFrame();
                    frame.setVisible(true);
                }catch(Throwable t){
                    t.printStackTrace();
                    try{
                        JOptionPane.showMessageDialog(null, "启动器启动失败：\n" + t, "错误", JOptionPane.ERROR_MESSAGE);
                    }catch(Throwable ignored){}
                }
            }
        });
    }
}
