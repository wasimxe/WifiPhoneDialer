@echo off
set JAVA_HOME=D:\workspace\android\jdk17\jdk-17.0.10+7
echo Starting clean build...
call "D:\workspace\android\Projects\WifiPhoneDialer\gradlew.bat" clean :client:assembleDebug --no-daemon
echo Build complete!
dir "D:\workspace\android\Projects\WifiPhoneDialer\client\build\outputs\apk\debug\*.apk"
