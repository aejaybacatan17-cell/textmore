package ph.edu.ngmnhs.textmore;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Android tells us here whether each SMS part really left the phone. */
public class SentReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        String token = intent.getStringExtra("token");
        if (token == null) return;
        SmsSender.Waiter w = SmsSender.WAIT.get(token);
        if (w == null) return;
        int rc = getResultCode();
        if (rc != Activity.RESULT_OK && w.error == null) w.error = SmsSender.describe(rc);
        w.latch.countDown();
    }
}
