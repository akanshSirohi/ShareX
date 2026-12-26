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

# Both Netty server bootstraps pass this class to ReflectiveChannelFactory.
-keepclassmembers class io.netty.channel.socket.nio.NioServerSocketChannel {
    public <init>();
}

# Netty checks this inherited annotation before reusing channel initializers.
-keepattributes RuntimeVisibleAnnotations
-keep,allowobfuscation @interface io.netty.channel.ChannelHandler$Sharable
-keep,allowshrinking,allowobfuscation @io.netty.channel.ChannelHandler$Sharable class io.netty.**

# ResourceLeakDetector validates these method names using getDeclaredMethods().
-keepclassmembers class io.netty.buffer.AbstractByteBufAllocator {
    *** toLeakAwareBuffer(...);
}
-keepclassmembers class io.netty.buffer.AdvancedLeakAwareByteBuf {
    *** touch(...);
    *** recordLeakNonRefCountingOperation(...);
}
-keepclassmembers class io.netty.util.ReferenceCountUtil {
    *** touch(...);
}

# This allocator index resolves its fence and atomic field updaters by name.
-keepclassmembers class io.netty.util.concurrent.ConcurrentSkipListIntObjMultimap {
    private static void acquireFenceFallback();
    volatile *** head;
}
-keepclassmembers class io.netty.util.concurrent.ConcurrentSkipListIntObjMultimap$Node {
    volatile *** next;
    volatile *** val;
}
-keepclassmembers class io.netty.util.concurrent.ConcurrentSkipListIntObjMultimap$Index {
    volatile *** right;
}

# Netty probes for these optional providers. Android uses platform TLS and gzip.
-dontwarn com.aayushatharva.brotli4j.**
-dontwarn com.github.luben.zstd.**
-dontwarn com.jcraft.jzlib.**
-dontwarn io.netty.internal.tcnative.**
-dontwarn javax.naming.ldap.LdapName
-dontwarn javax.naming.ldap.Rdn

# Optional desktop JVM diagnostics and logging providers used by Netty.
-dontwarn jdk.jfr.**
-dontwarn org.apache.log4j.**
-dontwarn org.apache.logging.log4j.**
-dontwarn org.jetbrains.annotations.Async$Execute
-dontwarn org.jetbrains.annotations.Async$Schedule

# Markwon's optional animated GIF decoder is unused. Gallery images use BitmapFactory.
-dontwarn pl.droidsonroids.gif.GifDrawable

# AndroidSVG maps XML tag and attribute strings to enum names.
-keepclassmembers enum com.caverock.androidsvg.** { *; }
