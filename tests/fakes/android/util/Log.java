package android.util;

public final class Log {
    public static int i(String tag, String s) {
        return 0;
    }

    public static int w(String tag, String s) {
        return 0;
    }

    public static int w(String tag, String s, Throwable t) {
        return 0;
    }

    public static int e(String tag, String s, Throwable t) {
        throw new AssertionError(s, t);
    }
}
