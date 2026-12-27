# Glance makes these objects by reflection. Its own rule keeps only the class and not the constructor,
# so that a touch on a checkbox in a widget had no effect in the release build.
-keepclassmembers class * implements androidx.glance.appwidget.action.ActionCallback { public <init>(); }
