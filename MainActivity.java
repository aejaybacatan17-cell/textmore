package ph.edu.ngmnhs.textmore;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileWriter;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.LinkedHashMap;
import java.util.Map;

public class MainActivity extends Activity {
    private static final int PICK = 77;
    private static final int BLUE = Color.parseColor("#1d4ed8");
    private SharedPreferences p;
    private EditText url, key, poll, delay, testNum, testMsg, template;
    private TextView state, fileInfo, logView;
    private final Handler h = new Handler();

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    private TextView label(String t, boolean big) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextColor(big ? Color.parseColor("#0f172a") : Color.parseColor("#64748b"));
        v.setTextSize(big ? 18 : 13);
        if (big) v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setPadding(0, dp(big ? 18 : 8), 0, dp(4));
        return v;
    }

    private EditText field(String hint, String value, int type) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(value);
        e.setInputType(type);
        e.setSingleLine(type != (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE));
        e.setTextSize(15);
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.WHITE);
        g.setStroke(dp(1), Color.parseColor("#dbe1ee"));
        g.setCornerRadius(dp(10));
        e.setBackground(g);
        e.setPadding(dp(12), dp(10), dp(12), dp(10));
        return e;
    }

    private Button button(String t, int color, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(t);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(15);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(12));
        b.setBackground(g);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(50));
        lp.topMargin = dp(8);
        b.setLayoutParams(lp);
        return b;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        p = SmsService.prefs(this);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Color.parseColor("#eef1f8"));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(30), dp(16), dp(30));
        sv.addView(root);

        TextView title = new TextView(this);
        title.setText("TextMore");
        title.setTextSize(30);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(BLUE);
        root.addView(title);
        TextView sub = new TextView(this);
        sub.setText("Sends texts from this phone's SIM. No limit from TextMore.");
        sub.setTextColor(Color.parseColor("#64748b"));
        root.addView(sub);

        state = new TextView(this);
        state.setTextSize(15);
        state.setTypeface(Typeface.DEFAULT_BOLD);
        state.setTextColor(Color.parseColor("#0f172a"));
        state.setPadding(dp(12), dp(12), dp(12), dp(12));
        GradientDrawable sg = new GradientDrawable();
        sg.setColor(Color.WHITE);
        sg.setCornerRadius(dp(12));
        sg.setStroke(dp(1), Color.parseColor("#dbe1ee"));
        state.setBackground(sg);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
        slp.topMargin = dp(14);
        state.setLayoutParams(slp);
        root.addView(state);

        root.addView(label("1. School website connection", true));
        root.addView(label("Website address", false));
        url = field("https://attendance-ngmnhs.site.je/", p.getString("url", "https://attendance-ngmnhs.site.je/"), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        root.addView(url);
        root.addView(label("API key (same as SMS_API_KEY in config.php)", false));
        key = field("paste the key", p.getString("key", ""), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        root.addView(key);
        root.addView(label("Check the website every (seconds)", false));
        poll = field("5", String.valueOf(p.getInt("poll", 5)), InputType.TYPE_CLASS_NUMBER);
        root.addView(poll);
        root.addView(label("Wait between texts (milliseconds, 1000 = 1 second)", false));
        delay = field("1000", String.valueOf(p.getInt("delay", 1000)), InputType.TYPE_CLASS_NUMBER);
        root.addView(delay);
        root.addView(button("Save and START", BLUE, new View.OnClickListener() { public void onClick(View v) { startService(false); } }));
        root.addView(button("STOP", Color.parseColor("#b91c1c"), new View.OnClickListener() { public void onClick(View v) { stopService(); } }));
        root.addView(button("Keep running in background (battery)", Color.parseColor("#475569"), new View.OnClickListener() { public void onClick(View v) { battery(); } }));

        root.addView(label("2. Send to all numbers in a file", true));
        root.addView(label("File: one number per line. Optional name after a comma, e.g.  09171234567,Maria", false));
        fileInfo = new TextView(this);
        fileInfo.setText(new File(getFilesDir(), "bulk.txt").exists() ? "A numbers file is loaded." : "No file loaded yet.");
        fileInfo.setTextColor(Color.parseColor("#0f172a"));
        root.addView(fileInfo);
        root.addView(button("Choose numbers file", Color.parseColor("#0369a1"), new View.OnClickListener() { public void onClick(View v) { pick(); } }));
        root.addView(label("Message ({name} = the name from the file)", false));
        template = field("Good day {name}! ...", p.getString("template", ""), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        template.setMinLines(3);
        template.setGravity(Gravity.TOP);
        root.addView(template);
        root.addView(button("SEND TO ALL NOW", Color.parseColor("#059669"), new View.OnClickListener() { public void onClick(View v) { startService(true); } }));
        root.addView(button("Pause bulk sending", Color.parseColor("#b45309"), new View.OnClickListener() {
            public void onClick(View v) { SmsService.stopBulk = true; Toast.makeText(MainActivity.this, "Pausing after the current text...", Toast.LENGTH_SHORT).show(); } }));

        root.addView(label("3. Send one test text", true));
        testNum = field("09XXXXXXXXX", "", InputType.TYPE_CLASS_PHONE);
        root.addView(testNum);
        testMsg = field("Message", "TextMore test", InputType.TYPE_CLASS_TEXT);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-1, -2);
        tlp.topMargin = dp(8);
        testMsg.setLayoutParams(tlp);
        root.addView(testMsg);
        root.addView(button("Send test", BLUE, new View.OnClickListener() { public void onClick(View v) { test(); } }));

        root.addView(label("Activity", true));
        logView = new TextView(this);
        logView.setTextSize(12);
        logView.setTypeface(Typeface.MONOSPACE);
        logView.setTextColor(Color.parseColor("#0f172a"));
        root.addView(logView);

        setContentView(sv);
        askPermissions();
        tick.run();
    }

    private final Runnable tick = new Runnable() {
        public void run() {
            String s = "Service: " + (SmsService.running ? "ON" : "OFF") + "\n" + SmsService.status
                    + "\nSent: " + SmsService.sentCount + "   Failed: " + SmsService.failCount;
            if (SmsService.bulkTotal > 0 && SmsService.bulkRunning) s += "\nBulk: " + SmsService.bulkDone + " / " + SmsService.bulkTotal;
            state.setText(s);
            logView.setText(SmsService.logText());
            h.postDelayed(this, 1000);
        }
    };

    @Override protected void onDestroy() { h.removeCallbacks(tick); super.onDestroy(); }

    private void askPermissions() {
        if (Build.VERSION.SDK_INT >= 23) {
            java.util.ArrayList<String> need = new java.util.ArrayList<String>();
            if (checkSelfPermission("android.permission.SEND_SMS") != 0) need.add("android.permission.SEND_SMS");
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != 0) need.add("android.permission.POST_NOTIFICATIONS");
            if (!need.isEmpty()) requestPermissions(need.toArray(new String[0]), 1);
        }
    }

    private boolean canSms() {
        return Build.VERSION.SDK_INT < 23 || checkSelfPermission("android.permission.SEND_SMS") == 0;
    }

    private void save() {
        int pl = 5, dl = 1000;
        try { pl = Integer.parseInt(poll.getText().toString().trim()); } catch (Exception e) { }
        try { dl = Integer.parseInt(delay.getText().toString().trim()); } catch (Exception e) { }
        p.edit().putString("url", url.getText().toString().trim()).putString("key", key.getText().toString().trim())
                .putInt("poll", Math.max(2, pl)).putInt("delay", Math.max(300, dl))
                .putString("template", template.getText().toString()).apply();
    }

    private void startService(boolean bulk) {
        save();
        if (!canSms()) { askPermissions(); Toast.makeText(this, "Allow SMS first, then tap again.", Toast.LENGTH_LONG).show(); return; }
        if (bulk) {
            if (!new File(getFilesDir(), "bulk.txt").exists()) { Toast.makeText(this, "Choose a numbers file first.", Toast.LENGTH_LONG).show(); return; }
            if (template.getText().toString().trim().isEmpty()) { Toast.makeText(this, "Type the message first.", Toast.LENGTH_LONG).show(); return; }
        }
        Intent i = new Intent(this, SmsService.class);
        i.putExtra("bulk", bulk);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
        SmsService.log(bulk ? "Bulk sending started." : "Started.");
    }

    private void stopService() {
        Intent i = new Intent(this, SmsService.class);
        i.setAction("STOP");
        startService(i);
    }

    private void battery() {
        try {
            Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Exception e) {
            try { startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); } catch (Exception e2) { }
        }
    }

    private void test() {
        final String num = SmsSender.normalize(testNum.getText().toString());
        final String msg = testMsg.getText().toString();
        if (num.isEmpty()) { Toast.makeText(this, "Type a Philippine mobile number like 09171234567", Toast.LENGTH_LONG).show(); return; }
        if (!canSms()) { askPermissions(); return; }
        new Thread(new Runnable() {
            public void run() {
                String out;
                try {
                    SmsSender.Result r = SmsSender.send(MainActivity.this, num, msg);
                    out = r.ok ? "Sent to " + num : "FAILED: " + r.error;
                } catch (SecurityException e) {
                    out = "No SMS permission. Allow it in Android settings.";
                }
                SmsService.log("test: " + out);
                final String o = out;
                runOnUiThread(new Runnable() { public void run() { Toast.makeText(MainActivity.this, o, Toast.LENGTH_LONG).show(); } });
            }
        }).start();
    }

    private void pick() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        startActivityForResult(i, PICK);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != PICK || res != RESULT_OK || data == null || data.getData() == null) return;
        try {
            InputStream in = getContentResolver().openInputStream(data.getData());
            BufferedReader br = new BufferedReader(new InputStreamReader(in, "UTF-8"));
            Map<String, String> map = new LinkedHashMap<String, String>();
            String ln;
            int bad = 0;
            while ((ln = br.readLine()) != null && map.size() < 100000) {
                if (ln.trim().isEmpty()) continue;
                String phone = "", name = "";
                for (String tok : ln.split("[,;\t]")) {
                    String t = tok.trim().replace("\"", "");
                    if (t.isEmpty()) continue;
                    String n = SmsSender.normalize(t);
                    if (phone.isEmpty() && !n.isEmpty()) phone = n;
                    else if (name.isEmpty() && t.matches(".*[A-Za-z].*")) name = t;
                }
                if (phone.isEmpty()) { bad++; continue; }
                if (!map.containsKey(phone)) map.put(phone, name);
            }
            br.close();
            FileWriter fw = new FileWriter(new File(getFilesDir(), "bulk.txt"));
            for (Map.Entry<String, String> e : map.entrySet()) fw.write(e.getKey() + "\t" + e.getValue() + "\n");
            fw.close();
            p.edit().putInt("bulk_pos", 0).apply();
            fileInfo.setText(map.size() + " numbers loaded" + (bad > 0 ? " (" + bad + " lines skipped: not a PH mobile number or a header)" : "") + ".");
        } catch (Exception e) {
            fileInfo.setText("Could not read the file: " + e.getMessage());
        }
    }
}
