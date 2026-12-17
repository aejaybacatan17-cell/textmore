package ph.edu.ngmnhs.textmore;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.telephony.SmsManager;

import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Sends one text from this phone's SIM and waits to learn if it worked. */
final class SmsSender {
    static final ConcurrentHashMap<String, Waiter> WAIT = new ConcurrentHashMap<String, Waiter>();
    private static final AtomicInteger CODE = new AtomicInteger(1);

    static final class Waiter {
        final CountDownLatch latch;
        volatile String error;
        Waiter(int n) { latch = new CountDownLatch(n); }
    }

    static final class Result {
        final boolean ok;
        final String error;
        final boolean permanent;
        Result(boolean ok, String error, boolean permanent) { this.ok = ok; this.error = error; this.permanent = permanent; }
    }

    private SmsSender() {}

    static String describe(int rc) {
        switch (rc) {
            case 1: return "generic failure (check load / SIM)";
            case 2: return "radio off (airplane mode?)";
            case 3: return "bad message data";
            case 4: return "no signal / no service";
            case 5: return "SMS limit reached - tap Allow when Android asks";
            case 6: return "Android blocked the send - tap Allow / Always allow";
            default: return "send error " + rc;
        }
    }

    private static SmsManager manager(Context ctx) {
        SmsManager m = null;
        if (Build.VERSION.SDK_INT >= 31) m = ctx.getSystemService(SmsManager.class);
        if (m == null) m = SmsManager.getDefault();
        return m;
    }

    /** Philippine number to +639XXXXXXXXX, or "" if it does not look like a mobile number. */
    static String normalize(String raw) {
        if (raw == null) return "";
        String d = raw.replaceAll("[^0-9]", "");
        if (d.startsWith("63") && d.length() == 12) return "+" + d;
        if (d.startsWith("09") && d.length() == 11) return "+63" + d.substring(1);
        if (d.startsWith("9") && d.length() == 10) return "+63" + d;
        return "";
    }

    static Result send(Context ctx, String phone, String text) {
        if (!phone.matches("\\+639\\d{9}")) return new Result(false, "bad phone number: " + phone, true);
        if (text == null || text.trim().isEmpty()) return new Result(false, "empty message", true);
        String token = UUID.randomUUID().toString();
        try {
            SmsManager sm = manager(ctx);
            ArrayList<String> parts = sm.divideMessage(text);
            Waiter w = new Waiter(parts.size());
            WAIT.put(token, w);
            ArrayList<PendingIntent> sent = new ArrayList<PendingIntent>();
            for (int i = 0; i < parts.size(); i++) {
                Intent it = new Intent(ctx, SentReceiver.class);
                it.setAction("ph.edu.ngmnhs.textmore.SENT");
                it.putExtra("token", token);
                sent.add(PendingIntent.getBroadcast(ctx, CODE.incrementAndGet(), it,
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
            }
            if (parts.size() == 1) sm.sendTextMessage(phone, null, text, sent.get(0), null);
            else sm.sendMultipartTextMessage(phone, null, parts, sent, null);
            boolean done = w.latch.await(30, TimeUnit.SECONDS);
            WAIT.remove(token);
            if (!done) return new Result(true, "", false);     // no confirmation: assume it left (avoids double texts)
            if (w.error == null) return new Result(true, "", false);
            return new Result(false, w.error, false);
        } catch (SecurityException e) {
            WAIT.remove(token);
            throw e;                                            // SMS permission missing: the service pauses
        } catch (IllegalArgumentException e) {
            WAIT.remove(token);
            return new Result(false, "rejected: " + e.getMessage(), true);
        } catch (Exception e) {
            WAIT.remove(token);
            return new Result(false, String.valueOf(e.getMessage()), false);
        }
    }
}
