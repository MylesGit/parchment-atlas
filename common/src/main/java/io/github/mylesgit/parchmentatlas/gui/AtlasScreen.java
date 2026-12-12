package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.data.BiomeFinder;
import io.github.mylesgit.parchmentatlas.data.MarkerHistory;
import io.github.mylesgit.parchmentatlas.data.MapShare;
import io.github.mylesgit.parchmentatlas.data.MarkerShare;
import io.github.mylesgit.parchmentatlas.data.Trails;
import io.github.mylesgit.parchmentatlas.data.WorldAtlases;
import io.github.mylesgit.parchmentatlas.tiles.BiomeTileProviders;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import io.github.mylesgit.parchmentatlas.AtlasConfig;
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
import io.github.mylesgit.parchmentatlas.render.MapTileCache;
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
import java.util.HashMap;
import java.util.Map;
import java.util.Comparator;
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
	private static final Identifier COMPASS_ROSE = ParchmentAtlas.id("textures/gui/compass_rose.png");
	/** Compass rose size in book pixels, and how far its center sits from the map's top-right corner. */
	private static final int ROSE = 35, ROSE_INSET = 30;

	/** Behind the cursor info above the book, so it reads over any world (snow, sky, lava...). */
	/** Page border around the map, in book pixels. */
	private static final int MAP_X = 17, MAP_Y = 11;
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
	private static final int LIST_ROW_H = 20, LIST_TABS_H = 13, LIST_HEADER_H = LIST_TABS_H + 24;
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
	private static boolean listOpen = false;

	private double centerX, centerZ;
	/** The dimension shown, or null for the one you're in. Every opening starts on your own dimension. */
	private @Nullable Identifier viewing;
	/**
	 * Where each dimension's map was left, so switching tabs back and forth keeps your place, and the atlas
	 * reopens where you last looked (for the world it was left in: see {@link #tabCentersFor}).
	 */
	private static final Map<Identifier, double[]> tabCenters = new HashMap<>();
	private static @Nullable AtlasStorage tabCentersFor;
	private Mode mode = Mode.NORMAL;
	private int bookX, bookY;
	/** Book size in book pixels; the map page is the book minus its border. */
	private int bookW = MIN_BOOK_W, bookH = MIN_BOOK_H, mapW = MIN_BOOK_W - 2 * MAP_X, mapH = MIN_BOOK_H - 2 * MAP_Y;
	private float bookScale = 1;
	private boolean dragging;
	private int @Nullable [] regionOrder;
	private int regionOrderColumns, regionOrderRows;

	// Marker list
	private @Nullable EditBox searchBox;
	private int listScroll;
	/** The list's scrollbar thumb is being dragged. */
	private boolean scrollDragging;
	private List<Marker> listEntries = List.of();
	/** The dimension of each list entry: searches and the To-do tab also show other dimensions' markers. */
	private List<Identifier> listEntryDims = List.of();
	/** The list row picked with Up/Down while searching (-1: none), and the search text it was picked under. */
	private int listSelected = -1;
	private String listSelectedQuery = "";
	private @Nullable Marker highlighted;

	// Ruler, in world coordinates
	private double rulerAX, rulerAZ, rulerBX, rulerBZ;
	private boolean rulerVisible, rulerDragging;
	/** After "Measure from here": the ruler's end follows the cursor until the next click sets it. */
	private boolean rulerFollowing;

	// Export feedback
	private static @Nullable Component exportMessage;
	private static long exportMessageUntil;
	private static @Nullable Path exportFolder;
	private int statusY;
	/**
	 * The notice strip at the bottom of the page, in book space ({x, y, w, h}; 0 width when hidden), and what it
	 * shows, so a click can tell an export notice (opens the folder) from an undoable one.
	 */
	private int[] noticeBox = new int[4];
	private @Nullable Component noticeShown;
	/** A short notice after an add, edit, delete, undo or redo; some can be clicked to undo them. */
	private static final long UNDO_NOTICE_MILLIS = 8000, DEATH_NOTICE_MILLIS = 15_000;
	/** What clicking the notice does (undo, or go to a death), or null when it can't be clicked. */
	private @Nullable Runnable noticeClick;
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
	private long undoNoticeUntil;
	private @Nullable Component undoMessage;
	/**
	 * "This looks like a world you've mapped before": an atlas offered for this world while its own is new (see
	 * {@link ParchmentAtlas#suggestion}), asked in a panel where the notice strip goes until the player answers.
	 */
	private WorldAtlases.@Nullable Entry match;
	private @Nullable InkButton matchUse, matchFresh, matchAll;
	/** The question's panel in screen space ({x, y, w, h}; 0 width when hidden). */
	private int[] matchBox = new int[4];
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
		// drawList) instead.
		searchBox = new EditBox(font, toScreenX(listX() + 8), toScreenY(listY() + LIST_TABS_H + 7),
			Math.max(40, Math.round((listW() - 16) * bookScale)), 10, Component.translatable("gui.parchment_atlas.list.search"));
		searchBox.setBordered(false);
		searchBox.setTextColor(Theme.ink());
		searchBox.setMaxLength(40);
		searchBox.setValue(previousSearch);
		searchBox.setResponder(text -> listScroll = 0);
		searchBox.visible = listOpen;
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
		undoMessage = message;
		noticeClick = onClick;
		// Options > Accessibility > Notification Time stretches or shortens every notice.
		undoNoticeUntil = System.currentTimeMillis() + Math.round(millis * VanillaOptions.notificationTime());
	}

	// ---- "Use that atlas?" ---------------------------------------------------------------------------------------

	private void addMatchButtons() {
		match = ParchmentAtlas.suggestion();
		matchUse = matchFresh = matchAll = null;
		matchBox = new int[4];
		if (match == null) return;
		matchUse = addRenderableWidget(new InkButton(0, 0, 10, 18, Component.translatable("gui.parchment_atlas.match.use"), b -> useMatch(), false));
		matchFresh = addRenderableWidget(new InkButton(0, 0, 10, 18, Component.translatable("gui.parchment_atlas.match.fresh"), b -> declineMatch(), false));
		matchAll = addRenderableWidget(new InkButton(0, 0, 10, 18, Component.translatable("gui.parchment_atlas.match.all"),
			b -> minecraft.gui.setScreen(new WorldAtlasesScreen(this)), false));
		for (InkButton b : matchButtons()) b.visible = false;
	}

	private List<InkButton> matchButtons() {
		List<InkButton> list = new ArrayList<>(3);
		if (matchUse != null) list.add(matchUse);
		if (matchFresh != null) list.add(matchFresh);
		if (matchAll != null) list.add(matchAll);
		return list;
	}

	/** Whether the question is up: there's an atlas to offer and nothing else (setup, shortcuts, a menu) is in front. */
	private boolean matchShown() {
		return match != null && matchUse != null && setup == null && !helpOpen && rowMenu == null;
	}

	private void useMatch() {
		WorldAtlases.Entry entry = match;
		if (entry == null) return;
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

	private void declineMatch() {
		ParchmentAtlas.declineSuggestion();
		closeMatch();
	}

	private void closeMatch() {
		match = null;
		for (InkButton b : matchButtons()) removeWidget(b);
		matchUse = matchFresh = matchAll = null;
		matchBox = new int[4];
		setFocused(null);
	}

	/**
	 * The question's panel: parchment at the bottom middle of the visible map, two lines of text over three buttons.
	 * Drawn in screen space (not scaled with the book) so its text matches the buttons'.
	 */
	private void drawMatch(GuiGraphicsExtractor g) {
		List<InkButton> buttons = matchButtons();
		boolean shown = matchShown();
		for (InkButton b : buttons) b.visible = shown;
		matchBox = new int[4];
		if (!shown || match == null) return;
		Component question = Component.translatable("gui.parchment_atlas.match.question");
		Component which = Component.translatable("gui.parchment_atlas.match.atlas", match.displayName(), match.place(), match.markers());
		int buttonW = 0;
		for (InkButton b : buttons) buttonW = Math.max(buttonW, font.width(b.getMessage()) + 14);
		int gap = 6;
		int innerW = Math.max(Math.max(font.width(question), font.width(which)), buttons.size() * buttonW + (buttons.size() - 1) * gap);
		int w = innerW + 16, h = 52;
		int cx = (toScreenX(visibleMapLeft()) + toScreenX(MAP_X + mapW)) / 2;
		int x = cx - w / 2;
		int y = toScreenY(MAP_Y + mapH) - 8 - h;
		g.fill(x + 1, y + 1, x + w + 2, y + h + 2, 0x40000000);
		g.fill(x - 1, y - 1, x + w + 1, y + h + 1, Theme.panelBorder());
		g.fill(x, y, x + w, y + h, Theme.panel());
		g.text(font, question, x + (w - font.width(question)) / 2, y + 6, Theme.inkSoft(), false);
		g.text(font, which, x + (w - font.width(which)) / 2, y + 17, Theme.ink(), false);
		int rowW = buttons.size() * buttonW + (buttons.size() - 1) * gap;
		int bx = x + (w - rowW) / 2;
		for (InkButton b : buttons) {
			b.setX(bx);
			b.setY(y + h - 6 - 18);
			b.setWidth(buttonW);
			bx += buttonW + gap;
		}
		matchBox = new int[]{x, y, w, h};
	}

	private boolean inMatch(double sx, double sy) {
		return matchBox[2] > 0 && sx >= matchBox[0] && sx < matchBox[0] + matchBox[2] && sy >= matchBox[1] && sy < matchBox[1] + matchBox[3];
	}

	/** The tooltip of the question's button under the mouse, or focused from the keyboard. */
	private @Nullable Component matchTooltip(int mouseX, int mouseY) {
		if (!matchShown() || match == null) return null;
		for (InkButton b : matchButtons()) {
			boolean over = mouseX >= b.getX() && mouseX < b.getX() + b.getWidth() && mouseY >= b.getY() && mouseY < b.getY() + b.getHeight();
			if (!over && !(b.isFocused() && keyboardFocus)) continue;
			if (b == matchUse) return Component.translatable("gui.parchment_atlas.match.use.tooltip", match.markers());
			if (b == matchFresh) return Component.translatable("gui.parchment_atlas.match.fresh.tooltip");
			return Component.translatable("gui.parchment_atlas.match.all.tooltip");
		}
		return null;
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
		if (searchBox == null || !listOpen) return null;
		MarkerShare.Shared shared = MarkerShare.parseShared(searchBox.getValue());
		return shared != null ? new int[]{shared.x(), shared.z()} : CoordinateQuery.parse(searchBox.getValue());
	}

	/** A shared marker pasted into the search box ("Home (120, -45)"), or null. */
	private MarkerShare.@Nullable Shared typedShared() {
		return searchBox == null || !listOpen ? null : MarkerShare.parseShared(searchBox.getValue());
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

	private enum MenuAction { GO_TO, EDIT, TODO, COPY, SHARE, TELEPORT, DELETE, ADD_HERE, MEASURE, EXPORT_VIEW }

	/** Marker actions for a marker, or spot actions (add, measure, copy) for the empty map at wx, wz. */
	private record RowMenu(@Nullable Marker marker, Identifier dimension, int x, int y, int wx, int wz, List<MenuAction> actions) {
	}

	private static final List<MenuAction> MARKER_ACTIONS = List.of(MenuAction.GO_TO, MenuAction.EDIT, MenuAction.TODO, MenuAction.COPY, MenuAction.SHARE, MenuAction.TELEPORT, MenuAction.DELETE);
	private static final List<MenuAction> SPOT_ACTIONS = List.of(MenuAction.ADD_HERE, MenuAction.MEASURE, MenuAction.COPY, MenuAction.EXPORT_VIEW);

	private @Nullable RowMenu rowMenu;
	/** The menu item picked with the keyboard (-1: none; the mouse highlights by hovering). */
	private int menuSelected = -1;
	private static final int MENU_ROW_H = 12;

	private void openRowMenu(Marker marker, Identifier dimension, double bx, double by) {
		rowMenu = new RowMenu(marker, dimension, (int) bx, (int) by, marker.x(), marker.z(), MARKER_ACTIONS);
		menuSelected = -1;
	}

	private void openSpotMenu(Identifier dimension, double bx, double by) {
		rowMenu = new RowMenu(null, dimension, (int) bx, (int) by, Mth.floor(bookToWorldX(bx)), Mth.floor(bookToWorldZ(by)), SPOT_ACTIONS);
		menuSelected = -1;
		if (!AtlasConfig.get().seenMapMenu) {
			// Found it: the first-time hint has done its job.
			AtlasConfig.get().seenMapMenu = true;
			AtlasConfig.save();
		}
	}

	private Component menuLabel(MenuAction action, RowMenu menu) {
		Marker marker = menu.marker();
		if (action == MenuAction.COPY && marker == null) {
			return Component.translatable("gui.parchment_atlas.menu.copy_spot", menu.wx(), menu.wz());
		}
		return Component.translatable(switch (action) {
			case GO_TO -> "gui.parchment_atlas.menu.go_to";
			case EDIT -> "gui.parchment_atlas.menu.edit";
			case TODO -> marker == null ? "gui.parchment_atlas.menu.make_todo" : switch (marker.task()) {
				case NONE -> "gui.parchment_atlas.menu.make_todo";
				case OPEN -> "gui.parchment_atlas.menu.check_off";
				case DONE -> "gui.parchment_atlas.menu.reopen";
			};
			case COPY -> "gui.parchment_atlas.menu.copy";
			case SHARE -> "gui.parchment_atlas.menu.share";
			case TELEPORT -> "gui.parchment_atlas.menu.teleport";
			case DELETE -> "gui.parchment_atlas.menu.delete";
			case ADD_HERE -> "gui.parchment_atlas.menu.add_here";
			case MEASURE -> "gui.parchment_atlas.menu.measure";
			case EXPORT_VIEW -> "gui.parchment_atlas.menu.export_view";
		});
	}

	/** The menu's box: kept inside the map, opening up or left when there's no room below or to the right. */
	private int[] rowMenuBox(RowMenu menu) {
		int w = 0;
		for (MenuAction a : menu.actions()) w = Math.max(w, font.width(menuLabel(a, menu)));
		w += 12;
		int h = menu.actions().size() * MENU_ROW_H + 4;
		int x = menu.x(), y = menu.y();
		if (x + w > MAP_X + mapW) x = Math.max(MAP_X, x - w);
		if (y + h > MAP_Y + mapH) y = Math.max(MAP_Y, y - h);
		return new int[]{x, y, w, h};
	}

	private int rowMenuItemAt(double bx, double by) {
		if (rowMenu == null) return -1;
		int[] box = rowMenuBox(rowMenu);
		if (bx < box[0] || bx >= box[0] + box[2] || by < box[1] + 2 || by >= box[1] + box[3] - 2) return -1;
		return (int) ((by - box[1] - 2) / MENU_ROW_H);
	}

	private void drawRowMenu(GuiGraphicsExtractor g, double bx, double by) {
		RowMenu menu = rowMenu;
		if (menu == null) return;
		int[] box = rowMenuBox(menu);
		int hovered = rowMenuItemAt(bx, by);
		g.fill(box[0] - 1, box[1] - 1, box[0] + box[2] + 1, box[1] + box[3] + 1, Theme.panelBorder());
		g.fill(box[0], box[1], box[0] + box[2], box[1] + box[3], Theme.panel());
		for (int i = 0; i < menu.actions().size(); i++) {
			int ry = box[1] + 2 + i * MENU_ROW_H;
			if (i == hovered || hovered < 0 && i == menuSelected) g.fill(box[0] + 1, ry, box[0] + box[2] - 1, ry + MENU_ROW_H, Theme.hover());
			MenuAction a = menu.actions().get(i);
			// A deep red that stays readable (4.5:1) on the parchment even when hovered.
			int color = a == MenuAction.DELETE ? InkButton.dangerInk() : Theme.ink();
			// Teleporting needs cheats (or operator) and the marker in your dimension: grayed out otherwise.
			if (a == MenuAction.TELEPORT && !Teleport.allowed(menu.dimension())) color = (Theme.inkSoft() & 0x00FFFFFF) | 0x80000000;
			g.text(font, menuLabel(a, menu), box[0] + 6, ry + 2, color, false);
		}
	}

	private void runMenuAction(RowMenu menu, MenuAction action) {
		AtlasStorage storage = ParchmentAtlas.storage();
		if (storage == null) return;
		Marker m = menu.marker();
		switch (action) {
			case ADD_HERE -> minecraft.gui.setScreen(new MarkerEditScreen(this, menu.dimension(), menu.wx(), menu.wz(), null));
			case MEASURE -> {
				mode = Mode.RULER;
				rulerAX = rulerBX = menu.wx() + 0.5;
				rulerAZ = rulerBZ = menu.wz() + 0.5;
				rulerVisible = true;
				rulerFollowing = true;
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
	private void goToMarker(Marker marker, Identifier dimension) {
		if (!dimension.equals(viewedDimension())) switchTo(dimension);
		centerOn(marker.x() + 0.5, marker.z() + 0.5);
	}

	/**
	 * Moves the map so a world point sits in the middle of the part you can see: with the list open, that's the
	 * map to the right of the list, not the middle of the whole page.
	 */
	private void centerOn(double worldX, double worldZ) {
		double visibleMiddle = (visibleMapLeft() + MAP_X + mapW) / 2.0;
		centerX = worldX - (visibleMiddle - (MAP_X + mapW / 2.0)) / pixelsPerBlock();
		centerZ = worldZ;
	}

	/** The left edge of the map not covered by the list, in book pixels. */
	private int visibleMapLeft() {
		return listOpen ? listX() + listW() + 1 : MAP_X;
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

	/** Every shortcut, as {keys, action} translation keys, in sections: {section key, shortcuts...}. */
	private static final String[][][] SHORTCUTS = {
		{{"map"}, {"pan", "pan"}, {"zoom", "zoom"}, {"space", "center"}, {"brackets", "dimensions"}, {"p", "portals"},
			{"h", "hide"}, {"k", "lock"}, {"r", "ruler"}, {"e", "export"}, {"shift_e", "export_view"}, {"enter", "aim_menu"}, {"esc", "cancel"},
			{"question", "help"}},
		{{"markers"}, {"right_click_map", "spot_menu"}, {"double_click", "add_here"}, {"n", "mark_here"},
			{"click_marker", "edit_move"}, {"shift_click", "check"}, {"right_click_row", "row_menu"}, {"middle_click", "copy"},
			{"undo", "undo"}},
		{{"list"}, {"l", "list"}, {"ctrl_f", "search"}, {"type_coords", "go_to"}, {"paste_shared", "add_shared"}, {"list_keys", "list_keys"},
			{"shift_enter", "row_menu"}, {"tab", "list_tabs"}},
		// Keys set in Options > Controls: "@" means the key is read from the player's own binding.
		{{"game"}, {"@open", "open_atlas"}, {"@minimap", "minimap"}, {"@minimap_zoom", "minimap_zoom"}},
	};

	/** A shortcut's keys: from the lang file, or for "@" entries the player's current binding in Controls. */
	private static Component helpKey(String id) {
		if (!id.startsWith("@")) return Component.translatable("gui.parchment_atlas.help.key." + id);
		return switch (id) {
			case "@open" -> boundKeyName(ParchmentAtlas.openKey);
			case "@minimap" -> boundKeyName(ParchmentAtlas.minimapKey);
			default -> {
				boolean in = isBound(ParchmentAtlas.minimapZoomInKey), out = isBound(ParchmentAtlas.minimapZoomOutKey);
				if (!in && !out) yield Component.translatable("gui.parchment_atlas.help.key.unbound");
				yield Component.translatable("gui.parchment_atlas.help.key.pair", boundKeyName(ParchmentAtlas.minimapZoomInKey),
					boundKeyName(ParchmentAtlas.minimapZoomOutKey));
			}
		};
	}

	private static boolean isBound(net.minecraft.client.KeyMapping mapping) {
		return !Platform.get().boundKey(mapping).equals(InputConstants.UNKNOWN);
	}

	/** The key a key mapping is bound to, as Controls names it, or "Not set (Options > Controls)". */
	static Component boundKeyName(net.minecraft.client.KeyMapping mapping) {
		if (!isBound(mapping)) return Component.translatable("gui.parchment_atlas.help.key.unbound");
		return Platform.get().boundKey(mapping).getDisplayName();
	}

	/** Lines a section takes in the shortcut list: its heading, its shortcuts, and a gap before the next one. */
	private static int sectionLines(String[][] section) {
		return section.length + 1;
	}

	/**
	 * The shortcut list, centered on the screen, in sections (Map, Markers, Marker list). One column, or two split
	 * between sections where they come out most even, whichever needs less shrinking; scaled down only if the
	 * window is too small for it (GUI-scaled windows have the pixels to keep it readable).
	 */
	private void drawHelp(GuiGraphicsExtractor g) {
		Component title = Component.translatable("gui.parchment_atlas.help.title");
		int keyW = 0, actionW = 0, total = 0;
		for (String[][] section : SHORTCUTS) {
			total += sectionLines(section);
			for (int i = 1; i < section.length; i++) {
				keyW = Math.max(keyW, font.width(helpKey(section[i][0])));
				actionW = Math.max(actionW, font.width(Component.translatable("gui.parchment_atlas.help.action." + section[i][1])));
			}
		}
		total--; // no gap after the last section
		// The two-column split: after the section that makes the taller column shortest.
		int split = 1, splitRows = Integer.MAX_VALUE;
		for (int k = 1; k < SHORTCUTS.length; k++) {
			int first = 0;
			for (int i = 0; i < k; i++) first += sectionLines(SHORTCUTS[i]);
			int rows = Math.max(first - 1, total - first);
			if (rows < splitRows) {
				split = k;
				splitRows = rows;
			}
		}
		int lineH = 10, pad = 8, colGap = 14, colW = keyW + 8 + actionW;
		int availW = width - 16, availH = height - 16;
		int bestColumns = 1, w = 0, h = 0;
		float bestScale = 0;
		for (int columns = 1; columns <= 2; columns++) {
			int rows = columns == 1 ? total : splitRows;
			int cw = columns * colW + (columns - 1) * colGap + 2 * pad, ch = rows * lineH + 2 * pad + 14;
			float scale = Math.min(1.0F, Math.min(availW / (float) cw, availH / (float) ch));
			if (scale > bestScale + 0.001F) {
				bestScale = scale;
				bestColumns = columns;
				w = cw;
				h = ch;
			}
		}
		g.pose().pushMatrix();
		g.pose().translate((width - w * bestScale) / 2.0F, (height - h * bestScale) / 2.0F);
		g.pose().scale(bestScale, bestScale);
		g.fill(-1, -1, w + 1, h + 1, Theme.panelBorder());
		g.fill(0, 0, w, h, Theme.panel());
		g.text(font, title, (w - font.width(title)) / 2, pad - 2, Theme.ink(), false);
		int row = 0, col = 0;
		for (int si = 0; si < SHORTCUTS.length; si++) {
			if (bestColumns == 2 && si == split) {
				col = 1;
				row = 0;
			} else if (si > 0) {
				row++; // the gap between sections
			}
			String[][] section = SHORTCUTS[si];
			int cx = pad + col * (colW + colGap);
			Component heading = Component.translatable("gui.parchment_atlas.help.section." + section[0][0]);
			int hy = pad + 14 + row * lineH;
			g.text(font, heading, cx, hy, Theme.ink(), false);
			g.fill(cx, hy + 9, cx + font.width(heading), hy + 10, Theme.ink());
			row++;
			for (int i = 1; i < section.length; i++, row++) {
				int cy = pad + 14 + row * lineH;
				g.text(font, helpKey(section[i][0]), cx, cy, Theme.ink(), false);
				g.text(font, Component.translatable("gui.parchment_atlas.help.action." + section[i][1]), cx + keyW + 8, cy, Theme.inkSoft(), false);
			}
		}
		g.pose().popMatrix();
	}

	private static final long SETUP_NOTICE_MILLIS = 12000;

	private void openSetup() {
		setup = new SetupGuide(font, this::closeSetup);
		helpOpen = false;
		listOpen = false;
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
		forgetOtherWorlds();
		Identifier own = playerDimension();
		double[] saved = own != null ? tabCenters.get(own) : null;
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

	/** Drops the remembered places if they were left in another world (another save, server or realm). */
	private static void forgetOtherWorlds() {
		AtlasStorage storage = ParchmentAtlas.storage();
		if (tabCentersFor != storage) {
			tabCenters.clear();
			tabCentersFor = storage;
		}
	}

	/** Notes where the map was left (see {@link #reopen}). */
	private void rememberView() {
		forgetOtherWorlds();
		Identifier viewed = viewedDimension();
		if (viewed != null) tabCenters.put(viewed, new double[]{centerX, centerZ});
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

	private double worldToBookX(double worldX) {
		return MAP_X + mapW / 2.0 + (worldX - centerX) * pixelsPerBlock() + panSnapX();
	}

	private double worldToBookY(double worldZ) {
		return MAP_Y + mapH / 2.0 + (worldZ - centerZ) * pixelsPerBlock() + panSnapY();
	}

	private double bookToWorldX(double bookPx) {
		return centerX + (bookPx - panSnapX() - MAP_X - mapW / 2.0) / pixelsPerBlock();
	}

	private double bookToWorldZ(double bookPy) {
		return centerZ + (bookPy - panSnapY() - MAP_Y - mapH / 2.0) / pixelsPerBlock();
	}

	/*
	 * The whole map view (art, markers, trails, the player and everything else placed by world position) is nudged by
	 * under half a screen pixel so world 0 lands on a whole screen pixel. Panning then moves everything together in
	 * whole screen pixels: the art doesn't shimmer, and markers stay locked to it instead of gliding over art that
	 * moves in steps.
	 */
	private double panSnapX() {
		return panSnap(MAP_X + mapW / 2.0 - centerX * pixelsPerBlock(), bookX);
	}

	private double panSnapY() {
		return panSnap(MAP_Y + mapH / 2.0 - centerZ * pixelsPerBlock(), bookY);
	}

	/**
	 * The fraction of a book pixel the map's chunk grid sits off whole book pixels. Shading drawn chunk by chunk with
	 * whole-pixel fills is moved by this, so it covers the map's chunks exactly and moves with them.
	 */
	private float mapGridX() {
		double at = worldToBookX(0);
		return (float) (at - Math.floor(at));
	}

	private float mapGridY() {
		double at = worldToBookY(0);
		return (float) (at - Math.floor(at));
	}

	/** How far, in book pixels, to move a point at {@code bookPos} so it falls on a whole screen pixel. */
	private double panSnap(double bookPos, int bookOrigin) {
		double guiScale = Minecraft.getInstance().getWindow().getGuiScale();
		double perBookPixel = bookScale * guiScale;
		double screen = bookOrigin * guiScale + bookPos * perBookPixel;
		return (Math.rint(screen) - screen) / perBookPixel;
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
		return bx >= MAP_X && bx < MAP_X + mapW && by >= MAP_Y && by < MAP_Y + mapH && !inList(bx, by);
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
	private @Nullable Identifier viewedDimension() {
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
		if (from != null) tabCenters.put(from, new double[]{centerX, centerZ});
		viewing = dimension.equals(playerDimension()) ? null : dimension;
		mode = Mode.NORMAL;
		rulerVisible = false;
		rulerFollowing = false;
		listScroll = 0;
		biomeCycle = null;
		rowMenu = null;
		double[] saved = tabCenters.get(dimension);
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

	private static Component dimensionName(Identifier dimension) {
		String key = "gui.parchment_atlas.dimension_tab." + dimension.getNamespace() + "." + dimension.getPath().replace('/', '.');
		return Language.getInstance().has(key) ? Component.translatable(key) : Component.literal(readableName(dimension.getPath()));
	}

	/** Vanilla's own block texture for each vanilla dimension (so resource packs restyle it), a map for others. */
	private static Identifier tabIcon(Identifier dimension) {
		return switch (dimension.toString()) {
			case "minecraft:overworld" -> Identifier.withDefaultNamespace("textures/block/grass_block_side.png");
			case "minecraft:the_nether" -> Identifier.withDefaultNamespace("textures/block/netherrack.png");
			case "minecraft:the_end" -> Identifier.withDefaultNamespace("textures/block/end_stone.png");
			default -> Identifier.withDefaultNamespace("textures/item/map.png");
		};
	}

	private static int tabTint(Identifier dimension) {
		return switch (dimension.toString()) {
			case "minecraft:overworld" -> 0x5D8A3A;
			case "minecraft:the_nether" -> 0x8E2B2B;
			case "minecraft:the_end" -> 0xC9C38A;
			default -> 0x6F7F86;
		};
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

	// Marker list panel, in book space, over the left side of the map.
	private int listX() {
		return MAP_X + 6;
	}

	private int listY() {
		return MAP_Y + 6;
	}

	private int listW() {
		// Two-fifths of the map, but on small windows no more than half, so the map stays usable.
		return Mth.clamp(mapW * 2 / 5, Math.min(140, mapW / 2), 210);
	}

	private int listH() {
		return mapH - 12;
	}

	private boolean inList(double bx, double by) {
		return listOpen && bx >= listX() && bx < listX() + listW() && by >= listY() && by < listY() + listH();
	}

	private int listVisibleRows() {
		return Math.max(1, (listH() - LIST_HEADER_H - 4) / LIST_ROW_H);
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
		Bookmark hoveredBookmark = bookmarkAt(bx, by);
		int hoveredTab = hoveredBookmark == null ? tabAt(bx, by) : -1;
		Marker hoveredMarker = null;
		Marker hoveredPartnerMarker = null;
		Marker hoveredRow = null;
		BiomeFinder.Result hoveredBiome = null;
		ListTab hoveredListTab = null;

		g.pose().pushMatrix();
		g.pose().translate(bookX, bookY);
		g.pose().scale(bookScale, bookScale);
		BookRenderer.drawBook(BookRenderer.of(g), 0, 0, bookW, bookH);
		g.pose().popMatrix();

		if (atlas == null || level == null || storage == null || dimension == null) {
			drawBookmarks(g, hoveredBookmark);
			// Ink on the page, so no drop shadow (centeredText would add one and smudge it).
			Component noWorld = Component.translatable("gui.parchment_atlas.no_world");
			g.text(font, noWorld, (width - font.width(noWorld)) / 2, height / 2, Theme.ink(), false);
			return;
		}
		List<Marker> markers = storage.getMarkers(dimension);
		if (listOpen) {
			refreshList(markers, atlas);
			hoveredRow = listRowAt(bx, by);
			hoveredBiome = biomeRowAt(bx, by);
			hoveredListTab = listTabAt(bx, by);
		}
		// The ring on the map only makes sense for this dimension's markers.
		highlighted = hoveredRow != null && dimension.equals(listRowDimension(bx, by)) ? hoveredRow : null;
		if (highlighted == null && listOpen && listTab != ListTab.BIOMES && listSelected >= 0 && listSelected < listEntries.size()
			&& listSelected < listEntryDims.size() && dimension.equals(listEntryDims.get(listSelected))) {
			highlighted = listEntries.get(listSelected);
		}

		// After "Measure from here" the ruler's far end follows the cursor until a click sets it.
		if (rulerFollowing && inMap(bx, by)) {
			rulerBX = bookToWorldX(bx);
			rulerBZ = bookToWorldZ(by);
		}
		boolean playerHovered = !helpOpen && setup == null && rowMenu == null && inMap(bx, by) && onPlayer(bx, by);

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
			drawTiles(g, atlas);
			if (portalOverlayShown()) drawPortalOverlay(g, storage, dimension);
			if (AtlasConfig.get().bookCrease) BookRenderer.drawShade(g, 0, 0, bookW, bookH);
			if (hoveredBiome != null) drawBiomeHighlight(g, hoveredBiome.biome());
			drawCompass(g);
			if (AtlasConfig.get().edgeCoordinates) drawEdgeTicks(g);
			if (!markersHidden) drawTrails(g, storage, dimension);
			if (!markersHidden && portalOverlayShown()) hoveredPartnerMarker = drawPartnerMarkers(g, storage, dimension, markers, bx, by);
			hoveredMarkerGroup = null;
			if (!markersHidden) hoveredMarker = drawMarkers(g, markers, bx, by);
			else {
				markerGroups = List.of();
				groupedIds = Set.of();
			}
			if (viewingOwnDimension()) drawPlayer(g);
			if (rulerVisible) drawRuler(g);
			if (keyboardAim && rowMenu == null) drawCrosshair(g, (int) Math.round(aimX()), (int) Math.round(aimY()));
		} catch (Exception e) {
			ParchmentAtlas.LOGGER.error("[Parchment Atlas] Error drawing the map", e);
		}
		g.pose().popMatrix();
		g.disableScissor();

		g.pose().pushMatrix();
		g.pose().translate(bookX, bookY);
		g.pose().scale(bookScale, bookScale);
		BookRenderer.drawFrame(BookRenderer.of(g), 0, 0, bookW, bookH);
		if (AtlasConfig.get().showScaleBar) drawScaleBar(g);
		int hoveredZoom = helpOpen || setup != null ? 0 : zoomButtonAt(bx, by);
		drawZoomButtons(g, hoveredZoom);
		drawZoomLabel(g);
		drawNotice(g, storage, bx, by);
		if (listOpen) drawList(g, hoveredRow, hoveredBiome, hoveredListTab, markers);
		drawRowMenu(g, bx, by);
		g.pose().popMatrix();

		drawBookmarks(g, hoveredBookmark);
		drawTabs(g, hoveredTab);
		drawCursorInfo(g, atlas, bx, by);
		boolean helpLinkHovered = drawHelpLink(g, mouseX, mouseY);
		drawTabCaption(g);
		if (helpOpen) drawHelp(g);

		drawMatch(g);
		super.extractRenderState(g, mouseX, mouseY, delta);
		drawSetup(g, mouseX, mouseY);
		if (listOpen && searchBox != null && searchBox.getValue().isEmpty() && !searchBox.isFocused()) {
			g.text(font, Component.translatable(switch (listTab) {
					case MARKERS -> "gui.parchment_atlas.list.search";
					case TODO -> "gui.parchment_atlas.list.search_todo";
					case BIOMES -> "gui.parchment_atlas.list.search_biomes";
				}),
				searchBox.getX(), searchBox.getY(), Theme.inkSoft() & 0x99FFFFFF, false);
		}

		List<Identifier> tabs = tabs();
		Component matchTip = matchTooltip(mouseX, mouseY);
		if (matchTip != null) {
			ParchmentTooltip.draw(g, font, font.split(matchTip, 200), mouseX, mouseY, width, height);
		} else if (inMatch(mouseX, mouseY)) {
			// Nothing under the question's panel gets a tooltip.
		} else if (hoveredZoom != 0) {
			ParchmentTooltip.draw(g, font, Component.translatable(hoveredZoom > 0 ? "gui.parchment_atlas.zoom_in" : "gui.parchment_atlas.zoom_out"), mouseX, mouseY, width, height);
		} else if (helpLinkHovered) {
			ParchmentTooltip.draw(g, font, Component.translatable("gui.parchment_atlas.help.link_tooltip"), mouseX, mouseY, width, height);
		} else if (helpOpen || setup != null) {
			// No tooltips over the shortcut list or the guide.
		} else if (hoveredBookmark != null) {
			ParchmentTooltip.draw(g, font, bookmarkTooltip(hoveredBookmark), mouseX, mouseY, width, height);
		} else if (hoveredMarkerGroup != null && hoveredMarker == null && mode != Mode.RULER) {
			ParchmentTooltip.draw(g, font, groupTooltip(hoveredMarkerGroup), mouseX, mouseY, width, height);
		} else if (hoveredRow != null) {
			// Long names are cut short in the list; the tooltip has the full name and where it is.
			ParchmentTooltip.draw(g, font, rowTooltip(hoveredRow, listRowDimension(bx, by)), mouseX, mouseY, width, height);
		} else if (hoveredBiome != null) {
			ParchmentTooltip.draw(g, font, biomeTooltip(hoveredBiome), mouseX, mouseY, width, height);
		} else if (hoveredTab >= 0 && hoveredTab < tabs.size()) {
			ParchmentTooltip.draw(g, font, tabTooltip(tabs.get(hoveredTab)), mouseX, mouseY, width, height);
		} else if (hoveredMarker != null && mode != Mode.RULER) {
			ParchmentTooltip.draw(g, font, markerTooltip(hoveredMarker), mouseX, mouseY, width, height);
		} else if (playerHovered && mode != Mode.RULER) {
			ParchmentTooltip.draw(g, font, playerTooltip(), mouseX, mouseY, width, height);
		} else if (hoveredPartnerMarker != null) {
			ParchmentTooltip.draw(g, font, partnerMarkerTooltip(hoveredPartnerMarker, dimension), mouseX, mouseY, width, height);
		}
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
			lines.add(Component.translatable("gui.parchment_atlas.marker.away", formatBlocks(away)).withColor(Theme.tooltipSoft()).getVisualOrderText());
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

	/** What the notice strip says now: what's happening, what a mode wants from you, or a first hint. */
	private @Nullable Component noticeMessage(AtlasStorage storage) {
		long now = System.currentTimeMillis();
		int[] typed = typedCoordinates();
		if (MapExporter.isRunning()) return Component.translatable("gui.parchment_atlas.export.running");
		if (exportMessage != null && now < exportMessageUntil) return exportMessage;
		// What you're typing now wins over notices about earlier actions.
		if (typed != null && searchBox != null && searchBox.isFocused()) return typedHint(typed);
		if (undoMessage != null && now < undoNoticeUntil) return undoMessage;
		if (movingMarker && pressedMarker != null) return Component.translatable("gui.parchment_atlas.moving_hint", moveX, moveZ);
		if (mode == Mode.RULER) {
			if (rulerFollowing) return Component.translatable("gui.parchment_atlas.ruler_follow_hint");
			return rulerVisible ? rulerText() : Component.translatable("gui.parchment_atlas.ruler_hint");
		}
		if (portalOverlayShown()) {
			// While the overlay is on, say what the faint map is and how to hide it.
			return Component.translatable(PortalOverlay.OVERWORLD.equals(portalPartner())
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
		Component message = noticeMessage(storage);
		noticeShown = message;
		noticeBox = new int[4];
		if (message == null || matchShown()) return; // the "Use that atlas?" panel stands where the strip goes
		int left = visibleMapLeft() + 6, right = MAP_X + mapW - 6;
		List<FormattedCharSequence> lines = font.split(message, Math.max(40, right - left - 16));
		int textW = 0;
		for (FormattedCharSequence line : lines) textW = Math.max(textW, font.width(line));
		int w = textW + 12, h = lines.size() * 10 + 4;
		int x = (left + right - w) / 2;
		int y = MAP_Y + mapH - 8 - h;
		int gapLeft = AtlasConfig.get().showScaleBar ? scaleBarRight() + 4 : left;
		if (x < gapLeft || x + w > zoomLabelLeft() - 4) y = zoomButtonY() - 6 - h;
		boolean clickable = message == exportMessage && exportFolder != null || message == undoMessage && noticeClick != null;
		boolean hovered = clickable && bx >= x && bx < x + w && by >= y && by < y + h;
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
		Component name = Component.translatable(PortalOverlay.OVERWORLD.equals(partner)
			? "gui.parchment_atlas.dimension.overworld" : "gui.parchment_atlas.dimension.nether");
		Component scale = Component.translatable(PortalOverlay.OVERWORLD.equals(partner)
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

	private static Component biomeName(Identifier biome) {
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
			case LIST -> listOpen;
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
	 * Draws the explored map from cached region textures (see {@link MapTileCache}): one quad per 16x16-tile region,
	 * so the cost per frame stays small no matter how far out you zoom.
	 */
	private void drawTiles(GuiGraphicsExtractor g, DimensionAtlas atlas) {
		MapTileCache tileCache = ParchmentAtlas.mapCache(atlas);
		tileCache.beginFrame();
		int step = tileChunks();
		int regionBlocks = RegionPainter.REGION_TILES * step * 16;
		int minRegionX = Math.floorDiv(Mth.floor(bookToWorldX(MAP_X)), regionBlocks);
		int minRegionZ = Math.floorDiv(Mth.floor(bookToWorldZ(MAP_Y)), regionBlocks);
		int maxRegionX = Math.floorDiv(Mth.floor(bookToWorldX(MAP_X + mapW)), regionBlocks);
		int maxRegionZ = Math.floorDiv(Mth.floor(bookToWorldZ(MAP_Y + mapH)), regionBlocks);

		// Regions are laid out from one origin at whole-pixel spacing, so they meet without seams. The origin isn't
		// rounded here: worldToBookX already keeps the view on whole screen pixels, and rounding again would let the
		// art step away from the markers while panning.
		int regionPixels = RegionPainter.REGION_TILES * tilePixels();
		float originX = (float) worldToBookX((double) minRegionX * regionBlocks);
		float originY = (float) worldToBookY((double) minRegionZ * regionBlocks);
		float scale = regionPixels / (float) RegionPainter.REGION_PX;
		int size = RegionPainter.REGION_PX;
		// Visit regions nearest the center first, so the middle of the map is painted first after zooming.
		// The visiting order only depends on how many regions fit, so it is rebuilt only when that changes.
		int columns = maxRegionX - minRegionX + 1, rows = maxRegionZ - minRegionZ + 1;
		if (regionOrder == null || regionOrderColumns != columns || regionOrderRows != rows) {
			regionOrder = centerFirstOrder(columns, rows);
			regionOrderColumns = columns;
			regionOrderRows = rows;
		}
		for (int i = 0; i < regionOrder.length; i += 2) {
			int ox = regionOrder[i], oz = regionOrder[i + 1];
			Identifier texture = tileCache.get(step, minRegionX + ox, minRegionZ + oz);
			if (texture == null) continue;
			g.pose().pushMatrix();
			g.pose().translate(originX + ox * regionPixels, originY + oz * regionPixels);
			g.pose().scale(scale, scale);
			g.blit(RenderPipelines.GUI_TEXTURED, texture, 0, 0, 0.0F, 0.0F, size, size, size, size);
			g.pose().popMatrix();
		}
	}

	/** How opaque the Overworld map is drawn over the Nether map. */
	private static final int PORTAL_OVERLAY_ALPHA = 0x5A;
	/** The explored Nether on the Overworld map: a purple area (the portal bookmark's color) with a stronger edge. */
	private static final int NETHER_AREA_FILL = 0x388932B8, NETHER_AREA_EDGE = 0xB06A1F96;

	/**
	 * The other dimension at its 8:1 scale (see {@link PortalOverlay}). On the Nether map, the Overworld's map art,
	 * faint, from its own region cache at whichever zoom step gives about one image pixel per screen pixel. On the
	 * Overworld map, where the Nether's art would be magnified 8x into blur, just its explored area.
	 */
	private void drawPortalOverlay(GuiGraphicsExtractor g, AtlasStorage storage, Identifier dimension) {
		Identifier partner = PortalOverlay.partner(dimension);
		if (partner == null) return;
		DimensionAtlas other = storage.getDimension(partner);
		if (other.size() == 0) return;
		if (PortalOverlay.factor(dimension) > 1) {
			drawPartnerArea(g, other, PortalOverlay.factor(dimension));
			return;
		}
		MapTileCache cache = ParchmentAtlas.overlayCache(other);
		cache.beginFrame();
		double factor = PortalOverlay.factor(dimension);
		double partnerPixelsPerBlock = pixelsPerBlock() * factor;
		// The visible area, in the other dimension's block coordinates.
		double x0 = bookToWorldX(MAP_X) / factor, x1 = bookToWorldX(MAP_X + mapW) / factor;
		double z0 = bookToWorldZ(MAP_Y) / factor, z1 = bookToWorldZ(MAP_Y + mapH) / factor;
		int step = PortalOverlay.step(partnerPixelsPerBlock);
		int regionBlocks, minRX, minRZ, maxRX, maxRZ;
		while (true) {
			regionBlocks = RegionPainter.REGION_TILES * step * 16;
			minRX = Math.floorDiv(Mth.floor(x0), regionBlocks);
			maxRX = Math.floorDiv(Mth.floor(x1), regionBlocks);
			minRZ = Math.floorDiv(Mth.floor(z0), regionBlocks);
			maxRZ = Math.floorDiv(Mth.floor(z1), regionBlocks);
			long count = (long) (maxRX - minRX + 1) * (maxRZ - minRZ + 1);
			if (count <= PortalOverlay.MAX_REGIONS || step >= 16) break;
			step *= 2;
		}
		int color = ARGB.color(PORTAL_OVERLAY_ALPHA, 0xFF, 0xFF, 0xFF);
		int size = RegionPainter.REGION_PX;
		for (int rz = minRZ; rz <= maxRZ; rz++) {
			for (int rx = minRX; rx <= maxRX; rx++) {
				Identifier texture = cache.get(step, rx, rz);
				if (texture == null) continue;
				// Edges from shared positions, so neighboring regions meet without seams. Not rounded, so the faint art
				// moves with the map and its markers rather than in steps of its own.
				float left = (float) worldToBookX((double) rx * regionBlocks * factor);
				float right = (float) worldToBookX((double) (rx + 1) * regionBlocks * factor);
				float top = (float) worldToBookY((double) rz * regionBlocks * factor);
				float bottom = (float) worldToBookY((double) (rz + 1) * regionBlocks * factor);
				if (right <= left || bottom <= top) continue;
				g.pose().pushMatrix();
				g.pose().translate(left, top);
				g.pose().scale((right - left) / (float) size, (bottom - top) / (float) size);
				g.blit(RenderPipelines.GUI_TEXTURED, texture, 0, 0, 0.0F, 0.0F, size, size, size, size, color);
				g.pose().popMatrix();
			}
		}
	}

	/** The other dimension's explored chunks as a flat area with an edge where exploration stops. */
	private void drawPartnerArea(GuiGraphicsExtractor g, DimensionAtlas other, double factor) {
		int minCX = Math.floorDiv(Mth.floor(bookToWorldX(MAP_X) / factor), 16), maxCX = Math.floorDiv(Mth.floor(bookToWorldX(MAP_X + mapW) / factor), 16);
		int minCZ = Math.floorDiv(Mth.floor(bookToWorldZ(MAP_Y) / factor), 16), maxCZ = Math.floorDiv(Mth.floor(bookToWorldZ(MAP_Y + mapH) / factor), 16);
		float gridX = mapGridX(), gridY = mapGridY();
		g.pose().pushMatrix();
		g.pose().translate(gridX, gridY);
		for (int cz = minCZ; cz <= maxCZ; cz++) {
			int top = (int) Math.round(worldToBookY(cz * 16 * factor) - gridY), bottom = (int) Math.round(worldToBookY((cz + 1) * 16 * factor) - gridY);
			for (int cx = minCX; cx <= maxCX; cx++) {
				if (other.get(cx, cz) == null) continue;
				int left = (int) Math.round(worldToBookX(cx * 16 * factor) - gridX), right = (int) Math.round(worldToBookX((cx + 1) * 16 * factor) - gridX);
				g.fill(left, top, right, bottom, NETHER_AREA_FILL);
				if (other.get(cx - 1, cz) == null) g.fill(left, top, left + 1, bottom, NETHER_AREA_EDGE);
				if (other.get(cx + 1, cz) == null) g.fill(right - 1, top, right, bottom, NETHER_AREA_EDGE);
				if (other.get(cx, cz - 1) == null) g.fill(left, top, right, top + 1, NETHER_AREA_EDGE);
				if (other.get(cx, cz + 1) == null) g.fill(left, bottom - 1, right, bottom, NETHER_AREA_EDGE);
			}
		}
		g.pose().popMatrix();
	}

	/**
	 * The other dimension's markers, faded, where they'd be on this side (portals a little brighter, since they're
	 * what the overlay is for). Returns the one under the mouse, unless one of this dimension's markers is.
	 */
	private @Nullable Marker drawPartnerMarkers(GuiGraphicsExtractor g, AtlasStorage storage, Identifier dimension,
			List<Marker> own, double mouseBookX, double mouseBookY) {
		Identifier partner = PortalOverlay.partner(dimension);
		if (partner == null) return null;
		double factor = PortalOverlay.factor(dimension);
		float scale = markerScale() * 0.85F;
		Marker hovered = null;
		if (mode == Mode.NORMAL && inMap(mouseBookX, mouseBookY) && markerAt(own, mouseBookX, mouseBookY) == null) {
			double bestDistance = 12 * scale;
			for (Marker m : storage.getMarkers(partner)) {
				double d = Math.hypot(worldToBookX((m.x() + 0.5) * factor) - mouseBookX, worldToBookY((m.z() + 0.5) * factor) - mouseBookY);
				if (d < bestDistance) {
					hovered = m;
					bestDistance = d;
				}
			}
		}
		for (Marker marker : storage.getMarkers(partner)) {
			double mx = worldToBookX((marker.x() + 0.5) * factor);
			double my = worldToBookY((marker.z() + 0.5) * factor);
			if (mx < MAP_X - 40 || mx > MAP_X + mapW + 40 || my < MAP_Y - 40 || my > MAP_Y + mapH + 40) continue;
			float brightness = marker == hovered ? 0.85F : isPortal(marker) ? 0.65F : 0.5F;
			MarkerTextures.get(marker.icon()).draw(g, (float) mx, (float) my, scale, marker.colored(), brightness);
		}
		return hovered;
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
		Component where = Component.translatable(PortalOverlay.OVERWORLD.equals(partner)
			? "gui.parchment_atlas.dimension.overworld" : "gui.parchment_atlas.dimension.nether");
		lines.add(Component.translatable("gui.parchment_atlas.portal_overlay.marker_there", where, marker.x(), marker.z())
			.withColor(Theme.tooltipSoft()).getVisualOrderText());
		lines.add(Component.translatable("gui.parchment_atlas.portal_overlay.marker_here",
			Mth.floor(marker.x() * factor), Mth.floor(marker.z() * factor)).withColor(Theme.tooltipSoft()).getVisualOrderText());
		return lines;
	}

	/** Offsets (x, z pairs) into a columns x rows grid, nearest the center first. */
	private static int[] centerFirstOrder(int columns, int rows) {
		Integer[] cells = new Integer[columns * rows];
		for (int i = 0; i < cells.length; i++) cells[i] = i;
		double cx = (columns - 1) / 2.0, cz = (rows - 1) / 2.0;
		java.util.Arrays.sort(cells, Comparator.comparingDouble(c -> Math.hypot(c % columns - cx, c / columns - cz)));
		int[] order = new int[cells.length * 2];
		for (int i = 0; i < cells.length; i++) {
			order[2 * i] = cells[i] % columns;
			order[2 * i + 1] = cells[i] / columns;
		}
		return order;
	}

	/** Draws markers in view; returns the one under the cursor, if any. */
	/** Markers drawn as one icon with a count because they'd overlap (as of the last frame), and their members' ids. */
	private record MarkerGroup(List<Marker> members, double x, double y) {
	}

	private List<MarkerGroup> markerGroups = List.of();
	private Set<java.util.UUID> groupedIds = Set.of();

	/** Names show under markers always, or once zoomed in past the default, per the Marker Labels setting. */
	private boolean labelsShown() {
		int setting = AtlasConfig.get().markerLabels;
		return setting == 2 || setting == 1 && zoom > DEFAULT_ZOOM;
	}

	private @Nullable MarkerGroup groupAt(double bx, double by) {
		for (MarkerGroup group : markerGroups) {
			double[] box = countBadgeBox(group.members().size());
			if (bx >= group.x() + box[0] - 2 && bx < group.x() + box[2] + 2 && by >= group.y() + box[1] - 2 && by < group.y() + box[3] + 2) return group;
		}
		return null;
	}

	private @Nullable Marker drawMarkers(GuiGraphicsExtractor g, List<Marker> markers, double mouseBookX, double mouseBookY) {
		Marker hovered = inMap(mouseBookX, mouseBookY) ? markerAt(markers, mouseBookX, mouseBookY) : null;
		float scale = markerScale();
		// Where each visible marker is drawn; the one being dragged follows the cursor.
		List<Marker> visible = new ArrayList<>();
		List<double[]> positions = new ArrayList<>();
		for (Marker marker : markers) {
			boolean moving = movingMarker && pressedMarker != null && marker.id().equals(pressedMarker.id());
			double mx = worldToBookX((moving ? moveX : marker.x()) + 0.5);
			double my = worldToBookY((moving ? moveZ : marker.z()) + 0.5);
			if (mx < MAP_X - 40 || mx > MAP_X + mapW + 40 || my < MAP_Y - 40 || my > MAP_Y + mapH + 40) continue;
			visible.add(marker);
			positions.add(new double[]{mx, my});
		}
		// Overlapping markers become one icon with a count, except at the closest zoom (where they can't be spread
		// out any further) and for the marker being dragged or highlighted from the list.
		List<int[]> groups;
		boolean grouping = zoom < ZOOM_LEVELS.length - 1;
		List<Integer> loose = new ArrayList<>(), groupable = new ArrayList<>();
		for (int i = 0; i < visible.size(); i++) {
			Marker m = visible.get(i);
			boolean special = m == highlighted || movingMarker && pressedMarker != null && m.id().equals(pressedMarker.id());
			(grouping && !special ? groupable : loose).add(i);
		}
		double[] xs = new double[groupable.size()], ys = new double[groupable.size()];
		for (int i = 0; i < groupable.size(); i++) {
			xs[i] = positions.get(groupable.get(i))[0];
			ys[i] = positions.get(groupable.get(i))[1];
		}
		// Icons reach about 9 texture pixels from their middle, plus their 2-pixel paper halo. A group keeps half an
		// icon clear round it, so a marker left out of it never looks like it was meant to be in it.
		groups = MarkerGroups.group(xs, ys, 11 * scale, 8 * scale, this::countBadgeBox);
		List<MarkerGroup> newGroups = new ArrayList<>();
		Set<java.util.UUID> newGroupedIds = new java.util.HashSet<>();
		List<Integer> singles = new ArrayList<>(loose);
		for (int[] group : groups) {
			if (group.length == 1) {
				singles.add(groupable.get(group[0]));
				continue;
			}
			List<Marker> members = new ArrayList<>();
			for (int k : group) {
				members.add(visible.get(groupable.get(k)));
				newGroupedIds.add(visible.get(groupable.get(k)).id());
			}
			// Drawn at the middle of its markers, which is where grouping measured it from.
			double[] at = MarkerGroups.center(group, xs, ys);
			newGroups.add(new MarkerGroup(members, at[0], at[1]));
		}
		markerGroups = newGroups;
		groupedIds = newGroupedIds;
		MarkerGroup hoveredGroup = hovered == null && inMap(mouseBookX, mouseBookY) ? groupAt(mouseBookX, mouseBookY) : null;

		// Paper halos first, all of them, so one icon's halo never covers its neighbour.
		int halo = Theme.halo() & 0xFFFFFF | 0xD0 << 24;
		for (int i : singles) {
			Marker marker = visible.get(i);
			MarkerTextures.get(marker.icon()).drawHalo(g, (float) positions.get(i)[0], (float) positions.get(i)[1], scale, marker.colored(), halo);
		}
		for (int i : singles) {
			Marker marker = visible.get(i);
			double mx = positions.get(i)[0], my = positions.get(i)[1];
			float brightness = marker == hovered ? 0.85F : 1.0F;
			if (marker.task() == Marker.Task.DONE) brightness *= 0.6F;
			MarkerTextures.get(marker.icon()).draw(g, (float) mx, (float) my, scale, marker.colored(), brightness);
			if (marker.isTodo()) drawTaskBadge(g, mx + 5 * scale, my - 13 * scale, marker.task());
			if (marker == highlighted) drawRing(g, mx, my, 14 * scale + 3);
		}
		// A group is just its count, so no one member's icon looks like a marker left beside it.
		for (MarkerGroup group : markerGroups) drawCountBadge(g, group.x(), group.y(), group.members().size(), group == hoveredGroup);
		// Names last, so no icon covers them.
		if (labelsShown()) {
			for (int i : singles) {
				Marker marker = visible.get(i);
				if (marker.label().isBlank()) continue;
				drawMarkerLabel(g, marker, positions.get(i)[0], positions.get(i)[1] + 10 * scale + 1);
			}
		}
		hoveredMarkerGroup = hoveredGroup;
		return hovered;
	}

	private @Nullable MarkerGroup hoveredMarkerGroup;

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

	private List<FormattedCharSequence> groupTooltip(MarkerGroup group) {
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
	private void openGroup(MarkerGroup group) {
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
		if (on != null) openRowMenu(on, dimension, bx, by);
		else openSpotMenu(dimension, bx, by);
		menuSelected = 0;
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

	/**
	 * Ink ticks with lettered coordinates along the map's top and left edges (beside the list when it's open), every
	 * round number of blocks that keeps them well apart at this zoom. Corners stay clear for the compass, the scale
	 * bar and the notice strip.
	 */
	private void drawEdgeTicks(GuiGraphicsExtractor g) {
		double ppb = pixelsPerBlock();
		long step = MapText.tickStep(ppb, 64);
		int left = listOpen ? listX() + listW() : MAP_X;
		int halo = Theme.halo(), ink = Theme.ink(), soft = Theme.inkSoft();
		// Along the top: x coordinates.
		long firstX = Math.floorDiv((long) Math.ceil(bookToWorldX(left)), step) * step;
		for (long wx = firstX; ; wx += step) {
			int x = (int) Math.round(worldToBookX(wx));
			if (x > MAP_X + mapW - ROSE_INSET - 36) break;
			if (x < left + 22) continue;
			g.fill(x - 1, MAP_Y, x + 2, MAP_Y + 5, halo);
			g.fill(x, MAP_Y, x + 1, MAP_Y + 4, ink);
			drawTickLabel(g, formatBlocks(wx), x + 0.5, MAP_Y + 7, true, soft);
		}
		// Down the left: z coordinates.
		long firstZ = Math.floorDiv((long) Math.ceil(bookToWorldZ(MAP_Y)), step) * step;
		for (long wz = firstZ; ; wz += step) {
			int y = (int) Math.round(worldToBookY(wz));
			if (y > MAP_Y + mapH - 34) break;
			if (y < MAP_Y + 22) continue;
			g.fill(left, y - 1, left + 5, y + 2, halo);
			g.fill(left, y, left + 4, y + 1, ink);
			drawTickLabel(g, formatBlocks(wz), left + 7, y - 4, false, soft);
		}
	}

	/** A tick's number: lettered when Map Lettering is on, otherwise in the game's font on a parchment backing. */
	private void drawTickLabel(GuiGraphicsExtractor g, String text, double x, int top, boolean centered, int color) {
		if (centered ? MapLabels.draw(g, text, x, top, color) : MapLabels.drawAt(g, text, x, top, color)) return;
		Component label = Component.literal(text);
		int w = font.width(label), x0 = (int) Math.round(centered ? x - w / 2.0 : x);
		g.fill(x0 - 2, top - 1, x0 + w + 1, top + 9, Theme.labelBacking());
		g.text(font, label, x0, top, color, false);
	}

	/**
	 * An ink compass rose in the map's top-right corner, north point in red, on a faint paper disc so it reads over
	 * the map. North is always up on the atlas, so it never turns.
	 */
	private void drawCompass(GuiGraphicsExtractor g) {
		int cx = MAP_X + mapW - ROSE_INSET, cy = MAP_Y + ROSE_INSET + 4;
		int disc = Theme.halo() & 0xFFFFFF | 0x90 << 24, radius = ROSE / 2 + 3;
		for (int dy = -radius; dy <= radius; dy++) {
			int half = (int) Math.round(Math.sqrt(radius * radius - dy * dy + 0.25));
			g.fill(cx - half, cy + dy, cx + half + 1, cy + dy + 1, disc);
		}
		g.blit(RenderPipelines.GUI_TEXTURED, Theme.texture(COMPASS_ROSE, Theme.Kind.INK), cx - ROSE / 2, cy - ROSE / 2, 0.0F, 0.0F, ROSE, ROSE, ROSE, ROSE);
		int top = cy - ROSE / 2 - 10;
		if (!MapLabels.draw(g, "N", cx + 0.5, top, Theme.ink())) {
			Component n = Component.literal("N");
			g.text(font, n, cx + 1 - font.width(n) / 2, top - 1, Theme.ink(), false);
		}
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

	// ---- scale bar and ruler --------------------------------------------------------------------------------------

	/** A length in blocks of the form 1, 2 or 5 x 10^n that is 40-100 book pixels long at the current zoom. */
	static int scaleBarBlocks(double pixelsPerBlock) {
		int[] nice = {1, 2, 5};
		long magnitude = 1;
		while (true) {
			for (int n : nice) {
				long blocks = n * magnitude;
				if (blocks * pixelsPerBlock >= 40) return (int) blocks;
			}
			magnitude *= 10;
		}
	}

	private int scaleBarX() {
		return listOpen ? listX() + listW() + 8 : MAP_X + 10;
	}

	private Component scaleBarLabel() {
		return Component.translatable("gui.parchment_atlas.blocks", formatBlocks(scaleBarBlocks(pixelsPerBlock())));
	}

	/** The right edge of the scale bar's backing, in book pixels. */
	private int scaleBarRight() {
		int length = (int) Math.round(scaleBarBlocks(pixelsPerBlock()) * pixelsPerBlock());
		return scaleBarX() + Math.max(length, font.width(scaleBarLabel())) + 3;
	}

	private void drawScaleBar(GuiGraphicsExtractor g) {
		int blocks = scaleBarBlocks(pixelsPerBlock());
		int length = (int) Math.round(blocks * pixelsPerBlock());
		int x0 = scaleBarX(), y = MAP_Y + mapH - 10;
		Component label = scaleBarLabel();
		String text = label.getString();
		if (MapLabels.letters(text)) {
			// Lettered like the marker names: the bar and its ends get the same paper halo as the letters.
			int halo = Theme.halo();
			g.fill(x0 - 2, y - 1, x0 + length + 2, y + 2, halo);
			g.fill(x0 - 1, y - 2, x0 + length + 1, y + 3, halo);
			g.fill(x0 - 2, y - 4, x0 + 3, y + 2, halo);
			g.fill(x0 + length - 3, y - 4, x0 + length + 2, y + 2, halo);
			g.fill(x0 + length / 2 - 1, y - 3, x0 + length / 2 + 2, y + 1, halo);
			g.fill(x0, y, x0 + length, y + 1, Theme.ink());
			g.fill(x0, y - 3, x0 + 1, y + 2, Theme.ink());
			g.fill(x0 + length - 1, y - 3, x0 + length, y + 2, Theme.ink());
			g.fill(x0 + length / 2, y - 2, x0 + length / 2 + 1, y + 1, Theme.ink());
			MapLabels.drawAt(g, text, x0, y - 11, Theme.ink());
			return;
		}
		// Parchment backing so the bar stays readable over dark forests and oceans.
		g.fill(x0 - 3, y - 13, scaleBarRight(), y + 5, Theme.labelBacking());
		g.fill(x0, y, x0 + length, y + 1, Theme.ink());
		g.fill(x0, y - 3, x0 + 1, y + 2, Theme.ink());
		g.fill(x0 + length - 1, y - 3, x0 + length, y + 2, Theme.ink());
		g.fill(x0 + length / 2, y - 2, x0 + length / 2 + 1, y + 1, Theme.ink());
		g.text(font, label, x0, y - 11, Theme.ink(), false);
	}

	private static String formatBlocks(long blocks) {
		return String.format(Locale.ROOT, "%,d", blocks);
	}

	private Component rulerText() {
		long dx = Math.round(rulerBX - rulerAX), dz = Math.round(rulerBZ - rulerAZ);
		long distance = Math.round(Math.hypot(dx, dz));
		return Component.translatable("gui.parchment_atlas.ruler_reading", formatBlocks(distance), formatBlocks(distance / 16),
			formatBlocks(Math.abs(dx)), formatBlocks(Math.abs(dz)));
	}

	/** A dotted line between the two ruler points, with both ends marked. */
	private void drawRuler(GuiGraphicsExtractor g) {
		// Drawn in whole pixels counted from the map's grid, so the dots and ends move with the map, not in steps.
		float gridX = mapGridX(), gridY = mapGridY();
		g.pose().pushMatrix();
		g.pose().translate(gridX, gridY);
		double ax = worldToBookX(rulerAX) - gridX, ay = worldToBookY(rulerAZ) - gridY;
		double bx = worldToBookX(rulerBX) - gridX, by = worldToBookY(rulerBZ) - gridY;
		double length = Math.hypot(bx - ax, by - ay);
		int dots = (int) Math.min(2000, length / 3);
		// Each dot sits on a halo square, so the line shows over water, forests and anything else.
		for (int pass = 0; pass < 2; pass++) {
			for (int i = 0; i <= dots; i++) {
				double t = dots == 0 ? 0 : i / (double) dots;
				int x = (int) Math.round(ax + (bx - ax) * t), y = (int) Math.round(ay + (by - ay) * t);
				if (pass == 0) g.fill(x - 1, y - 1, x + 3, y + 3, Theme.halo());
				else g.fill(x, y, x + 2, y + 2, Theme.accent());
			}
		}
		for (double[] p : new double[][]{{ax, ay}, {bx, by}}) {
			int x = (int) Math.round(p[0]), y = (int) Math.round(p[1]);
			g.fill(x - 3, y - 3, x + 5, y + 5, Theme.halo());
			g.fill(x - 2, y - 2, x + 4, y + 4, Theme.ink());
			g.fill(x - 1, y - 1, x + 3, y + 3, Theme.accent());
		}
		if (length > 30) {
			Component label = Component.translatable("gui.parchment_atlas.blocks", formatBlocks(Math.round(Math.hypot(rulerBX - rulerAX, rulerBZ - rulerAZ))));
			int lx = (int) Math.round((ax + bx) / 2) - font.width(label) / 2, ly = (int) Math.round((ay + by) / 2) - 12;
			g.fill(lx - 2, ly - 2, lx + font.width(label) + 2, ly + 9, Theme.labelBacking());
			g.text(font, label, lx, ly, Theme.ink(), false);
		}
		g.pose().popMatrix();
	}

	// ---- marker list ----------------------------------------------------------------------------------------------

	private enum ListTab { MARKERS, TODO, BIOMES }

	private static ListTab listTab = ListTab.MARKERS;

	// Biome finder: built in the background from the shown map, rebuilt as you explore (at most every few seconds).
	private static final Set<Identifier> NOT_BIOMES = Set.of(ChunkScanner.END_VOID, ChunkScanner.EMPTY);
	private static final long BIOME_FINDER_REFRESH_MILLIS = 3000;
	private @Nullable BiomeFinder biomeFinder;
	private @Nullable DimensionAtlas biomeFinderAtlas;
	private @Nullable CompletableFuture<BiomeFinder> biomeFinderBuild;
	private long biomeFinderStarted;
	private List<BiomeFinder.Result> biomeEntries = List.of();
	private @Nullable BiomeFinder biomeEntriesFinder;
	private String biomeEntriesQuery = "";
	private double biomeEntriesX = Double.NaN, biomeEntriesZ = Double.NaN;
	/** The biome row last clicked, and which of its areas (nearest first, as of the first click) it jumped to. */
	private @Nullable Identifier biomeCycle;
	private List<int[]> biomeCycleTargets = List.of();
	private int biomeCycleIndex;

	private int listSize() {
		return listTab == ListTab.BIOMES ? biomeEntries.size() : listEntries.size();
	}

	/** Distances in the list are from you, or from the middle of the map when it shows another dimension. */
	private double[] listOrigin() {
		LocalPlayer player = minecraft.player;
		return player != null && viewingOwnDimension() ? new double[]{player.getX(), player.getZ()} : new double[]{centerX, centerZ};
	}

	private void refreshList(List<Marker> markers, DimensionAtlas atlas) {
		String query = searchBox == null ? "" : searchBox.getValue().strip().toLowerCase(Locale.ROOT);
		double[] origin = listOrigin();
		if (listTab == ListTab.BIOMES) {
			updateBiomeFinder(atlas);
			// Sorting walks every chunk of every biome, so only redo it when something it depends on changed.
			boolean moved = Double.isNaN(biomeEntriesX) || Math.hypot(origin[0] - biomeEntriesX, origin[1] - biomeEntriesZ) > 16;
			if (biomeFinder != biomeEntriesFinder || moved || !query.equals(biomeEntriesQuery)) {
				List<BiomeFinder.Result> entries = new ArrayList<>();
				if (biomeFinder != null) {
					for (BiomeFinder.Result r : biomeFinder.nearest(origin[0], origin[1])) {
						if (query.isEmpty() || biomeName(r.biome()).getString().toLowerCase(Locale.ROOT).contains(query)) entries.add(r);
					}
				}
				biomeEntries = entries;
				biomeEntriesFinder = biomeFinder;
				biomeEntriesQuery = query;
				biomeEntriesX = origin[0];
				biomeEntriesZ = origin[1];
			}
		} else {
			List<Marker> entries = new ArrayList<>();
			for (Marker m : markers) {
				if (listTab == ListTab.TODO && !m.isTodo()) continue;
				if (matches(m, query)) entries.add(m);
			}
			Comparator<Marker> byDistance = Comparator.comparingDouble(m -> Math.hypot(m.x() - origin[0], m.z() - origin[1]));
			Comparator<Marker> openFirst = Comparator.comparingInt(m -> m.task() == Marker.Task.DONE ? 1 : 0);
			// To-dos: open ones first, nearest first; done ones after.
			entries.sort(listTab == ListTab.TODO ? openFirst.thenComparing(byDistance) : byDistance);
			List<Identifier> dims = new ArrayList<>(java.util.Collections.nCopies(entries.size(), viewedDimension()));
			// A search, and the To-do tab, also list other dimensions' markers, after this one's.
			AtlasStorage storage = ParchmentAtlas.storage();
			if (storage != null && (listTab == ListTab.TODO || !query.isEmpty())) {
				for (Identifier other : storage.mappedDimensions()) {
					if (other.equals(viewedDimension())) continue;
					List<Marker> found = new ArrayList<>();
					for (Marker m : storage.getMarkers(other)) {
						if (listTab == ListTab.TODO && !m.isTodo()) continue;
						if (matches(m, query)) found.add(m);
					}
					found.sort(listTab == ListTab.TODO ? openFirst.thenComparing(MarkerSortName.INSTANCE) : MarkerSortName.INSTANCE);
					entries.addAll(found);
					dims.addAll(java.util.Collections.nCopies(found.size(), other));
				}
			}
			listEntries = entries;
			listEntryDims = dims;
		}
		listScroll = Mth.clamp(listScroll, 0, Math.max(0, listSize() - listVisibleRows()));
		if (!query.equals(listSelectedQuery)) {
			listSelected = -1;
			listSelectedQuery = query;
		}
		if (listSelected >= listSize()) listSelected = listSize() - 1;
	}

	private void updateBiomeFinder(DimensionAtlas atlas) {
		if (biomeFinderBuild != null) {
			if (!biomeFinderBuild.isDone()) return;
			try {
				BiomeFinder built = biomeFinderBuild.getNow(null);
				if (built != null && atlas == biomeFinderAtlas) biomeFinder = built;
			} catch (Exception e) {
				ParchmentAtlas.LOGGER.error("[Parchment Atlas] Couldn't list the explored biomes", e);
			}
			biomeFinderBuild = null;
		}
		if (atlas != biomeFinderAtlas) biomeFinder = null;
		if (biomeFinder != null && biomeFinder.version() == atlas.version()) return;
		long now = System.currentTimeMillis();
		if (biomeFinder != null && now - biomeFinderStarted < BIOME_FINDER_REFRESH_MILLIS) return;
		biomeFinderAtlas = atlas;
		biomeFinderStarted = now;
		BiomeFinder.Collected chunks = BiomeFinder.collect(atlas, NOT_BIOMES);
		biomeFinderBuild = CompletableFuture.supplyAsync(chunks::split);
	}

	private void setListTab(ListTab tab) {
		if (tab == listTab) return;
		listTab = tab;
		listScroll = 0;
		listSelected = -1;
		biomeCycle = null;
	}

	private static String displayName(Marker m) {
		Component label = m.labelComponent();
		return label != null ? label.getString() : MarkerTextures.get(m.icon()).displayName().getString();
	}

	/** Moves the keyboard-picked row, scrolling it into view. */
	private void moveListSelection(int delta) {
		if (listSize() == 0) return;
		listSelected = listSelected < 0 ? (delta > 0 ? 0 : listSize() - 1) : Mth.clamp(listSelected + delta, 0, listSize() - 1);
		int rows = listVisibleRows();
		if (listSelected < listScroll) listScroll = listSelected;
		else if (listSelected >= listScroll + rows) listScroll = listSelected - rows + 1;
	}

	/** Enter on a list row: go there; with Shift, open its actions menu (markers) next to the row. */
	private void activateListRow(int index, boolean shift) {
		if (index < 0 || index >= listSize()) return;
		if (listTab == ListTab.BIOMES) {
			jumpToBiome(biomeEntries.get(index));
			return;
		}
		Marker m = listEntries.get(index);
		Identifier dim = index < listEntryDims.size() ? listEntryDims.get(index) : viewedDimension();
		if (dim == null) return;
		if (shift) {
			int rowY = listY() + LIST_HEADER_H + (index - listScroll) * LIST_ROW_H + LIST_ROW_H / 2;
			openRowMenu(m, dim, listX() + listW() - 24, rowY);
			menuSelected = 0;
		} else {
			goToMarker(m, dim);
		}
	}

	private void cycleListTab(int direction) {
		ListTab[] tabs = ListTab.values();
		setListTab(tabs[Math.floorMod(listTab.ordinal() + direction, tabs.length)]);
	}

	/** Opens the list (if closed) with the cursor in its search box. */
	private void focusSearch() {
		if (!listOpen) clickBookmark(Bookmark.LIST);
		if (searchBox == null) return;
		setFocused(searchBox);
		searchBox.setFocused(true);
	}

	/** Index of the list row under a point, or -1. */
	private int listRowIndex(double bx, double by) {
		if (!inList(bx, by) || by < listY() + LIST_HEADER_H) return -1;
		int row = (int) Math.floor((by - listY() - LIST_HEADER_H) / LIST_ROW_H);
		if (row < 0 || row >= listVisibleRows()) return -1;
		int index = listScroll + row;
		return index < listSize() ? index : -1;
	}

	/** Markers from other dimensions sort by name (distance means nothing across dimensions). */
	private enum MarkerSortName implements Comparator<Marker> {
		INSTANCE;

		@Override
		public int compare(Marker a, Marker b) {
			return displayName(a).compareToIgnoreCase(displayName(b));
		}
	}

	/** The dimension of the list row under a point (the shown one if none). */
	private @Nullable Identifier listRowDimension(double bx, double by) {
		int index = listTab == ListTab.BIOMES ? -1 : listRowIndex(bx, by);
		return index < 0 || index >= listEntryDims.size() ? viewedDimension() : listEntryDims.get(index);
	}

	private @Nullable Marker listRowAt(double bx, double by) {
		if (listTab == ListTab.BIOMES) return null;
		int index = listRowIndex(bx, by);
		return index < 0 ? null : listEntries.get(index);
	}

	private BiomeFinder.@Nullable Result biomeRowAt(double bx, double by) {
		if (listTab != ListTab.BIOMES) return null;
		int index = listRowIndex(bx, by);
		return index < 0 ? null : biomeEntries.get(index);
	}

	private @Nullable ListTab listTabAt(double bx, double by) {
		if (!inList(bx, by) || by >= listY() + LIST_TABS_H) return null;
		int i = Mth.clamp((int) ((bx - listX()) * 3 / listW()), 0, 2);
		return ListTab.values()[i];
	}

	/** Jumps to the nearest area of a biome; clicking the same biome again goes to the next nearest, and so on. */
	private void jumpToBiome(BiomeFinder.Result result) {
		if (result.biome().equals(biomeCycle) && !biomeCycleTargets.isEmpty()) {
			biomeCycleIndex = (biomeCycleIndex + 1) % biomeCycleTargets.size();
		} else {
			biomeCycle = result.biome();
			biomeCycleTargets = result.targets();
			biomeCycleIndex = 0;
		}
		int[] target = biomeCycleTargets.get(biomeCycleIndex);
		centerOn(target[0], target[1]);
	}

	private List<FormattedCharSequence> biomeTooltip(BiomeFinder.Result r) {
		List<FormattedCharSequence> lines = new ArrayList<>();
		lines.add(biomeName(r.biome()).getVisualOrderText());
		lines.add(Component.translatable(r.areas().size() == 1 ? "gui.parchment_atlas.list.biome_chunks_one_area" : "gui.parchment_atlas.list.biome_chunks",
			formatBlocks(r.chunkCount()), r.areas().size()).withColor(Theme.tooltipSoft()).getVisualOrderText());
		if (r.biome().equals(biomeCycle) && biomeCycleTargets.size() > 1) {
			lines.add(Component.translatable("gui.parchment_atlas.list.biome_area", biomeCycleIndex + 1, biomeCycleTargets.size()).withColor(Theme.tooltipSoft()).getVisualOrderText());
		}
		lines.add(Component.translatable(r.areas().size() == 1 ? "gui.parchment_atlas.list.biome_click_one" : "gui.parchment_atlas.list.biome_click")
			.withColor(Theme.tooltipSoft()).getVisualOrderText());
		return lines;
	}

	/** Shades every explored chunk (or zoomed-out tile) of a biome, for the hovered row in the biome list. */
	private void drawBiomeHighlight(GuiGraphicsExtractor g, Identifier biome) {
		BiomeFinder finder = biomeFinder;
		if (finder == null) return;
		int step = tileChunks(), shift = Integer.numberOfTrailingZeros(step);
		int minCX = Mth.floor(bookToWorldX(MAP_X)) >> 4, maxCX = Mth.floor(bookToWorldX(MAP_X + mapW)) >> 4;
		int minCZ = Mth.floor(bookToWorldZ(MAP_Y)) >> 4, maxCZ = Mth.floor(bookToWorldZ(MAP_Y + mapH)) >> 4;
		int color = (Theme.accent() & 0xFFFFFF) | 0x70000000;
		LongOpenHashSet drawn = new LongOpenHashSet();
		int budget = 8000;
		float gridX = mapGridX(), gridY = mapGridY();
		g.pose().pushMatrix();
		g.pose().translate(gridX, gridY);
		areas:
		for (BiomeFinder.Area area : finder.areas(biome)) {
			for (long c : area.chunks()) {
				int cx = (int) (c >> 32), cz = (int) c;
				if (cx < minCX || cx > maxCX || cz < minCZ || cz > maxCZ) continue;
				int tx = cx >> shift, tz = cz >> shift;
				if (!drawn.add(DimensionAtlas.pack(tx, tz))) continue;
				int left = (int) Math.round(worldToBookX((double) (tx << shift) * 16) - gridX);
				int right = (int) Math.round(worldToBookX((double) ((tx + 1) << shift) * 16) - gridX);
				int top = (int) Math.round(worldToBookY((double) (tz << shift) * 16) - gridY);
				int bottom = (int) Math.round(worldToBookY((double) ((tz + 1) << shift) * 16) - gridY);
				g.fill(left, top, right, bottom, color);
				if (--budget == 0) break areas;
			}
		}
		g.pose().popMatrix();
	}

	// ---- to-do markers ----------------------------------------------------------------------------------------------

	/** Open becomes done and done becomes open; markers that aren't to-dos are left alone. */
	private void toggleTask(AtlasStorage storage, Identifier dimension, Marker marker) {
		if (!marker.isTodo()) return;
		storage.history().edit(storage, dimension, marker, marker.withTask(marker.task() == Marker.Task.OPEN ? Marker.Task.DONE : Marker.Task.OPEN));
	}

	/** A small checkbox (empty while open, checked when done) with its top-left corner at x, y. */
	private static void drawTaskBadge(GuiGraphicsExtractor g, double atX, double atY, Marker.Task task) {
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

	// ---- trails -----------------------------------------------------------------------------------------------------

	/**
	 * Dashed routes where you've walked in this dimension, with small arrowheads pointing the way you went; older
	 * sessions fainter. The trail reaches back as far as the Trail Length setting allows, measured in blocks walked
	 * from your latest step, and fades out toward that end. Every dash sits on a thin paper halo so the route reads
	 * over forest and water.
	 */
	private void drawTrails(GuiGraphicsExtractor g, AtlasStorage storage, Identifier dimension) {
		int setting = AtlasConfig.get().trails;
		if (setting == 0) return;
		double reach = Trails.reach(AtlasConfig.get().trailLength);
		List<Trails.Trip> trips = storage.trails().trips();
		int first = Math.max(0, setting == 1 ? trips.size() - 1 : 0);
		int base = AtlasConfig.get().trailColor == 0 ? Theme.ink() : Marker.COLORS[AtlasConfig.get().trailColor - 1];
		List<Stroke> strokes = new ArrayList<>();
		// Newest line first, adding up how far behind your latest step each line ends (walking in every dimension counts).
		double behind = 0;
		for (int t = trips.size() - 1; t >= first && behind < reach; t--) {
			int age = trips.size() - 1 - t;
			int alpha = age == 0 ? 0xE6 : age == 1 ? 0xA0 : 0x70;
			List<Trails.Line> lines = trips.get(t).lines();
			for (int l = lines.size() - 1; l >= 0 && behind < reach; l--) {
				Trails.Line line = lines.get(l);
				double length = line.length();
				if (line.dimension().equals(dimension)) addDashes(strokes, line, alpha, behind, length, reach);
				behind += length;
			}
		}
		// Halos first, all of them, so no halo covers another line's ink where trails cross.
		int dot = trailWidth(), halo = Theme.halo() & 0xFFFFFF, ink = base & 0xFFFFFF;
		for (Stroke stroke : strokes) drawStroke(g, stroke, dot, true, halo | (stroke.alpha() * 0xB0 / 255) << 24);
		for (Stroke stroke : strokes) drawStroke(g, stroke, dot, false, ink | stroke.alpha() << 24);
	}

	/** One dash of a trail, or one arm of an arrowhead: a straight stroke from (x, y), {@code length} long at {@code angle}. */
	private record Stroke(float x, float y, float angle, float length, int alpha) {
	}

	/** Trail line thickness in book pixels: thinner when zoomed far out, where a whole trip shrinks to a few pixels. */
	private int trailWidth() {
		return pixelsPerBlock() >= 0.5 ? 2 : 1;
	}

	private static void drawStroke(GuiGraphicsExtractor g, Stroke stroke, int dot, boolean halo, int color) {
		int length = Math.max(1, Math.round(stroke.length()));
		g.pose().pushMatrix();
		g.pose().translate(stroke.x(), stroke.y());
		g.pose().rotate(stroke.angle());
		g.pose().translate(0, -dot / 2.0F);
		if (halo) g.fill(-1, -1, length + 1, dot + 1, color);
		else g.fill(0, 0, length, dot, color);
		g.pose().popMatrix();
	}

	/**
	 * Adds one line's dashes and arrowheads. {@code endBehind} is how far (in blocks walked) the line's last point
	 * is behind your latest step; dashes fade with that distance, up to {@code reach}.
	 */
	private void addDashes(List<Stroke> out, Trails.Line line, int alpha, double endBehind, double lineLength, double reach) {
		if (line.size() < 2) return;
		int dot = trailWidth();
		final double dash = dot == 2 ? 5 : 3, period = dash + (dot == 2 ? 3 : 2), arrowEvery = 48;
		double left = MAP_X - 4, right = MAP_X + mapW + 4, top = MAP_Y - 4, bottom = MAP_Y + mapH + 4;
		double px = worldToBookX(line.x(0) + 0.5), py = worldToBookY(line.z(0) + 0.5);
		double along = 0; // distance drawn along the line so far, on screen
		double walked = 0; // blocks from the line's start to the current piece's start
		for (int i = 1; i < line.size(); i++) {
			double qx = worldToBookX(line.x(i) + 0.5), qy = worldToBookY(line.z(i) + 0.5);
			double blocks = Math.hypot(line.x(i) - line.x(i - 1), line.z(i) - line.z(i - 1));
			double startBehind = endBehind + lineLength - walked;
			walked += blocks;
			double length = Math.hypot(qx - px, qy - py);
			boolean offscreen = (px < left && qx < left) || (px > right && qx > right) || (py < top && qy < top) || (py > bottom && qy > bottom);
			boolean faded = startBehind - blocks >= reach; // even this piece's newer end is past the trail's reach
			if (!offscreen && !faded && length > 0) {
				float angle = (float) Math.atan2(qy - py, qx - px);
				double ux = (qx - px) / length, uy = (qy - py) / length;
				// Dashes keep their rhythm from one piece to the next.
				double d = -(along % period);
				for (; d < length; d += period) {
					double s0 = Math.max(0, d), s1 = Math.min(length, d + dash);
					if (s1 - s0 < 0.5) continue;
					int a = Math.round(alpha * Trails.fade(startBehind - blocks * (s0 + s1) / 2 / length, reach));
					if (a < 8) continue;
					out.add(new Stroke((float) (px + ux * s0), (float) (py + uy * s0), angle, (float) (s1 - s0), a));
				}
				// An arrowhead every so often, pointing the way you walked.
				if (dot == 2) {
					double next = arrowEvery - (along % arrowEvery);
					for (double k = next; k < length; k += arrowEvery) {
						int a = Math.round(alpha * Trails.fade(startBehind - blocks * k / length, reach));
						if (a < 8) continue;
						float tx = (float) (px + ux * k), ty = (float) (py + uy * k);
						out.add(new Stroke(tx, ty, angle + (float) (Math.PI * 0.75), 4, a));
						out.add(new Stroke(tx, ty, angle - (float) (Math.PI * 0.75), 4, a));
					}
				}
			}
			along += length;
			px = qx;
			py = qy;
		}
	}

	private void drawList(GuiGraphicsExtractor g, @Nullable Marker hoveredRow, BiomeFinder.@Nullable Result hoveredBiome, @Nullable ListTab hoveredTab,
			List<Marker> allMarkers) {
		int x = listX(), y = listY(), w = listW(), h = listH();
		g.fill(x - 1, y - 1, x + w + 1, y + h + 1, Theme.panelBorder());
		g.fill(x, y, x + w, y + h, Theme.panel());

		// Tabs: Markers | To-do (open count) | Biomes
		int open = 0;
		for (Marker m : allMarkers) if (m.task() == Marker.Task.OPEN) open++;
		for (ListTab tab : ListTab.values()) {
			int x0 = x + w * tab.ordinal() / 3, x1 = x + w * (tab.ordinal() + 1) / 3;
			if (tab == listTab || tab == hoveredTab) g.fill(x0, y, x1, y + LIST_TABS_H, Theme.hover());
			Component name = tab == ListTab.TODO && open > 0
				? Component.translatable("gui.parchment_atlas.list.tab.todo_count", open)
				: Component.translatable("gui.parchment_atlas.list.tab." + tab.name().toLowerCase(Locale.ROOT));
			// Full ink on the open or hovered tab: the softer color is too faint on the hover tint.
			g.text(font, name, (x0 + x1 - font.width(name)) / 2, y + 3, tab == listTab || tab == hoveredTab ? Theme.ink() : Theme.inkSoft(), false);
		}
		g.fill(x, y + LIST_TABS_H, x + w, y + LIST_TABS_H + 1, Theme.panelBorder());
		// The search field's strip; its underline darkens while you type.
		int fy = y + LIST_TABS_H + 4;
		boolean typing = searchBox != null && searchBox.isFocused();
		g.fill(x + 4, fy, x + w - 4, fy + 14, Theme.hover());
		g.fill(x + 4, fy + 13, x + w - 4, fy + 14, typing ? Theme.ink() : Theme.panelBorder());

		int rows = listVisibleRows();
		boolean searching = searchBox != null && !searchBox.getValue().isBlank();
		if (listSize() == 0) {
			String key = typedCoordinates() != null ? "gui.parchment_atlas.list.go_to_hint" : searching ? switch (listTab) {
				case MARKERS -> "gui.parchment_atlas.list.no_match";
				case TODO -> "gui.parchment_atlas.list.no_match_todo";
				case BIOMES -> "gui.parchment_atlas.list.no_match_biomes";
			} : switch (listTab) {
				case MARKERS -> "gui.parchment_atlas.list.empty";
				case TODO -> "gui.parchment_atlas.list.todo_empty";
				case BIOMES -> biomeFinder == null ? "gui.parchment_atlas.list.biomes_loading" : "gui.parchment_atlas.list.biomes_empty";
			};
			int ty = y + LIST_HEADER_H + 4;
			int[] typed = typedCoordinates();
			Component emptyText = typed != null ? typedHint(typed) : Component.translatable(key);
			for (FormattedCharSequence line : font.split(emptyText, w - 12)) {
				g.text(font, line, x + 6, ty, Theme.inkSoft(), false);
				ty += 10;
			}
		}
		double[] origin = listOrigin();
		for (int r = 0; r < rows && listScroll + r < listSize(); r++) {
			int ry = y + LIST_HEADER_H + r * LIST_ROW_H;
			if (listTab == ListTab.BIOMES) {
				BiomeFinder.Result b = biomeEntries.get(listScroll + r);
				boolean hovered = b == hoveredBiome;
				if (listScroll + r == listSelected) drawRowSelection(g, x, ry, w);
				else if (hovered) g.fill(x + 1, ry, x + w - 1, ry + LIST_ROW_H, Theme.hover());
				int color = BiomeTileProviders.colorFor(b.biome());
				g.fill(x + 6, ry + 5, x + 18, ry + 15, Theme.inkSoft());
				g.fill(x + 7, ry + 6, x + 17, ry + 14, color == 0 ? BookRenderer.plainPaper() : ARGB.opaque(color));
				String distance = blocksText(Math.round(b.distance()));
				drawRowText(g, biomeName(b.biome()).getString(), distance, -1, x, ry, w, hovered || listScroll + r == listSelected, false);
				continue;
			}
			Marker m = listEntries.get(listScroll + r);
			if (listScroll + r == listSelected) drawRowSelection(g, x, ry, w);
			else if (m == hoveredRow) g.fill(x + 1, ry, x + w - 1, ry + LIST_ROW_H, Theme.hover());
			MarkerTexture t = MarkerTextures.get(m.icon());
			// Icons are drawn small within their 32px canvas, so show the canvas at 24px to keep the drawing legible.
			float s = 24.0F / Math.max(t.width(), t.height());
			t.draw(g, x + 12 - (t.offsetX() + t.width() / 2.0F) * s + 0.0F, ry + LIST_ROW_H / 2.0F - (t.offsetY() + t.height() / 2.0F) * s, s,
				m.colored(), m.task() == Marker.Task.DONE ? 0.55F : 1.0F);
			if (m.isTodo()) drawTaskBadge(g, x + 15, ry + 2, m.task());
			Identifier rowDim = listScroll + r < listEntryDims.size() ? listEntryDims.get(listScroll + r) : viewedDimension();
			boolean here = rowDim == null || rowDim.equals(viewedDimension());
			// An arrow after the distance when the marker is well above or below you.
			String distance = here
				? blocksText(Math.round(Math.hypot(m.x() - origin[0], m.z() - origin[1]))) + MarkerHeight.arrow(m, viewedDimension())
				: dimensionName(rowDim).getString();
			// An arrow shows which way it lies on the map (north is up), from you or from the map's middle.
			int direction = here ? MapText.direction(m.x() - origin[0], m.z() - origin[1]) : -1;
			drawRowText(g, displayName(m), m.note(), distance, direction, x, ry, w, m == hoveredRow || listScroll + r == listSelected, m.task() == Marker.Task.DONE);
		}
		// Scrollbar: drag the thumb, or click the track to jump there.
		if (listSize() > rows) {
			int trackY = y + LIST_HEADER_H, trackH = rows * LIST_ROW_H;
			int thumbH = scrollThumbH();
			int thumbY = trackY + (trackH - thumbH) * listScroll / Math.max(1, listSize() - rows);
			g.fill(x + w - 4, thumbY, x + w - 1, thumbY + thumbH, scrollDragging ? Theme.ink() : Theme.panelBorder());
		}
	}

	private int scrollThumbH() {
		int trackH = listVisibleRows() * LIST_ROW_H;
		return Math.max(8, trackH * listVisibleRows() / Math.max(1, listSize()));
	}

	/** Whether a point is on the list's scrollbar (a few pixels wider than drawn, so it's easy to grab). */
	private boolean onScrollbar(double bx, double by) {
		int trackY = listY() + LIST_HEADER_H;
		return listSize() > listVisibleRows() && bx >= listX() + listW() - 7 && bx < listX() + listW()
			&& by >= trackY && by < trackY + listVisibleRows() * LIST_ROW_H;
	}

	/** Scrolls so the thumb's middle sits at a point of the track. */
	private void scrollTo(double by) {
		int rows = listVisibleRows(), trackY = listY() + LIST_HEADER_H, trackH = rows * LIST_ROW_H, thumbH = scrollThumbH();
		double t = (by - trackY - thumbH / 2.0) / Math.max(1, trackH - thumbH);
		listScroll = Mth.clamp((int) Math.round(t * (listSize() - rows)), 0, Math.max(0, listSize() - rows));
	}

	/** The keyboard-picked row: tinted and outlined in ink, like the selected icon in the marker editor. */
	private static void drawRowSelection(GuiGraphicsExtractor g, int x, int ry, int w) {
		g.fill(x + 1, ry, x + w - 1, ry + LIST_ROW_H, Theme.selected());
		g.fill(x + 1, ry, x + w - 1, ry + 1, Theme.ink());
		g.fill(x + 1, ry + LIST_ROW_H - 1, x + w - 1, ry + LIST_ROW_H, Theme.ink());
		g.fill(x + 1, ry, x + 2, ry + LIST_ROW_H, Theme.ink());
		g.fill(x + w - 2, ry, x + w - 1, ry + LIST_ROW_H, Theme.ink());
	}

	/** "1,234 blocks", as the list writes distances (the same unit as tooltips and the scale bar). */
	private static String blocksText(long blocks) {
		return Component.translatable("gui.parchment_atlas.blocks", formatBlocks(blocks)).getString();
	}

	/**
	 * A row's name (shortened with "…" to fit, struck through when done) and its distance on the right, followed by
	 * an arrow toward it when direction is one of {@link MapText#direction}'s eight (-1 for none).
	 */
	private void drawRowText(GuiGraphicsExtractor g, String name, String distance, int direction, int x, int ry, int w, boolean hovered, boolean done) {
		drawRowText(g, name, "", distance, direction, x, ry, w, hovered, done);
	}

	/**
	 * A list row's name, then distance and direction. A marker with a note gets it on a second, smaller line under the
	 * name, after a little page mark, so it reads as a note and not as part of the name.
	 */
	private void drawRowText(GuiGraphicsExtractor g, String name, String note, String distance, int direction, int x, int ry, int w,
			boolean hovered, boolean done) {
		int arrowW = direction >= 0 ? ARROW + 3 : 0;
		int distanceW = font.width(distance) + arrowW;
		int maxNameW = w - 26 - distanceW - 8;
		boolean withNote = !note.isBlank();
		int nameY = withNote ? ry + 2 : ry + 6;
		name = fitText(name, maxNameW);
		int nameColor = done && !hovered ? Theme.inkSoft() : Theme.ink();
		int nameW = font.width(Component.literal(name));
		g.text(font, Component.literal(name), x + 24, nameY, nameColor, false);
		if (done) g.fill(x + 24, nameY + 4, x + 24 + nameW, nameY + 5, nameColor);
		// Full-strength ink on the hovered row: the hover tint would make the softer color too faint.
		int soft = hovered ? Theme.ink() : Theme.inkSoft();
		if (withNote) {
			int noteX = x + 24 + NOTE_MARK_W + 2, noteY = ry + 12;
			drawNoteMark(g, x + 24, noteY, soft);
			int room = (int) ((maxNameW - NOTE_MARK_W - 2) / NOTE_SCALE);
			g.pose().pushMatrix();
			g.pose().translate(noteX, noteY);
			g.pose().scale(NOTE_SCALE, NOTE_SCALE);
			g.text(font, Component.literal(fitText(note, room)).withStyle(ChatFormatting.ITALIC), 0, 0, soft, false);
			g.pose().popMatrix();
		}
		g.text(font, Component.literal(distance), x + w - 6 - distanceW, ry + 6, soft, false);
		if (direction >= 0) drawArrow(g, x + w - 6 - ARROW, ry + 6, direction, soft);
	}

	/** Notes in the list are drawn at three quarters of the font's size. */
	private static final float NOTE_SCALE = 0.75F;
	private static final int NOTE_MARK_W = 5;
	/** A tiny page with a folded corner, 5x6: marks a list row's second line as the marker's note. */
	private static final String[] NOTE_MARK = {"###. ", "#.##.", "#..##", "#.#.#", "#...#", "#####"};

	private static void drawNoteMark(GuiGraphicsExtractor g, int x, int y, int color) {
		for (int r = 0; r < NOTE_MARK.length; r++) {
			for (int c = 0; c < NOTE_MARK[r].length(); c++) {
				if (NOTE_MARK[r].charAt(c) == '#') g.fill(x + c, y + r, x + c + 1, y + r + 1, color);
			}
		}
	}

	private static final int ARROW = 7;

	/** Text shortened with "…" to fit a width in the game's font. */
	private String fitText(String text, int maxW) {
		if (font.width(Component.literal(text)) <= maxW) return text;
		while (text.length() > 1 && font.width(Component.literal(text + "…")) > maxW) text = text.substring(0, text.length() - 1);
		return text + "…";
	}

	/** Whether a marker matches the list's search: its name or its note contains it. */
	private boolean matches(Marker m, String query) {
		return query.isEmpty() || displayName(m).toLowerCase(Locale.ROOT).contains(query) || m.note().toLowerCase(Locale.ROOT).contains(query);
	}

	/** A small ink arrow (see {@link MapText#arrow}) with its top-left at (x, y). */
	private static void drawArrow(GuiGraphicsExtractor g, int x, int y, int direction, int color) {
		boolean[][] arrow = MapText.arrow(direction);
		for (int r = 0; r < ARROW; r++) {
			for (int c = 0; c < ARROW; c++) if (arrow[r][c]) g.fill(x + c, y + r, x + c + 1, y + r + 1, color);
		}
	}

	// ---- input ------------------------------------------------------------------------------------------------------

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double bx = toBookX(event.x()), by = toBookY(event.y());
		boolean left = event.button() == InputConstants.MOUSE_BUTTON_LEFT;

		// The search box handles its own clicks.
		if (listOpen && searchBox != null && searchBox.isMouseOver(event.x(), event.y())) {
			return super.mouseClicked(event, doubleClick);
		}
		// The "Use that atlas?" panel: its buttons take the click; the rest of it covers the map.
		if (matchShown() && inMatch(event.x(), event.y())) {
			keyboardFocus = false;
			super.mouseClicked(event, doubleClick);
			return true;
		}
		setFocused(null);

		if (rowMenu != null) {
			// A click picks a menu item; anywhere else just closes the menu.
			RowMenu menu = rowMenu;
			int item = left ? rowMenuItemAt(toBookX(event.x()), toBookY(event.y())) : -1;
			rowMenu = null;
			if (item >= 0) runMenuAction(menu, menu.actions().get(item));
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
		int zoomButton = left ? zoomButtonAt(bx, by) : 0;
		if (zoomButton != 0) {
			zoomStep(zoomButton);
			return true;
		}
		// The notice strip: an export notice opens the folder, an add/edit/delete notice undoes it.
		if (left && inNotice(bx, by) && noticeShown != null) {
			if (noticeShown == exportMessage && exportFolder != null) {
				OpenInSystem.open(exportFolder.toUri());
				return true;
			}
			Runnable click = noticeClick;
			if (noticeShown == undoMessage && click != null) {
				undoNoticeUntil = 0;
				click.run();
				return true;
			}
		}

		Bookmark bookmark = bookmarkAt(bx, by);
		if (bookmark != null && left) {
			if (bookmark == Bookmark.EXPORT && event.hasShiftDown()) startExport(true);
			else clickBookmark(bookmark);
			return true;
		}
		int tab = bookmark == null ? tabAt(bx, by) : -1;
		if (tab >= 0 && left) {
			List<Identifier> tabs = tabs();
			if (tab < tabs.size()) switchTo(tabs.get(tab));
			return true;
		}

		AtlasStorage storage = ParchmentAtlas.storage();
		ClientLevel level = minecraft.level;
		Identifier dimension = viewedDimension();
		if (storage == null || level == null || dimension == null) return super.mouseClicked(event, doubleClick);

		if (inList(bx, by)) {
			if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
				Marker row = listRowAt(bx, by);
				if (row != null) openRowMenu(row, listRowDimension(bx, by), bx, by);
				return true;
			}
			if (!left) return true;
			if (onScrollbar(bx, by)) {
				scrollDragging = true;
				scrollTo(by);
				return true;
			}
			// The search field's whole strip focuses it, not just the text line.
			if (by >= listY() + LIST_TABS_H + 4 && by < listY() + LIST_TABS_H + 18) {
				focusSearch();
				return true;
			}
			ListTab clickedTab = listTabAt(bx, by);
			if (clickedTab != null) {
				setListTab(clickedTab);
				return true;
			}
			BiomeFinder.Result biome = biomeRowAt(bx, by);
			if (biome != null) {
				jumpToBiome(biome);
				return true;
			}
			Marker row = listRowAt(bx, by);
			Identifier rowDim = listRowDimension(bx, by);
			if (row != null && rowDim != null) {
				if (event.hasShiftDown() && row.isTodo()) {
					toggleTask(storage, rowDim, row);
					return true;
				}
				goToMarker(row, rowDim);
				if (doubleClick) minecraft.gui.setScreen(new MarkerEditScreen(this, rowDim, row.x(), row.z(), row));
			}
			return true;
		}
		if (!inMap(bx, by)) return super.mouseClicked(event, doubleClick);

		if (event.button() == InputConstants.MOUSE_BUTTON_MIDDLE) {
			// Middle-click copies coordinates: a marker's if you're on one, else the spot under the cursor.
			Marker on = markersHidden ? null : markerAt(storage.getMarkers(dimension), bx, by);
			if (on != null) copyCoordinates(on.x(), on.z());
			else copyCoordinates(Mth.floor(bookToWorldX(bx)), Mth.floor(bookToWorldZ(by)));
			return true;
		}
		if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
			Marker on = mode == Mode.NORMAL && !markersHidden ? markerAt(storage.getMarkers(dimension), bx, by) : null;
			if (on != null) {
				openRowMenu(on, dimension, bx, by);
				return true;
			}
			if (mode == Mode.RULER) {
				// Right-click leaves the ruler, as Esc does.
				rulerVisible = false;
				rulerFollowing = false;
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

		Marker under = markersHidden ? null : markerAt(storage.getMarkers(dimension), bx, by);
		MarkerGroup group = under == null && !markersHidden && mode == Mode.NORMAL ? groupAt(bx, by) : null;
		if (group != null) {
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
				if (rulerFollowing) {
					// "Measure from here": this click sets the far end.
					rulerBX = bookToWorldX(bx);
					rulerBZ = bookToWorldZ(by);
					rulerFollowing = false;
					return true;
				}
				rulerAX = rulerBX = bookToWorldX(bx);
				rulerAZ = rulerBZ = bookToWorldZ(by);
				rulerVisible = true;
				rulerDragging = true;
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

	private void clickBookmark(Bookmark bookmark) {
		switch (bookmark) {
			case PLAYER -> returnToPlayer();
			case VISIBILITY -> markersHidden = !markersHidden;
			case LIST -> {
				listOpen = !listOpen;
				if (searchBox != null) {
					searchBox.visible = listOpen;
					if (!listOpen) setFocused(null);
				}
			}
			case RULER -> {
				if (mode == Mode.RULER) {
					mode = Mode.NORMAL;
					rulerVisible = false;
					rulerFollowing = false;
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
				if (result.file() != null) {
					exportFolder = result.file().getParent();
					exportMessage = Component.translatable("gui.parchment_atlas.export.done", result.file().getFileName().toString(), result.width(), result.height());
				} else {
					exportFolder = null;
					exportMessage = Component.translatable("gui.parchment_atlas.export.failed", String.valueOf(result.error()));
				}
				exportMessageUntil = System.currentTimeMillis() + Math.round((EXPORT_MESSAGE_MILLIS) * VanillaOptions.notificationTime());
			});
		if (!started) {
			exportFolder = null;
			exportMessage = Component.translatable("gui.parchment_atlas.export.nothing");
			exportMessageUntil = System.currentTimeMillis() + Math.round((EXPORT_MESSAGE_MILLIS) * VanillaOptions.notificationTime());
		}
	}

	private @Nullable Marker markerAt(List<Marker> markers, double bx, double by) {
		Marker best = null;
		double bestDistance = 12 * markerScale();
		for (Marker m : markers) {
			if (groupedIds.contains(m.id())) continue; // inside a group: clicking it zooms in instead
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
		scrollDragging = false;
		rulerDragging = false;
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
			if (scrollDragging) {
				scrollTo(toBookY(event.y()));
				return true;
			}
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
			if (rulerDragging) {
				rulerBX = bookToWorldX(toBookX(event.x()));
				rulerBZ = bookToWorldZ(toBookY(event.y()));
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
		if (inList(bx, by)) {
			listScroll = Mth.clamp(listScroll - (int) Math.signum(scrollY) * 2, 0, Math.max(0, listSize() - listVisibleRows()));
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
		if (rowMenu != null) {
			int count = rowMenu.actions().size();
			if (key == InputConstants.KEY_UP) menuSelected = menuSelected <= 0 ? count - 1 : menuSelected - 1;
			else if (key == InputConstants.KEY_DOWN) menuSelected = menuSelected < 0 || menuSelected >= count - 1 ? 0 : menuSelected + 1;
			else if (enter && menuSelected >= 0) {
				RowMenu menu = rowMenu;
				rowMenu = null;
				runMenuAction(menu, menu.actions().get(menuSelected));
			} else if (event.isEscape()) rowMenu = null;
			else return true; // other keys wait until the menu is closed
			return true;
		}
		// The "Use that atlas?" panel from the keyboard: Tab steps through its buttons, Enter or Space presses one.
		if (matchShown()) {
			List<InkButton> buttons = matchButtons();
			int at = buttons.indexOf(getFocused());
			if (key == InputConstants.KEY_TAB) {
				int next = at < 0 ? 0 : (at + (event.hasShiftDown() ? buttons.size() - 1 : 1)) % buttons.size();
				setFocused(buttons.get(next));
				keyboardFocus = true;
				return true;
			}
			if (at >= 0 && (enter || key == InputConstants.KEY_SPACE)) {
				InkButton b = buttons.get(at);
				if (b == matchUse) useMatch();
				else if (b == matchFresh) declineMatch();
				else minecraft.gui.setScreen(new WorldAtlasesScreen(this));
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
				moveListSelection(key == InputConstants.KEY_UP ? -1 : 1);
				return true;
			}
			if (enter && listSize() > 0) {
				activateListRow(Math.max(0, listSelected), event.hasShiftDown());
				return true;
			}
			if (key == InputConstants.KEY_TAB) {
				cycleListTab(event.hasShiftDown() ? -1 : 1);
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
		if (event.isEscape() && rowMenu != null) {
			rowMenu = null;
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
			rulerVisible = false;
			rulerFollowing = false;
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
		rememberView();
		AtlasStorage storage = ParchmentAtlas.storage();
		if (storage != null) storage.save();
		super.removed();
	}
}
