@echo off
rem Builds dist\AppGrouper\AppGrouper.exe, which needs no Java installed. Exit App Grouper first.
cd /d "%~dp0"
call mvn -q -B package || exit /b 1
java -cp "target\app\*;target\test-classes" appgrouper.IconFile target\app.ico || exit /b 1
if exist dist\AppGrouper rmdir /s /q dist\AppGrouper || exit /b 1
jpackage --type app-image --name AppGrouper --app-version 1.0.0 --dest dist --input target\app ^
  --main-jar app-grouper.jar --main-class appgrouper.Main --icon target\app.ico ^
  --add-modules java.desktop,java.logging,java.sql,jdk.unsupported ^
  --java-options --enable-native-access=ALL-UNNAMED --java-options -Xmx256m --java-options -XX:+UseSerialGC || exit /b 1
echo Built dist\AppGrouper\AppGrouper.exe
