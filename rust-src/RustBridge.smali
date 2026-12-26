.class public Lmindustry/RustBridge;
.super Ljava/lang/Object;
.source "RustBridge.java"

.field public static final TAG:Ljava/lang/String; = "RustBridge"
.field public static loaded:Z

.method static constructor <clinit>()V
    .locals 2
    const/4 v0, 0x0
    sput-boolean v0, Lmindustry/RustBridge;->loaded:Z
    :try_start_0
    const-string v1, "mindustry_rust"
    invoke-static {v1}, Ljava/lang/System;->loadLibrary(Ljava/lang/String;)V
    const/4 v1, 0x1
    sput-boolean v1, Lmindustry/RustBridge;->loaded:Z
    :try_end_0
    .catch Ljava/lang/Throwable; {:try_start_0 .. :try_end_0} :catch_0
    goto :goto_0
    :catch_0
    move-exception v1
    :goto_0
    return-void
.end method

.method public static isLoaded()Z
    .locals 1
    sget-boolean v0, Lmindustry/RustBridge;->loaded:Z
    return v0
.end method

.method public static sleep(JI)V
    .registers 7
    sget-boolean v0, Lmindustry/RustBridge;->loaded:Z
    if-eqz v0, :cond_0
    const-wide/32 v0, 0xf4240
    mul-long/2addr v0, v4
    int-to-long v2, v6
    add-long/2addr v0, v2
    invoke-static {v0, v1}, Lmindustry/RustBridge;->nativeSleepNanos(J)V
    return-void
    :cond_0
    invoke-static {v4, v5, v6}, Larc/util/async/Threads;->sleep(JI)V
    return-void
.end method

.method public static version()Ljava/lang/String;
    .locals 1
    sget-boolean v0, Lmindustry/RustBridge;->loaded:Z
    if-eqz v0, :cond_0
    invoke-static {}, Lmindustry/RustBridge;->nativeVersion()Ljava/lang/String;
    move-result-object v0
    return-object v0
    :cond_0
    const-string v0, "native-unavailable"
    return-object v0
.end method

.method public static native nativeSleepNanos(J)V
.end method

.method public static native nativeVersion()Ljava/lang/String;
.end method
