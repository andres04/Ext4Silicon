package io.github.andres04.ext4silicon

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.andres04.ext4silicon.data.dataModule
import io.github.andres04.ext4silicon.data.platformModule
import io.github.andres04.ext4silicon.domain.di.domainModule
import io.github.andres04.ext4silicon.domain.usecase.GetAppPreferencesUseCase
import io.github.andres04.ext4silicon.navigation.Destination
import io.github.andres04.ext4silicon.navigation.NavGraph
import io.github.andres04.ext4silicon.presentation.detection.DetectionView
import io.github.andres04.ext4silicon.presentation.detection.detectionModule
import io.github.andres04.ext4silicon.presentation.i18n.LocalStrings
import io.github.andres04.ext4silicon.presentation.i18n.stringsFor
import io.github.andres04.ext4silicon.presentation.theme.Ext4SiliconTheme
import org.koin.compose.KoinApplication
import org.koin.compose.koinInject
import org.koin.dsl.koinConfiguration

val appModules = listOf(
    domainModule,
    dataModule,
    platformModule,
    detectionModule,
)

@Composable
fun App(
    onWindowTitleChange: (String) -> Unit = {},
) {
    KoinApplication(configuration = koinConfiguration { modules(appModules) }) {
        AppRoot(onWindowTitleChange = onWindowTitleChange)
    }
}

@Composable
private fun AppRoot(
    onWindowTitleChange: (String) -> Unit,
    getAppPreferencesUseCase: GetAppPreferencesUseCase = koinInject(),
) {
    val initialPrefs = remember { getAppPreferencesUseCase() }
    var language by remember { mutableStateOf(initialPrefs.language) }
    var themeMode by remember { mutableStateOf(initialPrefs.themeMode) }

    val strings = stringsFor(language)
    LaunchedEffect(strings.windowTitle) {
        onWindowTitleChange(strings.windowTitle)
    }

    Ext4SiliconTheme(themeMode = themeMode) {
        CompositionLocalProvider(LocalStrings provides strings) {
            NavGraph(initialDestination = Destination.Detection) { destination, onNavigate ->
                when (destination) {
                    is Destination.Detection -> DetectionView(
                        onNavigate = onNavigate,
                        onLanguageChanged = { language = it },
                        onThemeModeChanged = { themeMode = it },
                    )
                }
            }
        }
    }
}
