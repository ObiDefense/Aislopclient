package aislop.client.gui;

/** ARGB colours. The greys are openslinky's. */
final class Theme {
    static final int DIM = 0x99000000;
    static final int SHADOW = 0x80000000;
    static final int WINDOW = 0xFA141414;
    static final int HEADER = 0xFF1C1C1C;
    static final int LINE = 0xFF2C2C2C;
    static final int CARD = 0xFF202020;
    static final int CARD_HOVER = 0xFF2A2A2A;
    static final int SWITCH_OFF = 0xFF404040;
    static final int TEXT = 0xFFDDDDDD;
    static final int MUTED = 0xFF999999;
    static final int ACCENT = 0xFFB4E64C;
    static final int ACCENT_DIM = 0xFF34402A;
    static final int ON_ACCENT = 0xFF141414;

    private Theme() {}

    /** The same colour at {@code amount} (0..1) of its opacity. */
    static int fade(int argb, float amount) {
        return Math.round((argb >>> 24) * Math.clamp(amount, 0f, 1f)) << 24 | argb & 0xFFFFFF;
    }
}
