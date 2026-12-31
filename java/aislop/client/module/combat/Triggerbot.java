package aislop.client.module.combat;

import aislop.client.Game;
import aislop.client.GameKey;
import aislop.client.module.Category;
import aislop.client.module.Module;
import aislop.client.module.Toggle;

/**
 * Hits the player under the crosshair as soon as the weapon is fully charged.
 *
 * <p>It sends no packets itself. A hit is a click on the game's own attack key and a sprint reset is
 * the player's own sprint state, so the game sends both at their usual place in its tick. The reset
 * takes three ticks: stop sprinting, hit, sprint again. The server allows a crit only if it already
 * knows about the stop, and the game never sends two sprint changes in one tick.
 *
 * <p>Everything is decided anew each frame. The last frame before a tick wins, so a target that
 * leaves the crosshair in between is not swung at.
 */
public final class Triggerbot extends Module {
    private final Toggle weaponOnly = toggle("Weapon only", true);
    private final Toggle requireLmb = toggle("Require LMB", true);
    private final Toggle crits = toggle("Crits", true);

    /** The player was sprinting when the sprint was stopped for a crit. */
    private boolean resumeSprint;

    public Triggerbot() {
        super("Triggerbot", Category.COMBAT);
    }

    @Override
    protected void onFrame() throws ReflectiveOperationException {
        Game game = Game.get();
        Object player = game.player();
        if (player == null || !game.isPlaying() || weaponOnly.on() && !game.holdsWeapon(player)) {
            standDown(game, player);
            return;
        }
        // With Require LMB the button only arms the triggerbot; the game must not see it.
        game.attackKey.setHidden(requireLmb.on());
        boolean target = (!requireLmb.on() || game.attackKey.isHeld())
                && !game.isUsingItem(player) && game.isAimingAtPlayer();
        boolean waitForFall = crits.on() && game.canFallIntoCrit(player);

        if (waitForFall) {
            boolean critNow = game.attackCharge(player, 0) >= 1 && game.critsNextTick(player)
                    && !game.isSprinting(player) && game.serverKnowsSprint(player);
            boolean critSoon = game.attackCharge(player, 1) >= 1 && game.critsTickAfterNext(player);
            if (target && (critNow || critSoon)) {
                pauseSprint(game, player);
            } else {
                resumeSprint(game, player);
            }
            game.attackKey.setClick(target && critNow);
        } else {
            resumeSprint(game, player);
            game.attackKey.setClick(target && game.attackCharge(player, 0) >= 1
                    && game.serverKnowsSprint(player));
        }
    }

    @Override
    protected void onDisable() throws ReflectiveOperationException {
        Game game = Game.get();
        standDown(game, game.player());
    }

    private void standDown(Game game, Object player) throws ReflectiveOperationException {
        game.attackKey.setClick(false);
        game.attackKey.setHidden(false);
        resumeSprint(game, player);
    }

    private void pauseSprint(Game game, Object player) throws ReflectiveOperationException {
        // Hidden even when not sprinting yet: a held sprint key would start it in the next tick.
        game.sprintKey.setHidden(true);
        if (game.isSprinting(player)) {
            game.setSprinting(player, false);
            resumeSprint = true;
        }
    }

    private void resumeSprint(Game game, Object player) throws ReflectiveOperationException {
        game.sprintKey.setHidden(false);
        if (resumeSprint && player != null && game.isPlaying() && game.canStartSprinting(player)) {
            game.setSprinting(player, true);
        }
        resumeSprint = false;
    }
}
