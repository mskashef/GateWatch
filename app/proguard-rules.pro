# Keep JNI callbacks invoked from libgatewatch_vpn.so
-keep class com.mskashef.gatewatch.vpn.NativeTunnelCallbacks { *; }
-keepclassmembers class com.mskashef.gatewatch.vpn.ZdtunEngine {
    native <methods>;
}
