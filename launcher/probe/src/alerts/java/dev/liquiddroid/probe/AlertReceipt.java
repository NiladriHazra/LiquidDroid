package dev.liquiddroid.probe;

import android.app.Activity;
import android.app.NotificationManager;
import android.os.Bundle;

/** Reaching this private activity proves that the real PendingIntent ran.
 * No exported test route, launcher intent filter or test code in Home. */
public final class AlertReceipt extends Activity {
    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getSystemService(NotificationManager.class).notify(1,
                AlertProbe.row(this, "HomeOpened").setOnlyAlertOnce(true).setOngoing(true)
                        .setWhen(System.currentTimeMillis() + 300_000L)
                        .setUsesChronometer(true).setChronometerCountDown(true).build());
        finish();
    }
}
