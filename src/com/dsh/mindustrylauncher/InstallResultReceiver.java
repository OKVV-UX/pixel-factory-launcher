package com.dsh.mindustrylauncher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.widget.Toast;

public class InstallResultReceiver extends BroadcastReceiver{
    @Override
    public void onReceive(Context context, Intent intent){
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        String msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
        String launchPkg = intent.getStringExtra("launch_pkg");
        if(status == PackageInstaller.STATUS_SUCCESS){
            Toast.makeText(context, "安装成功", Toast.LENGTH_LONG).show();
            if(launchPkg != null && !launchPkg.isEmpty()){
                try{
                    android.content.Intent launch = context.getPackageManager().getLaunchIntentForPackage(launchPkg);
                    if(launch != null){
                        launch.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                        context.startActivity(launch);
                    }
                }catch(Throwable ignored){}
            }
            context.getSharedPreferences("launcher", Context.MODE_PRIVATE).edit().remove("pendingPkg").remove("pendingCode").apply();
        }else if(status == PackageInstaller.STATUS_PENDING_USER_ACTION){
            Intent prompt = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if(prompt != null){
                prompt.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try{
                    context.startActivity(prompt);
                }catch(Throwable t){
                    Toast.makeText(context, "无法启动安装确认: " + t.getMessage(), Toast.LENGTH_LONG).show();
                }
            }
        }else{
            Toast.makeText(context, "安装失败: " + (msg == null ? String.valueOf(status) : msg), Toast.LENGTH_LONG).show();
        }
    }
}
