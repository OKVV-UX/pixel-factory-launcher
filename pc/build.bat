@echo off
cd /d "%~dp0"
if exist build rmdir /s /q build
mkdir build\classes
xcopy res\pc_res build\classes\pc_res /E /I /Q >nul
dir /s /b src\*.java > build\sources.txt
javac -encoding UTF-8 -source 8 -target 8 -d build\classes @build\sources.txt
if errorlevel 1 exit /b 1
> build\manifest.txt echo Main-Class: com.dsh.mindustrylauncher.pc.Main
>> build\manifest.txt echo Implementation-Title: PixelFactoryLauncher-PC
>> build\manifest.txt echo Implementation-Version: 10.12
jar cfm build\PixelFactoryLauncher-PC-10.12.jar build\manifest.txt -C build\classes .
echo built build\PixelFactoryLauncher-PC-10.12.jar
