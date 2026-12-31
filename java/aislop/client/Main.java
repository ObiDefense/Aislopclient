package aislop.client;

import aislop.client.gui.ClickGui;
import aislop.client.module.Module;
import aislop.client.module.ModuleManager;
import aislop.client.render.GlState;
import aislop.client.render.Renderer;
import org.lwjgl.glfw.GLFW;

/** Entry point. The bootstrap DLL calls both public methods. */
public final class Main {
    public static final String NAME = "Aislopclient";
    public static final String GAME_VERSION = "1.21.11";

    private static Renderer renderer;
    private static ClickGui gui;
    private static Input input;

    private Main() {}

    public static long glfwAddress(String function) {
        return GLFW.getLibrary().getFunctionAddress(function);
    }

    static boolean isGuiOpen() {
        return gui != null && gui.isOpen();
    }

    /**
     * Runs on the render thread right before the game presents a frame.
     *
     * @return null, or a description of a fatal error (the DLL then stops calling)
     */
    public static String onFrame(long window) {
        GlState saved = GlState.save();
        try {
            if (renderer == null) {
                renderer = new Renderer();
                gui = new ClickGui();
                input = new Input(window, gui);
            }
            for (Module module : ModuleManager.all()) {
                if (module.isEnabled()) module.frame();
            }
            if (gui.isVisible()) {
                int[] w = new int[1], h = new int[1];
                float[] contentScale = new float[1];
                GLFW.glfwGetFramebufferSize(window, w, h);
                GLFW.glfwGetWindowContentScale(window, contentScale, null);
                if (w[0] > 0 && h[0] > 0) {
                    renderer.begin(w[0], h[0], contentScale[0]);
                    gui.render(renderer);
                    renderer.end();
                }
            }
            return null;
        } catch (Throwable t) {
            t.printStackTrace();
            if (input != null) input.uninstall();
            return t.toString();
        } finally {
            saved.restore();
        }
    }
}
