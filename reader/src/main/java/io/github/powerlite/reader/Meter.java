package io.github.powerlite.reader;

import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import io.github.powerlite.meter.PanelFields;
import java.util.ArrayList;

/** Short, explicit, read-only sampling run started with adb shell am instrument. */
public class Meter extends Instrumentation {
    private int count;

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        count = Math.min(120, Math.max(1, Integer.parseInt(args.getString("count", "1"))));
        start();
    }

    @Override public void onStart() {
        UiAutomation ui = getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
        SystemClock.sleep(500);
        int sent = 0;
        for (int i = 0; i < count; i++) {
            if (i > 0) SystemClock.sleep(2000);
            ArrayList<String> fields = PanelFields.read(ui.getRootInActiveWindow());
            if (fields.isEmpty()) break;
            Intent update = new Intent().setClassName("io.github.powerlite.debug", "io.github.powerlite.MeterReceiver")
                .putStringArrayListExtra("panel", fields);
            getContext().sendBroadcast(update);
            sent++;
            Bundle status = new Bundle();
            status.putString("stream", fields.toString() + "\n");
            sendStatus(1, status);
        }
        Bundle result = new Bundle();
        result.putInt("sent", sent);
        finish(0, result);
    }
}
