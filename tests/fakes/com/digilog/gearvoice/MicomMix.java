package com.digilog.gearvoice;

final class MicomMix {
    static boolean open;

    MicomMix(android.content.Context c) {
    }

    boolean isOpen() {
        return open;
    }

    String open(boolean special) {
        open = true;
        return "";
    }

    void close() {
        open = false;
    }

    int stream() {
        return 5;
    }
}
