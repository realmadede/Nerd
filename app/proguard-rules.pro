# Personal Commitment Blocker ProGuard / R8 rules
-keep class org.commitmentblocker.enforcement.CommitmentDeviceAdminReceiver { *; }
-keep class org.commitmentblocker.usage.CommitmentAccessibilityService { *; }
-keep class org.commitmentblocker.scheduler.BootAndTimeReceiver { *; }
-keep class org.commitmentblocker.scheduler.MidnightResetReceiver { *; }
