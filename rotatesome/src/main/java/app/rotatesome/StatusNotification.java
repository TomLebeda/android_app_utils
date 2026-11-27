package app.rotatesome;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

/**
 * Silent ongoing notification whose status bar icon shows that the effect is active
 * (the overlay window was actually added). No icon while a selected app is in front means
 * the service did not trigger; an icon without the effect means the system ignored it.
 */
final class StatusNotification {

    private static final String CHANNEL_ID = "status";
    private static final int ID = 1;

    private final Context context;
    private final NotificationManager manager;

    StatusNotification(Context context) {
        this.context = context;
        manager = context.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL_ID,
                context.getString(R.string.channel_name), NotificationManager.IMPORTANCE_LOW));
    }

    void show(String text) {
        PendingIntent open = PendingIntent.getActivity(context, 0,
                new Intent(context, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        manager.notify(ID, new Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_status)
                .setContentTitle(context.getString(R.string.notification_title))
                .setContentText(text)
                .setContentIntent(open)
                .setCategory(Notification.CATEGORY_STATUS)
                .setOngoing(true)
                .setShowWhen(false)
                .build());
    }

    void cancel() {
        manager.cancel(ID);
    }
}
