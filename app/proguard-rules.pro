# Keep JNI callbacks invoked from libgatewatch_vpn.so
-keep class com.mskashef.gatewatch.vpn.NativeTunnelCallbacks { *; }
-keep class com.mskashef.gatewatch.vpn.ZdtunEngine { *; }
-keepclassmembers class com.mskashef.gatewatch.vpn.ZdtunEngine {
    native <methods>;
}

# Room entities and generated DAOs
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-dontwarn androidx.room.paging.**

# BouncyCastle (reflection-heavy X.509 / JCA provider classes)
-keep class org.bouncycastle.jce.provider.** { *; }
-keep class org.bouncycastle.asn1.** { *; }
-keep class org.bouncycastle.cert.** { *; }
-keep class org.bouncycastle.operator.** { *; }
-dontwarn org.bouncycastle.**
-dontwarn javax.naming.**

# Xray-core / AndroidLibXrayLite (gomobile Go/JNI bindings)
-keep class libv2ray.** { *; }
-keep class go.** { *; }
-dontwarn libv2ray.**
-dontwarn go.**
