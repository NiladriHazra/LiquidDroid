package dev.liquiddroid.probe;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.ContentResolver;
import android.net.Uri;
import android.os.Bundle;

// Instrument this APK itself so binder attribution is a real, separate application UID.
public final class Probe extends Instrumentation {
    private static final Uri URI = Uri.parse("content://dev.liquiddroid.launcher.appearance");
    private static final String METHOD = "isGlassEnabled";

    @Override public void onCreate(Bundle arguments) {
        start();
    }

    @Override public void onStart() {
        ContentResolver resolver = getTargetContext().getContentResolver();
        Bundle extra = new Bundle();
        extra.putString("package", "dev.liquiddroid.probe.first");
        reject(resolver.call(URI, METHOD, "dev.liquiddroid.probe.first", null));
        reject(resolver.call(URI, METHOD, null, extra));
        reject(resolver.call(URI, "list", null, null));
        if (resolver.query(URI, null, null, null, null) != null ||
                resolver.delete(URI, null, null) != 0) {
            throw new AssertionError("Unexpected table access");
        }
        Bundle reply = resolver.call(URI, METHOD, null, null);
        String answer = "unavailable";
        if (reply != null && !reply.isEmpty()) {
            if (reply.size() != 1 || !(reply.get("enabled") instanceof Boolean)) {
                throw new AssertionError("Invalid response shape");
            }
            answer = Boolean.toString(reply.getBoolean("enabled"));
        }
        Bundle result = new Bundle();
        result.putString("appearance", answer);
        finish(Activity.RESULT_OK, result);
    }

    private static void reject(Bundle reply) {
        if (reply != null && !reply.isEmpty()) throw new AssertionError("Unexpected extra data");
    }
}
