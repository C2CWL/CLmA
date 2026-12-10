# CLmA UI migration: Miuix + ColorOS/iOS-inspired chrome

Use the existing Miuix dependency and the app's theme bridge; do not introduce a second theme stack. ColorOS/iOS are visual references, not runtime dependencies. Favor quiet grouped rows, compact filled search, thin separators, readable secondary labels, and one accent per selected or primary action. Use Compose Foundation for controls Miuix does not supply.

## Migration checklist

- Provider settings: filled inline search; lazy, keyed grouped rows and restrained status text. Preserve search clear, empty state, drag reorder, import/add, detail, and long-press actions.
- Chat drawer: reduce redundant panel backgrounds; independent search and new-chat actions. Preserve overlay/push, back and swipe gestures, assistant selection, and multi-select.
- Remaining: settings and editor forms; menus, dialogs, and sheets; chat composer, selectors, and message surfaces; provider detail, assistants, tools, and prompt management; remaining auxiliary screens/modules.
- Remove the Material runtime only after migrating shared theme tokens, window insets, adaptive navigation, motion, and any Haze Material adapters. Do not count a screen as migrated because it is wrapped in MiuixTheme or changed color. Do not remove an adapter before behavior parity.

## Verification

Test light/dark/black and enlarged app font, small and wide windows, keyboard focus and Back behavior, accessibility names and independent tap targets, and gestures with reduced motion. Run Android CI per batch and use real-device screenshots/checks for visual and motion acceptance.

Inventory direct imports at any revision with:
```sh
git grep -l '^import androidx.compose.material3' -- '*.kt' | cut -d/ -f1 | sort | uniq -c
git grep -h -E '^import androidx.compose.material3\.[A-Za-z0-9_]+' -- 'app/src/main/*.kt' |
  sed -E 's/^import androidx.compose.material3\.([A-Za-z0-9_]+).*/\1/' | sort | uniq -c | sort -rn
```
At the initial baseline, 325 Kotlin files directly imported Material 3 across app, search, highlight and the local bridge module (including tests and non-visual infrastructure). Track remaining visual controls separately from compatibility imports; completion requires both migration and end-to-end verification.

### Migrated settings controls

Provider and model forms use the shared Miuix text fields and model search. Update toggles use the settings switch, and speech providers, file-cleanup ranges, time-zone choices and tool-approval confirmation use the compact settings selection mark. The choice row owns the interaction when the whole row is selectable; the speech picker keeps selection separate from its drag handle. This does not remove the Material-backed theme adapters or migrate all settings fields and sheets.

### Overlay controls

Shared dialog actions now use Foundation buttons with the bridged Miuix palette and type, retaining existing 48 dp targets, large-text wrapping, and destructive/disabled roles. Message actions, select-and-copy, workspace selection and provider share use the same sheet surface and handle; select-and-copy stays fixed with no handle. Material dialog and sheet engines remain as compatibility adapters for dismissal, focus, insets, and gesture handling.

### Model selector

The model picker now uses the shared sheet shell and outlined provider tabs in both the standard and bot flows. Search keeps the existing Foundation input, clear action and filtering; favorites, ordering, row gestures and provider navigation are unchanged.

### Dropdown menus

Shared dropdown action rows and the regular select trigger use Foundation with Miuix colors and type. The backdrop, popup focus/position, animation modes and exposed anchor remain on their existing adapters. Editable preset fields keep the existing keyboard-aware anchoring.

### Settings sliders

The numeric and percent setting sliders use the pinned Miuix Slider. The adapter retains RTL, accessibility progress, hardware arrows and Home/End, and the distinction between a live preview and a commit on release. Tappable numeric values keep their entry dialogs.

### Nested settings navigation and separators

The shared settings back affordance and section dividers use Foundation with existing settings tokens. Navigation still uses the same back stack, RTL mirroring, insets and 48 dp hit target. Typography providers still bridge to Material during the migration.

### Provider form cards and actions

Provider form cards now use Miuix surfaces, label roles use Miuix typography with Foundation text, and compact actions keep a visible 48 dp interaction target even when their tint is inset. Existing switch permissions, text inputs, and action callbacks are unchanged.

### Extension picker tabs

The extension picker uses the shared scrolling settings tabs with Miuix text and selected color. A tap and the existing pager swipe still select the same page; assistant and conversation assignments are unchanged.

Extension contents also use one compact shared switch row and the same accent action in populated and empty views. Keys, toggle callbacks, and the quick-message preview limit are unchanged.

### Runtime settings editors

The compression prompt uses the filled Miuix field’s selection-aware overload; custom time zone uses the shared filled field. Prompt edits and reset, time-zone validation, and keyboard insets are unchanged. The fixed Token threshold, number of recent tool calls and target size now use filled Miuix numeric fields. Keep the numeric keyboard, unit labels, helper text, and existing validation and save-on-focus-loss paths.

### Notification settings shells

Notification preferences and the notification listener status/history page use the shared Miuix-backed settings scaffold. Permissions, child switch motion, displayed state and history limits stay unchanged.

The permissions overview uses the same Miuix-backed frame with stable permission-group keys. Android grant requests, settings intents, and refresh-on-resume behavior are unchanged. Status text still uses the theme typography bridge.

### Translation and OCR prompt editors

Both prompt editors use the shared sheet shell, a selection-aware Miuix text field, and the shared secondary reset action. Keep the existing sheet engine for keyboard insets and dismissal, and retain prompt syncing, reset, and reasoning settings.

### Manual chat compression form

The target-token and additional-context fields use filled Miuix inputs. Keep the numeric keyboard, `k` unit, default target, validation and submit/cancel behavior. The recent-message count uses a selection-aware Miuix number input with the shared parser and error styling; other callers of the legacy numeric controls are unchanged.

### Chat actions and composer controls

Message actions use Miuix text and Foundation icons and separators inside the existing sheet engine. The chat composer uses shared secondary actions for canceling a pending interjection and saving the full-screen editor. This does not change the composer text field, input/window engine, gestures, or message action callbacks.

The composer's quick-message popup uses the shared Miuix-styled menu rows and a Foundation trigger with a 48 dp target and localized spoken label. Menu anchoring, preview truncation and draft insertion are retained. The existing popup positioning and motion adapter are unchanged.

The expanded chat editor uses the Foundation state-based text field with Miuix typography and colors. It keeps the same draft `TextFieldState`, IME padding and long-paste attachment receiver. The inline field and full-screen dialog window remain on the existing adapters.

The inline chat field now also uses the Foundation state-based input. Keep the composer transition layout, focus notification, five-line cap, completion suggestions, quick-message slot, bot suggestion, long-paste receiver, and Enter-to-send rule. Keyboard and transition behavior still need real-device verification; this does not migrate remaining outer surfaces and the dialog engine.

The editing-state banner uses the Miuix palette and Foundation controls, with a labelled 48 dp cancel target. Cancel keeps the existing edit-reset callback; the composer input, focus, and send paths do not change in this batch.

The composer suggestion list uses a Foundation container and actions with Miuix text and color roles. The list height, stable keys, text truncation and completion replacement behavior are preserved.

The expanded editor panel uses a Foundation surface with the Miuix palette. The dialog window remains a compatibility adapter for dismissal, focus, and keyboard/system insets. Panel bounds, draft state and save behavior are unchanged.

The composer send/stop face and tool-button surfaces use Foundation. Existing theme color tokens, dimensions, send and reasoning interactions, and accessibility labels remain unchanged; theme palette bridging is still in place.

The composer model picker trigger uses Foundation with an explicit 48 dp horizontal target and a spoken model name when collapsed. Its height, configurable logo size, expanded name and model-selector behavior remain unchanged.

The main composer panel uses Foundation for fill and rim. Its layout, haze ordering, opacity controls, positioning callback and theme content-color adapter are preserved. The transparent outer surface still handles pointer shielding and has not been changed.

The select-and-copy sheet uses Miuix text roles and a labeled Foundation close control. Copy-all, native text selection, and the existing lock against drag dismissal are unchanged.
