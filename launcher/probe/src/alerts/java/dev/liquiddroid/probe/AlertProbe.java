package dev.liquiddroid.probe;

import android.app.Activity;
import android.app.Instrumentation;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

// A different application UID, installed only on the new hosted phone.
// Posting and permission to listen belong to different applications.
public final class AlertProbe extends Instrumentation {
    private static final String CHANNEL = "home-test";

    @Override public void onCreate(Bundle arguments) { start(); }

    private Notification.Builder row(String name) {
        return new Notification.Builder(getTargetContext(), CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(name)
                .setContentText("LiquidHomeFixture");
    }

    @Override public void onStart() {
        Context context = getTargetContext();
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(
                CHANNEL, "Home test", NotificationManager.IMPORTANCE_LOW));
        Intent activity = new Intent(Intent.ACTION_VIEW, Uri.parse("liquidhome://fixture/open"))
                .setClassName("dev.liquiddroid.launcher", "dev.liquiddroid.launcher.HomeActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent action = PendingIntent.getActivity(context, 1, activity,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        manager.notify(1, row("HomeLaunch").setContentIntent(action).build());
        manager.notify(2, row("HomeDismiss").build());
        manager.notify(3, row("HomeHidden").setVisibility(Notification.VISIBILITY_SECRET).build());
        manager.notify(4, row("HomeProgress").setOngoing(true).setProgress(100, 42, false).build());
        long until = android.os.SystemClock.elapsedRealtime() + 10000L;
        while (manager.getActiveNotifications().length != 4 && android.os.SystemClock.elapsedRealtime() < until) {
            android.os.SystemClock.sleep(100);
        }
        Bundle result = new Bundle();
        result.putInt("fixtureCount", manager.getActiveNotifications().length);
        finish(Activity.RESULT_OK, result);
    }
}
