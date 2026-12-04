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
