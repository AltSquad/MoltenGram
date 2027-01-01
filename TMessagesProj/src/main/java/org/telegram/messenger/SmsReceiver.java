package org.telegram.messenger;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class SmsReceiver extends BroadcastReceiver {

    public static volatile boolean retrieverStarted;
    public static volatile String retrieverResult;
    public static volatile String retrieverError;
    public static volatile String lastRetrievedCode;
    public static volatile int lastSubscriptionId = -1;

    public static void onRetrieverStart() {
        retrieverStarted = true;
        retrieverResult = null;
        retrieverError = null;
    }

    public static void onRetrieverError(Throwable error) {
        retrieverResult = "error";
        retrieverError = error != null ? error.getMessage() : "unknown";
    }

    public static void onRetrieverError(Exception error) {
        onRetrieverError((Throwable) error);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
    }
}
