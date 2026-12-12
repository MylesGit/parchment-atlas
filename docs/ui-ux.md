# UI and UX guide

Rules for every screen, HUD element and setting. If a change breaks a rule, update the rule in the same pull
request and say why.

The atlas is a hand-drawn book the player made: ink on parchment, only what they've seen and marked, readable for
everyone, and it never loses their work.

## 1. Scope

- Shows only explored chunks. The unexplored edge is blank torn paper.
- No structure detection, by design: no found structures, no structure auto-markers. Structure icons are for the
  player to mark what they found.
- No entity radar, cave mode or revealed terrain.
- No auto-placed region or biome names, coast ripples, aged paper or marker filter. All were tried and dropped as
  clutter.
- Client-side only. World actions (Teleport here) appear only where the player could run the command themselves.

## 2. Look

### Paper and ink

- Use `Theme` colors (`ink`, `inkSoft`, `panel`, `panelBorder`, `hover`, `selected`, `halo`, `accent`,
  `tooltipPaper`...), never hard-coded colors on the page.
- Every screen works on both papers, Parchment and Night. Night art comes from `Theme.texture`; don't draw a
  second set.
- Real colors (red pins, water, blossom) keep their hue (`Theme.isColorDetail`). Color is a detail, never a tint
  over a whole icon.
- No vanilla UI on the page: `ParchmentTooltip`, `InkButton`, ink-on-parchment search boxes.
- Destructive actions are red ink text (`InkButton.dangerInk`), not a red box.
- Bookmarks are leather: light tan for view toggles (right), dark brown for tools (left), purple only for the
  Nether portal ribbon.

### Hierarchy

- Markers, the player and labels draw on top; tile art stays low-contrast.
- Halos in the paper's color (`Theme.halo`, `IconOutline`) behind icons, lettering and the crosshair. Never white,
  never a dark plate.
- Small labels over the map sit on `Theme.labelBacking`.

### Lettering

- Map names use `MapLettering` small capitals with a paper halo.
- New lettering follows **Map Lettering: Atlas / Minecraft**. Text `MapLettering.canLetter` can't draw falls back
  to the game font.
- Everything off the map uses the game font.

### Icons

An icon must:

1. look like a Minecraft sprite, shape first;
2. be recognizable at map size without its label;
3. say what it marks (a structure, not something found in it).

At most two styles: default ink and `<name>_colored.png`, picked per marker (*Default* / *Colored*). No swatches
or tints. New art is CC BY-NC-SA 4.0 and credited in `CREDITS.md`.

## 3. Accessibility

### Contrast

| What | Against | Minimum | Checked by |
|---|---|---|---|
| Text (`ink`, `inkSoft`, red ink) | page, hovered and selected rows, tooltip paper, both themes | **4.5:1** | `ThemeTest` |
| Button and panel outlines (`panelBorder`) | paper, both themes | **3:1** | `ThemeTest` |
| Icons, crosshair, focus marks | halo and paper, both themes | **3:1** | by hand, for now |
| Tile ink on the colored map | every vanilla biome color and its darkest shade, both themes | **4.5:1** | `BiomeColorsTest` |

Measure against the lowest-contrast patch. New colors or surfaces get a test line. Fix the color, never the
target.

### Vanilla settings (`VanillaOptions`)

- **GUI Scale:** layout is in book pixels; the book only shrinks on windows too small for it.
- **High Contrast:** soft text and outlines become full ink. New faint colors do the same.
- **Notification Time:** scales notices. Use `notice(...)`, not a fixed time.
- **Text Background Opacity:** follow it if you add a text plate (none exist today).
- **F1 / F3:** HUD elements hide with both and stay clear of always-visible debug lines.

### Not color alone

Pair color with shape or text: dashed trails with arrowheads; grayed-out settings say why in their tooltip.

## 4. Controls

### Keyboard and controller

Everything works from the keyboard. Controllers go through Controlify mapped to keys; no dependency on it.

- Moving the map with keys shows a center crosshair; **Enter** opens the menu there. The mouse hides it.
- Lists: Up/Down, Enter. Settings: Tab, arrows. Setup guide: arrows, Enter.
- Focus is visible (3:1 against unfocused) and shows the tooltip.
- Decorative pieces (compass rose) take no hover or focus.
- New actions ship with a key path and a line in the "?" overlay.

### Key names

- Never write a key name into text. Show the bound key via `AtlasScreen.boundKeyName` / `Platform.boundKey`; if
  unbound, say how to bind it.
- Every mod key is a `KeyMapping` in vanilla Controls. Optional keys start unbound.
- Avoid G (vanilla Quick Actions) and other map mods' defaults (B, U, Y, Z, I, O, N, M).
- In-screen keys (N, L, R, H, E, P, brackets...) apply only in the atlas and are listed in "?".
- `InputConstants` names compared with `if`, never GLFW (see CONTRIBUTING.md).

### Mouse

- Drag pans; scroll steps through fixed zoom levels, shown by the zoom buttons. Icons stay at every zoom; only
  labels wait for zooming in.
- Right-click empty map: menu (Add marker here, Measure from here, Copy coordinates...). Double-click: add marker.
  Click a marker: edit. Drag: move.
- Right-click a setting: step back.

## 5. Behavior

### Don't lose work

- Undo over confirmation: deletes and Clear Trails offer Undo in the notice strip; Ctrl+Z / Ctrl+Y in the atlas.
  Marker changes go through `MarkerHistory`.
- Irreversible or bulk actions (Reset This Tab) use a second click. No hold-to-confirm, no pop-ups.
- Atlases follow a world across address, port, name or save-folder changes (`WorldMatcher`, `WorldAtlases`). When
  unsure, ask ("Use that atlas?").
- Old save files keep loading; unreadable ones become `.unreadable`, never overwritten.

### Feedback

- Results go in the notice strip, not chat or toasts. Clickable when they can act (Undo, open folder, go to death).
- Errors are a few words plus "(see the log)".
- Sounds are quiet and book-like and follow *Atlas Sounds*.

### Teaching

- The setup guide previews look settings live, ends with tips showing bound keys, and reruns from Settings. Its
  card keeps one size and place. No steps that repeat other steps.
- First-time hints (`seenMapMenu`) show until the thing is used once.
- "?" lists every shortcut, grouped. Tooltips explain each setting.

### Settings

- New visual flourishes get an off switch (Map Lettering, Edge Coordinates, Torn Edge, Atlas Sounds).
- Calm defaults: minimap off, north-up, top left; trails for this session.
- Every setting has a tooltip; inapplicable ones gray out with a reason.
- Add new fields to `ConfigScreen.TAB_FIELDS` for *Reset This Tab*.
- Same names in the guide and the settings screen.

### Minimap

- Off, top left, north-up by default; corner and rotation are options.
- Hides with F1 and F3; clears always-visible debug lines.
- Scrolls smoothly in both shapes.
- Off-rim markers get a thin icon halo, no disc.

## 6. Wording

- All text in `lang/en_us.json`, American English.
- Labels and buttons in Title Case; settings as "Name: Value" (`Trails: Last 3 Sessions`).
- Tooltips, hints and notices: short plain sentences about what happens ("Turn Trails on to use this.").
- Distances in blocks; height as ↑ ↓, like the Locator Bar.
- Players' words: marker, trail, atlas, Nether.

## 7. Before merging a UI change

- [ ] Parchment and Night, Map Colors on and off
- [ ] GUI scale 4 at 1280×720, and GUI scale 2 on a large window
- [ ] Keyboard only, with visible focus
- [ ] High Contrast on; long Notification Time
- [ ] Rebound keys show in the text
- [ ] `ThemeTest` and `BiomeColorsTest` pass, with lines for new colors
- [ ] Before and after screenshots in the PR
