package tg;
import android.Manifest;
import android.app.*;
import android.content.Intent;
import android.os.*;
import android.text.InputType;
import android.widget.*;
import java.util.ArrayList;

public class Main extends Activity {
    private final Handler h = new Handler(Looper.getMainLooper());
    private LinearLayout list;
    private Button toggle;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Tag.load(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(32, 32, 32, 32);
        toggle = button(root, "", () -> {
            Intent i = new Intent(this, Guard.class);
            if (Guard.running) stopService(i); else startForegroundService(i);
            h.postDelayed(this::draw, 300);
        });
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        root.addView(list);
        EditText name = field(root, "Name"), key = field(root, "Identity key (64 characters)"),
                 off = field(root, "Clock offset, e.g. -57554372");
        key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        button(root, "Add tag", () -> {
            String n = name.getText().toString().trim().replace("|", ""), k = key.getText().toString().trim().toLowerCase();
            try {
                if (n.isEmpty() || !k.matches("[0-9a-f]{64}")) throw new NumberFormatException();
                Tag.all.add(new Tag(n, k, Long.parseLong(off.getText().toString().trim()), true));
                Tag.save(this);
                name.setText(""); key.setText(""); off.setText("");
                draw();
            } catch (NumberFormatException e) {
                Toast.makeText(this, "Check name, key and offset", Toast.LENGTH_LONG).show();
            }
        });
        ScrollView s = new ScrollView(this);
        s.addView(root);
        setContentView(s);
        requestPermissions(Build.VERSION.SDK_INT >= 31
            ? new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.BLUETOOTH_SCAN}
            : new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, 1);
    }

    private EditText field(LinearLayout p, String hint) {
        EditText e = new EditText(this);
        e.setHint(hint);
        p.addView(e);
        return e;
    }
    private Button button(LinearLayout p, String text, Runnable r) {
        Button v = new Button(this);
        v.setText(text);
        v.setOnClickListener(x -> r.run());
        p.addView(v);
        return v;
    }

    private void draw() {
        toggle.setText(Guard.running ? "Stop guarding" : "Start guarding");
        list.removeAllViews();
        for (Tag t : Tag.all) {
            CheckBox c = new CheckBox(this);
            c.setChecked(t.guard);
            c.setText(t.name + (t.lastSeen == 0 ? ": not heard yet"
                : ": heard " + (System.currentTimeMillis() - t.lastSeen) / 1000 + " s ago"));
            c.setOnCheckedChangeListener((v, on) -> { t.guard = on; t.alarmed = false; Tag.save(this); });
            c.setOnLongClickListener(v -> {
                new AlertDialog.Builder(this).setMessage("Delete " + t.name + "?")
                    .setPositiveButton("Delete", (d, w) -> { Tag.all.remove(t); Tag.save(this); draw(); })
                    .setNegativeButton("Cancel", null).show();
                return true;
            });
            list.addView(c);
        }
    }

    private final Runnable refresh = new Runnable() {
        @Override public void run() { draw(); h.postDelayed(this, 2000); }
    };
    @Override protected void onResume() { super.onResume(); h.post(refresh); }
    @Override protected void onPause() { super.onPause(); h.removeCallbacks(refresh); }
}
