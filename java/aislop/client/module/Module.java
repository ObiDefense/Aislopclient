package aislop.client.module;

import aislop.client.Main;
import java.util.ArrayList;
import java.util.List;

/** Base class for features. Subclass it and add the instance in {@link ModuleManager}. */
public abstract class Module {
    public final String name;
    public final Category category;
    /** Null for modules without one. */
    public final Slider slider;
    private final List<Toggle> toggles = new ArrayList<>();
    private boolean enabled, failed;

    protected Module(String name, Category category) {
        this(name, category, null);
    }

    protected Module(String name, Category category, Slider slider) {
        this.name = name;
        this.category = category;
        this.slider = slider;
    }

    /** Adds an on/off setting to the module's card. Cards have room for either these or a slider. */
    protected final Toggle toggle(String name, boolean on) {
        Toggle toggle = new Toggle(name, on);
        toggles.add(toggle);
        return toggle;
    }

    public final List<Toggle> toggles() {
        return toggles;
    }

    public final boolean isEnabled() {
        return enabled;
    }

    /** True after an error switched the module off, until it is switched on again. */
    public final boolean hasFailed() {
        return failed;
    }

    public final void frame() {
        run(this::onFrame);
    }

    public final void toggle() {
        failed = false;
        enabled = !enabled;
        run(enabled ? this::onEnable : this::onDisable);
    }

    private interface Action {
        void run() throws Exception;
    }

    /** An error costs only this module, not the whole client. */
    private void run(Action action) {
        try {
            action.run();
        } catch (Exception | LinkageError e) {
            System.err.println("[" + Main.NAME + "] " + name + " failed and was switched off");
            e.printStackTrace();
            boolean cleanUp = enabled;
            enabled = false;
            failed = true;
            if (cleanUp) run(this::onDisable);
        }
    }

    protected void onEnable() throws Exception {}

    /** Also called after an error, so it has to undo whatever the module changed in the game. */
    protected void onDisable() throws Exception {}

    /** Called once per rendered frame while enabled, on the render thread. */
    protected void onFrame() throws Exception {}
}
