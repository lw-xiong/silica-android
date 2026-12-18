# Design notes

## Obsidian mobile dissection (REA, md.obsidian 1.15.1)

Source: split APKs from the phone, `jadx` on the dex, `assets/public/`
(`index.html`, 3.4 MB `app.js`, 595 KB `app.css`) read directly.

- **Architecture**: Capacitor WebView (`md.obsidian.MainActivity extends
  com.getcapacitor.m`) around the same web app as desktop. Native layer is
  plugins, app widgets and Quick Settings tiles only.
- **Mobile chrome is CSS on the same app**: `is-mobile` / `is-phone`,
  `.mobile-navbar` (floating pill), `.mobile-toolbar` (pill above keyboard),
  `.workspace-tab-header` strip, `.workspace-drawer`.
- **Navbar order**: back, forward, quick switcher (search), new tab (+),
  tabs with count, menu (long-press = ribbon).
- **Pull-down from top** opens the command palette.
- **Editor defaults**: livePreview, foldHeading, foldIndent, no line numbers,
  tabSize 4 — CodeMirror 6. Live preview hides markers off the cursor line.
- **Empty leaf**: `.empty-state` → `.empty-state-container` →
  `.empty-state-title` + `.empty-state-action-list`; the wireframe logo
  (`logo-wireframe`) is the stroke-only variant used in chrome.
- **Dark tokens** (Obsidian): `#1C1C1C` bg, `#212121`/`#232323` alt,
  `#282828` secondary, `#2E2E2E` hover, `#333333`/`#3F3F3F` borders,
  `#DADADA` text, `#B3B3B3` muted, `#666666` faint; radius s/m/l = 4/8/12;
  header 40 px; body 16 px / 1.5; heading scale 1.618 / 1.462 / 1.318 /
  1.188 / 1.076 / 1 em.
- **Graph defaults**: centerStrength 0.518, repel 10, linkStrength 1,
  linkDistance 250. Silica's `graph/view.rs`: radius `2.5 + sqrt(degree)*1.2`.

Clean room: the bundle is the reference for behaviour and tokens, never code
or assets. Silica's red `#D92D20` replaces Obsidian's violet accent as the
default.

## Tokens

Theme attributes in `attrs.xml` (`cBg..cScrim`) with `Theme.Silica` styles.
Palette: bg `#1C1C1C`, surface `#282828`, surface alt `#2E2E2E`, border
`#333333`/`#3F3F3F`, fg `#DADADA`, muted `#B3B3B3`, faint `#666666`, accent
red `#D92D20` (pressed `#B42318`). No purple, no gradients, no glassmorphism.
Red is spent on the active tab, links, the primary action and problems.

Descriptors: one radius family (rows/inner 8, inputs 10, cards/buttons 12,
sheets 16, pills 28) with concentric nesting; elevation carries depth for
floating chrome (navbar 10 dp, mode toggle 6 dp, toolbar tray 8 dp,
drawer/sheets 16 dp); ripples carry touch feedback.

## Layout rules

- Tab strip 42 dp on `bgAlt` with a hairline; active tab is a raised chip with
  an accent icon and medium label; badge only when more than one tab.
- Floating pill navbar: back, forward, search, new, tabs, menu.
- Drawer: 84 % width capped at 336 dp, surface, elevation 16, right hairline,
  header + divider, `fillRows()` refresh in place on folder toggle.
- Empty state: official logo master untinted (~176 dp), medium title, muted
  body, accent primary button, text secondary action.
- Sheets (switcher, palette, tab switcher, scheme picker): surface, radius 16,
  elevation 16, header divider, leading 16 dp icons, hairline row dividers,
  muted footer hint.
- Reading typography: h1..h6 from `Palette.HEADING_SCALE` bold; checked tasks
  struck through + muted; code monospace on `CODE_BG`; links accent.
- Live preview: `Syntax.MARKER` spans hide on every line except the cursor
  line; bullet/numbered/task markers stay visible; fence and math delimiter
  lines hide; callout/quote markers are marked as markers.

## Known limits

Math is styled TeX source (no KaTeX engine); mermaid not rendered; images
shown as `[image: alt]` placeholders; canvas is read-only; PDF view-only.
