package aislop.client.module;

/** An on/off setting on the module's card. */
public final class Toggle {
    public final String name;
    private boolean on;

    public Toggle(String name, boolean on) {
        this.name = name;
        this.on = on;
    }

    public boolean on() {
        return on;
    }

    public void set(boolean on) {
        this.on = on;
    }
}
