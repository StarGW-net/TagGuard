package tg;
import android.content.Context;
import java.util.*;

/** One saved tag, kept in private app storage as name|key|offset|guard. */
final class Tag {
    String name, key; long offset; boolean guard;
    volatile long lastSeen; volatile String info = "No resync search yet"; boolean alarmed; volatile long maxGap; long lastSearch;

    long heardAtLast;
    final java.util.Deque<String> gaps = new java.util.concurrent.ConcurrentLinkedDeque<>();

    Tag(String name, String key, long offset, boolean guard) {
        this.name = name; this.key = key; this.offset = offset; this.guard = guard;
    }
    byte[] keyBytes() {
        byte[] b = new byte[32];
        for (int i = 0; i < 32; i++) b[i] = (byte) Integer.parseInt(key.substring(2 * i, 2 * i + 2), 16);
        return b;
    }
    static final List<Tag> all = new ArrayList<>();

    static synchronized void load(Context c) {
        if (!all.isEmpty()) return;
        for (String l : c.getSharedPreferences("tags", 0).getString("t", "").split("\n")) {
            String[] f = l.split("\\|");
            if (f.length == 4) all.add(new Tag(f[0], f[1], Long.parseLong(f[2]), f[3].equals("1")));
        }
    }
    static synchronized void save(Context c) {
        StringBuilder s = new StringBuilder();
        for (Tag t : all) s.append(t.name).append('|').append(t.key).append('|')
            .append(t.offset).append('|').append(t.guard ? "1" : "0").append('\n');
        c.getSharedPreferences("tags", 0).edit().putString("t", s.toString()).apply();
    }
}
