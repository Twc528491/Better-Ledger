package io.github.twc528491.betterledger.util

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList

/**
 * 按“当前应用语言”取资源的 Context，供数据层 / Worker 等只持有 Application Context 的地方使用。
 *
 * Application Context 的语言不可靠，因此总是按保存的应用语言核对，不一致时重新生成配置 Context
 * （结果按语言缓存）：
 * - Android 13+：系统只在进程里还有 Activity 时把应用语言套用到整个进程；从首页返回退出后，
 *   监听服务仍让进程活着，Application Context 却会变回系统语言，通知就会用错语言。
 * - Android 8–12：Application 的 Context 在进程启动时按当时的语言包装，之后在设置里切换语言
 *   只会 recreate Activity。
 */
object LocaleContext {

    @Volatile
    private var cached: Pair<LocaleList, Context>? = null

    fun of(context: Context): Context {
        val locales = AppLanguage.chosenLocales(context) ?: Resources.getSystem().configuration.locales
        if (context.resources.configuration.locales == locales) return context
        cached?.let { (cachedLocales, localized) -> if (cachedLocales == locales) return localized }
        // 只覆盖语言：深浅色、字号等仍跟随系统当前设置，缓存后也不会过期。
        val config = Configuration().apply { setLocales(locales) }
        return context.createConfigurationContext(config).also { cached = locales to it }
    }

    fun getString(context: Context, id: Int, vararg args: Any): String =
        of(context).getString(id, *args)
}
