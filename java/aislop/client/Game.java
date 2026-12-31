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
    private final Method pick, getTarget, getMainHandItem, isTagged, isUsingItem, getAttackStrengthScale;
    private final Method isMobilityRestricted, canFallAtLeast, isFree, isAlive, getY;
    private final Method isSprinting, setSprinting, canStartSprinting;
    private final Field player, input, tickCount, inputX, inputY, deltaY, flying;
    private final Field screen, hitResult, gameRenderer, keyDown, keyClicks, fallDistance, lastY, wasSprinting;
    private final Class<?> anyPlayer, entityHitResult;
    private final Object weaponTag, tridentTag, jumpKey;

    public final GameKey attackKey, sprintKey;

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
        anyPlayer = type("ddm", "class_1657"); // Player
        Class<?> abilities = type("ddi", "class_1656"); // Abilities
        Class<?> options = type("gfo", "class_315"); // Options
        Class<?> keyMapping = type("gfh", "class_304"); // KeyMapping
        Class<?> renderer = type("hob", "class_757"); // GameRenderer
        Class<?> hit = type("ftk", "class_239"); // HitResult
        entityHitResult = type("ftj", "class_3966"); // EntityHitResult
        Class<?> itemStack = type("dlt", "class_1799"); // ItemStack
        Class<?> tagKey = type("bef", "class_6862"); // TagKey
        Class<?> itemTags = type("bdy", "class_3489"); // ItemTags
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

        screen = field(minecraft, type("gsb", "class_437"), "x", "field_1755"); // screen
        hitResult = field(minecraft, hit, "u", "field_1765"); // hitResult
        gameRenderer = field(minecraft, renderer, "i", "field_1773"); // gameRenderer
        pick = method(renderer, void.class, "a", "method_3190", float.class); // pick
        getTarget = method(entityHitResult, entity, "a", "method_17782"); // getEntity
        isAlive = method(entity, boolean.class, "cb", "method_5805"); // isAlive
        isFree = method(entity, boolean.class, "f", "method_5654",
                double.class, double.class, double.class); // isFree
        getY = method(entity, double.class, "dR", "method_23318"); // getY
        lastY = field(entity, double.class, "Z", "field_6036"); // yo
        fallDistance = field(entity, double.class, "an", "field_6017"); // fallDistance
        isSprinting = method(entity, boolean.class, "cA", "method_5624"); // isSprinting
        setSprinting = method(entity, void.class, "i", "method_5728", boolean.class); // setSprinting
        canStartSprinting = method(localPlayer, boolean.class, "aa", "method_48300"); // canStartSprinting
        wasSprinting = field(localPlayer, boolean.class, "cX", "field_3919"); // wasSprinting
        isUsingItem = method(living, boolean.class, "fZ", "method_6115"); // isUsingItem
        getMainHandItem = method(living, itemStack, "fx", "method_6047"); // getMainHandItem
        isTagged = method(itemStack, boolean.class, "a", "method_31573", tagKey); // is
        weaponTag = field(itemTags, tagKey, "cC", "field_48305").get(null); // WEAPON_ENCHANTABLE
        tridentTag = field(itemTags, tagKey, "cG", "field_48309").get(null); // TRIDENT_ENCHANTABLE
        getAttackStrengthScale = method(anyPlayer, float.class, "I", "method_7261",
                float.class); // getAttackStrengthScale
        isMobilityRestricted = method(anyPlayer, boolean.class, "hl", "method_74025"); // isMobilityRestricted
        canFallAtLeast = method(anyPlayer, boolean.class, "p", "method_59818",
                double.class, double.class, double.class); // canFallAtLeast

        keyDown = field(keyMapping, boolean.class, "g", "field_1653"); // isDown
        keyClicks = field(keyMapping, int.class, "h", "field_1661"); // clickCount
        Object settings = field(minecraft, options, "k", "field_1690").get(getInstance.invoke(null)); // options
        jumpKey = field(options, keyMapping, "w", "field_1903").get(settings); // keyJump
        attackKey = new GameKey(this, field(options, keyMapping, "D", "field_1886").get(settings)); // keyAttack
        sprintKey = new GameKey(this, field(options, keyMapping, "y", "field_1867").get(settings)); // keySprint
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

    // ---- key bindings, for GameKey ----

    boolean isKeyDown(Object mapping) throws ReflectiveOperationException {
        return keyDown.getBoolean(mapping);
    }

    void setKeyDown(Object mapping, boolean down) throws ReflectiveOperationException {
        keyDown.setBoolean(mapping, down);
    }

    int keyClicks(Object mapping) throws ReflectiveOperationException {
        return keyClicks.getInt(mapping);
    }

    void setKeyClicks(Object mapping, int clicks) throws ReflectiveOperationException {
        keyClicks.setInt(mapping, clicks);
    }

    boolean isScreenOpen() throws ReflectiveOperationException {
        return screen.get(getInstance.invoke(null)) != null;
    }

    // ---- fighting ----

    /** Whether the user controls the player right now: neither a screen nor the ClickGUI is open. */
    public boolean isPlaying() throws ReflectiveOperationException {
        return !isScreenOpen() && !Main.isGuiOpen();
    }

    /** Swords, axes, maces, spears and tridents. */
    public boolean holdsWeapon(Object player) throws ReflectiveOperationException {
        Object item = getMainHandItem.invoke(player);
        return (Boolean) isTagged.invoke(item, weaponTag) || (Boolean) isTagged.invoke(item, tridentTag);
    }

    public boolean isUsingItem(Object player) throws ReflectiveOperationException {
        return is(isUsingItem, player);
    }

    /** Whether a click in the next tick would hit another player. */
    public boolean isAimingAtPlayer() throws ReflectiveOperationException {
        Object minecraft = getInstance.invoke(null);
        // The game does the same at the start of that tick. A frame's own pick is between two ticks.
        pick.invoke(gameRenderer.get(minecraft), 1f);
        Object hit = hitResult.get(minecraft);
        if (!entityHitResult.isInstance(hit)) return false;
        Object target = getTarget.invoke(hit);
        return anyPlayer.isInstance(target) && is(isAlive, target);
    }

    /** 0 to 1, as it counts for a hit in the next tick or the given number of ticks later. */
    public float attackCharge(Object player, int ticksLater) throws ReflectiveOperationException {
        return (Float) getAttackStrengthScale.invoke(player, 0.5f + ticksLater);
    }

    /**
     * Whether the player is in the air, or just about to jump, in a way that ends in a crit once they
     * fall. Not so in water, on a ladder and the like, or in a cobweb, where one sinks without
     * building up a fall.
     */
    public boolean canFallIntoCrit(Object player) throws ReflectiveOperationException {
        if (is(isInWater, player) || is(isInLava, player) || is(onClimbable, player)
                || is(isPassenger, player) || is(isMobilityRestricted, player)
                || flying.getBoolean(getAbilities.invoke(player))) {
            return false;
        }
        if (onGround(player)) {
            boolean jumps = isKeyDown(jumpKey) || verticalSpeed(player) > 0;
            // Under a low ceiling a jump is too short for a crit.
            return jumps && (Boolean) isFree.invoke(player, 0.0, 1.0, 0.0);
        }
        return isFalling(player) || (Double) getY.invoke(player) >= lastY.getDouble(player);
    }

    private boolean isFalling(Object player) throws ReflectiveOperationException {
        // The server forgets the fall on every move upwards, unlike the game's own fall distance.
        return fallDistance.getDouble(player) > 0
                && (Double) getY.invoke(player) < lastY.getDouble(player);
    }

    /**
     * Whether a hit in the next tick is a crit for the server. Being in the air is not enough: the
     * server also moves the player one step further by itself, and a crit is off if that step lands.
     */
    public boolean critsNextTick(Object player) throws ReflectiveOperationException {
        return isFalling(player) && canFall(player, -verticalSpeed(player));
    }

    /** The same for a hit in the tick after the next one. */
    public boolean critsTickAfterNext(Object player) throws ReflectiveOperationException {
        double speed = verticalSpeed(player);
        double nextSpeed = (speed - 0.08) * 0.98; // gravity and drag
        return speed < 0 && canFall(player, -speed - nextSpeed);
    }

    private double verticalSpeed(Object player) throws ReflectiveOperationException {
        return deltaY.getDouble(getDeltaMovement.invoke(player));
    }

    private boolean canFall(Object player, double distance) throws ReflectiveOperationException {
        return (Boolean) canFallAtLeast.invoke(player, 0.0, 0.0, distance);
    }

    public boolean isSprinting(Object player) throws ReflectiveOperationException {
        return is(isSprinting, player);
    }

    /** The game tells the server in the next tick, right before the movement. */
    public void setSprinting(Object player, boolean sprinting) throws ReflectiveOperationException {
        setSprinting.invoke(player, sprinting);
    }

    public boolean canStartSprinting(Object player) throws ReflectiveOperationException {
        return is(canStartSprinting, player);
    }

    /** False between a sprint change and the tick that tells the server about it. */
    public boolean serverKnowsSprint(Object player) throws ReflectiveOperationException {
        return wasSprinting.getBoolean(player) == isSprinting(player);
    }
}
