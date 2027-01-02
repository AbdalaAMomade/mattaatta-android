# Keep KeyStoreBridge and MainActivity signatures for Android Keystore and BiometricPrompt.
-keep class com.mattaatta.KeyStoreBridge { *; }
-keep class com.mattaatta.MainActivity { *; }

# Keep data models used by Gson serialization (backups, SharedPreferences, drafts, Room converters).
-keep class com.mattaatta.model.** { *; }
-keep class com.mattaatta.gateway.** { *; }
-keep class com.mattaatta.repository.AcademicCatalogSnapshot { *; }
-keep class com.mattaatta.tts.PendingReadState { *; }

# Keep line numbers for readable crash reports, hide the source file name.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
