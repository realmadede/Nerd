# Nerd ProGuard / R8 rules
-keep class org.commitmentblocker.enforcement.CommitmentDeviceAdminReceiver { *; }
-keep class org.commitmentblocker.usage.CommitmentAccessibilityService { *; }
-keep class org.commitmentblocker.usage.ForegroundMonitorService { *; }
-keep class org.commitmentblocker.usage.BlockedAppNotificationListenerService { *; }
-keep class org.commitmentblocker.scheduler.BootAndTimeReceiver { *; }
-keep class org.commitmentblocker.scheduler.MidnightResetReceiver { *; }
-keep class org.commitmentblocker.scheduler.ReconciliationWorker { *; }
-keep class org.commitmentblocker.focus.FocusTimerService { *; }
-keep class org.commitmentblocker.focus.FocusPhaseAlarmReceiver { *; }
-keep class org.commitmentblocker.focus.TimetableAlarmReceiver { *; }
-keep class org.commitmentblocker.focus.TimetableBootReceiver { *; }
-keep class org.commitmentblocker.focus.NerdFocusTileService { *; }
-keep class org.commitmentblocker.focus.MindfulFrictionActivity { *; }
-keep class org.commitmentblocker.focus.AppBlockOverlayActivity { *; }
-keep class org.commitmentblocker.focus.TimeWarningOverlayActivity { *; }
-keep class org.commitmentblocker.focus.TimetableAlarmActivity { *; }
-keep class org.commitmentblocker.backup.DriveAutoSyncWorker { *; }
-keep class org.commitmentblocker.expenses.SubscriptionReminderWorker { *; }
-keep class org.commitmentblocker.widget.NerdWidgetProvider { *; }

# Keep AndroidLiquidGlass backdrop shader/effect classes
-keep class com.kyant.backdrop.** { *; }
-dontwarn com.kyant.backdrop.**

# Keep bundled ML Kit Latin text recognition classes
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**
