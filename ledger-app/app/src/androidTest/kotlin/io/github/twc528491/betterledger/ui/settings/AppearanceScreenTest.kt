package io.github.twc528491.betterledger.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.settings.ColorPalette
import io.github.twc528491.betterledger.data.settings.ThemeMode
import io.github.twc528491.betterledger.data.settings.UiStyle
import io.github.twc528491.betterledger.ui.theme.LedgerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppearanceScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun text(id: Int) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    @Test
    fun everyChoiceAppliesAtOnce() {
        var style by mutableStateOf(UiStyle.LINE)
        var palette by mutableStateOf(ColorPalette.OCEAN)
        var mode by mutableStateOf(ThemeMode.LIGHT)
        composeRule.setContent {
            LedgerTheme(mode, palette, style = style) {
                AppearanceContent(style, palette, mode, {}, { style = it }, { palette = it }, { mode = it })
            }
        }
        composeRule.onNodeWithText(text(R.string.set_ui_style_line)).assertIsSelected()
        composeRule.onNodeWithText(text(R.string.set_ui_style_plane)).performScrollTo().performClick().assertIsSelected()
        composeRule.onNodeWithText(text(R.string.set_ui_style_line)).assertIsNotSelected()
        composeRule.onNodeWithText(text(R.string.palette_pine)).performScrollTo().performClick().assertIsSelected()
        composeRule.onNodeWithText(text(R.string.set_theme_dark)).performScrollTo().performClick().assertIsSelected()
        composeRule.runOnIdle {
            assertEquals(UiStyle.PLANE, style)
            assertEquals(ColorPalette.PINE, palette)
            assertEquals(ThemeMode.DARK, mode)
        }
    }
}
