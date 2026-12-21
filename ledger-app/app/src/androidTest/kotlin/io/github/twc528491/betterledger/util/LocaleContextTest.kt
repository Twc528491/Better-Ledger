package io.github.twc528491.betterledger.util

import android.app.LocaleManager
import android.os.Build
import android.os.LocaleList
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import io.github.twc528491.betterledger.R
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** 进程里没有 Activity 时（退出应用后只剩监听服务），通知等文字仍使用应用语言。 */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = Build.VERSION_CODES.TIRAMISU)
class LocaleContextTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val manager = context.getSystemService(LocaleManager::class.java)
    private lateinit var before: LocaleList

    @Before
    fun setUp() {
        before = manager.applicationLocales
    }

    @After
    fun tearDown() {
        manager.applicationLocales = before
    }

    @Test
    fun usesTheAppLanguageWithoutAnyActivity() {
        manager.applicationLocales = LocaleList.forLanguageTags("en")
        assertEquals("Expense", LocaleContext.getString(context, R.string.type_expense))

        manager.applicationLocales = LocaleList.forLanguageTags("zh-CN")
        assertEquals("支出", LocaleContext.getString(context, R.string.type_expense))
    }
}
