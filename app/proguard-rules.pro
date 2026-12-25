# Keep Remind model classes, persisted enums, and ViewModel constructors safe under R8
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*
-keep class com.portfolio.remind.model.** { *; }
-keepclassmembers enum com.portfolio.remind.model.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keepclassmembers class * extends androidx.lifecycle.ViewModel {
    <init>(...);
}
