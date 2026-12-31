package aislop.client;

import java.util.ArrayList;
import java.util.List;

/**
 * One of the game's key bindings, from which the client can hold back the user's input and to which
 * it can add a click of its own. The game acts on that click in its next tick, just as it would on
 * a real one, so everything that follows from it is sent when and how the game always does.
 */
public final class GameKey {
    private static final List<GameKey> KEYS = new ArrayList<>();

    private final Game game;
    private final Object mapping;
    /** While hidden, the game sees the key as up and never gets a click from the user. */
    private boolean hidden;
    /** What the game would see if the key were not hidden. */
    private boolean held;
    private boolean clickQueued;

    GameKey(Game game, Object mapping) {
        this.game = game;
        this.mapping = mapping;
        KEYS.add(this);
    }

    /** Whether the user holds the key (or has toggled it on), hidden or not. */
    public boolean isHeld() throws ReflectiveOperationException {
        return hidden ? held : game.isKeyDown(mapping);
    }

    public void setHidden(boolean hide) throws ReflectiveOperationException {
        if (hide == hidden) return;
        if (hide) {
            held = game.isKeyDown(mapping);
            game.setKeyDown(mapping, false);
            game.setKeyClicks(mapping, 0);
            clickQueued = false;
        } else if (!game.isScreenOpen()) {
            // A screen has the game let go of every key, so there is nothing to hand back then.
            game.setKeyDown(mapping, held);
        }
        hidden = hide;
    }

    /** Whether the game's next tick should find a click here. May be changed until that tick runs. */
    public void setClick(boolean wanted) throws ReflectiveOperationException {
        int clicks = game.keyClicks(mapping);
        if (wanted && clicks == 0) {
            game.setKeyClicks(mapping, 1);
            clickQueued = true;
        } else if (!wanted && clickQueued) {
            game.setKeyClicks(mapping, Math.max(0, clicks - 1));
            clickQueued = false;
        }
    }

    /** Hands a key or mouse event to the game and keeps what it does to hidden keys from the game. */
    static void deliver(Runnable event) {
        int[] clicks = new int[KEYS.size()];
        try {
            for (int i = 0; i < clicks.length; i++) clicks[i] = KEYS.get(i).beforeEvent();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        event.run();
        try {
            for (int i = 0; i < clicks.length; i++) KEYS.get(i).afterEvent(clicks[i]);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private int beforeEvent() throws ReflectiveOperationException {
        if (hidden) game.setKeyDown(mapping, held);
        return game.keyClicks(mapping);
    }

    private void afterEvent(int clicksBefore) throws ReflectiveOperationException {
        int clicks = game.keyClicks(mapping);
        if (hidden) {
            held = game.isKeyDown(mapping);
            game.setKeyDown(mapping, false);
        }
        if (clicks <= clicksBefore) return; // Fewer means the event opened a screen, which clears them.
        if (hidden) {
            game.setKeyClicks(mapping, clicksBefore);
        } else if (clickQueued) {
            // The user's own click takes the place of the queued one instead of hitting twice.
            game.setKeyClicks(mapping, clicksBefore);
            clickQueued = false;
        }
    }
}
