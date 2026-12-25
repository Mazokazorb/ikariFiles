# Keep Compose, Media3, Zip4j, Junrar, and Compress classes cleanly
-dontwarn org.apache.commons.compress.**
-dontwarn org.tukaani.xz.**
-dontwarn com.github.luben.zstd.**
-dontwarn org.brotli.**
-dontwarn com.github.junrar.**
-dontwarn net.lingala.zip4j.**
-dontwarn org.slf4j.**
-dontwarn javax.annotation.**
-dontwarn java.lang.management.**

-keep class com.mazokazorb.ikarifiles.model.** { *; }
-keep class androidx.media3.** { *; }
-keep class com.github.junrar.** { *; }
-keep class net.lingala.zip4j.** { *; }
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
