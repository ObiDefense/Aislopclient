package aislop.client;

/** Implemented in bootstrap.cpp. While captured, the game's own cursor changes are recorded instead of applied. */
final class Native {
    private Native() {}

    static native void capture(int cursorMode, double cursorX, double cursorY);
    static native void release();

    /** What the game last asked for: a GLFW_CURSOR_* mode and a cursor position. */
    static native int gameCursorMode();
    static native double gameCursorX();
    static native double gameCursorY();
}
