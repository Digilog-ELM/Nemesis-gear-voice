package com.digilog.gearvoice.svc;

import java.util.Arrays;

/**
 * Gear-linked ambient colour. Pure logic (no Android calls) so host tests can replay real-car status frames.
 *  - Only ever sends a colour. Brightness and mode are never written.
 *  - The owner's own colour (or theme) is saved before the first change and sent back when the feature is turned off.
 *  - A colour the owner picks in the car's menu meanwhile becomes the one that is restored.
 *  - The car answers an accepted colour with a status frame (about 70 ms on a real car) and ignores the others silently.
 */
final class AmbientControl {
    interface Lamp {
        /** Raw channel values: 0-255 a colour, 256 and up a theme of the car. */
        void color(int[] rgb);

        void requestStatus();

        /** Persists the owner's colour; null = nothing to restore any more. */
        void saveOwner(int[] rgb);
    }

    static final long REPLY_MS = 1000L;
    static final long PEEK_MS = 2000L;
    static final long OWN_ECHO_MS = 3000L;
    private static final int MAX_TRIES = 3;
    private static final int MAX_ASKS = 5;
    /** After the first asks: a car that answers late (or only once its light is used) is still found. */
    static final long SLOW_ASK_MS = 30000L;
    private static final String GEARS = "DRNP";

    private final Lamp lamp;
    private final int[][] colors = new int[4][];
    private boolean enabled;
    private boolean told;       // until the app has said on or off, leave the light alone
    private int[] owner;
    private int[] current;      // last colour the car reported
    private int[] sent;         // what we last asked for; null = nothing since power-up
    private int[] previousSent;
    private long previousUntil;
    private long sentAt;
    private int tries;
    private int asks;
    private long askedAt;
    private boolean ownerTookOver;
    private int[] peek;
    private long peekUntil;

    AmbientControl(Lamp lamp, int[] savedOwner) {
        this.lamp = lamp;
        this.owner = savedOwner;
    }

    /**
     * Colour out of a SYS_SML_STATUS_M_RESP payload, or null when the car has no ambient light (all 0xff) or the shape is
     * unknown. Palisade (8 bytes) packs three 10-bit values; Sorento (9 bytes) sends three 16-bit big-endian values.
     * Other lengths take whichever shape gives valid values, the 16-bit one first: its first, third and fifth bytes are
     * always 0 or 1.
     */
    static int[] decode(int[] b) {
        boolean packedFirst = b.length == 8;
        int[] rgb = valid(packedFirst ? packed(b) : wide(b));
        return rgb != null ? rgb : valid(packedFirst ? wide(b) : packed(b));
    }

    private static int[] packed(int[] b) {
        if (b.length < 4) return null;
        long v = ((long) b[0] << 24) | (b[1] << 16) | (b[2] << 8) | b[3];
        return new int[]{(int) (v >> 22) & 0x3ff, (int) (v >> 12) & 0x3ff, (int) (v >> 2) & 0x3ff};
    }

    private static int[] wide(int[] b) {
        return b.length < 6 ? null : new int[]{b[0] << 8 | b[1], b[2] << 8 | b[3], b[4] << 8 | b[5]};
    }

    private static int[] valid(int[] rgb) {
        if (rgb == null) return null;
        for (int c : rgb) if (c > 0x1ff) return null;
        return rgb;
    }

    /** "D/SystemService(  783): SYS_SML_STATUS_M_RESP: 0x01 0xd0 ..." -> bytes, or null for any other line. */
    static int[] parseLogLine(String line) {
        String key = "SYS_SML_STATUS_M_RESP: ";
        int i = line == null ? -1 : line.indexOf(key);
        if (i < 0) return null;
        String[] parts = line.substring(i + key.length()).trim().split("\\s+");
        int[] out = new int[parts.length];
        try {
            for (int k = 0; k < parts.length; k++) out[k] = Integer.decode(parts[k]) & 0xff;
        } catch (NumberFormatException e) {
            return null;
        }
        return out;
    }

    /** "AMB 1 5dde69 ff321d fff362 1020ef" (D R N P) without the keyword. Anything malformed is ignored. */
    synchronized void configure(String args) {
        String[] p = args.trim().split("\\s+");
        if (p.length != 5) return;
        int[][] c = new int[4][];
        for (int i = 0; i < 4; i++) {
            c[i] = hex(p[i + 1]);
            if (c[i] == null) return;
        }
        System.arraycopy(c, 0, colors, 0, 4);
        enabled = "1".equals(p[0]);
        told = true;
        if (!enabled) peek = null;
    }

    /** Shows one colour for two seconds while the owner is choosing. */
    synchronized void peek(String hex, long now) {
        int[] c = hex(hex.trim());
        if (c == null || !enabled) return;
        peek = c;
        peekUntil = now + PEEK_MS;
    }

    synchronized void disable() {
        enabled = false;
        told = true;
        peek = null;
    }

    private static int[] hex(String s) {
        if (!s.matches("[0-9a-fA-F]{6}")) return null;
        int v = Integer.parseInt(s, 16);
        return new int[]{v >> 16 & 255, v >> 8 & 255, v & 255};
    }

    /** A status frame from the car. @param live false while old log lines are being replayed. */
    synchronized void onStatus(int[] rgb, boolean live, long now) {
        if (rgb == null) return;
        current = rgb;
        if (!live || owner == null || sent == null) return;
        boolean ours = same(rgb, sent) || (now < previousUntil && same(rgb, previousSent));
        if (ours || same(rgb, owner)) return;
        owner = rgb;
        ownerTookOver = true;
        lamp.saveOwner(rgb);
    }

    synchronized void tick(boolean powered, char gear, long now) {
        if (!powered) {
            sent = null;
            asks = 0;
            return;
        }
        long gap = asks == 0 ? 0L : asks < MAX_ASKS ? 2 * REPLY_MS : SLOW_ASK_MS;
        if (current == null && now - askedAt >= gap) {
            asks++;
            askedAt = now;
            lamp.requestStatus();
        }
        if (peek != null && now >= peekUntil) peek = null;

        int[] target;
        if (enabled) {
            int g = GEARS.indexOf(gear);
            target = peek != null ? peek : g >= 0 ? colors[g] : sent;
        } else {
            target = owner;
        }
        if (target == null || !told) return;
        if (owner == null) {
            if (current == null) return; // never change a light whose own colour we could not read
            owner = current;
            lamp.saveOwner(owner);
        }
        if (!same(target, sent)) {
            previousSent = sent;
            previousUntil = now + OWN_ECHO_MS;
            sent = target;
            tries = 1;
            sentAt = now;
            ownerTookOver = false;
            if (!same(target, current)) lamp.color(target);
        } else if (same(target, current)) {
            if (!enabled) {
                owner = null;
                sent = null;
                lamp.saveOwner(null);
            }
        } else if (!ownerTookOver && tries < MAX_TRIES && now - sentAt >= REPLY_MS) {
            tries++;
            sentAt = now;
            lamp.color(target);
        }
    }

    /** For the app: "ok", "wait", "refused" (the car ignored the colour) or "unknown" (no status from the car). */
    synchronized String result(long now) {
        if (current == null) return asks < MAX_ASKS || (asks == MAX_ASKS && now - askedAt < REPLY_MS) ? "wait" : "unknown";
        if (!enabled || sent == null || ownerTookOver || same(sent, current)) return "ok";
        return tries >= MAX_TRIES && now - sentAt >= REPLY_MS ? "refused" : "wait";
    }

    private static boolean same(int[] a, int[] b) {
        return a != null && Arrays.equals(a, b);
    }
}
