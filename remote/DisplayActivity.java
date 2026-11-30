package cn.ohmyterm.scrcpy.remote;

/** Runs as the remote ADB shell, never as the controller app. */
public final class DisplayActivity {
    public static void main(String[] args) {
        try {
            Object binder=Class.forName("android.os.ServiceManager").getMethod("getService",String.class).invoke(null,"power");
            Class<?> token=Class.forName("android.os.IBinder");
            Object power=Class.forName("android.os.IPowerManager$Stub").getMethod("asInterface",token).invoke(null,binder);
            Class<?> api=Class.forName("android.os.IPowerManager");
            int sdk=Class.forName("android.os.Build$VERSION").getField("SDK_INT").getInt(null);
            long time=(Long)Class.forName("android.os.SystemClock").getMethod("uptimeMillis").invoke(null);
            // USER_ACTIVITY_EVENT_OTHER, flags=0: restore normal activity brightness without changing settings.
            if(sdk>=31)api.getMethod("userActivity",int.class,long.class,int.class,int.class).invoke(power,0,time,0,0);
            else api.getMethod("userActivity",long.class,int.class,int.class).invoke(power,time,0,0);
            System.out.println("DISPLAY_ACTIVITY_OK");System.out.flush();System.exit(0);
        } catch(Throwable error) {
            System.err.println("DISPLAY_ACTIVITY_ERROR");error.printStackTrace();System.exit(1);
        }
    }
}
