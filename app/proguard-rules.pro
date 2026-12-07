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
