@echo off
set JAVA_HOME=D:\workspace\android\jdk17\jdk-17.0.10+7
set PATH=%JAVA_HOME%\bin;%PATH%
cd /d D:\workspace\android\Projects\WifiPhoneDialer
gradlew.bat :server:assembleDebug --no-daemon
