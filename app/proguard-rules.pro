# The system instantiates these by name from the manifest / device-admin metadata,
# so they must survive shrinking even though nothing in our code references them directly.
-keep class com.urbanmonk.zenmode.admin.ZenDeviceAdminReceiver { *; }
-keep class com.urbanmonk.zenmode.boot.BootReceiver { *; }
-keep class com.urbanmonk.zenmode.service.ZenSessionService { *; }
