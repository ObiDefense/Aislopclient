package aislop.client.gui;

import static org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT;

import aislop.client.Main;
import aislop.client.module.Category;
import aislop.client.module.Module;
import aislop.client.module.ModuleManager;
import aislop.client.module.Slider;
import aislop.client.module.Toggle;
import aislop.client.render.Renderer;
import aislop.client.render.TextStyle;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

/** One draggable window with a tab per category, after openslinky's layout. */
public final class ClickGui {
    /** Smallest screen, in GUI units, the window fits on. The renderer scales down to keep it. */
    public static final float MIN_SCREEN_WIDTH = 640, MIN_SCREEN_HEIGHT = 420;

    private static final float WIDTH = 600, HEIGHT = 372, RADIUS = 10;
    private static final float HEADER = 46, TABS = 38, FOOTER = 32;
    private static final float PAD = 14, GAP = 8, CARD = 54;
    /** From here down, a card with settings takes clicks for those instead of the switch. */
    private static final float SETTINGS_TOP = 28;
    private static final float CHIP = 18, CHIP_PAD = 7, CHIP_GAP = 6;
    private static final int COLUMNS = 2;
    private static final int VISIBLE_ROWS = (int) ((HEIGHT - HEADER - TABS - FOOTER - PAD + GAP) / (CARD + GAP));
    private static final float NOTICE_SECONDS = 7;
    private static final String NOTICE = Main.NAME + " loaded \u00B7 press Right Shift";
    private static final String HELP = "Drag the title bar to move \u00B7 Right Shift or Esc to close";
    private static final Category[] CATEGORIES = Category.values();

    private Runnable onClose = () -> {};
    private boolean open, everOpened, placed;
    private float fade, age;
    private long lastFrame = System.nanoTime();

    /** The one last drawn with, for measuring text outside of drawing. */
    private Renderer renderer;
    private float scale = 1, screenW, screenH;
    private float mousePixelX, mousePixelY;
    private float x, y;
    private boolean dragging;
    private float dragX, dragY;

    /** The card whose slider is being dragged, or -1. */
    private int sliding = -1;

    private int tab, firstRow;
    /** Follows {@link #tab}, so the underline slides and the page cross-fades. */
    private float tabPosition;

    public void setOnClose(Runnable onClose) {
        this.onClose = onClose;
    }

    public boolean isOpen() {
        return open;
    }

    /** Also true while fading out and while the start-up notice is showing. */
    public boolean isVisible() {
        return open || fade > 0 || noticeVisible();
    }

    private boolean noticeVisible() {
        return !everOpened && age < NOTICE_SECONDS;
    }

    public void open() {
        open = true;
        everOpened = true;
        lastFrame = System.nanoTime();
    }

    public void close() {
        open = false;
        dragging = false;
        sliding = -1;
        onClose.run();
        save();
    }

    // ---- drawing ----

    public void render(Renderer r) {
        renderer = r;
        long now = System.nanoTime();
        float seconds = Math.min(0.1f, (now - lastFrame) / 1e9f);
        lastFrame = now;
        age += seconds;
        scale = r.scale();
        screenW = r.width();
        screenH = r.height();
        fade = Math.clamp(fade + (open ? seconds : -seconds) * 8, 0f, 1f);

        if (noticeVisible()) renderNotice(r);
        if (fade <= 0) return;

        if (!placed) {
            place();
            placed = true;
        }
        if (dragging) {
            x = mouseX() - dragX;
            y = mouseY() - dragY;
        }
        if (sliding >= 0) slide();
        // Keeps the whole window reachable after a drag or when the game window shrinks.
        x = Math.clamp(x, 0, Math.max(0, screenW - WIDTH));
        y = Math.clamp(y, 0, Math.max(0, screenH - HEIGHT));

        tabPosition += (tab - tabPosition) * Math.min(1, seconds * 16);
        if (Math.abs(tab - tabPosition) < 0.005f) tabPosition = tab;

        r.setAlpha(fade);
        r.rect(0, 0, screenW, screenH, 0, Theme.DIM);
        r.shadow(x, y + 6, WIDTH, HEIGHT, RADIUS, 20, Theme.SHADOW);
        r.rect(x, y, WIDTH, HEIGHT, RADIUS, Theme.WINDOW);
        renderHeader(r);
        renderTabs(r);
        renderPage(r);
        r.text(TextStyle.BODY, HELP, x + (WIDTH - r.textWidth(TextStyle.BODY, HELP)) / 2,
                y + HEIGHT - FOOTER / 2, Theme.MUTED);
        r.setAlpha(1);
    }

    private void renderNotice(Renderer r) {
        float w = r.textWidth(TextStyle.BODY, NOTICE) + 32, h = 34, left = (screenW - w) / 2, top = 16;
        r.setAlpha(Math.clamp(Math.min(age, NOTICE_SECONDS - age) * 4, 0f, 1f));
        r.shadow(left, top + 3, w, h, 8, 12, Theme.SHADOW);
        r.rect(left, top, w, h, 8, Theme.WINDOW);
        r.text(TextStyle.BODY, NOTICE, left + 16, top + h / 2, Theme.TEXT);
        r.setAlpha(1);
    }

    private void renderHeader(Renderer r) {
        // Rounded on top only: the lower half covers the bottom corners.
        r.rect(x, y, WIDTH, HEADER, RADIUS, Theme.HEADER);
        r.rect(x, y + HEADER / 2, WIDTH, HEADER / 2, 0, Theme.HEADER);
        float middle = y + HEADER / 2;
        r.text(TextStyle.HEADING, Main.NAME, x + PAD, middle, Theme.TEXT);
        r.text(TextStyle.BODY, Main.GAME_VERSION,
                x + WIDTH - PAD - r.textWidth(TextStyle.BODY, Main.GAME_VERSION), middle, Theme.MUTED);
    }

    private void renderTabs(Renderer r) {
        float top = y + HEADER, width = WIDTH / CATEGORIES.length;
        int hovered = tabAt(mouseX(), mouseY());
        r.rect(x, top, WIDTH, 1, 0, Theme.LINE);
        r.rect(x, top + TABS - 1, WIDTH, 1, 0, Theme.LINE);
        for (int i = 0; i < CATEGORIES.length; i++) {
            String title = CATEGORIES[i].title;
            float left = x + i * width + (width - r.textWidth(TextStyle.BODY, title)) / 2;
            int color = i == tab ? Theme.ACCENT : open && i == hovered ? Theme.TEXT : Theme.MUTED;
            r.text(TextStyle.BODY, title, left, top + TABS / 2, color);
        }
        r.rect(x + tabPosition * width + 20, top + TABS - 2, width - 40, 2, 1, Theme.ACCENT);
    }

    private void renderPage(Renderer r) {
        float distance = tab - tabPosition;
        float shown = 1 - Math.min(1, Math.abs(distance) * 2);
        float slide = Math.clamp(distance, -1f, 1f) * 24;
        List<Module> modules = modules();
        if (modules.isEmpty()) {
            float middle = pageTop() + (y + HEIGHT - FOOTER - pageTop()) / 2;
            String text = "No modules in " + CATEGORIES[tab].title;
            r.text(TextStyle.BODY, text, x + slide + (WIDTH - r.textWidth(TextStyle.BODY, text)) / 2, middle,
                    Theme.fade(Theme.MUTED, shown));
            return;
        }
        int under = open ? moduleAt(mouseX(), mouseY()) : -1;
        int end = Math.min(modules.size(), (firstRow + VISIBLE_ROWS) * COLUMNS);
        for (int i = firstRow * COLUMNS; i < end; i++) {
            Module module = modules.get(i);
            float left = cardLeft(i) + slide, top = cardTop(i);
            Slider slider = module.slider;
            float middle = top + (slider == null && module.toggles().isEmpty() ? CARD / 2 : 17);
            boolean on = module.isEnabled();
            r.rect(left, top, cardWidth(), CARD, 6, Theme.fade(i == under ? Theme.CARD_HOVER : Theme.CARD, shown));
            r.text(TextStyle.BODY, module.name, left + PAD, middle, Theme.fade(on ? Theme.ACCENT : Theme.TEXT, shown));
            String note = module.hasFailed() ? "failed, see game log"
                    : slider != null ? String.format(Locale.ROOT, "%.1f %s", slider.get(), slider.unit) : "";
            r.text(TextStyle.BODY, note, left + PAD + r.textWidth(TextStyle.BODY, module.name) + 10, middle,
                    Theme.fade(Theme.MUTED, shown));
            if (slider != null) {
                float track = top + CARD - 15, filled = trackWidth() * slider.fraction();
                r.rect(left + PAD, track, trackWidth(), 3, 1.5f, Theme.fade(Theme.SWITCH_OFF, shown));
                r.rect(left + PAD, track, filled, 3, 1.5f, Theme.fade(Theme.ACCENT, shown));
                r.rect(left + PAD + filled - 5, track - 3.5f, 10, 10, 5, Theme.fade(Theme.TEXT, shown));
            }
            float chip = left + PAD;
            for (Toggle toggle : module.toggles()) {
                float width = chipWidth(r, toggle), chipTop = top + SETTINGS_TOP + 1;
                r.rect(chip, chipTop, width, CHIP, 5,
                        Theme.fade(toggle.on() ? Theme.ACCENT_DIM : Theme.SWITCH_OFF, shown));
                r.text(TextStyle.SMALL, toggle.name, chip + CHIP_PAD, chipTop + CHIP / 2,
                        Theme.fade(toggle.on() ? Theme.ACCENT : Theme.MUTED, shown));
                chip += width + CHIP_GAP;
            }
            float knob = left + cardWidth() - PAD - 30;
            r.rect(knob, middle - 8, 30, 16, 8, Theme.fade(on ? Theme.ACCENT : Theme.SWITCH_OFF, shown));
            r.rect(knob + (on ? 16 : 2), middle - 6, 12, 12, 6, Theme.fade(on ? Theme.ON_ACCENT : Theme.TEXT, shown));
        }
    }

    // ---- input, in framebuffer pixels ----

    public void mouseMoved(float pixelX, float pixelY) {
        mousePixelX = pixelX;
        mousePixelY = pixelY;
    }

    public void mousePressed(int button) {
        if (button != GLFW_MOUSE_BUTTON_LEFT || !placed) return;
        float mx = mouseX(), my = mouseY();
        if (inside(mx, my, x, y, WIDTH, HEADER)) {
            dragging = true;
            dragX = mx - x;
            dragY = my - y;
            return;
        }
        int clickedTab = tabAt(mx, my);
        if (clickedTab >= 0) {
            tab = clickedTab;
            firstRow = 0;
            return;
        }
        int clicked = moduleAt(mx, my);
        if (clicked < 0) return;
        Module module = modules().get(clicked);
        boolean onSettings = my >= cardTop(clicked) + SETTINGS_TOP;
        if (onSettings && module.slider != null) {
            sliding = clicked;
            slide();
        } else if (onSettings && !module.toggles().isEmpty()) {
            Toggle toggle = toggleAt(module, mx - cardLeft(clicked) - PAD);
            if (toggle != null) toggle.set(!toggle.on());
        } else {
            module.toggle();
        }
    }

    public void mouseReleased(int button) {
        if (button != GLFW_MOUSE_BUTTON_LEFT) return;
        dragging = false;
        sliding = -1;
    }

    private void slide() {
        modules().get(sliding).slider.setFraction((mouseX() - cardLeft(sliding) - PAD) / trackWidth());
    }

    public void mouseScrolled(double amount) {
        if (sliding >= 0) return;
        int rows = (modules().size() + COLUMNS - 1) / COLUMNS;
        firstRow = Math.clamp(firstRow - (int) Math.signum(amount), 0, Math.max(0, rows - VISIBLE_ROWS));
    }

    private float mouseX() {
        return mousePixelX / scale;
    }

    private float mouseY() {
        return mousePixelY / scale;
    }

    // ---- geometry ----

    private List<Module> modules() {
        return ModuleManager.in(CATEGORIES[tab]);
    }

    private static boolean inside(float px, float py, float left, float top, float w, float h) {
        return px >= left && px < left + w && py >= top && py < top + h;
    }

    private int tabAt(float mx, float my) {
        if (!inside(mx, my, x, y + HEADER, WIDTH, TABS)) return -1;
        return Math.min(CATEGORIES.length - 1, (int) ((mx - x) / (WIDTH / CATEGORIES.length)));
    }

    private float pageTop() {
        return y + HEADER + TABS + PAD;
    }

    private static float cardWidth() {
        return (WIDTH - 2 * PAD - (COLUMNS - 1) * GAP) / COLUMNS;
    }

    private static float trackWidth() {
        return cardWidth() - 2 * PAD;
    }

    private float cardLeft(int index) {
        return x + PAD + index % COLUMNS * (cardWidth() + GAP);
    }

    private float cardTop(int index) {
        return pageTop() + (index / COLUMNS - firstRow) * (CARD + GAP);
    }

    private int moduleAt(float mx, float my) {
        int end = Math.min(modules().size(), (firstRow + VISIBLE_ROWS) * COLUMNS);
        for (int i = firstRow * COLUMNS; i < end; i++) {
            if (inside(mx, my, cardLeft(i), cardTop(i), cardWidth(), CARD)) return i;
        }
        return -1;
    }

    private static float chipWidth(Renderer r, Toggle toggle) {
        return r.textWidth(TextStyle.SMALL, toggle.name) + 2 * CHIP_PAD;
    }

    /** The setting at this distance from where the card's settings start, or null between two. */
    private Toggle toggleAt(Module module, float offset) {
        for (Toggle toggle : module.toggles()) {
            float width = chipWidth(renderer, toggle);
            if (offset >= 0 && offset < width) return toggle;
            offset -= width + CHIP_GAP;
        }
        return null;
    }

    // ---- remembered position, tab and settings ----

    private static Path file() {
        String appData = System.getenv("APPDATA");
        return Path.of(appData != null ? appData : System.getProperty("user.home"), Main.NAME, "gui.properties");
    }

    private static String key(Module module, Toggle toggle) {
        return "toggle." + module.name + "." + toggle.name;
    }

    private void place() {
        x = (screenW - WIDTH) / 2;
        y = (screenH - HEIGHT) / 2;
        if (!Files.exists(file())) return;
        Properties saved = new Properties();
        try (Reader in = Files.newBufferedReader(file())) {
            saved.load(in);
            for (Module module : ModuleManager.all()) {
                String value = saved.getProperty("slider." + module.name);
                if (module.slider != null && value != null) module.slider.set(Float.parseFloat(value));
                for (Toggle toggle : module.toggles()) {
                    value = saved.getProperty(key(module, toggle));
                    if (value != null) toggle.set(Boolean.parseBoolean(value));
                }
            }
            float savedX = Float.parseFloat(saved.getProperty("x"));
            float savedY = Float.parseFloat(saved.getProperty("y"));
            if (!Float.isFinite(savedX) || !Float.isFinite(savedY)) return;
            tab = Category.valueOf(saved.getProperty("tab")).ordinal();
            tabPosition = tab;
            x = savedX;
            y = savedY;
        } catch (IOException | RuntimeException e) {
            // Damaged or hand-edited file: centre the window instead.
            System.err.println("[" + Main.NAME + "] ignoring saved GUI settings: " + e);
        }
    }

    private void save() {
        if (!placed) return;
        Properties out = new Properties();
        out.setProperty("x", Float.toString(x));
        out.setProperty("y", Float.toString(y));
        out.setProperty("tab", CATEGORIES[tab].name());
        for (Module module : ModuleManager.all()) {
            if (module.slider != null) {
                out.setProperty("slider." + module.name, Float.toString(module.slider.get()));
            }
            for (Toggle toggle : module.toggles()) {
                out.setProperty(key(module, toggle), Boolean.toString(toggle.on()));
            }
        }
        try {
            Files.createDirectories(file().getParent());
            try (Writer writer = Files.newBufferedWriter(file())) {
                out.store(writer, null);
            }
        } catch (IOException e) {
            System.err.println("[" + Main.NAME + "] could not save GUI settings: " + e);
        }
    }
}
