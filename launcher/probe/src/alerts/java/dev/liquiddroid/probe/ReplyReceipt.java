package dev.liquiddroid.probe;

import android.app.NotificationManager;
import android.app.RemoteInput;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

/** Only the synthetic free-form reply, sent to our private broadcast,
 * can change this notification. Never log or echo input. */
public final class ReplyReceipt extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        Bundle data = RemoteInput.getResultsFromIntent(intent);
        if (data == null || !"Received".contentEquals(data.getCharSequence("fixtureReply", "")) ||
                RemoteInput.getResultsSource(intent) != RemoteInput.SOURCE_FREE_FORM_INPUT) return;
        context.getSystemService(NotificationManager.class).notify(2,
                AlertProbe.row(context, "HomeReplied").setOnlyAlertOnce(true).build());
    }
}
