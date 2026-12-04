# CLmA Android settings design

The settings area borrows iOS inset groups and compact navigation and ColorOS
layered surfaces and colored icons. This applies to the hub, categories, search
results, feature pages and their editors, regardless of how those routes are opened.
Chat, the launch theme and the rest of the application retain their original theme.

- New settings destinations must opt into `SettingsChrome` at the Nav3 entry.
  Keep each entry scoped, rather than changing the theme around the back stack.
- Use a fixed compact `SettingsTopBar` with an unfilled mirrored back chevron.
  Reserve the large headline for the settings hub. Use `SettingsTabBar` and
  `SettingsTab` for subordinate pages with multiple tabs; don't use a Material
  selection pill. For in-page switches between sections or modes use the shared
  scrolling tabs or inset segmented rows.
- Use 16 dp page insets, 12 dp group spacing and 20 dp group corners. Place
  related options into one `CardGroup` with inset dividers. Allow text and rows
  to grow with font scale and translation. Use `SettingsSwitch` for toggle rows.
- Keep page and card backgrounds distinct in light, dark and OLED modes.
  Use high-contrast supporting text and retain the user's selected accent.
- Check hub → category → detail and deep links from settings search. Include
  Default models, Provider → configuration / models / advanced, Backup and
  Assistant → memory. Check tab selection, switching, long labels, dark/OLED
  and chat after navigating back. A successful build is not a visual review.

## Sidebar tools and conversation actions

- Apply the same suite to the independent routes opened by the bottom-left
  shortcuts (Favorites, Tools, More and Settings), and to the conversation search
  opened from the drawer. The actual chat timeline, composer and wallpaper are
  not opted into the scoped theme.
- Use the inset action menu for New/Temporary chat, sidebar Tools/More, and
  folder/conversation long-press. Keep popup anchoring, the configured popup
  animation, action order and enabled state; visually separate destructive actions.
- In batch mode, keep a visible selection count and circle checkmarks, separate
  normal and destructive actions, and let labels wrap at large font scales.
- In manual review, open both top-right menus, both bottom-left menus and a
  long-pressed conversation. Enter batch mode, select multiple items, cancel,
  and open each of the Favorites, Translate, Image/Video, Start, History,
  Statistics, Connectors and Virtual Display routes. Confirm the original chat
  appearance when returning.
