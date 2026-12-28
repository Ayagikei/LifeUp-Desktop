package net.lifeupapp.app.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf

/** Missing /info or an older bridge means the client must stick to the original commands. */
internal val LocalApiCapabilities = staticCompositionLocalOf<Set<String>> { emptySet() }

@Composable
internal fun rememberApiCapabilities(): Set<String> = LocalApiCapabilities.current
