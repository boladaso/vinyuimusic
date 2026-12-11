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
# --- VinyUi Music: regras para R8 ---

# Métodos expostos ao JavaScript das WebViews (Spotify web player, PoToken).
-keepattributes JavascriptInterface
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Anotações/signaturas usadas por Hilt, Compose e kotlinx.serialization.
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

# Stack traces legíveis nos crash reports do app.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Classes do Java de desktop referenciadas por bibliotecas em caminhos que o
# Android nunca executa (relatório gerado pelo AGP em missing_rules.txt).
-dontwarn java.beans.BeanDescriptor
-dontwarn java.beans.BeanInfo
-dontwarn java.beans.IntrospectionException
-dontwarn java.beans.Introspector
-dontwarn java.beans.PropertyDescriptor
-dontwarn javax.script.ScriptEngineFactory
