package io.github.mylesgit.parchmentatlas.data;

import io.github.mylesgit.parchmentatlas.AtlasConfig;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

/**
 * Turns the death location the game reports into death markers. The game sends the last place you died; a change
 * means you just died. The first value after an atlas opens is a death from before, so it's noted without a marker
 * (you may have deleted that one). Kept by the open atlas, so it starts over with each one. Free of game classes
 * apart from ids, so it can be tested.
 */
public final class DeathWatcher {
	/** Where the game says you last died. */
	public record Death(Identifier dimension, int x, int y, int z) {
	}

	/** Where a new death marker went, so the atlas can offer to take you there. */
	public record Notice(Identifier dimension, Marker marker) {
	}

	private final Identifier icon;
	private boolean known;
	private @Nullable Death last;
	private @Nullable Notice pending;

	/** @param icon the skull icon death markers get */
	public DeathWatcher(Identifier icon) {
		this.icon = icon;
	}

	/** Called every tick with the death location the game reports (null if you haven't died). */
	public void observe(@Nullable Death reported, AtlasConfig.DeathMarkers keep, Markers markers) {
		if (!known) {
			last = reported;
			known = true;
			return;
		}
		if (reported == null || Objects.equals(reported, last)) return;
		last = reported;
		if (keep == AtlasConfig.DeathMarkers.OFF) return;
		// Blank label: it's shown as "Died here" in whatever language the game is in when you look at it.
		Marker marker = Marker.death(reported.x(), reported.y(), reported.z(), icon);
		markers.addDeath(reported.dimension(), marker, keep == AtlasConfig.DeathMarkers.LATEST);
		pending = new Notice(reported.dimension(), marker);
	}

	/** The death marked since this was last asked, if any; asking clears it, so it's shown once. */
	public @Nullable Notice takeNotice() {
		Notice notice = pending;
		pending = null;
		return notice;
	}
}
