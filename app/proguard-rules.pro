# Keep Android Entry Points & ViewBinding classes intact
-keep class work.mohitpatel.ifthen.service.** { *; }
-keep class work.mohitpatel.ifthen.ui.** { *; }
-keepclassmembers class * extends android.app.Activity {
    public void *(android.view.View);
}
