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
    private LinearLayout tags, found;
    private Button toggle;
    private TextView status;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Tag.load(this);
        LinearLayout root = column();
        root.setPadding(32, 32, 32, 32);
        toggle = button(root, "", () -> {
            if (Guard.running) stopService(new Intent(this, Guard.class)); else start();
            h.postDelayed(this::draw, 300);
        });
        button(root, "Add tag", () -> edit(null));
        text(root, "My tags (tap to edit)", 20);
        root.addView(tags = column());
        status = text(root, "", 14);
        text(root, "Heard now", 20);
        root.addView(found = column());
        ScrollView s = new ScrollView(this);
        s.addView(root);
        setContentView(s);
        if (allowed()) start();
        else requestPermissions(Build.VERSION.SDK_INT >= 31
            ? new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.BLUETOOTH_SCAN}
            : new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, 1);
    }

    private boolean allowed() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
            && (Build.VERSION.SDK_INT < 31 || checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED);
    }
    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) { if (allowed()) start(); }
    private void start() {
        if (allowed()) startForegroundService(new Intent(this, Guard.class));
        else Toast.makeText(this, "Allow precise location and nearby devices", Toast.LENGTH_LONG).show();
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
        return v;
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
        AlertDialog.Builder b = new AlertDialog.Builder(this).setView(f)
            .setPositiveButton("Save", null).setNegativeButton("Cancel", null);
        if (t != null) b.setNeutralButton("Delete", (d, w) -> { Tag.all.remove(t); changed(); });
        AlertDialog d = b.show();
        // Handled here so that bad input leaves the dialog open
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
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
    private void changed() {
        Tag.save(this);
        Guard.seen.clear();
        Guard.dirty = true;
        draw();
    }

    private void draw() {
        toggle.setText(Guard.running ? "Stop" : "Start");
        status.setText(Guard.status);
        long now = System.currentTimeMillis();
        tags.removeAllViews();
        for (Tag t : Tag.all) {
            String s = t.lastSeen == 0 ? "not heard" : (now - t.lastSeen) / 1000 + " s ago";
            text(tags, t.name + ": " + s + (t.guard ? "  (guarded)" : ""), 18).setOnClickListener(v -> edit(t));
        }
        found.removeAllViews();
        List<Map.Entry<String, Guard.Seen>> l = new ArrayList<>(Guard.seen.entrySet());
        l.sort((a, b) -> b.getValue().rssi - a.getValue().rssi);
        for (Map.Entry<String, Guard.Seen> e : l) {
            Guard.Seen x = e.getValue();
            text(found, (x.tag == null ? "unknown" : x.tag.name) + "  " + e.getKey().substring(0, 12) + "  " + x.rssi
                + " dBm\nheard for " + (x.last - x.first) / 1000 + " s, last " + (now - x.last) / 1000 + " s ago", 14);
        }
    }

    private final Runnable refresh = new Runnable() {
        @Override public void run() { draw(); h.postDelayed(this, 2000); }
    };
    @Override protected void onResume() { super.onResume(); h.post(refresh); }
    @Override protected void onPause() { super.onPause(); h.removeCallbacks(refresh); }
}
