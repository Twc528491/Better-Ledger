package io.github.twc528491.betterledger.data.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class BannerDelaySettingTest {

    @Test
    fun `默认 4 秒，可选 0 2 4 6`() {
        assertEquals(4, SettingsRepository.DEFAULT_BANNER_DELAY_SECONDS)
        assertEquals(listOf(0, 2, 4, 6), SettingsRepository.BANNER_DELAY_CHOICES)
    }

    @Test
    fun `未设置或不在选项内的值回退默认值，选项内的值原样保留`() {
        assertEquals(4, SettingsRepository.normalizeBannerDelay(null))
        assertEquals(4, SettingsRepository.normalizeBannerDelay(-1))
        assertEquals(4, SettingsRepository.normalizeBannerDelay(3))
        assertEquals(4, SettingsRepository.normalizeBannerDelay(60))
        listOf(0, 2, 4, 6).forEach { assertEquals(it, SettingsRepository.normalizeBannerDelay(it)) }
    }
}
