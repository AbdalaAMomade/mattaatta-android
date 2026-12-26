# Keep KeyStoreBridge and MainActivity signatures for Android Keystore and BiometricPrompt.
-keep class com.mattaatta.KeyStoreBridge { *; }
-keep class com.mattaatta.MainActivity { *; }

# Keep line numbers for readable crash reports, hide the source file name.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
