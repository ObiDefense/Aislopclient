package aislop.client;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * The few pieces of Minecraft 1.21.11 that modules use, reached by reflection. Vanilla runs with
 * obfuscated names and Fabric with intermediary ones, so every lookup lists both, in that order.
 * Mojang's own name is in the comment next to it. Use on the render thread only.
 */
public final class Game {
    private static Game instance;

    private final boolean fabric;
    private final ClassLoader loader;
    private final Method getInstance, getMoveVector, getDeltaMovement, setDeltaMovement, onGround, getYRot;
    private final Method isPassenger, isInWater, isInLava, isShiftKeyDown, onClimbable, isFallFlying;
    private final Method jumpFromGround, getAbilities;
    private final Field player, input, tickCount, inputX, inputY, deltaY, flying;

    public static Game get() throws ReflectiveOperationException {
        if (instance == null) instance = new Game();
        return instance;
    }

    private Game() throws ReflectiveOperationException {
        // LWJGL's loader cannot see the game on Fabric; the render thread's context loader can.
        loader = Thread.currentThread().getContextClassLoader();
        boolean intermediary;
        try {
            Class.forName("net.minecraft.class_310", false, loader);
            intermediary = true;
        } catch (ClassNotFoundException e) {
            intermediary = false;
        }
        fabric = intermediary;

        Class<?> minecraft = type("gfj", "class_310"); // Minecraft
        Class<?> localPlayer = type("hnh", "class_746"); // LocalPlayer
        Class<?> clientInput = type("hnf", "class_744"); // ClientInput
        Class<?> entity = type("cgk", "class_1297"); // Entity
        Class<?> living = type("chl", "class_1309"); // LivingEntity
        Class<?> anyPlayer = type("ddm", "class_1657"); // Player
        Class<?> abilities = type("ddi", "class_1656"); // Abilities
        Class<?> vec2 = type("ftl", "class_241"); // Vec2
        Class<?> vec3 = type("ftm", "class_243"); // Vec3

        getInstance = method(minecraft, minecraft, "V", "method_1551"); // getInstance
        player = field(minecraft, localPlayer, "s", "field_1724"); // player
        input = field(localPlayer, clientInput, "c", "field_3913"); // input
        getMoveVector = method(clientInput, vec2, "b", "method_3128"); // getMoveVector
        inputX = field(vec2, float.class, "j", "field_1343"); // x
        inputY = field(vec2, float.class, "k", "field_1342"); // y
        tickCount = field(entity, int.class, "at", "field_6012"); // tickCount
        getDeltaMovement = method(entity, vec3, "dN", "method_18798"); // getDeltaMovement
        setDeltaMovement = method(entity, void.class, "m", "method_18800",
                double.class, double.class, double.class); // setDeltaMovement
        deltaY = field(vec3, double.class, "h", "field_1351"); // y
        onGround = method(entity, boolean.class, "aV", "method_24828"); // onGround
        getYRot = method(entity, float.class, "ec", "method_36454"); // getYRot
        isPassenger = method(entity, boolean.class, "cq", "method_5765"); // isPassenger
        isInWater = method(entity, boolean.class, "by", "method_5799"); // isInWater
        isInLava = method(entity, boolean.class, "bN", "method_5771"); // isInLava
        isShiftKeyDown = method(entity, boolean.class, "cu", "method_5715"); // isShiftKeyDown
        onClimbable = method(living, boolean.class, "fl", "method_6101"); // onClimbable
        isFallFlying = method(living, boolean.class, "gj", "method_6128"); // isFallFlying
        jumpFromGround = method(living, void.class, "u", "method_6043"); // jumpFromGround
        getAbilities = method(anyPlayer, abilities, "gL", "method_31549"); // getAbilities
        flying = field(abilities, boolean.class, "b", "field_7479"); // flying
    }

    private Class<?> type(String vanilla, String intermediary) throws ClassNotFoundException {
        return Class.forName(fabric ? "net.minecraft." + intermediary : vanilla, false, loader);
    }

    // Both check the type too, so a wrong name fails here instead of doing something odd in the game.

    private Field field(Class<?> owner, Class<?> type, String vanilla, String intermediary)
            throws NoSuchFieldException {
        Field field = owner.getDeclaredField(fabric ? intermediary : vanilla);
        if (field.getType() != type) throw new NoSuchFieldException(field + " is not a " + type.getName());
        field.setAccessible(true);
        return field;
    }

    private Method method(Class<?> owner, Class<?> result, String vanilla, String intermediary,
            Class<?>... parameters) throws NoSuchMethodException {
        Method method = owner.getDeclaredMethod(fabric ? intermediary : vanilla, parameters);
        if (method.getReturnType() != result) {
            throw new NoSuchMethodException(method + " does not return " + result.getName());
        }
        method.setAccessible(true);
        return method;
    }

    /** The local player, or null outside a world. Everything below takes this object. */
    public Object player() throws ReflectiveOperationException {
        return player.get(getInstance.invoke(null));
    }

    /** Goes up by one each game tick (20 per second). */
    public int tick(Object player) throws ReflectiveOperationException {
        return tickCount.getInt(player);
    }

    public boolean onGround(Object player) throws ReflectiveOperationException {
        return is(onGround, player);
    }

    /** False while swimming, climbing, riding, sneaking or flying in any way. */
    public boolean isOnFoot(Object player) throws ReflectiveOperationException {
        return !(is(isPassenger, player) || is(isInWater, player) || is(isInLava, player)
                || is(isShiftKeyDown, player) || is(onClimbable, player) || is(isFallFlying, player)
                || flying.getBoolean(getAbilities.invoke(player)));
    }

    private static boolean is(Method method, Object player) throws ReflectiveOperationException {
        return (Boolean) method.invoke(player);
    }

    /** World x and z, length 1, of where the movement keys point; null when none is held. */
    public double[] moveDirection(Object player) throws ReflectiveOperationException {
        Object vector = getMoveVector.invoke(input.get(player));
        double left = inputX.getFloat(vector), forward = inputY.getFloat(vector);
        double length = Math.hypot(left, forward);
        if (length < 1e-4) return null;
        double yaw = Math.toRadians((Float) getYRot.invoke(player)), sin = Math.sin(yaw), cos = Math.cos(yaw);
        return new double[] {(left * cos - forward * sin) / length, (forward * cos + left * sin) / length};
    }

    public void jump(Object player) throws ReflectiveOperationException {
        jumpFromGround.invoke(player);
    }

    /** Blocks per tick. Vertical speed stays as it is. */
    public void setHorizontalVelocity(Object player, double x, double z) throws ReflectiveOperationException {
        setDeltaMovement.invoke(player, x, deltaY.getDouble(getDeltaMovement.invoke(player)), z);
    }
}
