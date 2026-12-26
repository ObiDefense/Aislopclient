package aislop.client.render;

public enum TextStyle {
    BODY(14, "Inter-Medium.ttf"),
    HEADING(17, "Inter-Bold.ttf");

    final float size;
    final String file;

    TextStyle(float size, String file) {
        this.size = size;
        this.file = file;
    }
}
