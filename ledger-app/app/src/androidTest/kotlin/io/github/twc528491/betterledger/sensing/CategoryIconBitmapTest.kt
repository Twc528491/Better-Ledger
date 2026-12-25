package io.github.twc528491.betterledger.sensing

import android.content.res.Configuration
import androidx.compose.ui.graphics.toArgb
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.CategoryType
import io.github.twc528491.betterledger.ui.common.CategoryIconLibrary
import io.github.twc528491.betterledger.ui.common.categoryTone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CategoryIconBitmapTest {

    /** 图标库里的每个图标都能画出来：底色铺满，中间有足够的图标色像素。 */
    @Test
    fun everyLibraryIconIsDrawnInBothThemes() {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        listOf(false, true).forEach { dark ->
            val config = Configuration(target.resources.configuration).apply {
                uiMode = uiMode and Configuration.UI_MODE_NIGHT_MASK.inv() or
                    if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            }
            val context = target.createConfigurationContext(config)
            CategoryIconLibrary.all.forEach { entry ->
                val category = Category("id-${entry.key}", "l", "x", CategoryType.EXPENSE, null, 0, false, entry.key)
                val bitmap = CategoryIconBitmap.render(context, category)
                val tone = categoryTone(category.id, dark, emptyMap())
                val pixels = IntArray(bitmap.width * bitmap.height)
                bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                assertEquals(entry.key, tone.badge.toArgb(), bitmap.getPixel(bitmap.width / 2, 2))
                val inked = pixels.count { it == tone.icon.toArgb() }.toFloat() / pixels.size
                assertTrue("${entry.key} 图标像素占比 $inked", inked in 0.02f..0.35f)
            }
        }
    }
}
