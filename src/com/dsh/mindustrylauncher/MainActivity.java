package com.dsh.mindustrylauncher;

import android.app.Activity;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.JavascriptInterface;

public class MainActivity extends Activity{
    private WebView webView;
    private LauncherBridge bridge;

    @Override
    protected void onCreate(Bundle savedInstanceState){
        super.onCreate(savedInstanceState);
        setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        Window window = getWindow();
        if(Build.VERSION.SDK_INT >= 21){
            window.setStatusBarColor(Color.parseColor("#0d1117"));
            window.setNavigationBarColor(Color.parseColor("#0d1117"));
        }
        webView = new WebView(this);
        webView.setBackgroundColor(Color.parseColor("#0d1117"));
        // 关闭 Android WebView 的 over-scroll 回弹/拉伸效果
        webView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        webView.setHorizontalScrollBarEnabled(false);
        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        s.setDefaultTextEncodingName("utf-8");
        s.setCacheMode(WebSettings.LOAD_NO_CACHE);
        webView.setWebViewClient(new WebViewClient());
        bridge = new LauncherBridge(this, webView);
        webView.addJavascriptInterface(bridge, "And");
        setContentView(webView);
        webView.loadUrl("file:///android_asset/index.html");
    }

    void notifyWeb(String js){
        if(webView != null){
            webView.post(new Runnable(){
                public void run(){
                    webView.evaluateJavascript(js, null);
                }
            });
        }
    }

    @Override
    protected void onResume(){
        super.onResume();
        notifyWeb("window.__onResume && window.__onResume();");
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, android.content.Intent data){
        super.onActivityResult(requestCode, resultCode, data);
        if(bridge != null) bridge.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults){
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        notifyWeb("window.__onResume && window.__onResume();");
    }

    @Override
    public void onBackPressed(){
        if(webView != null){
            webView.evaluateJavascript("window.__onBack && window.__onBack();", value -> {
                if(value == null || !"true".equals(value)){
                    MainActivity.super.onBackPressed();
                }
            });
        }else{
            super.onBackPressed();
        }
    }
}
