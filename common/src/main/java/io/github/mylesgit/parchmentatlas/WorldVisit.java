package io.github.mylesgit.parchmentatlas;

import com.google.gson.JsonObject;
import io.github.mylesgit.parchmentatlas.data.AtlasStorage;
import io.github.mylesgit.parchmentatlas.data.MapShare;
import io.github.mylesgit.parchmentatlas.data.WorldAtlases;
import io.github.mylesgit.parchmentatlas.data.WorldIdentity;
import io.github.mylesgit.parchmentatlas.data.WorldMatcher;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;

/**
 * Your time in one world or server, from joining to leaving: who the world is, which atlas is open for it (an
 * {@link AtlasSession}), and the "Use that atlas?" question with its undo. A new visit starts each time you join, so
 * nothing about one world can carry over to the next.
 *
 * <p>A server network can move you to another world without reconnecting; {@link #follow} notices and opens that
 * world's atlas.
 */
final class WorldVisit {
	/** {@code fromStorage} is kept in memory, so undoing right away doesn't read files a background save is writing. */
	private record Adopted(AtlasStorage fromStorage, String into, @Nullable JsonObject intoBefore) {
		String from() {
			return fromStorage.key();
		}
	}

	/** The level object the open atlas was chosen for; a different one means the world may have changed. */
	private @Nullable ClientLevel level;
	/** Who the world the open atlas was picked for is (address, seed, spawn point, ...). */
	private WorldMatcher.@Nullable Identity identity;
	/**
	 * An atlas that looks like this world's (same seed, or same address) while this world's own atlas is new: the
	 * atlas asks "Use that atlas?" until the player answers. Null when there's nothing to ask.
	 */
	private @Nullable String suggestion;
	/** The last "Use that atlas", so its notice can take it back. */
	private @Nullable Adopted lastAdopted;
	/** The atlas open for this world; null until the first level arrives, and after leaving. */
	private @Nullable AtlasSession atlas;

	@Nullable AtlasSession atlas() {
		return atlas;
	}

	/** Whether {@code level} is one the open atlas wasn't chosen for yet (a new dimension, or maybe a new world). */
	boolean isNew(@Nullable ClientLevel level) {
		return level != null && (level != this.level || atlas == null);
	}

	/**
	 * Makes sure the open atlas belongs to the world {@code level} is in. Cheap when nothing changed: the world is
	 * only re-identified when the client's level object changes (joining, changing dimension, or a server network
	 * sending you to another world) or its spawn point arrives, and the atlas folders are only looked through when the
	 * world is a different one. While the spawn point is needed and hasn't come yet, this waits: the level stays
	 * {@linkplain #isNew new}.
	 */
	void follow(Minecraft client, @Nullable ClientLevel level) {
		if (level == null || !isNew(level) && !spawnArrived(level)) return;
		WorldMatcher.Identity id = WorldIdentity.identify(client, level, WorldIdentity.sentSpawn(level));
		if (!id.needsSpawn()) enter(level, id);
	}

	/**
	 * Like {@link #follow}, for when there's a chunk to map: the spawn point comes before the chunks, so whatever the
	 * level has by now is taken as it is.
	 */
	void followForChunk(Minecraft client, ClientLevel level) {
		if (isNew(level) || spawnArrived(level)) enter(level, WorldIdentity.identify(client, level, WorldIdentity.spawn(level)));
	}

	/** Whether the server sent the spawn point after this world was identified without it. */
	private boolean spawnArrived(ClientLevel level) {
		return identity != null && identity.awaitsSpawn(WorldIdentity.dimension(level)) && WorldIdentity.sentSpawn(level) != null;
	}

	private void enter(ClientLevel level, WorldMatcher.Identity id) {
		this.level = level;
		WorldMatcher.Identity before = identity;
		identity = id;
		Path root = AtlasStorage.root();
		if (atlas != null && before != null && id.sameWorld(before)) { // e.g. a new dimension
			// Kept for when the server stops sending its seed (26.4): the atlas is then found by the spawn point.
			if (id.spawn() != null && !id.spawn().equals(before.spawn())) {
				WorldAtlases.recordUse(root, id, atlas.storage().key(), suggestion != null);
			}
			return;
		}
		openAtlas(root, id);
	}

	/** Picks the atlas for {@code id} among the saved ones and opens it, unless it's the one already open. */
	private void openAtlas(Path root, WorldMatcher.Identity id) {
		String folder = id.folder();
		String suggested = null;
		try {
			WorldMatcher.Resolution resolution = WorldMatcher.resolve(id, WorldAtlases.scan(root));
			folder = resolution.folder();
			suggested = resolution.suggestion();
			WorldAtlases.recordUse(root, id, folder, suggested != null);
		} catch (Exception e) {
			ParchmentAtlas.LOGGER.warn("[Parchment Atlas] Couldn't look through the saved atlases; using this world's own folder", e);
		}
		suggestion = suggested;
		lastAdopted = null;
		if (atlas != null && atlas.storage().key().equals(folder)) return;
		close();
		AtlasStorage storage = AtlasStorage.open(folder);
		atlas = new AtlasSession(storage);
		ParchmentAtlas.LOGGER.info("[Parchment Atlas] Using atlas folder {}", storage.folder());
	}

	/** The atlas offered for this world ("This looks like a world you've mapped before"), or null. */
	WorldAtlases.@Nullable Entry suggestion() {
		if (suggestion == null || atlas == null) return null;
		WorldAtlases.Entry entry = WorldAtlases.entry(AtlasStorage.root(), suggestion);
		if (entry == null) suggestion = null;
		return entry;
	}

	/** "Start fresh": keep this world's own atlas, and don't offer that one again. */
	void declineSuggestion() {
		if (atlas != null && suggestion != null) WorldAtlases.decline(AtlasStorage.root(), atlas.storage().key(), suggestion);
		suggestion = null;
	}

	/** See {@link ParchmentAtlas#useAtlas}. */
	boolean useAtlas(String into) {
		AtlasStorage from = atlas == null ? null : atlas.storage();
		WorldMatcher.Identity id = identity;
		if (from == null || id == null || into.equals(from.key())) return false;
		from.save();
		AtlasStorage target = AtlasStorage.open(into);
		target.mergeFrom(from);
		JsonObject before = WorldAtlases.adopt(AtlasStorage.root(), id, from.key(), into);
		lastAdopted = new Adopted(from, into, before);
		suggestion = null;
		replace(target);
		ParchmentAtlas.LOGGER.info("[Parchment Atlas] This world now uses atlas folder {}", target.folder());
		return true;
	}

	/** See {@link ParchmentAtlas#undoUseAtlas}. */
	boolean undoUseAtlas() {
		Adopted adopted = lastAdopted;
		if (adopted == null || atlas == null || !atlas.storage().key().equals(adopted.into())) return false;
		WorldAtlases.undoAdopt(AtlasStorage.root(), adopted.from(), adopted.into(), adopted.intoBefore());
		lastAdopted = null;
		replace(adopted.fromStorage());
		return true;
	}

	/** See {@link ParchmentAtlas#mergeIntoCurrent}. */
	MapShare.@Nullable Added mergeIntoCurrent(String folder) {
		if (atlas == null || folder.equals(atlas.storage().key())) return null;
		AtlasStorage storage = atlas.storage();
		MapShare.Added added = storage.mergeFrom(AtlasStorage.open(folder));
		storage.save();
		return added;
	}

	/** Swaps the open atlas for another (saving the old one), keeping the world and the player's state. */
	private void replace(AtlasStorage next) {
		close();
		atlas = new AtlasSession(next);
		next.save();
	}

	/** Saves and closes the open atlas, if there is one. */
	void close() {
		if (atlas == null) return;
		atlas.close();
		atlas = null;
	}
}
