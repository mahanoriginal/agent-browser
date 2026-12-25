-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.mahanoriginal.agentbrowser.agent.**$$serializer { *; }
-keepclassmembers class com.mahanoriginal.agentbrowser.agent.** {
    *** Companion;
}
-keepclasseswithmembers class com.mahanoriginal.agentbrowser.agent.** {
    kotlinx.serialization.KSerializer serializer(...);
}
