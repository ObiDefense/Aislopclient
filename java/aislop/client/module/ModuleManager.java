package aislop.client.module;

import aislop.client.module.combat.Triggerbot;
import aislop.client.module.movement.Speed;
import java.util.ArrayList;
import java.util.List;

public final class ModuleManager {
    private static final List<Module> MODULES = new ArrayList<>();

    static {
        add(new Speed());
        add(new Triggerbot()); // after the movement modules, so that it sees where they send the player
    }

    private ModuleManager() {}

    public static void add(Module module) {
        MODULES.add(module);
    }

    public static List<Module> all() {
        return MODULES;
    }

    public static List<Module> in(Category category) {
        return MODULES.stream().filter(m -> m.category == category).toList();
    }
}
