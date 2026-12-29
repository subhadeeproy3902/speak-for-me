package io.github.subhadeeproy3902.speakforme.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** The whole app. Android and the picture tool on the laptop both call this. */
@Composable fun App(ui: Ui, level: () -> Float, nav: Nav, does: Does, insets: PaddingValues) =
    AnimatedContent(nav.here, Modifier.fillMaxSize().background(Look.colors.page), { fadeIn(tween(160)) togetherWith fadeOut(tween(90)) }) { place ->
        when (place) {
            Place.Talk -> TalkScreen(ui, level, nav, does, insets)
            Place.Face -> FaceScreen(ui, level, nav, does, insets)
            Place.Show -> ShowScreen(ui, nav, does, insets)
            Place.Type -> TypeScreen(ui, nav, does, insets)
            Place.Photo -> PhotoScreen(ui, nav, does, insets)
            Place.Phrases -> PhrasesScreen(ui, nav, does, insets)
            Place.History -> HistoryScreen(ui, nav, does, insets)
            Place.Settings -> SettingsScreen(ui, nav, does, insets)
            Place.Voice -> VoiceScreen(ui, nav, does, insets)
            Place.Key -> KeyScreen(ui, nav, does, insets)
            Place.Offline -> OfflineScreen(ui, nav, does, insets)
            Place.Setup -> SetupScreen(ui, nav, does, insets)
            Place.Check -> CheckScreen(ui, nav, does, insets)
            Place.About -> AboutScreen(ui, nav, insets)
        }
    }
