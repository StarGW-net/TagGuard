package tg;
import android.Manifest;
import android.app.*;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.*;
import android.text.InputType;
import android.widget.*;
import java.util.*;

public class Main extends Activity {
    private final Handler h = new Handler(Looper.getMainLooper());
    private LinearLayout found;
    private Button toggle;
    private TextView warning;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Tag.load(this);
        LinearLayout root = column();
        root.setPadding(32, 32, 32, 32);
        if (getActionBar() != null) getActionBar().hide();
        TextView title = text(root, "TagMonitor", 24);
        title.setGravity(android.view.Gravity.CENTER);
        bold(title);
        toggle = button(root, "", () -> {
            if (Guard.running) stopService(new Intent(this, Guard.class)); else start();
            h.postDelayed(this::draw, 300);
        });
        Button add = button(root, "ADD TAG", () -> edit(null));
        ((LinearLayout.LayoutParams) add.getLayoutParams()).topMargin = 24; // double the gap
        Switch mode = new Switch(this);
        mode.setText("Continuous scanning (more battery)");
        mode.setTextSize(16);
        mode.setPadding(0, 24, 0, 8);
        mode.setChecked(getSharedPreferences("settings", 0).getBoolean("continuous", true));
        mode.setOnCheckedChangeListener((v, on) -> {
            getSharedPreferences("settings", 0).edit().putBoolean("continuous", on).apply();
            Guard.rescan = true;
            for (Tag t : Tag.all) { t.maxGap = 0; t.gaps.clear(); } // start a fresh comparison
        });
        root.addView(mode);
        bold(text(root, "Tags:", 20));
        warning = text(root, "", 16);
        root.addView(found = column());
        ScrollView s = new ScrollView(this);
        s.addView(root);
        setContentView(s);
        if (!allowed()) requestPermissions(needed(), 1);
        else {
            start();
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED)
                requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 2);
        }
    }

    /** Android 12+ scans without location; older versions require it. */
    private String[] needed() {
        if (Build.VERSION.SDK_INT >= 33) return new String[]{Manifest.permission.BLUETOOTH_SCAN, "android.permission.POST_NOTIFICATIONS"};
        if (Build.VERSION.SDK_INT >= 31) return new String[]{Manifest.permission.BLUETOOTH_SCAN};
        return new String[]{Manifest.permission.ACCESS_FINE_LOCATION};
    }
    private boolean allowed() {
        String p = Build.VERSION.SDK_INT >= 31 ? Manifest.permission.BLUETOOTH_SCAN : Manifest.permission.ACCESS_FINE_LOCATION;
        return checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED;
    }
    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) { if (allowed()) start(); }
    private void start() {
        if (allowed()) startForegroundService(new Intent(this, Guard.class));
        else Toast.makeText(this, Build.VERSION.SDK_INT >= 31 ? "Allow nearby devices" : "Allow precise location", Toast.LENGTH_LONG).show();
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }
    private TextView text(LinearLayout p, String s, int size) {
        TextView v = new TextView(this);
        v.setText(s);
        v.setTextSize(size);
        v.setPadding(0, 16, 0, 16);
        p.addView(v);
        return v;
    }
    private Button button(LinearLayout p, String s, Runnable r) {
        Button v = new Button(this);
        v.setText(s);
        v.setOnClickListener(x -> r.run());
        p.addView(v);
        style(v);
        return v;
    }
    private static final int BLUE = 0xFF6495ED; // cornflower

    private void style(Button b) {
        b.setBackgroundColor(BLUE);
        b.setTextColor(0xFFFFFFFF);
        b.setAllCaps(true);
        android.view.ViewGroup.MarginLayoutParams m = (android.view.ViewGroup.MarginLayoutParams) b.getLayoutParams();
        m.setMargins(8, 8, 8, 8);
        b.setLayoutParams(m);
    }
    private void bold(TextView v) {
        v.setTextColor(0xFFFFFFFF);
        v.setTypeface(null, android.graphics.Typeface.BOLD);
    }
    private void divider(LinearLayout p) {
        android.view.View v = new android.view.View(this);
        v.setBackgroundColor(0xFF888888);
        p.addView(v, new LinearLayout.LayoutParams(-1, 2));
    }
    private EditText field(LinearLayout p, String hint, String value) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(value);
        p.addView(e);
        return e;
    }

    /** Add (t == null) or edit a tag. */
    private void edit(Tag t) {
        LinearLayout f = column();
        f.setPadding(32, 16, 32, 0);
        EditText name = field(f, "Name", t == null ? "" : t.name);
        EditText key = field(f, "Identity key (64 characters)", t == null ? "" : t.key);
        key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        EditText off = field(f, "Clock offset, e.g. -57554372", t == null ? "" : String.valueOf(t.offset));
        off.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED);
        CheckBox guard = new CheckBox(this);
        guard.setText("Alarm if left behind");
        guard.setChecked(t == null || t.guard);
        f.addView(guard);
        if (t != null) text(f, t.info + "\nLongest gap: " + t.maxGap / 1000 + "s"
            + (t.gaps.isEmpty() ? "" : "\nGaps over 20s:\n" + String.join("\n", t.gaps)), 14);
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, 16, 0, 16);
        f.addView(row);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(f);
        AlertDialog d = new AlertDialog.Builder(this).setView(scroll).create();
        android.graphics.drawable.GradientDrawable box = new android.graphics.drawable.GradientDrawable();
        box.setColor(0xFF222222);
        box.setStroke(4, 0xFFFFFFFF);
        d.getWindow().setBackgroundDrawable(box);
        Button save = rowButton(row, "SAVE");
        if (t != null) rowButton(row, "DELETE").setOnClickListener(v -> { Tag.all.remove(t); changed(); d.dismiss(); });
        rowButton(row, "CANCEL").setOnClickListener(v -> d.dismiss());
        d.getWindow().setGravity(android.view.Gravity.TOP);
        d.show();
        // Bad input leaves the dialog open
        save.setOnClickListener(v -> {
            String n = name.getText().toString().trim().replace("|", "");
            String k = key.getText().toString().trim().toLowerCase();
            long o;
            try { o = Long.parseLong(off.getText().toString().trim()); }
            catch (NumberFormatException e) { off.setError("Number needed"); return; }
            if (n.isEmpty()) { name.setError("Name needed"); return; }
            if (!k.matches("[0-9a-f]{64}")) { key.setError("64 hex characters"); return; }
            Tag x = t;
            if (x == null) Tag.all.add(x = new Tag(n, k, o, true));
            x.name = n; x.key = k; x.offset = o; x.guard = guard.isChecked();
            x.lastSeen = 0; x.lastSearch = 0; x.alarmed = false;
            changed();
            d.dismiss();
        });
    }
    /** Three equal-width buttons in a line, with a small gap between them. */
    private Button rowButton(LinearLayout row, String label) {
        Button b = new Button(this);
        b.setText(label);
        row.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
        style(b);
        return b;
    }
    private void changed() {
        Tag.save(this);
        Guard.seen.clear();
        Guard.dirty = true;
        draw();
    }

    private void draw() {
        toggle.setText(Guard.running ? "STOP" : "START");
        long now = System.currentTimeMillis();
        boolean muted = !getSystemService(NotificationManager.class).areNotificationsEnabled();
        warning.setText(muted ? "Notifications are OFF: no alarm can be shown. Turn them on in app settings." : "");
        warning.setVisibility(muted ? android.view.View.VISIBLE : android.view.View.GONE);
        found.removeAllViews();
        List<Map.Entry<String, Guard.Seen>> l = new ArrayList<>(Guard.seen.entrySet());
        l.sort((a, b) -> b.getValue().rssi - a.getValue().rssi);
        // Saved tags first, each with its most recently heard ID
        for (Tag t : Tag.all) {
            Map.Entry<String, Guard.Seen> best = null;
            for (Map.Entry<String, Guard.Seen> e : l)
                if (e.getValue().tag == t && (best == null || e.getValue().last > best.getValue().last)) best = e;
            String s = t.name + (t.guard ? "  [MONITORED]" : "") + "\n" + (best == null ? "not found" : line(best, now));
            android.text.SpannableString span = new android.text.SpannableString(s);
            span.setSpan(new android.text.style.ForegroundColorSpan(BLUE), 0, t.name.length(), 0);
            TextView row = text(found, "", 18);
            row.setText(span);
            row.setOnClickListener(v -> edit(t));
            divider(found);
        }
        for (Map.Entry<String, Guard.Seen> e : l)
            if (e.getValue().tag == null) {
                text(found, line(e, now), 18);
                divider(found);
            }
    }

    private String line(Map.Entry<String, Guard.Seen> e, long now) {
        Guard.Seen x = e.getValue();
        return e.getKey().substring(0, 12) + "  " + x.rssi + " dBm\nheard for " + (x.last - x.first) / 1000
            + "s, last " + (now - x.last) / 1000 + "s ago";
    }

    private final Runnable refresh = new Runnable() {
        @Override public void run() { draw(); h.postDelayed(this, 2000); }
    };
    @Override protected void onResume() { super.onResume(); h.post(refresh); }
    @Override protected void onPause() { super.onPause(); h.removeCallbacks(refresh); }
}
