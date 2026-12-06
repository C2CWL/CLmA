# Reasoning power slider
The chat popup uses the same per-model levels, native stepped slider, selection callbacks, and Codex speed control as the standard picker. Selecting the highest supported xhigh or max stop adds a violet sweep, short ink bloom, a three-depth star field and low-contrast drifting aurora behind the native control. The effect stops when the popup closes and respects the Android animation setting. No model capabilities or providers are added by the popup.

The effect is a native reimplementation inspired by [dsh-codex-power-slider](https://github.com/NNNOOOMII/dsh-codex-power-slider), revision `c7b9ff1`. It does not load that extension or its assets.

### Native glass step rail

The chat floating picker and hold-to-send picker share a native Android discrete rail. It uses an original local AGSL specular layer (API 33+) with a Canvas gradient fallback; it does not sample the wallpaper across a popup window or add startup dependencies. The rail flashes a small glint on a crossed stop and honors disabled system animation. Visual/interaction references: [PrismalAGSL](https://github.com/styropyr0/PrismalAGSL), [ComposeStepSlider](https://github.com/jongmin1217/ComposeStepSlider), and [DSH's compact floating control](https://github.com/NNNOOOMII/dsh-codex-power-slider).

As in [Kelivo v1.3.1](https://github.com/Chevey339/kelivo/tree/v1.3.1/lib/core/services/api/reasoning), the selector presents levels supplied by the current model's capability mapping, not a global list. CLmA retains its own provider mappings and per-model persistence. Holding Send only overrides that turn. The separate send-without-answer action remains available.
