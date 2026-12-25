# Unused code goes; what's left keeps its names. The app is open source, so hiding them gains
# nothing, and error reports stay readable without a mapping file.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable

# Installer.shizukuProcess finds this private method by name.
-keepclassmembers class rikka.shizuku.Shizuku {
    *** newProcess(java.lang.String[], java.lang.String[], java.lang.String);
}

# Android keeps the daily check's class name between updates of the app.
-keep class io.github.shoalapps.shoal.data.UpdateWorker { <init>(...); }
