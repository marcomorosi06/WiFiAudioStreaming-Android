# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile
# WFAS v3: libwfas3 binds its methods by class name (RegisterNatives), so
# these classes and their native methods keep their names if R8 is enabled.
-keep class com.cuscus.wifiaudiostreaming.wfas3.Wfas3Native { native <methods>; }
-keep class com.cuscus.wifiaudiostreaming.wfas3.Wfas3Opus { native <methods>; }

# NetAddr.literalHost reads Ktor's internal InetSocketAddress.address by
# reflection (JVM name getAddress$ktor_network).
-keepclassmembers class io.ktor.network.sockets.** {
    *** getAddress$ktor_network();
}

# Glance creates the widgets' ActionCallback classes by name.
-keep class * extends androidx.glance.appwidget.action.ActionCallback { <init>(); }

# Classes some libraries refer to but Android does not have, on code paths the
# app does not use: SLF4J 1.7 looks for a binding (none is shipped, so it logs
# nothing), BouncyCastle's LDAP helpers use JNDI.
-dontwarn org.slf4j.impl.StaticLoggerBinder
-dontwarn org.slf4j.impl.StaticMDCBinder
-dontwarn org.slf4j.impl.StaticMarkerBinder
-dontwarn javax.naming.**

# Tink (the encrypted store of the keys) refers to annotations only a compiler
# reads: nothing looks for them on the phone.
-dontwarn com.google.errorprone.annotations.CanIgnoreReturnValue
-dontwarn com.google.errorprone.annotations.CheckReturnValue
-dontwarn com.google.errorprone.annotations.Immutable
-dontwarn com.google.errorprone.annotations.RestrictedApi
-dontwarn javax.annotation.Nullable
-dontwarn javax.annotation.concurrent.GuardedBy
# Tink's protobuf reads the fields of its messages by name.
-keepclassmembers class * extends com.google.crypto.tink.shaded.protobuf.GeneratedMessageLite {
    <fields>;
}
