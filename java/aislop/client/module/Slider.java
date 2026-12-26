package aislop.client.module;

/** A number the user picks on the module's card. */
public final class Slider {
    public final String unit;
    private final float min, max, step;
    private float value;

    public Slider(String unit, float min, float max, float step, float value) {
        this.unit = unit;
        this.min = min;
        this.max = max;
        this.step = step;
        this.value = value;
    }

    public float get() {
        return value;
    }

    public void set(float wanted) {
        if (Float.isNaN(wanted)) return;
        value = Math.clamp(min + Math.round((wanted - min) / step) * step, min, max);
    }

    /** Position along the track, 0..1. */
    public float fraction() {
        return (value - min) / (max - min);
    }

    public void setFraction(float fraction) {
        set(min + Math.clamp(fraction, 0f, 1f) * (max - min));
    }
}
