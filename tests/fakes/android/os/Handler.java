package android.os;

import java.util.ArrayList;
import java.util.List;

/** Runs posted work on SystemClock.now, only when run() is called. */
public class Handler {
    private static final class Item {
        long at;
        Runnable r;
    }

    private static final List<Item> items = new ArrayList<Item>();

    public Handler(Looper l) {
    }

    public final boolean post(Runnable r) {
        return postDelayed(r, 0L);
    }

    public final boolean postDelayed(Runnable r, long ms) {
        Item i = new Item();
        i.at = SystemClock.now + ms;
        i.r = r;
        items.add(i);
        return true;
    }

    public final void removeCallbacks(Runnable r) {
        for (int i = items.size() - 1; i >= 0; i--) if (items.get(i).r == r) items.remove(i);
    }

    public final void removeCallbacksAndMessages(Object token) {
        items.clear();
    }

    public static void run(long until) {
        while (true) {
            Item next = null;
            for (Item i : items) if (i.at <= until && (next == null || i.at < next.at)) next = i;
            if (next == null) break;
            items.remove(next);
            SystemClock.now = Math.max(SystemClock.now, next.at);
            next.r.run();
        }
        SystemClock.now = until;
    }
}
