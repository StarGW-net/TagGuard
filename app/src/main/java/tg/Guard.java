package tg;
import android.app.*;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.le.*;
import android.content.Intent;
import android.media.*;
import android.os.*;
import java.util.*;
import java.util.concurrent.*;

public class Guard extends Service {
    private boolean screenOn;
    private long screenOffAt, results;
    static volatile boolean rescan; // set when the scan mode changes
    static volatile boolean running, dirty;
    static final Map<String, Seen> seen = new ConcurrentHashMap<>();
    static final class Seen { long first = System.currentTimeMillis(), last; int rssi; Tag tag; }
    static final long TIMEOUT_MS = 60_000, SLACK = 4, BACK = 2600, FORWARD = 260;
    static final ParcelUuid FEAA = ParcelUuid.fromString("0000feaa-0000-1000-8000-00805f9b34fb");

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Map<String, Object[]> expected = new ConcurrentHashMap<>(); // id -> {tag, step}
    private final Set<String> unknown = ConcurrentHashMap.newKeySet();
    private PowerManager.WakeLock lock;
    private long builtFor = -1, scanStarted;

    static long now() { return System.currentTimeMillis() / 1000; }

    private final ScanCallback cb = new ScanCallback() {
        @Override public void onScanResult(int type, ScanResult r) {
            if (r.getScanRecord() == null) return;
            byte[] d = r.getScanRecord().getServiceData(FEAA);
            if (d == null || d.length < 21) return;
            String id = Eid.hex(new java.math.BigInteger(1, Arrays.copyOfRange(d, 1, 21)), 40);
            Object[] m = expected.get(id);
            Seen x = seen.computeIfAbsent(id, k -> new Seen());
            x.last = System.currentTimeMillis();
            x.rssi = r.getRssi();
            x.tag = m == null ? null : (Tag) m[0];
            if (m == null) { results++; if (unknown.size() < 200) unknown.add(id); return; }
            Tag t = (Tag) m[0];
            results++;
            long at = System.currentTimeMillis();
            if (t.lastSeen > 0 && at - t.lastSeen > 20_000) {
                boolean off = screenOffAt >= t.lastSeen || !getSystemService(PowerManager.class).isInteractive();
                t.gaps.addFirst(clock() + "  " + (at - t.lastSeen) / 1000 + "s, screen " + (off ? "off" : "on")
                    + ", " + (results - t.heardAtLast - 1) + " other results");
                while (t.gaps.size() > 20) t.gaps.pollLast();
            }
            t.heardAtLast = results;
            long ms = System.currentTimeMillis();
            if (t.lastSeen > 0) t.maxGap = Math.max(t.maxGap, ms - t.lastSeen);
            t.lastSeen = ms;
            t.alarmed = false;
            long k = (Long) m[1];
            if (Math.abs(k) >= 2) { // the tag's clock has drifted: follow it
                t.offset += k * 1024;
                for (Object[] e : expected.values()) if (e[0] == t) e[1] = (Long) e[1] - k;
                Tag.save(Guard.this);
            }
        }
    };

    /** IDs each tag should send around now. Runs on the worker thread. */
    private void build() {
        Map<String, Object[]> next = new HashMap<>();
        for (Tag t : new ArrayList<>(Tag.all))
            for (long k = -SLACK; k <= SLACK; k++)
                next.put(Eid.of(t.keyBytes(), now() + t.offset + k * 1024), new Object[]{t, k});
        expected.keySet().retainAll(next.keySet());
        expected.putAll(next);
    }

    static String clock() { return new java.text.SimpleDateFormat("HH:mm", Locale.UK).format(new Date()); }

    /** A tag that was switched off falls behind, so search mostly backwards. */
    private void resync(Tag t) {
        Set<String> heard = new HashSet<>(unknown);
        byte[] key = t.keyBytes();
        long base = now() + t.offset;
        t.info = clock() + " searching " + heard.size() + " unknown IDs...";
        for (long i = 0; i <= BACK && running; i++) {
            for (long k : i <= FORWARD ? new long[]{-i, i} : new long[]{-i}) {
                if (base + k * 1024 < 0 || !heard.contains(Eid.of(key, base + k * 1024))) continue;
                t.offset += k * 1024;
                t.lastSeen = System.currentTimeMillis();
                t.alarmed = false;
                Tag.save(this);
                build();
                t.info = clock() + " found, new offset " + t.offset;
                return;
            }
        }
        t.info = clock() + " not found, 30 days back to 3 ahead (" + heard.size() + " IDs)";
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            long ms = System.currentTimeMillis();
            BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
            if (a == null || !a.isEnabled()) scanStarted = 0;
            else {
                boolean on = getSystemService(PowerManager.class).isInteractive();
                if (!on) screenOffAt = ms;
                // restart when the screen changes, and before Android throttles a long scan
                if (rescan || scanStarted == 0 || on != screenOn || ms - scanStarted > 4 * 60_000) { screenOn = on; rescan = false; scan(a); }
            }
            seen.values().removeIf(x -> ms - x.last > 120_000);
            if (dirty) { dirty = false; builtFor = -1; }
            if (now() / 60 != builtFor) { builtFor = now() / 60; unknown.clear(); worker.execute(Guard.this::build); }
            for (Tag t : new ArrayList<>(Tag.all)) {
                boolean missing = ms - t.lastSeen > TIMEOUT_MS;
                if (missing && ms - t.lastSearch > 300_000 && !unknown.isEmpty()) {
                    t.lastSearch = ms;
                    worker.execute(() -> resync(t));
                }
                if (scanStarted > 0 && t.guard && t.lastSeen > 0 && missing && !t.alarmed) {
                    t.alarmed = true;
                    alarm(t);
                }
            }
            main.postDelayed(this, 5000);
        }
    };

    private void scan(BluetoothAdapter a) {
        BluetoothLeScanner s = a.getBluetoothLeScanner();
        if (s == null) return;
        s.stopScan(cb);
        // A filter is required for results with the screen off
        ScanFilter f = new ScanFilter.Builder().setServiceData(FEAA, new byte[0], new byte[0]).build();
        s.startScan(Collections.singletonList(f), 
            new ScanSettings.Builder().setScanMode(getSharedPreferences("settings", 0).getBoolean("continuous", true)
                ? ScanSettings.SCAN_MODE_LOW_LATENCY : ScanSettings.SCAN_MODE_BALANCED).build(), cb);
        scanStarted = System.currentTimeMillis();
    }

    private Notification note(String channel, String text) {
        return new Notification.Builder(this, channel).setSmallIcon(channel.equals("run") ? R.drawable.ic_monitor : R.drawable.ic_lost)
            .setColor(channel.equals("run") ? Notification.COLOR_DEFAULT : 0xFFE53935)
            .setContentTitle("TagMonitor").setContentText(text)
            .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, Main.class), PendingIntent.FLAG_IMMUTABLE))
            .build();
    }

    private void alarm(Tag t) {
        getSystemService(NotificationManager.class).notify(t.name.hashCode(), note("alarm", "Left behind: " + t.name));
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (running) return START_STICKY;
        running = true;
        Tag.load(this);
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("run", "Guarding", NotificationManager.IMPORTANCE_LOW));
        NotificationChannel al = new NotificationChannel("alarm", "Left behind", NotificationManager.IMPORTANCE_HIGH);
        al.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build());
        al.enableVibration(true);
        nm.createNotificationChannel(al);
        startForeground(1, note("run", "Watching your tags"));
        lock = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tg:guard");
        lock.acquire();
        main.post(tick);
        return START_STICKY;
    }

    @Override public void onDestroy() {
        running = false;
        seen.clear();
        main.removeCallbacks(tick);
        worker.shutdownNow();
        BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
        if (a != null && a.getBluetoothLeScanner() != null) a.getBluetoothLeScanner().stopScan(cb);
        if (lock != null) lock.release();
        for (Tag t : Tag.all) { t.lastSeen = 0; t.alarmed = false; }
    }
    @Override public IBinder onBind(Intent i) { return null; }
}
