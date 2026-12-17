package ph.edu.ngmnhs.textmore;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Keeps running in the background: (1) fetches texts from the website and sends them, (2) sends a numbers file in bulk. */
public class SmsService extends Service {
    static volatile boolean running = false;
    static volatile boolean bulkRunning = false;
    static volatile boolean stopBulk = false;
    static volatile int sentCount = 0, failCount = 0, bulkTotal = 0, bulkDone = 0;
    static volatile String status = "Stopped";
    private static final ArrayList<String> LOG = new ArrayList<String>();

    private Thread poller, bulker;
    private PowerManager.WakeLock wl;
    private static final String CH = "textmore";

    static synchronized void log(String s) {
        String t = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
        LOG.add(t + "  " + s);
        while (LOG.size() > 300) LOG.remove(0);
    }

    static synchronized String logText() {
        StringBuilder sb = new StringBuilder();
        for (int i = LOG.size() - 1; i >= 0 && i > LOG.size() - 70; i--) sb.append(LOG.get(i)).append('\n');
        return sb.toString();
    }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("textmore", MODE_PRIVATE); }

    @Override public IBinder onBind(Intent i) { return null; }

    private Notification notif(String text) {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            nm.createNotificationChannel(new NotificationChannel(CH, "TextMore sending", NotificationManager.IMPORTANCE_LOW));
            b = new Notification.Builder(this, CH);
        } else {
            b = new Notification.Builder(this);
        }
        return b.setContentTitle("TextMore is running").setContentText(text)
                .setSmallIcon(android.R.drawable.stat_notify_chat).setContentIntent(pi).setOngoing(true).build();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && "STOP".equals(intent.getAction())) {
            stopAll();
            stopSelf();
            return START_NOT_STICKY;
        }
        Notification n = notif("Sending texts from this phone's SIM");
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        else startForeground(1, n);
        if (wl == null) {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "textmore:send");
            wl.acquire();
        }
        SharedPreferences p = prefs(this);
        if (!running) {
            running = true;
            status = "Starting...";
            if (!p.getString("url", "").isEmpty() && !p.getString("key", "").isEmpty()) {
                poller = new Thread(new Runnable() { public void run() { pollLoop(); } }, "tm-poll");
                poller.start();
            } else {
                status = "Bulk only (no website key set)";
            }
        }
        if (intent != null && intent.getBooleanExtra("bulk", false) && !bulkRunning) {
            stopBulk = false;
            bulker = new Thread(new Runnable() { public void run() { bulkLoop(); } }, "tm-bulk");
            bulker.start();
        }
        return START_STICKY;
    }

    private void stopAll() {
        running = false;
        stopBulk = true;
        status = "Stopped";
        if (poller != null) poller.interrupt();
        if (bulker != null) bulker.interrupt();
        if (wl != null && wl.isHeld()) wl.release();
        wl = null;
        log("Stopped.");
    }

    @Override
    public void onDestroy() {
        running = false;
        if (wl != null && wl.isHeld()) wl.release();
        super.onDestroy();
    }

    private static boolean nap(long ms) {
        try { Thread.sleep(ms); return true; } catch (InterruptedException e) { return false; }
    }

    private void maybeStopSelf() {
        if (!bulkRunning && (poller == null || !poller.isAlive())) {
            running = false;
            if (wl != null && wl.isHeld()) wl.release();
            wl = null;
            stopSelf();
        }
    }

    /* ---------------- texts that come from the website ---------------- */
    private void pollLoop() {
        ArrayList<JSONObject> unreported = new ArrayList<JSONObject>();
        log("Connecting to the website...");
        while (running) {
            SharedPreferences p = prefs(this);
            String url = p.getString("url", ""), key = p.getString("key", "");
            int poll = Math.max(2, p.getInt("poll", 5));
            long delay = Math.max(300, p.getInt("delay", 1000));
            try {
                if (!unreported.isEmpty()) flush(url, key, unreported);          // always tell the website first: no double texts
                JSONObject req = new JSONObject();
                req.put("action", "pull").put("limit", 20).put("min_age", 5).put("device", Build.MODEL).put("sent_total", sentCount);
                JSONObject r = Api.call(url, key, req);
                if (!r.optBoolean("ok")) {
                    status = "Website says: " + r.optString("message");
                    log(status);
                    if (!nap(15000)) break;
                    continue;
                }
                JSONArray jobs = r.optJSONArray("jobs");
                if (jobs == null || jobs.length() == 0) {
                    status = "Online - waiting for texts";
                } else {
                    for (int i = 0; i < jobs.length() && running; i++) {
                        JSONObject j = jobs.getJSONObject(i);
                        long id = j.getLong("id");
                        String phone = SmsSender.normalize(j.optString("phone")), msg = j.optString("message");
                        if (phone.isEmpty()) {
                            JSONObject o = new JSONObject();
                            o.put("id", id).put("ok", false).put("error", "bad phone number").put("permanent", true);
                            unreported.add(o);
                            failCount++;
                            log("FAILED #" + id + ": bad phone number");
                            if (!nap(delay)) break;
                            continue;
                        }
                        status = "Sending #" + id;
                        SmsSender.Result res = SmsSender.send(this, phone, msg);
                        JSONObject o = new JSONObject();
                        o.put("id", id).put("ok", res.ok).put("error", res.error).put("permanent", res.permanent);
                        unreported.add(o);
                        if (res.ok) { sentCount++; log("sent #" + id + " to " + phone); }
                        else { failCount++; log("FAILED #" + id + " to " + phone + ": " + res.error); }
                        if (!nap(delay)) break;
                    }
                    flush(url, key, unreported);
                    status = "Online - waiting for texts";
                }
            } catch (SecurityException se) {
                status = "NO SMS PERMISSION - open TextMore and tap Allow";
                log(status);
                if (!nap(10000)) break;
                continue;
            } catch (Exception e) {
                status = "Cannot reach the website";
                log(String.valueOf(e.getMessage()));
                if (!nap(10000)) break;
                continue;
            }
            if (!nap(poll * 1000L)) break;
        }
        status = running ? status : "Stopped";
        maybeStopSelf();
    }

    private void flush(String url, String key, ArrayList<JSONObject> list) throws Exception {
        if (list.isEmpty()) return;
        JSONArray arr = new JSONArray();
        for (JSONObject o : list) arr.put(o);
        JSONObject req = new JSONObject();
        req.put("action", "done").put("results", arr).put("device", Build.MODEL);
        JSONObject r = Api.call(url, key, req);
        if (r.optBoolean("ok")) list.clear();
        else throw new Exception("Website refused the report: " + r.optString("message"));
    }

    /* ---------------- a numbers file, sent straight from this phone ---------------- */
    private void bulkLoop() {
        bulkRunning = true;
        SharedPreferences p = prefs(this);
        try {
            File f = new File(getFilesDir(), "bulk.txt");
            if (!f.exists()) { log("No numbers file loaded."); return; }
            List<String> lines = new ArrayList<String>();
            BufferedReader br = new BufferedReader(new FileReader(f));
            String ln;
            while ((ln = br.readLine()) != null) if (!ln.trim().isEmpty()) lines.add(ln);
            br.close();
            String tpl = p.getString("template", "");
            long delay = Math.max(300, p.getInt("delay", 1000));
            int pos = Math.min(p.getInt("bulk_pos", 0), lines.size());
            bulkTotal = lines.size();
            bulkDone = pos;
            log("Bulk sending: " + (lines.size() - pos) + " numbers to go.");
            while (!stopBulk && pos < lines.size()) {
                String[] a = lines.get(pos).split("\t", 2);
                String name = a.length > 1 ? a[1].trim() : "";
                String text = tpl.replace("{name}", name.isEmpty() ? "Parent" : name).replace("{parent}", name.isEmpty() ? "Parent" : name);
                status = "Bulk " + (pos + 1) + "/" + lines.size();
                SmsSender.Result res = SmsSender.send(this, a[0], text);
                if (res.ok) { sentCount++; log("sent to " + a[0]); } else { failCount++; log("FAILED " + a[0] + ": " + res.error); }
                pos++;
                bulkDone = pos;
                p.edit().putInt("bulk_pos", pos).apply();
                if (!nap(delay)) break;
            }
            if (pos >= lines.size()) {
                f.delete();
                p.edit().putInt("bulk_pos", 0).apply();
                log("Bulk finished: " + lines.size() + " numbers.");
                status = "Bulk finished";
            } else {
                log("Bulk paused at " + pos + "/" + lines.size() + ". Start again to continue.");
            }
        } catch (SecurityException se) {
            status = "NO SMS PERMISSION - open TextMore and tap Allow";
            log(status);
        } catch (Exception e) {
            log("Bulk error: " + e.getMessage());
        } finally {
            bulkRunning = false;
            maybeStopSelf();
        }
    }
}
