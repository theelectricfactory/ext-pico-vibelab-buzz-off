package com.pico.theelectricfactory.vibelab.content

import androidx.compose.runtime.Composable
import com.pico.theelectricfactory.vibelab.R

/** The `AttachmentPanel` id of the settings panel. */
internal const val SETTINGS_PANEL_ID = "settings"

/** The `AttachmentPanel` id of the gear by the intro's title. */
internal const val INTRO_SETTINGS_ID = "intro_settings"

/**
 * The settings panel, opened by a gear — by the intro's title, on the HUD, on the game-over
 * panel: the language, and music and sounds on or off — the music starts on at every launch. Each change takes effect, and is saved, the
 * moment it is made; the panels redraw in the new language at once. Over a round it says the game is
 * paused, as it is until the panel closes.
 *
 * Content only — the look comes from `PanelStyle.kt`. Always drawn, so it stays whole while it pops
 * out; its entity is hidden while it is closed.
 */
@Composable
internal fun SettingsPanel() {
    SummaryPanel {
        SummaryHeading(
            title = tr(R.string.settings_title),
            subtitle = if (Game.phase == GamePhase.PLAYING) tr(R.string.settings_paused) else null,
        )
        SettingsRows {
            SettingsRow(label = tr(R.string.settings_language)) {
                SettingsChoice(
                    options =
                        listOf(
                            ChoiceOption(tr(R.string.language_english), AppLanguage.ENGLISH),
                            ChoiceOption(tr(R.string.language_chinese), AppLanguage.CHINESE),
                        ),
                    selected = Settings.language,
                    onSelect = Settings::chooseLanguage,
                )
            }
            SettingsRow(label = tr(R.string.settings_music)) {
                SettingsSwitch(on = Settings.musicOn, label = tr(R.string.settings_music), onToggle = Settings::setMusic)
            }
            SettingsRow(label = tr(R.string.settings_sounds)) {
                SettingsSwitch(on = Settings.soundsOn, label = tr(R.string.settings_sounds), onToggle = Settings::setSounds)
            }
        }
        SummaryButtons {
            SummaryButton(text = tr(R.string.settings_done), icon = null, onClick = Game::closeSettings)
        }
    }
}

/** The gear floating by the intro's title. Content only — the look is `FloatingIconButton`. */
@Composable
internal fun IntroSettingsButton() {
    FloatingIconButton(R.drawable.ic_settings, contentDescription = tr(R.string.hud_settings), onClick = Game::openSettings)
}
