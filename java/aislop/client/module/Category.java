package aislop.client.module;

/** One tab in the ClickGUI, in this order. */
public enum Category {
    COMBAT("Combat"),
    MOVEMENT("Movement"),
    VISUAL("Visual"),
    WORLD("World"),
    UTILITY("Utility");

    public final String title;

    Category(String title) {
        this.title = title;
    }
}
