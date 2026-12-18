# youtubedl-android (+ Jackson used for its JSON models)
-keep class com.yausername.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-dontwarn com.fasterxml.jackson.**
-dontwarn java.beans.**
-dontwarn org.apache.commons.compress.**
-dontwarn org.tukaani.xz.**
-dontwarn com.github.luben.zstd.**
-dontwarn org.brotli.dec.**
-dontwarn javax.lang.model.**

# our own enums are persisted by name
-keepclassmembers enum com.songrichard.novastream.** { *; }

-keep class org.apache.commons.** { *; }
-keep class org.tukaani.** { *; }
-keep class com.github.luben.** { *; }
-keep class org.brotli.** { *; }

# Media3 / Compose are covered by their consumer rules; keep our manifest components by name
-keep class com.songrichard.novastream.Icon* { *; }
-keep class com.songrichard.novastream.PlayerActivity { *; }
-keep class com.songrichard.novastream.playback.PlaybackService { *; }
-dontwarn com.google.errorprone.annotations.**
-dontwarn org.checkerframework.**
-dontwarn org.slf4j.**
-dontwarn javax.annotation.**
