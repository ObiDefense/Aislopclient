package aislop.client.module;

import aislop.client.Main;

/** Base class for features. Subclass it and add the instance in {@link ModuleManager}. */
public abstract class Module {
    public final String name;
    public final Category category;
    /** Null for modules without one. */
    public final Slider slider;
    private boolean enabled, failed;

    protected Module(String name, Category category) {
        this(name, category, null);
    }

    protected Module(String name, Category category, Slider slider) {
        this.name = name;
        this.category = category;
        this.slider = slider;
    }

    public final boolean isEnabled() {
        return enabled;
    }

    /** True after an error switched the module off, until it is switched on again. */
    public final boolean hasFailed() {
        return failed;
    }

    /** Runs {@link #onFrame()}. An error costs only this module, not the whole client. */
    public final void frame() {
        try {
            onFrame();
        } catch (Exception | LinkageError e) {
            System.err.println("[" + Main.NAME + "] " + name + " failed and was switched off");
            e.printStackTrace();
            enabled = false;
            failed = true;
        }
    }

    public final void toggle() {
        failed = false;
        enabled = !enabled;
        if (enabled) onEnable();
        else onDisable();
    }

    protected void onEnable() {}

    protected void onDisable() {}

    /** Called once per rendered frame while enabled, on the render thread. */
    protected void onFrame() throws Exception {}
}
