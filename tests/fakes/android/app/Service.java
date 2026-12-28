package android.app;

import android.content.Context;
import android.content.Intent;
import android.os.IBinder;

public abstract class Service extends Context {
    public static final int START_STICKY = 1;

    public void onCreate() {
    }

    public void onDestroy() {
    }

    public int onStartCommand(Intent i, int flags, int id) {
        return 0;
    }

    public abstract IBinder onBind(Intent i);

    public void startForeground(int id, Notification n) {
    }
}
