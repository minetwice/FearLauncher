package net.kdt.pojavlaunch.downloader;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;

/**
 * FEAR: keeps a download alive while the launcher is in the background.
 *
 * <p>Android drops an app's network access shortly after it leaves the foreground unless
 * something is holding a foreground service - which is why a download started and then
 * backgrounded would simply stop, sometimes mid-file, with nothing in the log to say why.
 *
 * <p>This holds that service for exactly as long as there is work: Downloader starts it with the
 * first task and stops it with the last. The notification is required by the platform and is
 * deliberately quiet - ongoing, no sound, no vibration.
 */
public class DownloadService extends Service {
    public static final String CHANNEL_ID = "fear_downloads";
    private static final int NOTIFICATION_ID = 0xFE41;

    private static volatile int sRefCount = 0;

    /** Called when a download batch starts. */
    public static void acquire(Context context) {
        try {
            synchronized (DownloadService.class) {
                if (sRefCount++ == 0) {
                    Intent i = new Intent(context, DownloadService.class);
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        context.startForegroundService(i);
                    } else {
                        context.startService(i);
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    /** Called when the batch finishes, whatever the outcome. */
    public static void release(Context context) {
        try {
            synchronized (DownloadService.class) {
                if (sRefCount > 0 && --sRefCount == 0) {
                    context.stopService(new Intent(context, DownloadService.class));
                }
            }
        } catch (Throwable ignored) {}
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            Notification n = buildNotification();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, n,
                        android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            } else {
                startForeground(NOTIFICATION_ID, n);
            }
        } catch (Throwable ignored) {}
        return START_NOT_STICKY;
    }

    private Notification buildNotification() {
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null && nm.getNotificationChannel(CHANNEL_ID) == null) {
                NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "Downloads",
                        NotificationManager.IMPORTANCE_LOW);
                ch.setShowBadge(false);
                ch.enableVibration(false);
                ch.setSound(null, null);
                nm.createNotificationChannel(ch);
            }
            b = new Notification.Builder(this, CHANNEL_ID);
        } else {
            b = new Notification.Builder(this);
        }
        b.setContentTitle("Fear Launcher")
         .setContentText("Downloading...")
         .setSmallIcon(android.R.drawable.stat_sys_download)
         .setOngoing(true)
         .setOnlyAlertOnce(true);
        return b.build();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public void onDestroy() {
        sRefCount = 0;
        super.onDestroy();
    }
}
