package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.data.BiomeFinder;
import io.github.mylesgit.parchmentatlas.data.MarkerHistory;
import io.github.mylesgit.parchmentatlas.data.MapShare;
import io.github.mylesgit.parchmentatlas.data.MarkerShare;
import io.github.mylesgit.parchmentatlas.data.WorldAtlases;
import io.github.mylesgit.parchmentatlas.tiles.BiomeTileProviders;
import io.github.mylesgit.parchmentatlas.AtlasConfig;
import io.github.mylesgit.parchmentatlas.AtlasSession;
import io.github.mylesgit.parchmentatlas.Dimensions;
import io.github.mylesgit.parchmentatlas.render.BiomeColors;
import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.Platform;
import io.github.mylesgit.parchmentatlas.data.AtlasStorage;
import io.github.mylesgit.parchmentatlas.data.ChunkScanner;
import io.github.mylesgit.parchmentatlas.data.DimensionAtlas;
import io.github.mylesgit.parchmentatlas.data.Marker;
import io.github.mylesgit.parchmentatlas.data.TileKey;
import io.github.mylesgit.parchmentatlas.marker.MarkerTexture;
import io.github.mylesgit.parchmentatlas.marker.MarkerTextures;
import io.github.mylesgit.parchmentatlas.render.MapExporter;
import io.github.mylesgit.parchmentatlas.render.RegionPainter;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;
import com.mojang.blaze3d.platform.InputConstants;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The atlas: a hand-drawn map of explored biomes inside a book.
 * <ul>
 * <li>Pan by dragging or with WASD/arrows, zoom with the scroll wheel or +/-, Space centers on you.</li>
 * <li>Right-click the map (or double-click it) to add a marker there; right-click a marker for its actions.</li>
 * <li>Right-hand bookmarks: center on player, hide/show markers, portal overlay.</li>
 * <li>Left-hand bookmarks: marker list, ruler, export as PNG, settings.</li>
 * <li>Notices and mode hints show in a parchment strip at the bottom of the page.</li>
 * </ul>
 * Everything is laid out in "book space" (book pixels) and scaled down only on very small windows.
 */
public class AtlasScreen extends Screen {
	private static final Identifier BOOKMARK_RIGHT = ParchmentAtlas.id("textures/gui/bookmark_right.png");
	private static final Identifier BOOKMARK_LEFT = ParchmentAtlas.id("textures/gui/bookmark_left.png");

	/** Behind the cursor info above the book, so it reads over any world (snow, sky, lava...). */
	/** Page border around the map, in book pixels. */
	static final int MAP_X = 17, MAP_Y = 11;
	private static final int BOOKMARK_W = 24, BOOKMARK_H = 18, BOOKMARK_Y = 18, BOOKMARK_GAP = 2;
	/** How far bookmarks stick out past the book's left and right edges. */
	private static final int BOOKMARK_OUT = 14;
	/** Dimension tabs along the bottom edge: the bookmark ribbon turned on its side. */
	private static final int TAB_W = BOOKMARK_H, TAB_GAP = 2, TAB_OUT = 14;
	/** Below this the book is drawn at this size and scaled down instead (tiny windows / huge GUI scale). */
	private static final int MIN_BOOK_W = 240, MIN_BOOK_H = 170;
	/** Caps map regions on screen (each is one cached texture) by limiting how far out you can zoom on huge screens. */
	private static final int MAX_VISIBLE_REGIONS = 160;
	private static final int PAN_STEP = 24;
	/** The list panel: a row of tabs (markers, to-dos, biomes), the search box, then rows. */
	private static final long EXPORT_MESSAGE_MILLIS = 12_000;

	/** {tile size in book pixels, chunks per tile}; one tile shows one chunk until zoomed far out. */
	private static final int[][] ZOOM_LEVELS = {{8, 16}, {8, 8}, {8, 4}, {8, 2}, {8, 1}, {16, 1}, {32, 1}, {64, 1}};
	private static final int DEFAULT_ZOOM = 5;

	private enum Mode { NORMAL, RULER }

	private enum Bookmark {
		// Right edge: how the map is shown. Adding and deleting markers is done on the map itself (right-click),
		// and undo/redo live on Ctrl+Z/Ctrl+Y and the notice strip.
		// Leather in two shades, light tan for these view toggles and darker brown for the tools on the left, so the
		// ribbons sit with the book's cover. Only the portal one keeps a color of its own: purple means the Nether.
		PLAYER(true, 0, 0xA08868, playerIcon(), 7, 8),
		VISIBILITY(true, 1, 0xA08868, icon("hide_markers"), 16, 16),
		PORTALS(true, 2, 0x7A4A8E, ParchmentAtlas.id("textures/atlas/marker/structure/nether_portal.png"), 16, 16),
		// The padlock shows the state: open while markers can be dragged, shut while they're locked.
		LOCK(true, 3, 0xA08868, icon("unlock_markers"), 16, 16),
		// Left edge: tools
		LIST(false, 0, 0x7A5A40, icon("marker_list"), 16, 16),
		RULER(false, 1, 0x7A5A40, icon("ruler"), 16, 16),
		EXPORT(false, 2, 0x7A5A40, icon("export"), 16, 16),
		SETTINGS(false, 3, 0x7A5A40, icon("settings"), 16, 16);

		final boolean right;
		final int index, tint, iconW, iconH;
		final Identifier icon;

		Bookmark(boolean right, int index, int tint, Identifier icon, int iconW, int iconH) {
			this.right = right;
			this.index = index;
			this.tint = tint;
			this.icon = icon;
			this.iconW = iconW;
			this.iconH = iconH;
		}

		private static Identifier icon(String name) {
			return ParchmentAtlas.id("textures/gui/icons/" + name + ".png");
		}

		private static Identifier playerIcon() {
			return ParchmentAtlas.id("textures/gui/player.png");
		}
	}

	// Remembered between openings, like a real book left open at a page.
	private static int zoom = DEFAULT_ZOOM;
	private static boolean markersHidden = false;

	private double centerX, centerZ;
	/** The dimension shown, or null for the one you're in. Every opening starts on your own dimension. */
	private @Nullable Identifier viewing;
	private Mode mode = Mode.NORMAL;
	private int bookX, bookY;
	/** Book size in book pixels; the map page is the book minus its border. */
	private int bookW = MIN_BOOK_W, bookH = MIN_BOOK_H, mapW = MIN_BOOK_W - 2 * MAP_X, mapH = MIN_BOOK_H - 2 * MAP_Y;
	private float bookScale = 1;
	private boolean dragging;
	private final MapArt art = new MapArt();

	// Marker list
	private final MarkerListPanel list = new MarkerListPanel(this);
	private @Nullable EditBox searchBox;
	private @Nullable Marker highlighted;

	private final Ruler ruler = new Ruler();

	// Export feedback
	/** How the last export went; kept across reopening the atlas so the notice outlasts a quick look away. */
	private static @Nullable Notice exportNotice;
	private int statusY;
	/** The notice strip at the bottom of the page, in book space ({x, y, w, h}; 0 width when hidden), and what it shows. */
	private int[] noticeBox = new int[4];
	private @Nullable Notice noticeShown;
	/** A short notice after an add, edit, delete, undo or redo; some can be clicked to undo them. */
	private static final long UNDO_NOTICE_MILLIS = 8000, DEATH_NOTICE_MILLIS = 15_000;
	private @Nullable Notice notice;
	/** A marker pressed in normal mode: a click opens its editor on release, a drag moves it. */
	private @Nullable Marker pressedMarker;
	private double pressX, pressY;
	private boolean movingMarker;
	/** The "markers are locked" notice has shown since the atlas opened, so it doesn't repeat on every drag. */
	private boolean lockNoticeShown;
	/** Where the last left press on the map was, so a double-click only counts on the same spot. */
	private double lastPressX = Double.NaN, lastPressY = Double.NaN;
	private int moveX, moveZ;
	/**
	 * Moving the map with keys (or a controller mapped to them) shows a crosshair in the middle of the visible map;
	 * Enter opens the menu for what's under it.
	 */
	private boolean keyboardAim;
	/** The "?" overlay listing every shortcut. */
	private static boolean helpOpen;
	/** The first-open setup: picks how the map looks, then a page of tips. Shown once (config {@code seenGuide}). */
	private @Nullable SetupGuide setup;
	/** Set by Settings' Run Setup Again: the next atlas init opens the setup. */
	private static boolean setupRequested;
	/** The "? Shortcuts" link below the book, in screen space (0 width when not shown). */
	private int helpLinkX0, helpLinkX1, helpLinkY;
	/** "Use that atlas?": an earlier atlas offered for this world, until the player answers. */
	private @Nullable MatchPrompt match;
	/** The last thing done was a key press (not a mouse move): show the focused button's tooltip. */
	private boolean keyboardFocus;

	public AtlasScreen() {
		super(Component.translatable("gui.parchment_atlas.title"));
	}

	@Override
	protected void init() {
		super.init();
		Layout layout = Layout.compute(width, height);
		bookW = layout.bookW();
		bookH = layout.bookH();
		bookScale = layout.scale();
		bookX = layout.x();
		bookY = layout.y();
		mapW = bookW - 2 * MAP_X;
		mapH = bookH - 2 * MAP_Y;
		setZoom(zoom);
		LocalPlayer player = minecraft.player;
		if (player != null && centerX == 0 && centerZ == 0) {
			reopen();
			AtlasStorage storage = ParchmentAtlas.storage();
			if (!AtlasConfig.get().seenGuide && storage != null) {
				if (!hasOwnMarkers(storage)) {
					openSetup();
				} else {
					// Players who had the atlas before the setup existed: say once that it's there.
					AtlasConfig.get().seenGuide = true;
					AtlasConfig.save();
					notice(Component.translatable("gui.parchment_atlas.setup.new_notice"), this::openSetup, SETUP_NOTICE_MILLIS);
				}
			}
		}
		if (setupRequested) {
			setupRequested = false;
			openSetup();
		}
		if (focusRequest != null) {
			// Opened from a link in chat: the spot it names, on your own dimension's map.
			Identifier own = playerDimension();
			if (own != null && !viewingOwnDimension()) switchTo(own);
			centerOn(focusRequest[0] + 0.5, focusRequest[1] + 0.5);
			focusRequest = null;
		}

		String previousSearch = searchBox == null ? "" : searchBox.getValue();
		// Ink on parchment like the marker editor's name field: no box, a lighter strip with an underline (drawn in
		// the list) instead.
		searchBox = new EditBox(font, toScreenX(list.x() + 8), toScreenY(list.y() + MarkerListPanel.TABS_H + 7),
			Math.max(40, Math.round((list.w() - 16) * bookScale)), 10, Component.translatable("gui.parchment_atlas.list.search"));
		searchBox.setBordered(false);
		searchBox.setTextColor(Theme.ink());
		searchBox.setMaxLength(40);
		searchBox.setValue(previousSearch);
		searchBox.setResponder(text -> list.scrollToTop());
		searchBox.visible = list.isOpen();
		addRenderableWidget(searchBox);
		addMatchButtons();

		// Died since the atlas was last open: say where the skull went, and take you there on a click.
		ParchmentAtlas.DeathNotice death = ParchmentAtlas.takeDeathNotice();
		if (death != null) {
			Marker skull = death.marker();
			notice(Component.translatable("gui.parchment_atlas.death_notice", skull.x(), skull.z()),
				() -> goToMarker(skull, death.dimension()), DEATH_NOTICE_MILLIS);
		}
	}

	/** Where the book goes on a screen of the given GUI size, and its size in book pixels. */
	public record Layout(int x, int y, int bookW, int bookH, float scale) {
		public static Layout compute(int screenW, int screenH) {
			// Fill the configured share of the screen in both directions, leaving room for bookmarks on both
			// sides and a status line above. Width and height are independent, so any aspect ratio works.
			float fill = AtlasConfig.get().bookSize / 100.0F;
			int availableW = Math.round(screenW * fill) - 2 * BOOKMARK_OUT;
			int availableH = Math.round(screenH * Math.min(fill, 0.96F)) - 12 - TAB_OUT;
			int bookW = Math.max(MIN_BOOK_W, availableW) & ~1; // even, so both pages match
			int bookH = Math.max(MIN_BOOK_H, availableH);
			float scale = Math.min(1.0F, Math.min(availableW / (float) bookW, availableH / (float) bookH));
			scale = Math.max(scale, 0.25F);
			int x = Math.round((screenW - (bookW + 2 * BOOKMARK_OUT) * scale) / 2 + BOOKMARK_OUT * scale);
			int y = Math.round((screenH - (bookH + TAB_OUT) * scale) / 2 + 6 * scale);
			return new Layout(x, y, bookW, bookH, scale);
		}
	}

	private void undo() {
		AtlasStorage storage = ParchmentAtlas.storage();
		MarkerHistory.Change change = storage == null ? null : storage.history().undo(storage);
		if (change != null) {
			AtlasSounds.turnBack();
			afterHistory(change, "gui.parchment_atlas.history.undone");
		}
	}

	private void redo() {
		AtlasStorage storage = ParchmentAtlas.storage();
		MarkerHistory.Change change = storage == null ? null : storage.history().redo(storage);
		if (change != null) {
			AtlasSounds.turnBack();
			afterHistory(change, "gui.parchment_atlas.history.redone");
		}
	}

	/** Shows what was undone or redone: switches to its dimension and brings the marker into view if needed. */
	private void afterHistory(MarkerHistory.Change change, String noticeKey) {
		if (!change.dimension().equals(viewedDimension())) switchTo(change.dimension());
		Marker m = change.subject();
		double mx = worldToBookX(m.x() + 0.5), my = worldToBookY(m.z() + 0.5);
		if (!inMap(mx, my)) centerOn(m.x() + 0.5, m.z() + 0.5);
		notice(Component.translatable(noticeKey, describe(change)), false, 3000);
	}

	/** A short message in the notice strip; an add, edit or delete notice can be clicked to undo it. */
	private void notice(Component message, boolean clickToUndo, long millis) {
		Runnable click = clickToUndo ? this::undo : null;
		notice(message, click, millis);
	}

	private void notice(Component message, @Nullable Runnable onClick, long millis) {
		notice = Notice.timed(message, onClick, millis);
	}

	// ---- "Use that atlas?" ---------------------------------------------------------------------------------------

	private void addMatchButtons() {
		WorldAtlases.Entry entry = ParchmentAtlas.suggestion();
		match = entry == null ? null : new MatchPrompt(entry, b -> addRenderableWidget(b), this::answerMatch);
	}

	/** Whether the question is up: there's an atlas to offer and nothing else (setup, shortcuts, a menu) is in front. */
	private boolean matchShown() {
		return match != null && setup == null && !helpOpen && contextMenu == null;
	}

	private void answerMatch(MatchPrompt.Choice choice) {
		switch (choice) {
			case USE -> useMatch();
			case FRESH -> {
				ParchmentAtlas.declineSuggestion();
				closeMatch();
			}
			case ALL -> minecraft.gui.setScreen(new WorldAtlasesScreen(this));
		}
	}

	private void useMatch() {
		if (match == null) return;
		WorldAtlases.Entry entry = match.entry();
		closeMatch();
		if (ParchmentAtlas.useAtlas(entry.folder())) {
			AtlasSounds.turnPage();
			notice(Component.translatable("gui.parchment_atlas.match.used", entry.displayName()), () -> {
				if (ParchmentAtlas.undoUseAtlas()) {
					AtlasSounds.turnBack();
					notice(Component.translatable("gui.parchment_atlas.match.undone"), false, 4000);
				}
			}, UNDO_NOTICE_MILLIS);
		}
	}

	private void closeMatch() {
		if (match != null) for (InkButton b : match.buttons()) removeWidget(b);
		match = null;
		setFocused(null);
	}

	/** The question's panel sits at the bottom middle of the visible map. */
	private void drawMatch(GuiGraphicsExtractor g) {
		if (match == null) return;
		int cx = (toScreenX(visibleMapLeft()) + toScreenX(MAP_X + mapW)) / 2;
		match.draw(g, font, matchShown(), cx, toScreenY(MAP_Y + mapH) - 8);
	}

	private boolean inMatch(double sx, double sy) {
		return match != null && match.contains(sx, sy);
	}

	/** Opens the marker editor at your own position (switching to your dimension's map first if needed). */
	private void markHere() {
		Identifier own = playerDimension();
		LocalPlayer player = minecraft.player;
		if (own == null || player == null) return;
		if (!viewingOwnDimension()) switchTo(own);
		minecraft.gui.setScreen(new MarkerEditScreen(this, own, Mth.floor(player.getX()), Mth.floor(player.getZ()), null)
			.standingAt(Mth.floor(player.getY())));
	}

	/** Copies "x z" to the clipboard, for pasting into chat. */
	private void copyCoordinates(int x, int z) {
		String text = x + " " + z;
		minecraft.keyboardHandler.setClipboard(text);
		notice(Component.translatable("gui.parchment_atlas.copied", text), false, 3000);
	}

	/** Coordinates typed in the search box ("120 -45"), or null. */
	private int @Nullable [] typedCoordinates() {
		if (searchBox == null || !list.isOpen()) return null;
		MarkerShare.Shared shared = MarkerShare.parseShared(searchBox.getValue());
		return shared != null ? new int[]{shared.x(), shared.z()} : CoordinateQuery.parse(searchBox.getValue());
	}

	/** A shared marker pasted into the search box ("Home (120, -45)"), or null. */
	private MarkerShare.@Nullable Shared typedShared() {
		return searchBox == null || !list.isOpen() ? null : MarkerShare.parseShared(searchBox.getValue());
	}

	/** What Enter does with the coordinates in the search box (and Shift+Enter, for a shared marker). */
	private Component typedHint(int[] typed) {
		MarkerShare.Shared shared = typedShared();
		return shared != null
			? Component.translatable("gui.parchment_atlas.shared_hint", shared.name(), typed[0], typed[1])
			: Component.translatable("gui.parchment_atlas.go_to_hint", typed[0], typed[1]);
	}

	/** Shift+Enter on a shared marker in the search box: adds it to this map (undoable), with the point icon. */
	private void addShared(MarkerShare.Shared shared) {
		AtlasStorage storage = ParchmentAtlas.storage();
		Identifier dimension = viewedDimension();
		if (storage == null || dimension == null) return;
		Marker marker = new Marker(shared.x(), shared.z(), ParchmentAtlas.id("custom/point"), shared.name(), false);
		storage.history().add(storage, dimension, marker);
		if (searchBox != null) searchBox.setValue("");
		setFocused(null);
		centerOn(shared.x() + 0.5, shared.z() + 0.5);
		AtlasSounds.mark();
		markerNotice("gui.parchment_atlas.marker.added_notice", marker);
	}

	/** "deleting "Home village"", for tooltips and notices. */
	private Component describe(MarkerHistory.Change change) {
		return Component.translatable("gui.parchment_atlas.history." + change.kind().name().toLowerCase(Locale.ROOT), displayName(change.subject()));
	}

	// ---- right-click menu (a list row, a marker, or an empty spot on the map) -----------------------------------------

	private @Nullable ContextMenu contextMenu;

	ContextMenu openRowMenu(Marker marker, Identifier dimension, double bx, double by) {
		contextMenu = ContextMenu.forMarker(marker, dimension, bx, by);
		return contextMenu;
	}

	private ContextMenu openSpotMenu(Identifier dimension, double bx, double by) {
		contextMenu = ContextMenu.forSpot(dimension, Mth.floor(bookToWorldX(bx)), Mth.floor(bookToWorldZ(by)), bx, by);
		if (!AtlasConfig.get().seenMapMenu) {
			// Found it: the first-time hint has done its job.
			AtlasConfig.get().seenMapMenu = true;
			AtlasConfig.save();
		}
		return contextMenu;
	}

	/** Where the right-click menu may go: inside the map. */
	private ContextMenu.Area menuArea() {
		return new ContextMenu.Area(MAP_X, MAP_Y, MAP_X + mapW, MAP_Y + mapH);
	}

	private void runMenuAction(ContextMenu.Target menu, ContextMenu.Action action) {
		AtlasStorage storage = ParchmentAtlas.storage();
		if (storage == null) return;
		Marker m = menu.marker();
		switch (action) {
			case ADD_HERE -> minecraft.gui.setScreen(new MarkerEditScreen(this, menu.dimension(), menu.wx(), menu.wz(), null));
			case MEASURE -> {
				mode = Mode.RULER;
				ruler.measureFrom(menu.wx() + 0.5, menu.wz() + 0.5);
			}
			case COPY -> copyCoordinates(menu.wx(), menu.wz());
			case EXPORT_VIEW -> startExport(true);
			default -> {
				if (m == null) return;
				switch (action) {
					case GO_TO -> goToMarker(m, menu.dimension());
					case EDIT -> minecraft.gui.setScreen(new MarkerEditScreen(this, menu.dimension(), m.x(), m.z(), m));
					case TODO -> {
						if (m.isTodo()) toggleTask(storage, menu.dimension(), m);
						else storage.history().edit(storage, menu.dimension(), m, m.withTask(Marker.Task.OPEN));
					}
					case SHARE -> {
						String text = MarkerShare.shareText(displayName(m), m.x(), m.z());
						minecraft.keyboardHandler.setClipboard(text);
						notice(Component.translatable("gui.parchment_atlas.shared", text), false, 6000);
					}
					case TELEPORT -> {
						if (!Teleport.allowed(menu.dimension())) {
							notice(Component.translatable(Teleport.ownDimension(menu.dimension())
								? "gui.parchment_atlas.teleport.needs_cheats" : "gui.parchment_atlas.teleport.other_dimension"), false, 5000);
							return;
						}
						onClose();
						Teleport.to(m.x(), m.z(), menu.dimension());
					}
					case DELETE -> {
						storage.history().delete(storage, menu.dimension(), m);
						AtlasSounds.erase();
						notice(Component.translatable("gui.parchment_atlas.undo.notice", displayName(m)), true, UNDO_NOTICE_MILLIS);
					}
					default -> {
					}
				}
			}
		}
	}

	/** Centers the map on a marker, switching to its dimension's map first if needed. */
	void goToMarker(Marker marker, Identifier dimension) {
		if (!dimension.equals(viewedDimension())) switchTo(dimension);
		centerOn(marker.x() + 0.5, marker.z() + 0.5);
	}

	/**
	 * Moves the map so a world point sits in the middle of the part you can see: with the list open, that's the
	 * map to the right of the list, not the middle of the whole page.
	 */
	void centerOn(double worldX, double worldZ) {
		double visibleMiddle = (visibleMapLeft() + MAP_X + mapW) / 2.0;
		centerX = worldX - (visibleMiddle - (MAP_X + mapW / 2.0)) / pixelsPerBlock();
		centerZ = worldZ;
	}

	/** The left edge of the map not covered by the list, in book pixels. */
	private int visibleMapLeft() {
		return list.isOpen() ? list.x() + list.w() + 1 : MAP_X;
	}

	// ---- zoom buttons, shortcut overlay -----------------------------------------------------------------------------

	private static final int ZOOM_BUTTON = 13;

	private int zoomButtonX(int which) {
		return MAP_X + mapW - 8 - ZOOM_BUTTON - (which < 0 ? ZOOM_BUTTON + 2 : 0);
	}

	private int zoomButtonY() {
		return MAP_Y + mapH - 8 - ZOOM_BUTTON;
	}

	/** +1 over the zoom-in button, -1 over zoom-out, else 0. */
	private int zoomButtonAt(double bx, double by) {
		if (by < zoomButtonY() || by >= zoomButtonY() + ZOOM_BUTTON) return 0;
		for (int which : new int[]{-1, 1}) {
			int x = zoomButtonX(which);
			if (bx >= x && bx < x + ZOOM_BUTTON) return which;
		}
		return 0;
	}

	/** Zoom out and in buttons in the map's bottom-right corner, for players without a scroll wheel. */
	private void drawZoomButtons(GuiGraphicsExtractor g, int hovered) {
		int y = zoomButtonY();
		for (int which : new int[]{-1, 1}) {
			int x = zoomButtonX(which);
			boolean atLimit = which > 0 ? zoom >= ZOOM_LEVELS.length - 1 : zoom <= minZoom();
			g.fill(x - 1, y - 1, x + ZOOM_BUTTON + 1, y + ZOOM_BUTTON + 1, Theme.inkSoft());
			g.fill(x, y, x + ZOOM_BUTTON, y + ZOOM_BUTTON, which == hovered && !atLimit ? Theme.hover() : Theme.labelBacking());
			int c = atLimit ? (Theme.inkSoft() & 0xFFFFFF) | 0x60000000 : Theme.ink();
			int mid = ZOOM_BUTTON / 2;
			g.fill(x + 3, y + mid, x + ZOOM_BUTTON - 3, y + mid + 1, c);
			if (which > 0) g.fill(x + mid, y + 3, x + mid + 1, y + ZOOM_BUTTON - 3, c);
		}
	}

	/** The zoom level's left edge, in book pixels: it sits just left of the zoom-out button. */
	private int zoomLabelLeft() {
		return zoomButtonX(-1) - 3 - font.width(MapText.zoomLabel(pixelsPerBlock())) - 4;
	}

	private void drawZoomLabel(GuiGraphicsExtractor g) {
		String text = MapText.zoomLabel(pixelsPerBlock());
		int x = zoomLabelLeft(), y = zoomButtonY();
		g.fill(x, y, zoomButtonX(-1) - 3, y + ZOOM_BUTTON, Theme.labelBacking());
		g.text(font, Component.literal(text), x + 2, y + 3, Theme.ink(), false);
	}

	/** Zooms one step, keeping the middle of the map in place. */
	private void zoomStep(int direction) {
		setZoom(zoom + direction);
	}

	private static final long SETUP_NOTICE_MILLIS = 12000;

	private void openSetup() {
		setup = new SetupGuide(font, this::closeSetup);
		helpOpen = false;
		list.setOpen(false);
		if (searchBox != null) searchBox.visible = false;
	}

	private void closeSetup() {
		setup = null;
		AtlasConfig.get().seenGuide = true;
		AtlasConfig.save();
	}

	/** Set by {@link #openAt}: where the next atlas init centers the map. */
	private static int @Nullable [] focusRequest;

	private static boolean openRequested;

	/** Opens the atlas at the end of this tick, centered on a spot in your dimension (for links in chat). */
	public static void openAt(int x, int z) {
		focusRequest = new int[]{x, z};
		openRequested = true;
	}

	/** Whether {@link #openAt} asked for the atlas to open; asking again clears it. */
	public static boolean takeOpenRequest() {
		boolean requested = openRequested;
		openRequested = false;
		return requested;
	}

	/** Opens the setup the next time the atlas opens (or now, if Settings was opened from it). */
	public static void requestSetup() {
		setupRequested = true;
	}

	/** The setup's choice steps sit on the left page, inside the map's frame. */
	private void drawSetup(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		if (setup == null) return;
		int dockX = toScreenX(MAP_X) + 4, dockY = toScreenY(MAP_Y) + 4;
		int dockMaxW = toScreenX(bookW / 2.0) - dockX - 4;
		setup.draw(g, width, height, dockX, dockY, dockMaxW, mouseX, mouseY);
	}

	/** The shown dimension's name, right of the dimension tabs (the tabs themselves are icons). */
	private void drawTabCaption(GuiGraphicsExtractor g) {
		Identifier viewed = viewedDimension();
		if (viewed == null || statusY > bookY) return; // tiny screens: the status line sits below the book
		Component name = dimensionName(viewed);
		int x = toScreenX(tabX(tabs().size()) + 4), y = toScreenY(bookH) + 3;
		int limit = helpLinkX1 > helpLinkX0 ? helpLinkX0 - 8 : toScreenX(bookW - MAP_X);
		if (x + font.width(name) <= limit) g.text(font, name, x, y, 0xFFC8C0B0, true);
	}

	/** "? Shortcuts" under the book's bottom-right corner; returns whether it's hovered. Hidden on tiny screens. */
	private boolean drawHelpLink(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		helpLinkX0 = helpLinkX1 = 0;
		if (statusY > bookY) return false; // the status line sits below the book here: no room
		Component link = Component.translatable("gui.parchment_atlas.help.link");
		int right = toScreenX(bookW - MAP_X), y = toScreenY(bookH) + 3;
		int x = right - font.width(link);
		boolean hovered = mouseX >= x && mouseX < right && mouseY >= y - 1 && mouseY < y + 10;
		g.text(font, link, x, y, hovered ? 0xFFFFFFFF : 0xFFC8C0B0, true);
		helpLinkX0 = x;
		helpLinkX1 = right;
		helpLinkY = y;
		return hovered;
	}

	/** Back to your own dimension's map, centered on you. */
	private void returnToPlayer() {
		Identifier own = playerDimension();
		if (own != null && !viewingOwnDimension()) switchTo(own);
		centerOnPlayer();
	}

	/**
	 * A fresh opening: back where you last looked at your own dimension's map in this world, at the zoom you left
	 * (zoom is kept anyway), with a notice that Space brings you back to yourself. Centered on you the first time.
	 */
	private void reopen() {
		double[] saved = savedCenter(playerDimension());
		if (saved == null) {
			centerOnPlayer();
			return;
		}
		centerX = saved[0];
		centerZ = saved[1];
		LocalPlayer player = minecraft.player;
		boolean onScreen = player != null && inMap(worldToBookX(player.getX()), worldToBookY(player.getZ()));
		if (!onScreen) notice(Component.translatable("gui.parchment_atlas.left_off"), this::returnToPlayer, 5000);
	}

	/** Where the map of {@code dimension} was left in this world ({@link AtlasSession#mapCenter}), or null. */
	private static double @Nullable [] savedCenter(@Nullable Identifier dimension) {
		AtlasSession session = ParchmentAtlas.session();
		return session == null || dimension == null ? null : session.mapCenter(dimension);
	}

	/** Notes where the map of {@code dimension} is left, for {@link #reopen} and switching back to its tab. */
	private void rememberCenter(@Nullable Identifier dimension) {
		AtlasSession session = ParchmentAtlas.session();
		if (session != null && dimension != null) session.rememberMapCenter(dimension, centerX, centerZ);
	}

	private void centerOnPlayer() {
		LocalPlayer player = minecraft.player;
		if (player == null) return;
		centerOn(player.getX(), player.getZ());
	}

	// ---- coordinate helpers -------------------------------------------------------------------------------------

	private static int tilePixels() {
		return ZOOM_LEVELS[zoom][0];
	}

	private static int tileChunks() {
		return ZOOM_LEVELS[zoom][1];
	}

	/** Book pixels per world block. */
	private static double pixelsPerBlock() {
		return tilePixels() / (16.0 * tileChunks());
	}

	private double toBookX(double screenX) {
		return (screenX - bookX) / bookScale;
	}

	private double toBookY(double screenY) {
		return (screenY - bookY) / bookScale;
	}

	private int toScreenX(double bookPx) {
		return Math.round((float) (bookX + bookPx * bookScale));
	}

	private int toScreenY(double bookPy) {
		return Math.round((float) (bookY + bookPy * bookScale));
	}

	/** Where the world sits on the page right now. */
	private MapView view() {
		return MapView.of(MAP_X, MAP_Y, mapW, mapH, centerX, centerZ, pixelsPerBlock(), bookX, bookY, bookScale,
			Minecraft.getInstance().getWindow().getGuiScale());
	}

	private double worldToBookX(double worldX) {
		return view().worldToBookX(worldX);
	}

	private double worldToBookY(double worldZ) {
		return view().worldToBookY(worldZ);
	}

	private double bookToWorldX(double bookPx) {
		return view().bookToWorldX(bookPx);
	}

	private double bookToWorldZ(double bookPy) {
		return view().bookToWorldZ(bookPy);
	}

	// ---- for the marker editor, which draws its card over this screen -------------------------------------------

	/** Where a block is on screen (the center of the block, as markers are drawn). */
	int[] screenPosOf(int worldX, int worldZ) {
		return new int[]{toScreenX(worldToBookX(worldX + 0.5)), toScreenY(worldToBookY(worldZ + 0.5))};
	}

	/** A notice above the book about a marker the editor just changed, clickable to undo it. */
	void markerNotice(String key, Marker marker) {
		notice(Component.translatable(key, displayName(marker)), true, UNDO_NOTICE_MILLIS);
	}

	/** Whether a screen position is on the visible part of the map. */
	boolean screenPosInMap(int screenX, int screenY) {
		return inMap(toBookX(screenX), toBookY(screenY));
	}

	/** Draws the atlas behind another screen, laid out again first if the window was resized meanwhile. */
	void extractBehind(GuiGraphicsExtractor g, int screenW, int screenH, float delta) {
		if (width != screenW || height != screenH) {
			width = screenW;
			height = screenH;
			rebuildWidgets();
		}
		// The mouse is "nowhere", so nothing on the atlas shows as hovered under the editor.
		extractBackground(g, -10000, -10000, delta);
		extractRenderState(g, -10000, -10000, delta);
	}

	private boolean inMap(double bx, double by) {
		return bx >= MAP_X && bx < MAP_X + mapW && by >= MAP_Y && by < MAP_Y + mapH && !list.contains(bx, by);
	}

	private static int bookmarkY(Bookmark b) {
		return BOOKMARK_Y + b.index * (BOOKMARK_H + BOOKMARK_GAP);
	}

	private int bookmarkX(Bookmark b) {
		return b.right ? bookW - 10 : -BOOKMARK_OUT;
	}

	/** Whether a bookmark applies here: the portal overlay only in the Overworld and the Nether. */
	private boolean available(Bookmark b) {
		return b != Bookmark.PORTALS || portalPartner() != null;
	}

	/** The dimension the portal overlay would show here, or null outside the Overworld and the Nether. */
	private @Nullable Identifier portalPartner() {
		Identifier viewed = viewedDimension();
		return viewed == null ? null : PortalOverlay.partner(viewed);
	}

	// ---- dimension tabs -----------------------------------------------------------------------------------------

	/** The dimension you're in, or null with no world. */
	private @Nullable Identifier playerDimension() {
		ClientLevel level = minecraft == null ? null : minecraft.level;
		return level == null ? null : ParchmentAtlas.dimensionId(level);
	}

	/** The dimension whose map is open. */
	@Nullable Identifier viewedDimension() {
		return viewing != null ? viewing : playerDimension();
	}

	private boolean viewingOwnDimension() {
		return viewing == null || viewing.equals(playerDimension());
	}

	/** One tab per dimension with a map or markers, plus the one you're in and the one shown. */
	private List<Identifier> tabs() {
		AtlasStorage storage = ParchmentAtlas.storage();
		List<Identifier> tabs = new ArrayList<>(storage == null ? List.of() : storage.mappedDimensions());
		Identifier own = playerDimension(), viewed = viewedDimension();
		if (own != null && !tabs.contains(own)) tabs.add(own);
		if (viewed != null && !tabs.contains(viewed)) tabs.add(viewed);
		// As many as fit along the bottom edge.
		int fit = Math.max(1, (bookW - 2 * MAP_X - 10) / (TAB_W + TAB_GAP));
		return tabs.size() > fit ? tabs.subList(0, fit) : tabs;
	}

	private static int tabX(int index) {
		return MAP_X + 10 + index * (TAB_W + TAB_GAP);
	}

	private int tabAt(double bx, double by) {
		if (by < bookH - 4 || by >= bookH + TAB_OUT) return -1;
		List<Identifier> tabs = tabs();
		for (int i = 0; i < tabs.size(); i++) if (bx >= tabX(i) && bx < tabX(i) + TAB_W) return i;
		return -1;
	}

	/** Shows another dimension's map, picking up where it was left (or near where you'd be). */
	private void switchTo(Identifier dimension) {
		Identifier from = viewedDimension();
		if (dimension.equals(from)) return;
		AtlasSounds.turnPage();
		rememberCenter(from);
		viewing = dimension.equals(playerDimension()) ? null : dimension;
		mode = Mode.NORMAL;
		ruler.clear();
		list.dimensionChanged();
		contextMenu = null;
		double[] saved = savedCenter(dimension);
		AtlasStorage storage = ParchmentAtlas.storage();
		int[] bounds = storage == null ? null : storage.getDimension(dimension).bounds();
		if (saved != null) {
			centerX = saved[0];
			centerZ = saved[1];
		} else if (viewing == null) {
			centerOnPlayer();
		} else if (from != null && dimension.equals(PortalOverlay.partner(from))) {
			// Overworld <-> Nether: the same place at the other scale, as a portal would take you.
			centerX *= PortalOverlay.factor(dimension);
			centerZ *= PortalOverlay.factor(dimension);
		} else if (bounds != null) {
			centerX = (bounds[0] + bounds[2] + 1) * 8.0;
			centerZ = (bounds[1] + bounds[3] + 1) * 8.0;
		} else {
			centerX = centerZ = 0;
		}
	}

	private void cycleTab(int direction) {
		List<Identifier> tabs = tabs();
		if (tabs.size() < 2) return;
		int i = Math.max(0, tabs.indexOf(viewedDimension()));
		switchTo(tabs.get(Math.floorMod(i + direction, tabs.size())));
	}

	static Component dimensionName(Identifier dimension) {
		String key = "gui.parchment_atlas.dimension_tab." + dimension.getNamespace() + "." + dimension.getPath().replace('/', '.');
		return Language.getInstance().has(key) ? Component.translatable(key) : Component.literal(readableName(dimension.getPath()));
	}

	/** Vanilla's own block texture for each vanilla dimension (so resource packs restyle it), a map for others. */
	private static Identifier tabIcon(Identifier dimension) {
		String texture = dimension.equals(Dimensions.OVERWORLD) ? "block/grass_block_side"
			: dimension.equals(Dimensions.NETHER) ? "block/netherrack"
			: dimension.equals(Dimensions.END) ? "block/end_stone"
			: "item/map";
		return Identifier.withDefaultNamespace("textures/" + texture + ".png");
	}

	private static int tabTint(Identifier dimension) {
		if (dimension.equals(Dimensions.OVERWORLD)) return 0x5D8A3A;
		if (dimension.equals(Dimensions.NETHER)) return 0x8E2B2B;
		if (dimension.equals(Dimensions.END)) return 0xC9C38A;
		return 0x6F7F86;
	}

	private void drawTabs(GuiGraphicsExtractor g, int hovered) {
		List<Identifier> tabs = tabs();
		Identifier viewed = viewedDimension();
		g.pose().pushMatrix();
		g.pose().translate(bookX, bookY);
		g.pose().scale(bookScale, bookScale);
		for (int i = 0; i < tabs.size(); i++) {
			Identifier dimension = tabs.get(i);
			boolean extended = dimension.equals(viewed);
			int x = tabX(i);
			// Tabs not in use are tucked further under the book, so the open one clearly hangs lower; hovering one
			// only nudges it down, like the bookmarks.
			int drop = extended ? 0 : i == hovered ? -3 + HOVER_NUDGE : -3;
			// The right-hand bookmark ribbon, turned a quarter clockwise so it hangs below the book.
			g.pose().pushMatrix();
			g.pose().translate(x + TAB_W, bookH - 10 + drop);
			g.pose().rotate((float) (Math.PI / 2));
			g.blit(RenderPipelines.GUI_TEXTURED, BOOKMARK_RIGHT, 0, 0, 0.0F, extended ? 0.0F : BOOKMARK_H,
				BOOKMARK_W, BOOKMARK_H, BOOKMARK_W, BOOKMARK_H * 2, ARGB.opaque(tabTint(dimension)));
			g.pose().popMatrix();
			g.pose().pushMatrix();
			g.pose().translate(x + 3, bookH - 5 + drop + (extended ? 1 : 0));
			g.pose().scale(0.75F, 0.75F);
			g.blit(RenderPipelines.GUI_TEXTURED, tabIcon(dimension), 0, 0, 0.0F, 0.0F, 16, 16, 16, 16);
			g.pose().popMatrix();
		}
		g.pose().popMatrix();
	}

	private List<FormattedCharSequence> tabTooltip(Identifier dimension) {
		List<FormattedCharSequence> lines = new ArrayList<>();
		lines.add(dimensionName(dimension).getVisualOrderText());
		if (dimension.equals(playerDimension())) {
			lines.add(Component.translatable("gui.parchment_atlas.dimension_tab.here").withColor(Theme.tooltipSoft()).getVisualOrderText());
		}
		lines.add(Component.translatable("gui.parchment_atlas.dimension_tab.keys").withColor(Theme.tooltipSoft()).getVisualOrderText());
		return lines;
	}

	private boolean portalOverlayShown() {
		return AtlasConfig.get().portalOverlay && portalPartner() != null;
	}

	private void togglePortalOverlay() {
		AtlasConfig.get().portalOverlay = !AtlasConfig.get().portalOverlay;
		AtlasConfig.save();
	}

	private @Nullable Bookmark bookmarkAt(double bx, double by) {
		for (Bookmark b : Bookmark.values()) {
			if (!available(b)) continue;
			int y = bookmarkY(b);
			if (by < y || by >= y + BOOKMARK_H) continue;
			if (b.right ? bx >= bookW - 4 && bx < bookW + BOOKMARK_OUT : bx >= -BOOKMARK_OUT && bx < 4) return b;
		}
		return null;
	}

	private float markerScale() {
		float base = zoom >= 5 ? 0.75F : zoom >= 3 ? 0.6F : 0.5F;
		return base * AtlasConfig.get().markerSize.factor;
	}

	// ---- rendering ------------------------------------------------------------------------------------------------

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		// A plain dim instead of the blurred menu background, so the world stays visible around the book.
		g.fill(0, 0, width, height, 0x90000000);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		ClientLevel level = minecraft.level;
		AtlasStorage storage = ParchmentAtlas.storage();
		Identifier dimension = viewedDimension();
		DimensionAtlas atlas = storage == null || dimension == null ? null : storage.getDimension(dimension);
		double bx = toBookX(mouseX), by = toBookY(mouseY);

		g.pose().pushMatrix();
		g.pose().translate(bookX, bookY);
		g.pose().scale(bookScale, bookScale);
		BookRenderer.drawBook(BookRenderer.of(g), 0, 0, bookW, bookH);
		g.pose().popMatrix();

		if (atlas == null || level == null || storage == null || dimension == null) {
			drawBookmarks(g, chromeAt(bx, by) instanceof Hit.OnBookmark(Bookmark b) ? b : null);
			// Ink on the page, so no drop shadow (centeredText would add one and smudge it).
			Component noWorld = Component.translatable("gui.parchment_atlas.no_world");
			g.text(font, noWorld, (width - font.width(noWorld)) / 2, height / 2, Theme.ink(), false);
			return;
		}
		List<Marker> markers = storage.getMarkers(dimension);
		if (list.isOpen()) list.refresh(markers, atlas, searchBox == null ? "" : searchBox.getValue().strip().toLowerCase(Locale.ROOT));
		// The ring on the map only makes sense for this dimension's markers.
		Marker rowUnder = list.isOpen() ? list.rowAt(bx, by) : null;
		highlighted = rowUnder != null && dimension.equals(list.rowDimension(bx, by)) ? rowUnder : list.selectedIn(dimension);
		// Laid out before asking what's under the cursor: grouping depends on the highlighted marker.
		markerLayout = markersHidden ? MarkerLayout.EMPTY : layoutMarkers(markers);
		Hit hover = hitAt(bx, by);
		BiomeFinder.Result hoveredBiome = hover instanceof Hit.ListBiome(BiomeFinder.Result biome) ? biome : null;

		// After "Measure from here" the ruler's far end follows the cursor until a click sets it.
		if (ruler.following() && inMap(bx, by)) ruler.end(bookToWorldX(bx), bookToWorldZ(by));

		MapView view = view();
		// Map contents, clipped to the page area. The scissor is set while the pose is still identity.
		g.enableScissor(toScreenX(MAP_X), toScreenY(MAP_Y), toScreenX(MAP_X + mapW), toScreenY(MAP_Y + mapH));
		g.pose().pushMatrix();
		g.pose().translate(bookX, bookY);
		g.pose().scale(bookScale, bookScale);
		try {
			// Plain paper, the map, then the page's binder shading on top, so the spine fold and page edges show
			// over a colored map just as they show through an ink-only one. Book Crease off leaves the map flat.
			boolean sky = BiomeColors.skyBackdrop(dimension, AtlasConfig.get().biomeColors, Theme.dark());
			g.fill(MAP_X, MAP_Y, MAP_X + mapW, MAP_Y + mapH, sky ? BiomeColors.END_SKY : BookRenderer.plainPaper());
			art.drawTiles(g, view, atlas, tileChunks(), tilePixels());
			if (portalOverlayShown()) MapArt.drawPortalOverlay(g, view, storage, dimension);
			if (AtlasConfig.get().bookCrease) BookRenderer.drawShade(g, 0, 0, bookW, bookH);
			BiomeFinder finder = list.biomeFinder();
			if (hoveredBiome != null && finder != null) MapArt.drawBiomeHighlight(g, view, finder, hoveredBiome.biome(), tileChunks());
			MapFurniture.drawCompass(g, font, view);
			if (AtlasConfig.get().edgeCoordinates) MapFurniture.drawEdgeTicks(g, font, view, list.isOpen() ? list.x() + list.w() : MAP_X);
			if (!markersHidden) MapArt.drawTrails(g, view, storage, dimension);
			if (!markersHidden && portalOverlayShown()) {
				drawPartnerMarkers(g, storage, dimension, hover instanceof Hit.OnPartnerMarker(Marker m) ? m : null);
			}
			if (!markersHidden) {
				drawMarkers(g, hover instanceof Hit.OnMarker(Marker m) ? m : null, hover instanceof Hit.OnGroup(MarkerLayout.Group group) ? group : null);
			}
			if (viewingOwnDimension()) drawPlayer(g);
			ruler.draw(g, font, view);
			if (keyboardAim && contextMenu == null) drawCrosshair(g, (int) Math.round(aimX()), (int) Math.round(aimY()));
		} catch (Exception e) {
			ParchmentAtlas.LOGGER.error("[Parchment Atlas] Error drawing the map", e);
		}
		g.pose().popMatrix();
		g.disableScissor();

		g.pose().pushMatrix();
		g.pose().translate(bookX, bookY);
		g.pose().scale(bookScale, bookScale);
		BookRenderer.drawFrame(BookRenderer.of(g), 0, 0, bookW, bookH);
		if (AtlasConfig.get().showScaleBar) MapFurniture.drawScaleBar(g, font, view, scaleBarX());
		boolean overlay = helpOpen || setup != null;
		drawZoomButtons(g, !overlay && hover instanceof Hit.Zoom(int direction) ? direction : 0);
		drawZoomLabel(g);
		drawNotice(g, storage, bx, by);
		if (list.isOpen()) {
			int[] typed = typedCoordinates();
			list.draw(g, hover instanceof Hit.ListRow row ? row.marker() : null, hoveredBiome,
				hover instanceof Hit.ListTab tab ? tab.tab() : null, markers, searchBox != null && searchBox.isFocused(),
				searchBox != null && !searchBox.getValue().isBlank(), typed != null ? typedHint(typed) : null);
		}
		if (contextMenu != null) contextMenu.draw(g, font, menuArea(), bx, by);
		g.pose().popMatrix();

		drawBookmarks(g, hover instanceof Hit.OnBookmark(Bookmark b) ? b : null);
		drawTabs(g, hover instanceof Hit.OnTab tab ? tab.index() : -1);
		drawCursorInfo(g, atlas, bx, by);
		boolean helpLinkHovered = drawHelpLink(g, mouseX, mouseY);
		drawTabCaption(g);
		if (helpOpen) HelpOverlay.draw(g, font, width, height);

		drawMatch(g);
		super.extractRenderState(g, mouseX, mouseY, delta);
		drawSetup(g, mouseX, mouseY);
		if (list.isOpen() && searchBox != null && searchBox.getValue().isEmpty() && !searchBox.isFocused()) {
			g.text(font, list.searchPlaceholder(), searchBox.getX(), searchBox.getY(), Theme.inkSoft() & 0x99FFFFFF, false);
		}

		Component matchTip = matchShown() && match != null ? match.tooltip(mouseX, mouseY, keyboardFocus) : null;
		List<FormattedCharSequence> tooltip;
		if (matchTip != null) {
			tooltip = font.split(matchTip, 200);
		} else if (inMatch(mouseX, mouseY)) {
			tooltip = null; // nothing under the question's panel gets a tooltip
		} else if (helpLinkHovered) {
			tooltip = List.of(Component.translatable("gui.parchment_atlas.help.link_tooltip").getVisualOrderText());
		} else if (overlay) {
			tooltip = null; // no tooltips over the shortcut list or the guide
		} else {
			tooltip = tooltip(hover, dimension);
		}
		if (tooltip != null) ParchmentTooltip.draw(g, font, tooltip, mouseX, mouseY, width, height);
	}

	/** The tooltip for what's under the cursor, or null when it has none. */
	private @Nullable List<FormattedCharSequence> tooltip(Hit hit, Identifier dimension) {
		boolean ruling = mode == Mode.RULER;
		return switch (hit) {
			case Hit.Zoom(int direction) -> List.of(Component.translatable(direction > 0 ? "gui.parchment_atlas.zoom_in" : "gui.parchment_atlas.zoom_out").getVisualOrderText());
			case Hit.OnBookmark(Bookmark b) -> bookmarkTooltip(b);
			case Hit.OnTab tab -> tabTooltip(tab.dimension());
			// Long names are cut short in the list; the tooltip has the full name and where it is.
			case Hit.ListRow(Marker row, Identifier rowDimension) -> rowTooltip(row, rowDimension);
			case Hit.ListBiome(BiomeFinder.Result biome) -> list.biomeTooltip(biome);
			case Hit.OnGroup(MarkerLayout.Group group) when !ruling -> groupTooltip(group);
			case Hit.OnMarker(Marker marker) when !ruling -> markerTooltip(marker);
			case Hit.OnPlayer player when !ruling && contextMenu == null -> playerTooltip();
			case Hit.OnPartnerMarker(Marker marker) -> partnerMarkerTooltip(marker, dimension);
			default -> null;
		};
	}

	private List<FormattedCharSequence> markerTooltip(Marker marker) {
		return markerTooltip(marker, viewedDimension());
	}

	/** A marker's tooltip; {@code dimension} is the one it's in (for "40 blocks below you"). */
	private List<FormattedCharSequence> markerTooltip(Marker marker, @Nullable Identifier dimension) {
		MarkerTexture icon = MarkerTextures.get(marker.icon());
		List<FormattedCharSequence> lines = new ArrayList<>();
		Component label = marker.labelComponent();
		if (label != null) lines.add(label.getVisualOrderText());
		if (marker.hasNote()) lines.addAll(font.split(Component.literal(marker.note()).withStyle(ChatFormatting.ITALIC), 180));
		lines.add(icon.displayName().copy().withColor(Theme.tooltipSoft()).getVisualOrderText());
		lines.add(Component.translatable("gui.parchment_atlas.marker.at", marker.x(), marker.z()).withColor(Theme.tooltipSoft()).getVisualOrderText());
		LocalPlayer player = minecraft.player;
		if (player != null && viewingOwnDimension()) {
			long away = Math.round(Math.hypot(marker.x() + 0.5 - player.getX(), marker.z() + 0.5 - player.getZ()));
			lines.add(Component.translatable("gui.parchment_atlas.marker.away", MapText.formatBlocks(away)).withColor(Theme.tooltipSoft()).getVisualOrderText());
		}
		Component height = MarkerHeight.relative(marker, dimension);
		if (height != null) lines.add(height.copy().withColor(Theme.tooltipSoft()).getVisualOrderText());
		if (marker.isTodo()) {
			lines.add(Component.translatable(marker.task() == Marker.Task.OPEN ? "gui.parchment_atlas.marker.task_open_hint" : "gui.parchment_atlas.marker.task_done_hint")
				.withColor(Theme.tooltipSoft()).getVisualOrderText());
		}
		return lines;
	}

	/** Biome and coordinates under the cursor, above the book's top-left corner (below the book on tiny screens). */
	private void drawCursorInfo(GuiGraphicsExtractor g, DimensionAtlas atlas, double bx, double by) {
		statusY = bookY >= 15 ? bookY - 12 : toScreenY(bookH + TAB_OUT) + 4;
		if (!AtlasConfig.get().showCursorInfo || !inMap(bx, by)) return;
		int left = bookX, right = toScreenX(bookW);
		int wx = Mth.floor(bookToWorldX(bx));
		int wz = Mth.floor(bookToWorldZ(by));
		TileKey key = atlas.get(wx >> 4, wz >> 4);
		Component where = Component.translatable("gui.parchment_atlas.coords", wx, wz).withColor(Theme.tooltipSoft());
		Component line = key == null
			? Component.translatable("gui.parchment_atlas.unexplored").append("  ").append(where)
			: biomeName(key.biome()).copy().append(drawnLike(key.biome())).append("  ").append(where);
		if (left + font.width(line) <= right) {
			// A slip of parchment like the tooltips: ink outline, paper, lighter top edge, darker bottom edge.
			int x0 = left - 4, y0 = statusY - 3, x1 = left + font.width(line) + 4, y1 = statusY + 11;
			g.fill(x0 + 1, y0 + 2, x1 + 1, y1 + 1, 0x40000000);
			g.fill(x0, y0, x1, y1, Theme.tooltipBorder());
			g.fill(x0 + 1, y0 + 1, x1 - 1, y1 - 1, Theme.tooltipPaper());
			g.fill(x0 + 1, y0 + 1, x1 - 1, y0 + 2, Theme.tooltipEdgeLight());
			g.fill(x0 + 1, y1 - 2, x1 - 1, y1 - 1, Theme.tooltipEdgeDark());
			g.text(font, line, left, statusY, Theme.ink(), false);
		}
	}

	/** What the notice strip shows now: what's happening, what you just did, or a hint for a mode or a new player. */
	private @Nullable Notice currentNotice(AtlasStorage storage) {
		long now = System.currentTimeMillis();
		if (MapExporter.isRunning()) return Notice.hint(Component.translatable("gui.parchment_atlas.export.running"));
		if (exportNotice != null && exportNotice.live(now)) return exportNotice;
		// What you're typing now wins over notices about earlier actions.
		int[] typed = typedCoordinates();
		if (typed != null && searchBox != null && searchBox.isFocused()) return Notice.hint(typedHint(typed));
		if (notice != null && notice.live(now)) return notice;
		Component hint = hintMessage(storage);
		return hint == null ? null : Notice.hint(hint);
	}

	/** What a mode wants from you, or the first hint for a new player. */
	private @Nullable Component hintMessage(AtlasStorage storage) {
		if (movingMarker && pressedMarker != null) return Component.translatable("gui.parchment_atlas.moving_hint", moveX, moveZ);
		if (mode == Mode.RULER) {
			if (ruler.following()) return Component.translatable("gui.parchment_atlas.ruler_follow_hint");
			return ruler.visible() ? ruler.reading() : Component.translatable("gui.parchment_atlas.ruler_hint");
		}
		if (portalOverlayShown()) {
			// While the overlay is on, say what the faint map is and how to hide it.
			return Component.translatable(Dimensions.OVERWORLD.equals(portalPartner())
				? "gui.parchment_atlas.portal_overlay.legend.overworld" : "gui.parchment_atlas.portal_overlay.legend.nether");
		}
		if (!AtlasConfig.get().seenMapMenu && !hasOwnMarkers(storage)) return Component.translatable("gui.parchment_atlas.first_hint");
		return null;
	}

	/** Whether you've placed any marker yet, in any dimension (death markers don't count): the hint is for new players. */
	private static boolean hasOwnMarkers(AtlasStorage storage) {
		for (Identifier dimension : storage.mappedDimensions()) {
			for (Marker m : storage.getMarkers(dimension)) if (!m.death()) return true;
		}
		return false;
	}

	/**
	 * The notice strip: parchment at the bottom middle of the visible map, between the scale bar and the zoom
	 * buttons, or just above them when it doesn't fit between. Long messages wrap. Drawn in book space.
	 */
	private void drawNotice(GuiGraphicsExtractor g, AtlasStorage storage, double bx, double by) {
		Notice shown = currentNotice(storage);
		noticeShown = shown;
		noticeBox = new int[4];
		if (shown == null || matchShown()) return; // the "Use that atlas?" panel stands where the strip goes
		Component message = shown.message();
		int left = visibleMapLeft() + 6, right = MAP_X + mapW - 6;
		List<FormattedCharSequence> lines = font.split(message, Math.max(40, right - left - 16));
		int textW = 0;
		for (FormattedCharSequence line : lines) textW = Math.max(textW, font.width(line));
		int w = textW + 12, h = lines.size() * 10 + 4;
		int x = (left + right - w) / 2;
		int y = MAP_Y + mapH - 8 - h;
		int gapLeft = AtlasConfig.get().showScaleBar ? MapFurniture.scaleBarRight(font, view(), scaleBarX()) + 4 : left;
		if (x < gapLeft || x + w > zoomLabelLeft() - 4) y = zoomButtonY() - 6 - h;
		boolean hovered = shown.clickable() && bx >= x && bx < x + w && by >= y && by < y + h;
		g.fill(x - 1, y - 1, x + w + 1, y + h + 1, Theme.panelBorder());
		g.fill(x, y, x + w, y + h, Theme.panel());
		if (hovered) g.fill(x, y, x + w, y + h, Theme.hover());
		int ty = y + 3;
		for (FormattedCharSequence line : lines) {
			g.text(font, line, x + 6, ty, Theme.ink(), false);
			ty += 10;
		}
		noticeBox = new int[]{x, y, w, h};
	}

	private boolean inNotice(double bx, double by) {
		return noticeBox[2] > 0 && bx >= noticeBox[0] && bx < noticeBox[0] + noticeBox[2] && by >= noticeBox[1] && by < noticeBox[1] + noticeBox[3];
	}

	private Component bookmarkTitle(Bookmark b) {
		return switch (b) {
			case PLAYER -> Component.translatable("gui.parchment_atlas.center_player");
			case VISIBILITY -> Component.translatable(markersHidden ? "gui.parchment_atlas.show_markers_key" : "gui.parchment_atlas.hide_markers_key");
			case PORTALS -> portalOverlayTitle();
			case LOCK -> Component.translatable(AtlasConfig.get().markersLocked ? "gui.parchment_atlas.unlock_markers_key" : "gui.parchment_atlas.lock_markers_key");
			case LIST -> Component.translatable("gui.parchment_atlas.marker_list_key");
			case RULER -> Component.translatable("gui.parchment_atlas.ruler_key");
			case EXPORT -> Component.translatable("gui.parchment_atlas.export_key");
			case SETTINGS -> Component.translatable("gui.parchment_atlas.settings");
		};
	}

	/** The bookmark's name, and for the padlock a line or two on what locking does. */
	private List<FormattedCharSequence> bookmarkTooltip(Bookmark b) {
		List<FormattedCharSequence> lines = new ArrayList<>();
		lines.add(bookmarkTitle(b).getVisualOrderText());
		if (b == Bookmark.LOCK) {
			Component about = Component.translatable(AtlasConfig.get().markersLocked
				? "gui.parchment_atlas.unlock_markers.tooltip" : "gui.parchment_atlas.lock_markers.tooltip").withColor(Theme.tooltipSoft());
			lines.addAll(font.split(about, 150));
		}
		return lines;
	}

	private void toggleMarkerLock() {
		AtlasConfig.get().markersLocked = !AtlasConfig.get().markersLocked;
		AtlasConfig.save();
	}

	/** "Show the Nether at 8x scale (P)" / "Hide the Nether overlay (P)", for the portal bookmark. */
	private Component portalOverlayTitle() {
		Identifier partner = portalPartner();
		if (partner == null) return Component.empty();
		Component name = Component.translatable(Dimensions.OVERWORLD.equals(partner)
			? "gui.parchment_atlas.dimension.overworld" : "gui.parchment_atlas.dimension.nether");
		Component scale = Component.translatable(Dimensions.OVERWORLD.equals(partner)
			? "gui.parchment_atlas.portal_overlay.scale_down" : "gui.parchment_atlas.portal_overlay.scale_up");
		return AtlasConfig.get().portalOverlay
			? Component.translatable("gui.parchment_atlas.portal_overlay.hide", name)
			: Component.translatable("gui.parchment_atlas.portal_overlay.show", name, scale);
	}

	/** " (drawn like Flower Forest)" for biomes shown with a vanilla biome's tiles, else nothing. */
	private static Component drawnLike(Identifier biome) {
		Identifier lookalike = BiomeTileProviders.lookalikeFor(biome);
		if (lookalike == null) return Component.literal("");
		return Component.literal(" ").append(Component.translatable("gui.parchment_atlas.drawn_like", biomeName(lookalike)).withColor(Theme.tooltipSoft()));
	}

	static Component biomeName(Identifier biome) {
		if (biome.equals(ChunkScanner.END_VOID) || biome.equals(ChunkScanner.EMPTY)) {
			return Component.translatable("biome.minecraft.the_void");
		}
		String key = "biome." + biome.getNamespace() + "." + biome.getPath();
		// Mods that only run on the server send biomes the client has no name for; make one from the id.
		return Language.getInstance().has(key) ? Component.translatable(key) : Component.literal(readableName(biome.getPath()));
	}

	/** "cave/underground_jungle" -> "Underground Jungle". */
	static String readableName(String path) {
		String last = path.substring(path.lastIndexOf('/') + 1);
		StringBuilder out = new StringBuilder();
		for (String word : last.split("[_\\-.]+")) {
			if (word.isEmpty()) continue;
			if (!out.isEmpty()) out.append(' ');
			out.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
		}
		return out.isEmpty() ? path : out.toString();
	}

	private boolean isActive(Bookmark b) {
		return switch (b) {
			case VISIBILITY -> markersHidden;
			case PORTALS -> portalOverlayShown();
			case LOCK -> AtlasConfig.get().markersLocked;
			case LIST -> list.isOpen();
			case RULER -> mode == Mode.RULER;
			default -> false;
		};
	}

	/** How far a hovered bookmark slides out (a switched-on one is pulled out fully). */
	private static final int HOVER_NUDGE = 2;

	/** Bookmark tabs on both edges, drawn over the book's cover like Antique Atlas does. */
	private void drawBookmarks(GuiGraphicsExtractor g, @Nullable Bookmark hovered) {
		g.pose().pushMatrix();
		g.pose().translate(bookX, bookY);
		g.pose().scale(bookScale, bookScale);
		for (Bookmark b : Bookmark.values()) {
			if (!available(b)) continue;
			// Pulled all the way out while it's switched on; hovering only nudges it, so "on" never looks like "hovered".
			boolean extended = isActive(b);
			int nudge = b == hovered && !extended ? HOVER_NUDGE : 0;
			int x = bookmarkX(b) + (b.right ? nudge : -nudge), y = bookmarkY(b);
			g.blit(RenderPipelines.GUI_TEXTURED, b.right ? BOOKMARK_RIGHT : BOOKMARK_LEFT, x, y, 0.0F, extended ? 0.0F : BOOKMARK_H,
				BOOKMARK_W, BOOKMARK_H, BOOKMARK_W, BOOKMARK_H * 2, ARGB.opaque(b.tint));
			Identifier icon = b == Bookmark.VISIBILITY && markersHidden ? ParchmentAtlas.id("textures/gui/icons/show_markers.png")
				: b == Bookmark.LOCK && AtlasConfig.get().markersLocked ? ParchmentAtlas.id("textures/gui/icons/lock_markers.png") : b.icon;
			int iconX = x + 10 - b.iconW / 2 + (b.right ? (extended ? 1 : 0) : (extended ? 3 : 4));
			int iconY = y + 9 - b.iconH / 2;
			if (b != Bookmark.PLAYER) icon = Theme.texture(icon, Theme.Kind.INK);
			g.blit(RenderPipelines.GUI_TEXTURED, icon, iconX, iconY, 0.0F, 0.0F, b.iconW, b.iconH, b.iconW, b.iconH);
		}
		g.pose().popMatrix();
	}


	/**
	 * The other dimension's markers, faded, where they'd be on this side (portals a little brighter, since they're
	 * what the overlay is for), the hovered one brighter still.
	 */
	private void drawPartnerMarkers(GuiGraphicsExtractor g, AtlasStorage storage, Identifier dimension, @Nullable Marker hovered) {
		Identifier partner = PortalOverlay.partner(dimension);
		if (partner == null) return;
		double factor = PortalOverlay.factor(dimension);
		float scale = markerScale() * 0.85F;
		for (Marker marker : storage.getMarkers(partner)) {
			double mx = worldToBookX((marker.x() + 0.5) * factor);
			double my = worldToBookY((marker.z() + 0.5) * factor);
			if (!nearMap(mx, my)) continue;
			float brightness = marker == hovered ? 0.85F : isPortal(marker) ? 0.65F : 0.5F;
			MarkerTextures.get(marker.icon()).draw(g, (float) mx, (float) my, scale, marker.colored(), brightness);
		}
	}

	/** The other dimension's marker nearest a spot on the map, within reach of its (smaller) icon, or null. */
	private @Nullable Marker partnerMarkerAt(AtlasStorage storage, Identifier dimension, double bx, double by) {
		Identifier partner = PortalOverlay.partner(dimension);
		if (partner == null) return null;
		double factor = PortalOverlay.factor(dimension);
		double bestDistance = 12 * markerScale() * 0.85F;
		Marker best = null;
		for (Marker m : storage.getMarkers(partner)) {
			double d = Math.hypot(worldToBookX((m.x() + 0.5) * factor) - bx, worldToBookY((m.z() + 0.5) * factor) - by);
			if (d < bestDistance) {
				best = m;
				bestDistance = d;
			}
		}
		return best;
	}

	private static boolean isPortal(Marker marker) {
		return marker.icon().getPath().equals("structure/nether_portal");
	}

	/** A list row's marker: its full name and place, which dimension if not this one, and what clicking does. */
	private List<FormattedCharSequence> rowTooltip(Marker marker, @Nullable Identifier dimension) {
		List<FormattedCharSequence> lines = new ArrayList<>(markerTooltip(marker, dimension != null ? dimension : viewedDimension()));
		if (dimension != null && !dimension.equals(viewedDimension())) {
			lines.add(1, Component.translatable("gui.parchment_atlas.list.in_dimension", dimensionName(dimension)).withColor(Theme.tooltipSoft()).getVisualOrderText());
		}
		lines.add(Component.translatable("gui.parchment_atlas.list.row_hint").withColor(Theme.tooltipSoft()).getVisualOrderText());
		return lines;
	}

	/** A marker from the other dimension: its name, where it is there, and where that is here. */
	private List<FormattedCharSequence> partnerMarkerTooltip(Marker marker, Identifier dimension) {
		Identifier partner = PortalOverlay.partner(dimension);
		double factor = PortalOverlay.factor(dimension);
		MarkerTexture icon = MarkerTextures.get(marker.icon());
		List<FormattedCharSequence> lines = new ArrayList<>();
		Component label = marker.labelComponent();
		if (label != null) lines.add(label.getVisualOrderText());
		lines.add(icon.displayName().copy().withColor(Theme.tooltipSoft()).getVisualOrderText());
		Component where = Component.translatable(Dimensions.OVERWORLD.equals(partner)
			? "gui.parchment_atlas.dimension.overworld" : "gui.parchment_atlas.dimension.nether");
		lines.add(Component.translatable("gui.parchment_atlas.portal_overlay.marker_there", where, marker.x(), marker.z())
			.withColor(Theme.tooltipSoft()).getVisualOrderText());
		lines.add(Component.translatable("gui.parchment_atlas.portal_overlay.marker_here",
			Mth.floor(marker.x() * factor), Mth.floor(marker.z() * factor)).withColor(Theme.tooltipSoft()).getVisualOrderText());
		return lines;
	}

	/** Where this frame's markers go. Clicks between frames read the last one, which is what was on screen. */
	private MarkerLayout markerLayout = MarkerLayout.EMPTY;

	/** Names show under markers always, or once zoomed in past the default, per the Marker Labels setting. */
	private boolean labelsShown() {
		int setting = AtlasConfig.get().markerLabels;
		return setting == 2 || setting == 1 && zoom > DEFAULT_ZOOM;
	}

	private MarkerLayout.@Nullable Group groupAt(double bx, double by) {
		return markerLayout.groupAt(bx, by, this::countBadgeBox);
	}

	/** Whether an icon at this spot on the page could show on the map: icons reach a little past their spot. */
	private boolean nearMap(double bx, double by) {
		return bx >= MAP_X - 40 && bx <= MAP_X + mapW + 40 && by >= MAP_Y - 40 && by <= MAP_Y + mapH + 40;
	}

	private boolean isMoving(Marker marker) {
		return movingMarker && pressedMarker != null && marker.id().equals(pressedMarker.id());
	}

	/** Lays out the markers in view. The one being dragged follows the cursor. */
	private MarkerLayout layoutMarkers(List<Marker> markers) {
		float scale = markerScale();
		List<MarkerLayout.Placed> placed = new ArrayList<>();
		for (Marker marker : markers) {
			boolean moving = isMoving(marker);
			double mx = worldToBookX((moving ? moveX : marker.x()) + 0.5);
			double my = worldToBookY((moving ? moveZ : marker.z()) + 0.5);
			if (nearMap(mx, my)) placed.add(new MarkerLayout.Placed(marker, mx, my));
		}
		// Overlapping markers become one icon with a count, except at the closest zoom (where they can't be spread
		// out any further) and for the marker being dragged or highlighted from the list.
		boolean grouping = zoom < ZOOM_LEVELS.length - 1;
		// Icons reach about 9 texture pixels from their middle, plus their 2-pixel paper halo. A group keeps half an
		// icon clear round it, so a marker left out of it never looks like it was meant to be in it.
		return MarkerLayout.of(placed, m -> !grouping || m == highlighted || isMoving(m), 11 * scale, 8 * scale, this::countBadgeBox);
	}

	/** Draws the laid-out markers, the one under the cursor and the group under it a little softer. */
	private void drawMarkers(GuiGraphicsExtractor g, @Nullable Marker hovered, MarkerLayout.@Nullable Group hoveredGroup) {
		float scale = markerScale();
		List<MarkerLayout.Placed> singles = markerLayout.singles();
		// Paper halos first, all of them, so one icon's halo never covers its neighbour.
		int halo = Theme.halo() & 0xFFFFFF | 0xD0 << 24;
		for (MarkerLayout.Placed p : singles) {
			MarkerTextures.get(p.marker().icon()).drawHalo(g, (float) p.x(), (float) p.y(), scale, p.marker().colored(), halo);
		}
		for (MarkerLayout.Placed p : singles) {
			Marker marker = p.marker();
			double mx = p.x(), my = p.y();
			float brightness = marker == hovered ? 0.85F : 1.0F;
			if (marker.task() == Marker.Task.DONE) brightness *= 0.6F;
			MarkerTextures.get(marker.icon()).draw(g, (float) mx, (float) my, scale, marker.colored(), brightness);
			if (marker.isTodo()) drawTaskBadge(g, mx + 5 * scale, my - 13 * scale, marker.task());
			if (marker == highlighted) drawRing(g, mx, my, 14 * scale + 3);
		}
		// A group is just its count, so no one member's icon looks like a marker left beside it.
		for (MarkerLayout.Group group : markerLayout.groups()) drawCountBadge(g, group.x(), group.y(), group.members().size(), group == hoveredGroup);
		// Names last, so no icon covers them.
		if (labelsShown()) {
			for (MarkerLayout.Placed p : singles) {
				if (p.marker().label().isBlank()) continue;
				drawMarkerLabel(g, p.marker(), p.x(), p.y() + 10 * scale + 1);
			}
		}
	}

	/**
	 * A marker's name centered under it, shortened to keep the map readable. Lettered onto the map in spaced small
	 * capitals with a paper halo; names with letters that lettering doesn't cover go on a parchment backing in the
	 * game's font.
	 */
	private void drawMarkerLabel(GuiGraphicsExtractor g, Marker marker, double cx, double top) {
		String name = marker.label();
		int max = 90;
		int ink = marker.task() == Marker.Task.DONE ? Theme.inkSoft() : Theme.ink();
		String lettered = MapLettering.fit(name, max);
		int[] at = anchor(g, cx - MapLettering.width(lettered) / 2.0, top);
		boolean done = MapLabels.drawAt(g, lettered, at[0], at[1], ink);
		g.pose().popMatrix();
		if (done) return;
		if (font.width(Component.literal(name)) > max) {
			while (name.length() > 1 && font.width(Component.literal(name + "…")) > max) name = name.substring(0, name.length() - 1);
			name += "…";
		}
		Component text = Component.literal(name);
		int w = font.width(text);
		at = anchor(g, cx - w / 2.0, top);
		int x = at[0], y = at[1];
		g.fill(x - 2, y - 1, x + w + 2, y + 9, Theme.labelBacking());
		g.text(font, text, x, y, ink, false);
		g.pose().popMatrix();
	}

	private static Component countBadgeText(int count) {
		return Component.literal(count > 99 ? "99+" : Integer.toString(count));
	}

	/** Where a group's count badge reaches from the group's point, halo included: {left, top, right, bottom}. */
	private double[] countBadgeBox(int count) {
		int w = font.width(countBadgeText(count)) + 6;
		return new double[]{-w / 2.0 - 1.5, -6.5, w / 2.0 + 1.5, 6.5};
	}

	/** How many markers a group holds, in ink on a halo, centered on the group; softer under the mouse. */
	private void drawCountBadge(GuiGraphicsExtractor g, double cx, double cy, int count, boolean hovered) {
		Component text = countBadgeText(count);
		int w = font.width(text) + 6;
		int[] at = anchor(g, cx - w / 2.0, cy - 5);
		int x = at[0], y = at[1];
		g.fill(x - 1, y - 1, x + w + 1, y + 11, Theme.halo());
		g.fill(x, y, x + w, y + 10, hovered ? Theme.inkSoft() : Theme.ink());
		g.text(font, text, x + 3, y + 1, BookRenderer.plainPaper(), false);
		g.pose().popMatrix();
	}

	/**
	 * For something placed on the map at an exact point but drawn in whole pixels: moves the pose by the point's
	 * fraction of a pixel and returns the whole-pixel spot to draw at, {x, y}, so it lands exactly on the point and
	 * moves with the map instead of in steps of its own. The caller pops the pose when done.
	 */
	private static int[] anchor(GuiGraphicsExtractor g, double x, double y) {
		int ix = Mth.floor(x), iy = Mth.floor(y);
		g.pose().pushMatrix();
		g.pose().translate((float) (x - ix), (float) (y - iy));
		return new int[]{ix, iy};
	}

	private List<FormattedCharSequence> groupTooltip(MarkerLayout.Group group) {
		List<FormattedCharSequence> lines = new ArrayList<>();
		lines.add(Component.translatable("gui.parchment_atlas.group.title", group.members().size()).getVisualOrderText());
		int shown = Math.min(8, group.members().size());
		for (int i = 0; i < shown; i++) lines.add(Component.literal("• " + displayName(group.members().get(i))).withColor(Theme.tooltipSoft()).getVisualOrderText());
		if (group.members().size() > shown) {
			lines.add(Component.translatable("gui.parchment_atlas.group.more", group.members().size() - shown).withColor(Theme.tooltipSoft()).getVisualOrderText());
		}
		lines.add(Component.translatable("gui.parchment_atlas.group.click").withColor(Theme.tooltipSoft()).getVisualOrderText());
		return lines;
	}

	/** Zooms in two steps on a group, so its markers spread apart. */
	private void openGroup(MarkerLayout.Group group) {
		centerX = bookToWorldX(group.x());
		centerZ = bookToWorldZ(group.y());
		setZoom(zoom + 2);
	}

	/** A square outline around a point, used to show which marker a list row refers to. */
	private static void drawRing(GuiGraphicsExtractor g, double x, double y, double radius) {
		int[] at = anchor(g, x - radius, y - radius);
		int side = (int) Math.round(2 * radius);
		int x0 = at[0], x1 = x0 + side, y0 = at[1], y1 = y0 + side;
		// A 1px accent square between two halo squares, so it shows on any map color.
		for (int i = -1; i <= 1; i++) {
			int c = i == 0 ? Theme.accent() : Theme.halo();
			int a0 = x0 - i, a1 = x1 + i, b0 = y0 - i, b1 = y1 + i;
			g.fill(a0, b0, a1, b0 + 1, c);
			g.fill(a0, b1 - 1, a1, b1, c);
			g.fill(a0, b0, a0 + 1, b1, c);
			g.fill(a1 - 1, b0, a1, b1, c);
		}
		g.pose().popMatrix();
	}

	/** The middle of the visible map, in book pixels: where the keyboard crosshair is. */
	private double aimX() {
		return (visibleMapLeft() + MAP_X + mapW) / 2.0;
	}

	private double aimY() {
		return MAP_Y + mapH / 2.0;
	}

	/** Enter with the keyboard crosshair: the menu for the marker under it, or for the spot. */
	private void openAimMenu() {
		AtlasStorage storage = ParchmentAtlas.storage();
		Identifier dimension = viewedDimension();
		if (storage == null || dimension == null) return;
		double bx = aimX(), by = aimY();
		Marker on = markersHidden ? null : markerAt(storage.getMarkers(dimension), bx, by);
		(on != null ? openRowMenu(on, dimension, bx, by) : openSpotMenu(dimension, bx, by)).selectFirst();
	}

	/** A small crosshair with a halo, so it shows on any map color. */
	private static void drawCrosshair(GuiGraphicsExtractor g, int x, int y) {
		g.fill(x - 6, y - 1, x + 7, y + 2, Theme.halo());
		g.fill(x - 1, y - 6, x + 2, y + 7, Theme.halo());
		g.fill(x - 5, y, x + 6, y + 1, Theme.ink());
		g.fill(x, y - 5, x + 1, y + 6, Theme.ink());
	}

	/** Whether the player is past the map's edge (the arrow then waits at the edge, faded). */
	private boolean playerOffMap() {
		LocalPlayer player = minecraft.player;
		if (player == null) return false;
		double x = worldToBookX(player.getX()), y = worldToBookY(player.getZ());
		return x < MAP_X || x >= MAP_X + mapW || y < MAP_Y || y >= MAP_Y + mapH;
	}

	/** Whether a book-space point is on the player arrow (as drawn, so also at the edge when you're off the map). */
	private boolean onPlayer(double bx, double by) {
		LocalPlayer player = minecraft.player;
		if (player == null || !viewingOwnDimension()) return false;
		double px = Mth.clamp(worldToBookX(player.getX()), MAP_X + 3, MAP_X + mapW - 3);
		double py = Mth.clamp(worldToBookY(player.getZ()), MAP_Y + 3, MAP_Y + mapH - 3);
		return Math.abs(bx - px) <= 6 && Math.abs(by - py) <= 6;
	}

	/** "You" / "120, -45, facing north" (and how to get back when you're off the map). */
	private List<FormattedCharSequence> playerTooltip() {
		List<FormattedCharSequence> lines = new ArrayList<>();
		LocalPlayer player = minecraft.player;
		if (player == null) return lines;
		lines.add(Component.translatable("gui.parchment_atlas.player.title").getVisualOrderText());
		Component facing = Component.translatable("gui.parchment_atlas.player.facing." + MapText.facing(player.getYRot()));
		lines.add(Component.translatable("gui.parchment_atlas.player.at", Mth.floor(player.getX()), Mth.floor(player.getZ()), facing)
			.withColor(Theme.tooltipSoft()).getVisualOrderText());
		if (playerOffMap()) {
			lines.add(Component.translatable("gui.parchment_atlas.player.off_map").withColor(Theme.tooltipSoft()).getVisualOrderText());
		}
		return lines;
	}

	private void drawPlayer(GuiGraphicsExtractor g) {
		LocalPlayer player = minecraft.player;
		if (player == null) return;
		float px = (float) Mth.clamp(worldToBookX(player.getX()), MAP_X + 3, MAP_X + mapW - 3);
		float py = (float) Mth.clamp(worldToBookY(player.getZ()), MAP_Y + 3, MAP_Y + mapH - 3);
		boolean offMap = playerOffMap();
		// Snap the arrow to 16 directions, like a compass rose.
		float yaw = Math.round(player.getYRot() / 22.5F) * 22.5F;
		PlayerArrow.draw(g, px, py, yaw, 1.0F, offMap ? 0x80 : 0xFF);
	}

	// ---- scale bar --------------------------------------------------------------------------------------------------

	private int scaleBarX() {
		return list.isOpen() ? list.x() + list.w() + 8 : MAP_X + 10;
	}

	// ---- marker list ----------------------------------------------------------------------------------------------


	/** The map page's size in book pixels. */
	int mapWidth() {
		return mapW;
	}

	int mapHeight() {
		return mapH;
	}

	/** Distances in the list are from you, or from the middle of the map when it shows another dimension. */
	double[] distanceOrigin() {
		LocalPlayer player = minecraft.player;
		return player != null && viewingOwnDimension() ? new double[]{player.getX(), player.getZ()} : new double[]{centerX, centerZ};
	}

	static String displayName(Marker m) {
		Component label = m.labelComponent();
		return label != null ? label.getString() : MarkerTextures.get(m.icon()).displayName().getString();
	}

	/** Opens the list (if closed) with the cursor in its search box. */
	private void focusSearch() {
		if (!list.isOpen()) clickBookmark(Bookmark.LIST);
		if (searchBox == null) return;
		setFocused(searchBox);
		searchBox.setFocused(true);
	}

	// ---- to-do markers ----------------------------------------------------------------------------------------------

	/** Open becomes done and done becomes open; markers that aren't to-dos are left alone. */
	private void toggleTask(AtlasStorage storage, Identifier dimension, Marker marker) {
		if (!marker.isTodo()) return;
		storage.history().edit(storage, dimension, marker, marker.withTask(marker.task() == Marker.Task.OPEN ? Marker.Task.DONE : Marker.Task.OPEN));
	}

	/** A small checkbox (empty while open, checked when done) with its top-left corner at x, y. */
	static void drawTaskBadge(GuiGraphicsExtractor g, double atX, double atY, Marker.Task task) {
		int[] at = anchor(g, atX, atY);
		int x = at[0], y = at[1];
		g.fill(x - 1, y - 1, x + 8, y + 8, Theme.halo());
		g.fill(x, y, x + 7, y + 7, Theme.ink());
		g.fill(x + 1, y + 1, x + 6, y + 6, BookRenderer.plainPaper());
		if (task == Marker.Task.DONE) {
			int check = 0xFF2E7D32;
			int[][] px = {{1, 3}, {2, 4}, {2, 3}, {3, 3}, {3, 2}, {4, 2}, {4, 1}, {5, 1}};
			for (int[] p : px) g.fill(x + p[0], y + p[1], x + p[0] + 1, y + p[1] + 1, check);
		}
		g.pose().popMatrix();
	}

	// ---- what's under the cursor --------------------------------------------------------------------------------

	/**
	 * Something on the atlas the cursor can be over. Hover, tooltips and clicks all ask {@link #hitAt}, so they
	 * always agree on what's there. Overlays (the setup, the shortcut list, a menu, the "Use that atlas?" question)
	 * sit above all of this and are handled before it.
	 */
	private sealed interface Hit {
		/** Off the book, or on a part of it that does nothing. */
		record Nothing() implements Hit {}
		record Zoom(int direction) implements Hit {}
		/** A notice that does something when clicked (undo, open the export folder...). */
		record NoticeStrip(Notice notice, Runnable onClick) implements Hit {}
		record OnBookmark(Bookmark bookmark) implements Hit {}
		record OnTab(int index, Identifier dimension) implements Hit {}
		/** Somewhere on the open marker list, which covers the map under it. */
		sealed interface OnList extends Hit {}
		record ListScrollbar() implements OnList {}
		record ListSearch() implements OnList {}
		record ListTab(MarkerListPanel.Tab tab) implements OnList {}
		record ListBiome(BiomeFinder.Result biome) implements OnList {}
		record ListRow(Marker marker, @Nullable Identifier dimension) implements OnList {}
		/** The list's header or an empty row. */
		record ListBlank() implements OnList {}
		record OnMarker(Marker marker) implements Hit {}
		record OnGroup(MarkerLayout.Group group) implements Hit {}
		record OnPlayer() implements Hit {}
		/** One of the other dimension's markers under the portal overlay. */
		record OnPartnerMarker(Marker marker) implements Hit {}
		/** The map itself, with nothing on it there. */
		record MapSpot() implements Hit {}
	}

	private static final Hit NOTHING = new Hit.Nothing();

	/** What's at a spot in book space: the book's controls first, then the page under them. */
	private Hit hitAt(double bx, double by) {
		Hit chrome = chromeAt(bx, by);
		return chrome != NOTHING ? chrome : pageAt(bx, by);
	}

	/** The controls around and over the page: the zoom buttons, a clickable notice, bookmarks and dimension tabs. */
	private Hit chromeAt(double bx, double by) {
		int zoomButton = zoomButtonAt(bx, by);
		if (zoomButton != 0) return new Hit.Zoom(zoomButton);
		Notice shown = noticeShown;
		Runnable onClick = shown == null ? null : shown.onClick();
		if (onClick != null && inNotice(bx, by)) return new Hit.NoticeStrip(shown, onClick);
		Bookmark bookmark = bookmarkAt(bx, by);
		if (bookmark != null) return new Hit.OnBookmark(bookmark);
		int tab = tabAt(bx, by);
		List<Identifier> tabs = tabs();
		if (tab >= 0 && tab < tabs.size()) return new Hit.OnTab(tab, tabs.get(tab));
		return NOTHING;
	}

	/** The page: the marker list when it's open, then what's on the map. */
	private Hit pageAt(double bx, double by) {
		AtlasStorage storage = ParchmentAtlas.storage();
		Identifier dimension = viewedDimension();
		if (storage == null || minecraft.level == null || dimension == null) return NOTHING;
		if (list.contains(bx, by)) {
			if (list.onScrollbar(bx, by)) return new Hit.ListScrollbar();
			// The search field's whole strip counts, not just the text line.
			if (list.inSearchStrip(by)) return new Hit.ListSearch();
			MarkerListPanel.Tab tab = list.tabAt(bx, by);
			if (tab != null) return new Hit.ListTab(tab);
			BiomeFinder.Result biome = list.biomeAt(bx, by);
			if (biome != null) return new Hit.ListBiome(biome);
			Marker row = list.rowAt(bx, by);
			if (row != null) return new Hit.ListRow(row, list.rowDimension(bx, by));
			return new Hit.ListBlank();
		}
		if (!inMap(bx, by)) return NOTHING;
		if (!markersHidden) {
			Marker marker = markerAt(storage.getMarkers(dimension), bx, by);
			if (marker != null) return new Hit.OnMarker(marker);
			MarkerLayout.Group group = groupAt(bx, by);
			if (group != null) return new Hit.OnGroup(group);
		}
		if (onPlayer(bx, by)) return new Hit.OnPlayer();
		if (!markersHidden && mode == Mode.NORMAL && portalOverlayShown()) {
			Marker partner = partnerMarkerAt(storage, dimension, bx, by);
			if (partner != null) return new Hit.OnPartnerMarker(partner);
		}
		return new Hit.MapSpot();
	}

	// ---- input ------------------------------------------------------------------------------------------------------

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double bx = toBookX(event.x()), by = toBookY(event.y());
		boolean left = event.button() == InputConstants.MOUSE_BUTTON_LEFT;

		// The search box handles its own clicks.
		if (list.isOpen() && searchBox != null && searchBox.isMouseOver(event.x(), event.y())) {
			return super.mouseClicked(event, doubleClick);
		}
		// The "Use that atlas?" panel: its buttons take the click; the rest of it covers the map.
		if (matchShown() && inMatch(event.x(), event.y())) {
			keyboardFocus = false;
			super.mouseClicked(event, doubleClick);
			return true;
		}
		setFocused(null);

		if (contextMenu != null) {
			// A click picks a menu item; anywhere else just closes the menu.
			ContextMenu menu = contextMenu;
			ContextMenu.Action action = left ? menu.actionAt(font, menuArea(), bx, by) : null;
			contextMenu = null;
			if (action != null) runMenuAction(menu.target(), action);
			return true;
		}

		if (setup != null) {
			if (left) setup.mouseClicked(event.x(), event.y());
			return true;
		}
		if (left && helpLinkX1 > helpLinkX0 && event.x() >= helpLinkX0 && event.x() < helpLinkX1 && event.y() >= helpLinkY - 1 && event.y() < helpLinkY + 10) {
			helpOpen = !helpOpen;
			return true;
		}
		if (helpOpen) {
			// Any click closes the shortcut list.
			helpOpen = false;
			return true;
		}
		// The book's controls only answer the left button; other clicks reach the page under them.
		Hit hit = left ? hitAt(bx, by) : pageAt(bx, by);
		switch (hit) {
			case Hit.Zoom(int direction) -> {
				zoomStep(direction);
				return true;
			}
			case Hit.NoticeStrip(Notice clicked, Runnable onClick) -> {
				// An export notice opens the folder; an add/edit/delete notice undoes it (once).
				if (clicked == notice) notice = null;
				onClick.run();
				return true;
			}
			case Hit.OnBookmark(Bookmark bookmark) -> {
				if (bookmark == Bookmark.EXPORT && event.hasShiftDown()) startExport(true);
				else clickBookmark(bookmark);
				return true;
			}
			case Hit.OnTab tab -> {
				switchTo(tab.dimension());
				return true;
			}
			case Hit.Nothing nothing -> {
				return super.mouseClicked(event, doubleClick);
			}
			case Hit.OnList onList -> {
				return clickList(onList, event, doubleClick, bx, by);
			}
			default -> {
			}
		}

		// The map.
		AtlasStorage storage = ParchmentAtlas.storage();
		Identifier dimension = viewedDimension();
		if (storage == null || dimension == null) return super.mouseClicked(event, doubleClick);
		Marker under = hit instanceof Hit.OnMarker(Marker m) ? m : null;
		if (event.button() == InputConstants.MOUSE_BUTTON_MIDDLE) {
			// Middle-click copies coordinates: a marker's if you're on one, else the spot under the cursor.
			if (under != null) copyCoordinates(under.x(), under.z());
			else copyCoordinates(Mth.floor(bookToWorldX(bx)), Mth.floor(bookToWorldZ(by)));
			return true;
		}
		if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
			if (under != null && mode == Mode.NORMAL) {
				openRowMenu(under, dimension, bx, by);
				return true;
			}
			if (mode == Mode.RULER) {
				// Right-click leaves the ruler, as Esc does.
				ruler.clear();
				mode = Mode.NORMAL;
				return true;
			}
			pressedMarker = null;
			movingMarker = false;
			// The empty map: add a marker here, measure from here, or copy the coordinates.
			openSpotMenu(dimension, bx, by);
			return true;
		}
		if (!left) return true;

		if (hit instanceof Hit.OnGroup(MarkerLayout.Group group) && mode == Mode.NORMAL) {
			openGroup(group);
			return true;
		}
		// A double-click on the same spot of the empty map adds a marker there.
		boolean samePlace = Math.hypot(event.x() - lastPressX, event.y() - lastPressY) <= 4;
		lastPressX = event.x();
		lastPressY = event.y();
		if (doubleClick && samePlace && under == null && mode == Mode.NORMAL) {
			dragging = false;
			minecraft.gui.setScreen(new MarkerEditScreen(this, dimension, Mth.floor(bookToWorldX(bx)), Mth.floor(bookToWorldZ(by)), null));
			return true;
		}
		switch (mode) {
			case RULER -> {
				if (ruler.following()) {
					// "Measure from here": this click sets the far end.
					ruler.finish(bookToWorldX(bx), bookToWorldZ(by));
					return true;
				}
				ruler.start(bookToWorldX(bx), bookToWorldZ(by));
			}
			case NORMAL -> {
				if (under != null && event.hasShiftDown() && under.isTodo()) {
					toggleTask(storage, dimension, under);
				} else if (under != null) {
					// Decided on release: a click opens the editor, a drag moves the marker (or the map, while markers are locked).
					pressedMarker = under;
					pressX = event.x();
					pressY = event.y();
					movingMarker = false;
				} else {
					dragging = true;
				}
			}
		}
		return true;
	}

	/** A click on the open marker list. Every click there is the list's, so none reaches the map under it. */
	private boolean clickList(Hit.OnList hit, MouseButtonEvent event, boolean doubleClick, double bx, double by) {
		if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
			if (hit instanceof Hit.ListRow(Marker row, Identifier dimension)) openRowMenu(row, dimension, bx, by);
			return true;
		}
		if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return true;
		switch (hit) {
			case Hit.ListScrollbar scrollbar -> list.startScrollDrag(by);
			case Hit.ListSearch search -> focusSearch();
			case Hit.ListTab(MarkerListPanel.Tab tab) -> list.setTab(tab);
			case Hit.ListBiome(BiomeFinder.Result biome) -> list.jumpTo(biome);
			case Hit.ListRow(Marker row, Identifier dimension) when dimension != null -> {
				AtlasStorage storage = ParchmentAtlas.storage();
				if (event.hasShiftDown() && row.isTodo()) {
					if (storage != null) toggleTask(storage, dimension, row);
				} else {
					goToMarker(row, dimension);
					if (doubleClick) minecraft.gui.setScreen(new MarkerEditScreen(this, dimension, row.x(), row.z(), row));
				}
			}
			default -> {
			}
		}
		return true;
	}

	private void clickBookmark(Bookmark bookmark) {
		switch (bookmark) {
			case PLAYER -> returnToPlayer();
			case VISIBILITY -> markersHidden = !markersHidden;
			case LIST -> {
				list.setOpen(!list.isOpen());
				if (searchBox != null) {
					searchBox.visible = list.isOpen();
					if (!list.isOpen()) setFocused(null);
				}
			}
			case RULER -> {
				if (mode == Mode.RULER) {
					mode = Mode.NORMAL;
					ruler.clear();
				} else {
					mode = Mode.RULER;
				}
			}
			case PORTALS -> togglePortalOverlay();
			case LOCK -> toggleMarkerLock();
			case EXPORT -> startExport(false);
			case SETTINGS -> minecraft.gui.setScreen(new ConfigScreen(this));
		}
	}

	/** The chunks on screen ({minX, minZ, maxX, maxZ}): the part of the map not hidden by the list. */
	private int[] visibleChunks() {
		return new int[]{
			Mth.floor(bookToWorldX(visibleMapLeft())) >> 4, Mth.floor(bookToWorldZ(MAP_Y)) >> 4,
			Mth.floor(bookToWorldX(MAP_X + mapW - 1)) >> 4, Mth.floor(bookToWorldZ(MAP_Y + mapH - 1)) >> 4};
	}

	/** Exports the whole explored map, or with {@code visibleOnly} just what's on screen. */
	private void startExport(boolean visibleOnly) {
		ClientLevel level = minecraft.level;
		AtlasStorage storage = ParchmentAtlas.storage();
		Identifier dimension = viewedDimension();
		DimensionAtlas atlas = storage == null || dimension == null ? null : storage.getDimension(dimension);
		// The player arrow only goes on the export of the dimension you're in.
		LocalPlayer player = viewingOwnDimension() ? minecraft.player : null;
		if (level == null || storage == null || atlas == null || MapExporter.isRunning()) return;
		Path folder = Platform.get().gameDir().resolve(ParchmentAtlas.MOD_ID).resolve("exports");
		boolean started = MapExporter.start(atlas, storage.getMarkers(dimension), dimension, folder,
			player != null ? player.getX() : 0, player != null ? player.getZ() : 0, player != null ? player.getYRot() : 0, player != null,
			visibleOnly ? visibleChunks() : null, result -> {
				Path file = result.file();
				exportNotice = file != null
					? Notice.timed(Component.translatable("gui.parchment_atlas.export.done", file.getFileName().toString(), result.width(), result.height()),
						() -> OpenInSystem.open(file.getParent().toUri()), EXPORT_MESSAGE_MILLIS)
					: Notice.timed(Component.translatable("gui.parchment_atlas.export.failed", String.valueOf(result.error())), null, EXPORT_MESSAGE_MILLIS);
			});
		if (!started) exportNotice = Notice.timed(Component.translatable("gui.parchment_atlas.export.nothing"), null, EXPORT_MESSAGE_MILLIS);
	}

	private @Nullable Marker markerAt(List<Marker> markers, double bx, double by) {
		Marker best = null;
		double bestDistance = 12 * markerScale();
		for (Marker m : markers) {
			if (markerLayout.groupedIds().contains(m.id())) continue; // inside a group: clicking it zooms in instead
			double d = Math.hypot(worldToBookX(m.x() + 0.5) - bx, worldToBookY(m.z() + 0.5) - by);
			if (d < bestDistance) {
				best = m;
				bestDistance = d;
			}
		}
		return best;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		dragging = false;
		list.stopScrollDrag();
		ruler.release();
		Marker pressed = pressedMarker;
		pressedMarker = null;
		AtlasStorage storage = ParchmentAtlas.storage();
		Identifier dimension = viewedDimension();
		if (pressed != null && storage != null && dimension != null && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			if (!movingMarker) {
				minecraft.gui.setScreen(new MarkerEditScreen(this, dimension, pressed.x(), pressed.z(), pressed));
			} else if (moveX != pressed.x() || moveZ != pressed.z()) {
				Marker moved = pressed.edited(moveX, moveZ, pressed.icon(), pressed.label(), pressed.colored(), pressed.task());
				storage.history().edit(storage, dimension, pressed, moved.withY(MarkerHeight.ground(dimension, moveX, moveZ)));
				notice(Component.translatable("gui.parchment_atlas.moved", displayName(pressed)), false, 4000);
			}
			movingMarker = false;
			return true;
		}
		movingMarker = false;
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			if (list.dragScroll(toBookY(event.y()))) return true;
			if (pressedMarker != null) {
				// A few pixels of movement turn a click on a marker into moving it.
				if (!movingMarker && Math.hypot(event.x() - pressX, event.y() - pressY) > 4) {
					if (AtlasConfig.get().markersLocked) {
						// Locked: the drag moves the map from where it started, and the marker stays put.
						pressedMarker = null;
						dragging = true;
						centerX -= (event.x() - pressX) / bookScale / pixelsPerBlock();
						centerZ -= (event.y() - pressY) / bookScale / pixelsPerBlock();
						if (!lockNoticeShown) {
							lockNoticeShown = true;
							notice(Component.translatable("gui.parchment_atlas.markers_locked"), this::toggleMarkerLock, 5000);
						}
						return true;
					}
					movingMarker = true;
				}
				if (movingMarker) {
					double bx = Mth.clamp(toBookX(event.x()), MAP_X, MAP_X + mapW - 1);
					double by = Mth.clamp(toBookY(event.y()), MAP_Y, MAP_Y + mapH - 1);
					moveX = Mth.floor(bookToWorldX(bx));
					moveZ = Mth.floor(bookToWorldZ(by));
				}
				return true;
			}
			if (ruler.dragging()) {
				ruler.end(bookToWorldX(toBookX(event.x())), bookToWorldZ(toBookY(event.y())));
				return true;
			}
			if (dragging) {
				centerX -= dragX / bookScale / pixelsPerBlock();
				centerZ -= dragY / bookScale / pixelsPerBlock();
				return true;
			}
		}
		return super.mouseDragged(event, dragX, dragY);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (scrollY == 0) return false;
		double bx = toBookX(mouseX), by = toBookY(mouseY);
		if (list.contains(bx, by)) {
			list.scrollBy(-(int) Math.signum(scrollY) * 2);
			return true;
		}
		if (inMap(bx, by)) {
			// Keep the point under the cursor in place while zooming.
			double wx = bookToWorldX(bx), wz = bookToWorldZ(by);
			setZoom(zoom + (scrollY > 0 ? 1 : -1));
			centerX += wx - bookToWorldX(bx);
			centerZ += wz - bookToWorldZ(by);
		} else {
			setZoom(zoom + (scrollY > 0 ? 1 : -1));
		}
		return true;
	}

	private void setZoom(int newZoom) {
		zoom = Mth.clamp(newZoom, minZoom(), ZOOM_LEVELS.length - 1);
	}

	/** The furthest zoom-out that keeps the number of map regions on screen reasonable for this map size. */
	private int minZoom() {
		for (int i = 0; i < ZOOM_LEVELS.length; i++) {
			int regionPixels = RegionPainter.REGION_TILES * ZOOM_LEVELS[i][0];
			long regions = (long) (mapW / regionPixels + 2) * (mapH / regionPixels + 2);
			if (regions <= MAX_VISIBLE_REGIONS) return i;
		}
		return ZOOM_LEVELS.length - 1;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		// The setup takes every key until it's done or skipped.
		if (setup != null) return setup.keyPressed(event.key());
		// While typing in the marker search, keys belong to the search box (Esc still closes the atlas).
		int key = event.key();
		boolean enter = key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER;
		// An open marker menu takes Up/Down/Enter/Esc.
		if (contextMenu != null) {
			ContextMenu menu = contextMenu;
			if (event.isEscape()) {
				contextMenu = null;
				return true;
			}
			// Other keys wait until the menu is closed.
			ContextMenu.Action picked = menu.keyPressed(key, enter);
			if (picked != null) {
				contextMenu = null;
				runMenuAction(menu.target(), picked);
			}
			return true;
		}
		// The "Use that atlas?" panel from the keyboard: Tab steps through its buttons, Enter or Space presses one.
		if (matchShown() && match != null) {
			if (key == InputConstants.KEY_TAB) {
				setFocused(match.next(getFocused(), event.hasShiftDown()));
				keyboardFocus = true;
				return true;
			}
			MatchPrompt.Choice choice = match.choiceOf(getFocused());
			if (choice != null && (enter || key == InputConstants.KEY_SPACE)) {
				answerMatch(choice);
				return true;
			}
		}
		if (searchBox != null && searchBox.isFocused()) {
			// Enter on typed coordinates ("120 -45") jumps there; Shift+Enter on a shared marker adds it.
			int[] typed = typedCoordinates();
			MarkerShare.Shared shared = typedShared();
			if (shared != null && enter && event.hasShiftDown()) {
				addShared(shared);
				return true;
			}
			if (typed != null && enter) {
				centerOn(typed[0] + 0.5, typed[1] + 0.5);
				setFocused(null);
				notice(Component.translatable("gui.parchment_atlas.went_to", typed[0], typed[1]), false, 3000);
				return true;
			}
			// The list from the keyboard: Up/Down pick a row, Enter goes there (Shift+Enter: more actions),
			// Tab switches list tabs, Esc leaves the search box (a second Esc closes the atlas).
			if (key == InputConstants.KEY_UP || key == InputConstants.KEY_DOWN) {
				list.moveSelection(key == InputConstants.KEY_UP ? -1 : 1);
				return true;
			}
			if (enter && list.size() > 0) {
				list.activateSelected(event.hasShiftDown());
				return true;
			}
			if (key == InputConstants.KEY_TAB) {
				list.cycleTab(event.hasShiftDown() ? -1 : 1);
				return true;
			}
			if (event.isEscape()) {
				searchBox.setFocused(false);
				setFocused(null);
				return true;
			}
			return super.keyPressed(event);
		}
		if (event.hasControlDown() && key == InputConstants.KEY_F) {
			focusSearch();
			return true;
		}
		if (event.isEscape() && contextMenu != null) {
			contextMenu = null;
			return true;
		}
		if (event.isEscape() && helpOpen) {
			helpOpen = false;
			return true;
		}
		if (event.isEscape() && pressedMarker != null) {
			pressedMarker = null;
			movingMarker = false;
			return true;
		}
		// Esc first leaves the ruler (like right-click); only then does it close the atlas.
		if (event.isEscape() && mode != Mode.NORMAL) {
			ruler.clear();
			mode = Mode.NORMAL;
			return true;
		}
		// Ctrl+Z undo; Ctrl+Y or Ctrl+Shift+Z redo.
		if (event.hasControlDown() && key == InputConstants.KEY_Z && !event.hasShiftDown()) {
			undo();
			return true;
		}
		if (event.hasControlDown() && (key == InputConstants.KEY_Y || key == InputConstants.KEY_Z && event.hasShiftDown())) {
			redo();
			return true;
		}
		double step = PAN_STEP / pixelsPerBlock();
		// if/else rather than switch: key codes come from InputConstants, which differ by version (GLFW on 26.2, SDL
		// on 26.3), so they aren't guaranteed to be compile-time constants.
		boolean pan = key == InputConstants.KEY_LEFT || key == InputConstants.KEY_A || key == InputConstants.KEY_RIGHT
			|| key == InputConstants.KEY_D || key == InputConstants.KEY_UP || key == InputConstants.KEY_W
			|| key == InputConstants.KEY_DOWN || key == InputConstants.KEY_S;
		if (pan || enter) keyboardAim = true;
		if (key == InputConstants.KEY_LEFT || key == InputConstants.KEY_A) centerX -= step;
		else if (key == InputConstants.KEY_RIGHT || key == InputConstants.KEY_D) centerX += step;
		else if (key == InputConstants.KEY_UP || key == InputConstants.KEY_W) centerZ -= step;
		else if (key == InputConstants.KEY_DOWN || key == InputConstants.KEY_S) centerZ += step;
		else if (enter) openAimMenu();
		else if (key == InputConstants.KEY_SPACE) returnToPlayer();
		else if (key == Platform.get().boundKey(ParchmentAtlas.openKey).getValue()) onClose();
		else if (key == InputConstants.KEY_P && portalPartner() != null) togglePortalOverlay();
		// Letter shortcuts for the bookmarks (after the open key, so rebinding that to a letter still works).
		else if (key == InputConstants.KEY_N) markHere();
		else if (key == InputConstants.KEY_L) clickBookmark(Bookmark.LIST);
		else if (key == InputConstants.KEY_R) clickBookmark(Bookmark.RULER);
		else if (key == InputConstants.KEY_H) clickBookmark(Bookmark.VISIBILITY);
		else if (key == InputConstants.KEY_K) clickBookmark(Bookmark.LOCK);
		else if (key == InputConstants.KEY_E) startExport(event.hasShiftDown());
		else return super.keyPressed(event);
		return true;
	}

	/** Zoom with + and -, by the character typed: works on every keyboard layout and on the number pad. */
	@Override
	public boolean charTyped(CharacterEvent event) {
		if (searchBox != null && searchBox.isFocused()) return super.charTyped(event);
		switch (event.codepointAsString()) {
			case "+", "=" -> setZoom(zoom + 1);
			case "-", "_" -> setZoom(zoom - 1);
			case "?" -> helpOpen = !helpOpen;
			case "[" -> cycleTab(-1);
			case "]" -> cycleTab(1);
			default -> {
				return super.charTyped(event);
			}
		}
		return true;
	}

	/**
	 * Marker files dropped onto the window are imported: markers that aren't on this map yet are added (see
	 * {@link MarkerShare#newOnes}). A world's markers.json works too.
	 */
	@Override
	public void onFilesDrop(List<Path> paths) {
		AtlasStorage storage = ParchmentAtlas.storage();
		if (storage == null) return;
		int files = 0, added = 0;
		for (Path path : paths) {
			if (path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(MapShare.EXTENSION)) {
				addSharedMap(storage, path);
				return;
			}
		}
		for (Path path : paths) {
			if (!path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json")) continue;
			try (java.io.Reader reader = java.nio.file.Files.newBufferedReader(path, java.nio.charset.StandardCharsets.UTF_8)) {
				added += storage.importMarkers(MarkerShare.fromJson(com.google.gson.JsonParser.parseReader(reader).getAsJsonObject()));
				files++;
			} catch (Exception e) {
				ParchmentAtlas.LOGGER.warn("[Parchment Atlas] Couldn't import markers from {}", path, e);
			}
		}
		notice(files == 0 ? Component.translatable("gui.parchment_atlas.import.not_markers")
			: Component.translatable("gui.parchment_atlas.import.done", added), false, 6000);
	}

	/**
	 * A shared map file (see {@link MapShare}) dropped onto the atlas: adds the chunks you haven't explored and the
	 * markers you don't have. Clicking the notice takes it all back out.
	 */
	private void addSharedMap(AtlasStorage storage, Path path) {
		MapShare.Added added;
		try {
			added = MapShare.merge(storage, MapShare.read(path));
		} catch (Exception e) {
			ParchmentAtlas.LOGGER.warn("[Parchment Atlas] Couldn't read the shared map {}", path, e);
			notice(Component.translatable("gui.parchment_atlas.share_map.unreadable"), false, 6000);
			return;
		}
		if (added.chunkCount() == 0 && added.markerCount() == 0) {
			notice(Component.translatable("gui.parchment_atlas.share_map.nothing_new"), false, 6000);
			return;
		}
		AtlasSounds.mark();
		notice(Component.translatable("gui.parchment_atlas.share_map.added", added.chunkCount(), added.markerCount()), () -> {
			added.undo(storage);
			AtlasSounds.turnBack();
			notice(Component.translatable("gui.parchment_atlas.share_map.removed"), false, 3000);
		}, 15000);
	}

	/** The mouse moved: the keyboard crosshair goes away until the map is moved with keys again. */
	@Override
	public void mouseMoved(double mouseX, double mouseY) {
		keyboardAim = false;
		keyboardFocus = false;
		super.mouseMoved(mouseX, mouseY);
	}

	@Override
	public void onClose() {
		AtlasSounds.close();
		super.onClose();
	}

	@Override
	public void removed() {
		rememberCenter(viewedDimension());
		AtlasStorage storage = ParchmentAtlas.storage();
		if (storage != null) storage.save();
		super.removed();
	}
}
