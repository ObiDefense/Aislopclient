package aislop.client.module.movement;

import aislop.client.Game;
import aislop.client.module.Category;
import aislop.client.module.Module;
import aislop.client.module.Slider;

/** Moves at a fixed speed where the movement keys point, hopping along the ground. */
public final class Speed extends Module {
    private int lastTick;

    public Speed() {
        // For comparison: sprinting is about 5.6 blocks per second, sprint-jumping about 7.1.
        super("Speed", Category.MOVEMENT, new Slider("b/s", 6, 30, 0.5f, 10));
    }

    @Override
    protected void onFrame() throws ReflectiveOperationException {
        Game game = Game.get();
        Object player = game.player();
        if (player == null) return;
        // Frames come faster than ticks, and the game applies velocity once per tick.
        int tick = game.tick(player);
        if (tick == lastTick) return;
        lastTick = tick;

        double[] direction = game.moveDirection(player);
        if (direction == null || !game.isOnFoot(player)) return;
        if (game.onGround(player)) game.jump(player);
        double perTick = slider.get() / 20;
        game.setHorizontalVelocity(player, direction[0] * perTick, direction[1] * perTick);
    }
}
