package aislop.client;

import static org.lwjgl.glfw.GLFW.*;

import aislop.client.gui.ClickGui;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.lwjgl.glfw.GLFWCharCallback;
import org.lwjgl.glfw.GLFWCharModsCallback;
import org.lwjgl.glfw.GLFWCursorPosCallback;
import org.lwjgl.glfw.GLFWKeyCallback;
import org.lwjgl.glfw.GLFWMouseButtonCallback;
import org.lwjgl.glfw.GLFWScrollCallback;

/**
 * Sits in front of the game's GLFW callbacks. Everything passes through until the ClickGUI opens;
 * from then on the GUI gets the input and the game sees none of it.
 */
final class Input {
    private static final int OPEN_KEY = GLFW_KEY_RIGHT_SHIFT;

    private final long window;
    private final ClickGui gui;

    private final GLFWKeyCallback gameKey;
    private final GLFWCharCallback gameChar;
    private final GLFWCharModsCallback gameCharMods;
    private final GLFWMouseButtonCallback gameMouse;
    private final GLFWCursorPosCallback gameCursor;
    private final GLFWScrollCallback gameScroll;

    /** Key -> scancode for keys the game believes are held. */
    private final Map<Integer, Integer> gameKeys = new HashMap<>();
    private final Set<Integer> gameButtons = new HashSet<>();
    /** Pressed while the GUI was open, so their release must not reach the game either. */
    private final Set<Integer> guiKeys = new HashSet<>();
    private final Set<Integer> guiButtons = new HashSet<>();
    private boolean openKeyTapped;

    Input(long window, ClickGui gui) {
        this.window = window;
        this.gui = gui;
        gui.setOnClose(this::releaseCursor);
        gameKey = glfwSetKeyCallback(window, this::key);
        gameChar = glfwSetCharCallback(window, this::character);
        gameCharMods = glfwSetCharModsCallback(window, this::characterMods);
        gameMouse = glfwSetMouseButtonCallback(window, this::mouseButton);
        gameCursor = glfwSetCursorPosCallback(window, this::cursor);
        gameScroll = glfwSetScrollCallback(window, this::scroll);
    }

    void uninstall() {
        if (gui.isOpen()) releaseCursor();
        glfwSetKeyCallback(window, gameKey);
        glfwSetCharCallback(window, gameChar);
        glfwSetCharModsCallback(window, gameCharMods);
        glfwSetMouseButtonCallback(window, gameMouse);
        glfwSetCursorPosCallback(window, gameCursor);
        glfwSetScrollCallback(window, gameScroll);
    }

    private void key(long win, int key, int scancode, int action, int mods) {
        if (gui.isOpen()) {
            if (action == GLFW_PRESS) {
                guiKeys.add(key);
                if (key == OPEN_KEY || key == GLFW_KEY_ESCAPE) gui.close();
            } else if (action == GLFW_RELEASE) {
                guiKeys.remove(key);
            }
            return;
        }
        if (guiKeys.contains(key)) {
            if (action == GLFW_RELEASE) guiKeys.remove(key);
            return;
        }

        boolean inWorld = glfwGetInputMode(window, GLFW_CURSOR) == GLFW_CURSOR_DISABLED;
        if (key == OPEN_KEY && action == GLFW_PRESS && inWorld) {
            guiKeys.add(key);
            open();
            return;
        }

        if (action == GLFW_PRESS) {
            // On a screen the key may be typing a capital letter, so only a lone tap opens the GUI.
            openKeyTapped = key == OPEN_KEY;
            gameKeys.put(key, scancode);
        } else if (action == GLFW_RELEASE) {
            gameKeys.remove(key);
        }
        passKey(key, scancode, action, mods);

        if (key == OPEN_KEY && action == GLFW_RELEASE && openKeyTapped) {
            openKeyTapped = false;
            open();
        }
    }

    private void passKey(int key, int scancode, int action, int mods) {
        if (gameKey != null) GameKey.deliver(() -> gameKey.invoke(window, key, scancode, action, mods));
    }

    private void passButton(int button, int action, int mods) {
        if (gameMouse != null) GameKey.deliver(() -> gameMouse.invoke(window, button, action, mods));
    }

    private void character(long win, int codepoint) {
        if (!gui.isOpen() && gameChar != null) gameChar.invoke(win, codepoint);
    }

    private void characterMods(long win, int codepoint, int mods) {
        if (!gui.isOpen() && gameCharMods != null) gameCharMods.invoke(win, codepoint, mods);
    }

    private void mouseButton(long win, int button, int action, int mods) {
        openKeyTapped = false;
        if (gui.isOpen()) {
            if (action == GLFW_PRESS) {
                guiButtons.add(button);
                gui.mousePressed(button);
            } else {
                guiButtons.remove(button);
                gui.mouseReleased(button);
            }
            return;
        }
        if (action == GLFW_RELEASE && guiButtons.remove(button)) return;
        if (action == GLFW_PRESS) gameButtons.add(button);
        else gameButtons.remove(button);
        passButton(button, action, mods);
    }

    private void cursor(long win, double x, double y) {
        if (gui.isOpen()) moveGuiCursor(x, y);
        else if (gameCursor != null) gameCursor.invoke(win, x, y);
    }

    private void scroll(long win, double dx, double dy) {
        openKeyTapped = false;
        if (gui.isOpen()) gui.mouseScrolled(dy);
        else if (gameScroll != null) gameScroll.invoke(win, dx, dy);
    }

    private void open() {
        // Otherwise the player would keep walking or mining with the keys held right now.
        gameKeys.forEach((key, scancode) -> passKey(key, scancode, GLFW_RELEASE, 0));
        guiKeys.addAll(gameKeys.keySet());
        gameKeys.clear();
        for (int button : gameButtons) passButton(button, GLFW_RELEASE, 0);
        guiButtons.addAll(gameButtons);
        gameButtons.clear();

        double[] x = new double[1], y = new double[1];
        glfwGetCursorPos(window, x, y);
        int mode = glfwGetInputMode(window, GLFW_CURSOR);
        double gameX = x[0], gameY = y[0];
        if (mode != GLFW_CURSOR_NORMAL) {
            int[] w = new int[1], h = new int[1];
            glfwGetWindowSize(window, w, h);
            glfwSetInputMode(window, GLFW_CURSOR, GLFW_CURSOR_NORMAL);
            x[0] = w[0] / 2.0;
            y[0] = h[0] / 2.0;
            glfwSetCursorPos(window, x[0], y[0]);
        }
        Native.capture(mode, gameX, gameY);
        moveGuiCursor(x[0], y[0]);
        gui.open();
    }

    /** Hands the cursor back in whatever state the game wants it by now. */
    private void releaseCursor() {
        Native.release();
        int mode = Native.gameCursorMode();
        if (mode != GLFW_CURSOR_NORMAL) {
            glfwSetInputMode(window, GLFW_CURSOR, mode);
            // Same position the game last saw, so the camera does not jump on the next move.
            glfwSetCursorPos(window, Native.gameCursorX(), Native.gameCursorY());
        } else if (gameCursor != null) {
            double[] x = new double[1], y = new double[1];
            glfwGetCursorPos(window, x, y);
            gameCursor.invoke(window, x[0], y[0]);
        }
    }

    /** GLFW reports window coordinates; the GUI works in framebuffer pixels. */
    private void moveGuiCursor(double x, double y) {
        int[] winW = new int[1], winH = new int[1], fbW = new int[1], fbH = new int[1];
        glfwGetWindowSize(window, winW, winH);
        glfwGetFramebufferSize(window, fbW, fbH);
        if (winW[0] == 0 || winH[0] == 0) return;
        gui.mouseMoved((float) (x * fbW[0] / winW[0]), (float) (y * fbH[0] / winH[0]));
    }
}
