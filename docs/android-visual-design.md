# CLmA Android settings design

The settings pages borrow iOS-style inset groups and ColorOS-style neutral surfaces and
rounded geometry. The design is scoped to the settings hub, category and search pages,
and simple nested settings pages. It does not replace app-wide colours or motion, the
launch theme, or any visual treatment of the chat screen.

- Keep 16 dp screen insets, 12 dp between groups, a 20 dp group radius and a 52 dp minimum
  control row height. Use the shared settings frame for new settings screens.
- Put labels and descriptions at the start and actions at the end. Use inset dividers within
  a group rather than an outline around each item. Keep actionable controls easy to tap.
- Use a compact title and an unfilled back control on nested pages. Keep the larger title
  for the hub. Mirror navigation where appropriate for RTL.
- Keep dark surfaces layered. The existing OLED switch uses a black settings background
  while leaving groups distinguishable. Use opaque, high-contrast labels on both backgrounds.
- Keep all existing app-wide palettes, motion, and saved appearance preferences.
