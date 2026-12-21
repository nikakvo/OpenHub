# R8 rules of the app. Libraries bring their own rules (AndroidX, Room, WorkManager, Dagger,
# Retrofit, OkHttp, Gson, Glide, Media3, RxJava); only what the app itself needs is here.

# GitHub's JSON: Gson fills these classes by the names of their fields
-keep class com.thirtydegreesray.openhub.http.model.** { *; }
-keep class com.thirtydegreesray.openhub.mvp.model.** { *; }
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*

# DataAutoAccess (util.state): reflection on @AutoAccess fields. Field names are
# Bundle keys used by intent extras, so they must not be renamed or removed.
-keep @interface com.thirtydegreesray.openhub.util.state.AutoAccess
-keepclassmembers class * {
    @com.thirtydegreesray.openhub.util.state.AutoAccess <fields>;
}

# App event bus (common.AppEventBus): finds the @Subscribe methods by reflection
-keep @interface com.thirtydegreesray.openhub.common.Subscribe
-keepclassmembers class * {
    @com.thirtydegreesray.openhub.common.Subscribe <methods>;
}

# The themes name the view inflater (viewInflaterClass): AppCompat creates it by reflection
-keep class com.thirtydegreesray.openhub.ui.widget.OhViewInflater { <init>(); }

# Classes that libraries can use but Android or the app does not have:
# Bouncy Castle's LDAP certificate stores, jsoup's optional regex engine
-dontwarn javax.naming.**
-dontwarn com.google.re2j.**
