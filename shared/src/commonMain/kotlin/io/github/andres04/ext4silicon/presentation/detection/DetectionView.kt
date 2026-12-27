package io.github.andres04.ext4silicon.presentation.detection

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.andres04.ext4silicon.domain.model.AppLanguage
import io.github.andres04.ext4silicon.domain.model.AppThemeMode
import io.github.andres04.ext4silicon.navigation.Destination
import org.koin.compose.koinInject

@Composable
fun DetectionView(
    @Suppress("UNUSED_PARAMETER") onNavigate: (Destination) -> Unit = {},
    onLanguageChanged: (AppLanguage) -> Unit = {},
    onThemeModeChanged: (AppThemeMode) -> Unit = {},
    viewModel: DetectionViewModel = koinInject(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(uiState.language) {
        onLanguageChanged(uiState.language)
    }

    LaunchedEffect(uiState.themeMode) {
        onThemeModeChanged(uiState.themeMode)
    }

    DetectionScreen(
        state = uiState,
        onEvent = viewModel::onEvent,
    )
}
