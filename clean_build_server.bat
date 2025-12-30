@echo off
set JAVA_HOME=D:\workspace\android\jdk17\jdk-17.0.10+7
echo Starting server clean build...
call "D:\workspace\android\Projects\WifiPhoneDialer\gradlew.bat" clean :server:assembleDebug --no-daemon
echo Server build complete!
dir "D:\workspace\android\Projects\WifiPhoneDialer\server\build\outputs\apk\debug\*.apk"
