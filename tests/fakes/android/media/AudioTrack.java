package android.media;

import android.os.SystemClock;

/** Remembers what is playing and from when; the clip is known by its length. */
public class AudioTrack {
    public static final int MODE_STATIC = 0;
    public static AudioTrack live;
    public final int bytes;
    public long since;
    public int loops;

    public AudioTrack(int stream, int rate, int channel, int format, int bytes, int mode) {
        this.bytes = bytes;
    }

    public int setStereoVolume(float l, float r) {
        return 0;
    }

    public int write(byte[] b, int off, int len) {
        return len;
    }

    public int setLoopPoints(int from, int to, int count) {
        if (from != 0 || to * 2 != bytes) throw new AssertionError("loop " + from + ".." + to);
        loops = count;
        return 0;
    }

    public void play() {
        if (live != null) throw new AssertionError("two sounds at once");
        live = this;
        since = SystemClock.now;
    }

    public void stop() {
        if (live == this) live = null;
    }

    public void release() {
    }
}
