package ing.prometheusreengineer.minecraft.dawn.patch;

import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The handler's UUID -> equipped-cosmetics map, with one entry held open.
 * <br>
 * Dawn seeds this from {@code GET /cosmetics/equipped} once at startup and then
 * lets the {@code players.tracked} gateway channel own it: a snapshot carrying
 * an empty loadout removes the entry outright. Guarding the map rather than
 * polling it leaves no window in which the renderer sees the cleared state, and
 * costs nothing per tick.
 */
@NotNullByDefault
final class PinnedMap extends ConcurrentHashMap<Object, Object> {
    private volatile @Nullable Object key;
    private volatile @Nullable Object value;

    PinnedMap(Map<?, ?> seed) {
        super.putAll(seed);
    }

    /** Hold {@code key} at {@code value}; a null value releases it back to Dawn. */
    void pin(@Nullable Object key, @Nullable Object value) {
        this.key = key;
        this.value = value;
        if (key == null) return;
        if (value == null) super.remove(key); else super.put(key, value);
    }

    private boolean pinned(Object candidate) {
        return Objects.equals(candidate, key) && value != null;
    }

    @Override
    public @Nullable Object put(Object key, Object value) {
        return super.put(key, pinned(key) ? Objects.requireNonNull(this.value) : value);
    }

    @Override
    public Object remove(Object key) {
        return pinned(key) ? super.get(key) : super.remove(key);
    }

    @Override
    public boolean remove(Object key, Object value) {
        return !pinned(key) && super.remove(key, value);
    }

    @Override
    public void clear() {
        super.clear();
        pin(key, value);
    }
}
