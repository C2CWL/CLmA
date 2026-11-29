package com.clma.app.ui.pages.chat

import androidx.compose.ui.unit.Density

/** Pixel density for drawer anchors and velocity, independent of the chat content's font scale. */
internal fun drawerAnchorDensity(density: Density): Density = Density(density.density, 1f)
