package io.github.twc528491.betterledger.data.backup

import io.github.twc528491.betterledger.data.local.entity.AccountEntity
import io.github.twc528491.betterledger.data.local.entity.BalanceCheckpointEntity
import io.github.twc528491.betterledger.data.local.entity.CategoryEntity
import io.github.twc528491.betterledger.data.local.entity.ChannelAccountMappingEntity
import io.github.twc528491.betterledger.data.local.entity.LedgerEntity
import io.github.twc528491.betterledger.data.local.entity.MerchantAliasEntity
import io.github.twc528491.betterledger.data.local.entity.MerchantCategoryEntity
import io.github.twc528491.betterledger.data.local.entity.MerchantEntity
import io.github.twc528491.betterledger.data.local.entity.RecurringChargeEntity
import io.github.twc528491.betterledger.data.local.entity.RecurringOccurrenceEntity
import io.github.twc528491.betterledger.data.local.entity.TransactionEntity
import io.github.twc528491.betterledger.data.repository.CategoryIconKeys
import io.github.twc528491.betterledger.domain.model.AccountType
import io.github.twc528491.betterledger.domain.model.CategoryType
import io.github.twc528491.betterledger.domain.model.TransactionType
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class BackupJsonTest {

    private val json = Json { prettyPrint = true; encodeDefaults = true }

    @Test
    fun `备份 JSON 往返一致（含软删除交易）`() {
        val ledger = LedgerEntity("l1", "账本A", "CNY", 1L, 2L, false)
        val account = AccountEntity("a1", "现金", AccountType.CASH, "CNY", 0L, 1L, 1L, 1L, false)
        val category = CategoryEntity("c1", "l1", "餐饮", CategoryType.EXPENSE, null, 0, false)
        val tx = TransactionEntity(
            id = "t1", ledgerId = "l1", type = TransactionType.EXPENSE, amount = 2500,
            currency = "CNY", accountId = "a1", targetAccountId = null, categoryId = "c1",
            merchantId = null, note = "午饭", transactionTime = 1000L,
            createdAt = 1000L, updatedAt = 1000L, isDeleted = true,
        )
        val file = BackupFile(
            exportedAt = 1234L,
            appVersion = "0.1.0",
            data = BackupData(
                ledgers = listOf(ledger.toDto()),
                accounts = listOf(account.toDto()),
                categories = listOf(category.toDto()),
                transactions = listOf(tx.toDto()),
                recurringCharges = listOf(
                    RecurringChargeEntity(
                        id = "r1",
                        ledgerId = "l1",
                        name = "云盘",
                        amount = 1200,
                        currency = "CNY",
                        accountId = "a1",
                        categoryId = "c1",
                        frequency = "MONTHLY",
                        startDate = "2025-01-31",
                        minuteOfDay = 9 * 60,
                        zoneId = "UTC",
                        nextOccurrenceIndex = 2,
                        nextDueAt = Instant.parse("2025-03-31T09:00:00Z").toEpochMilli(),
                        isPaused = false,
                        lastError = null,
                        updatedAt = 1234L,
                    ).toDto(),
                ),
                recurringOccurrences = listOf(RecurringOccurrenceEntity("r1", 1_743_411_600_000L, "t1").toDto()),
            ),
        )

        val encoded = json.encodeToString(BackupFile.serializer(), file)
        val decoded = json.decodeFromString(BackupFile.serializer(), encoded)

        assertEquals(BackupConstants.FORMAT_VERSION, decoded.backupFormatVersion)
        assertEquals("账本A", decoded.data.ledgers.first().name)
        assertEquals("现金", decoded.data.accounts.first().name)
        assertEquals("餐饮", decoded.data.categories.first().name)
        val txDto = decoded.data.transactions.first()
        assertEquals("EXPENSE", txDto.type)
        assertEquals(2500L, txDto.amount)
        assertTrue(txDto.isDeleted) // 软删除交易包含在备份中且状态保留
        assertEquals(txDto, tx.toDto())
        assertEquals(decoded.data.ledgers.first().toEntity(), ledger)
        assertEquals(file.data.recurringCharges, decoded.data.recurringCharges)
        assertEquals(file.data.recurringOccurrences, decoded.data.recurringOccurrences)
    }

    @Test
    fun versionThreeRoundTripsMerchantLibraries() {
        val link = MerchantCategoryEntity("merchant", "root").toDto()
        val backup = BackupFile(
            exportedAt = 1L,
            appVersion = "0.3.0",
            data = BackupData(merchantCategories = listOf(link)),
        )
        val decoded = json.decodeFromString(
            BackupFile.serializer(),
            json.encodeToString(BackupFile.serializer(), backup),
        )
        assertEquals(BackupConstants.FORMAT_VERSION, decoded.backupFormatVersion)
        assertEquals(listOf(link), decoded.data.merchantCategories)
        assertEquals(MerchantCategoryEntity("merchant", "root"), link.toEntity())
    }

    @Test
    fun oldBackupsInferValidTopLevelLinksFromHistory() {
        val old = """{"backupFormatVersion":2,"exportedAt":1,"appVersion":"0.3.0","data":{}}"""
        assertTrue(json.decodeFromString(BackupFile.serializer(), old).data.merchantCategories.isEmpty())
        val data = BackupData(
            merchants = listOf(
                MerchantEntity("m1", "l1", "商家", 1L, false).toDto(),
                MerchantEntity("unused", "l1", "未使用", 1L, false).toDto(),
            ),
            categories = listOf(
                CategoryEntity("root", "l1", "餐饮", CategoryType.EXPENSE, null, 0, true).toDto(),
                CategoryEntity("child", "l1", "午餐", CategoryType.EXPENSE, "root", 1, true).toDto(),
                CategoryEntity("foreign", "l2", "其他", CategoryType.EXPENSE, null, 0, false).toDto(),
            ),
            transactions = listOf(
                TransactionDto("t1", "l1", "EXPENSE", 10, "CNY", "a1",
                    categoryId = "child", merchantId = "m1", transactionTime = 1,
                    createdAt = 1, updatedAt = 1, isDeleted = true),
                TransactionDto("t2", "l1", "EXPENSE", 10, "CNY", "a1",
                    categoryId = "foreign", merchantId = "m1", transactionTime = 1,
                    createdAt = 1, updatedAt = 1, isDeleted = false),
            ),
        )
        assertEquals(listOf(MerchantCategoryDto("m1", "root")), deriveLegacyMerchantCategories(data))
    }

    @Test
    fun versionOneBackupDefaultsRecurringDataToEmpty() {
        val versionOne = """{"backupFormatVersion":1,"exportedAt":1234,"appVersion":"0.2.4","data":{}}"""

        val decoded = json.decodeFromString(BackupFile.serializer(), versionOne)

        assertEquals(1, decoded.backupFormatVersion)
        assertTrue(decoded.data.recurringCharges.isEmpty())
        assertTrue(decoded.data.recurringOccurrences.isEmpty())
    }

    @Test
    fun versionFourRoundTripsCategoryIconKey() {
        val custom = CategoryEntity("c1", "l1", "猫粮", CategoryType.EXPENSE, null, 0, false, iconKey = "pets")
        val automatic = CategoryEntity("c2", "l1", "餐饮", CategoryType.EXPENSE, null, 1, false)
        val backup = BackupFile(
            exportedAt = 1L,
            appVersion = "0.3.3",
            data = BackupData(categories = listOf(custom.toDto(), automatic.toDto())),
        )
        val encoded = json.encodeToString(BackupFile.serializer(), backup)
        val decoded = json.decodeFromString(BackupFile.serializer(), encoded)

        assertEquals(BackupConstants.FORMAT_VERSION, decoded.backupFormatVersion)
        assertTrue(encoded.contains("\"iconKey\": \"pets\""))
        assertEquals(listOf(custom, automatic), decoded.data.categories.map { it.toEntity() })
        assertNull(decoded.data.categories[1].iconKey)
    }

    @Test
    fun versionThreeBackupWithoutIconKeyDecodesAsAutomaticIcon() {
        val versionThree = """
            {"backupFormatVersion":3,"exportedAt":1,"appVersion":"0.3.2","data":{
              "categories":[{"id":"c1","ledgerId":"l1","name":"餐饮","type":"EXPENSE",
                "parentId":null,"sortOrder":0,"isArchived":false}]
            }}
        """.trimIndent()

        val decoded = json.decodeFromString(BackupFile.serializer(), versionThree)

        assertEquals(3, decoded.backupFormatVersion)
        val category = decoded.data.categories.single()
        assertNull(category.iconKey)
        assertEquals(
            CategoryEntity("c1", "l1", "餐饮", CategoryType.EXPENSE, null, 0, false, iconKey = null),
            category.toEntity(),
        )
    }

    @Test
    fun categoryIconKeyValidationAcceptsOnlyNullOrShortNonBlankKeys() {
        assertTrue(CategoryIconKeys.isValid(null))
        assertTrue(CategoryIconKeys.isValid("pets"))
        assertFalse(CategoryIconKeys.isValid(""))
        assertFalse(CategoryIconKeys.isValid("   "))
        assertFalse(CategoryIconKeys.isValid(" pets"))
        assertFalse(CategoryIconKeys.isValid("x".repeat(CategoryIconKeys.MAX_LENGTH + 1)))
        assertNull(CategoryIconKeys.normalize(null))
        assertEquals("pets", CategoryIconKeys.normalize("  pets "))
        assertTrue(runCatching { CategoryIconKeys.normalize(" ") }.isFailure)
    }

    @Test
    fun versionFiveAccountsAreGlobalAndOmitLedgerId() {
        val account = AccountEntity("a1", "现金", AccountType.CASH, "CNY", 100L, 1L, 1L, 2L, true)
        val backup = BackupFile(exportedAt = 1L, appVersion = "0.6.0", data = BackupData(accounts = listOf(account.toDto())))
        val encoded = json.encodeToString(BackupFile.serializer(), backup)
        val decoded = json.decodeFromString(BackupFile.serializer(), encoded)

        assertEquals(BackupConstants.FORMAT_VERSION, decoded.backupFormatVersion)
        assertFalse(encoded.contains("ledgerId"))
        assertNull(decoded.data.accounts.single().ledgerId)
        assertEquals(account, decoded.data.accounts.single().toEntity())
    }

    @Test
    fun versionFourAccountsKeepLedgerIdOnlyForClashRenaming() {
        val versionFour = """
            {"backupFormatVersion":4,"exportedAt":1,"appVersion":"0.5.0","data":{
              "ledgers":[
                {"id":"l1","name":"个人账本","baseCurrency":"CNY","createdAt":1,"updatedAt":1,"isArchived":false},
                {"id":"l2","name":"旅行","baseCurrency":"CNY","createdAt":2,"updatedAt":2,"isArchived":true}
              ],
              "accounts":[
                {"id":"a1","ledgerId":"l1","name":"现金","type":"CASH","currency":"CNY","initialBalance":0,
                 "initialBalanceTime":1,"createdAt":1,"updatedAt":1,"isArchived":false},
                {"id":"a2","ledgerId":"l2","name":"现金 ","type":"CASH","currency":"CNY","initialBalance":500,
                 "initialBalanceTime":2,"createdAt":2,"updatedAt":2,"isArchived":false},
                {"id":"a3","ledgerId":"l2","name":"银行卡","type":"BANK","currency":"CNY","initialBalance":0,
                 "initialBalanceTime":2,"createdAt":3,"updatedAt":3,"isArchived":true}
              ]
            }}
        """.trimIndent()

        val decoded = json.decodeFromString(BackupFile.serializer(), versionFour)
        assertEquals("l1", decoded.data.accounts.first().ledgerId)

        val shared = sharedAccountsFromLegacy(decoded.data).associateBy { it.id }
        assertEquals("现金（个人账本）", shared.getValue("a1").name)
        assertEquals("现金（旅行）", shared.getValue("a2").name)
        assertEquals("银行卡", shared.getValue("a3").name)
        assertEquals(500L, shared.getValue("a2").initialBalance)
        assertEquals(
            AccountEntity("a2", "现金（旅行）", AccountType.CASH, "CNY", 500L, 2L, 2L, 2L, false),
            shared.getValue("a2").toEntity(),
        )
    }

    @Test
    fun versionFiveBackupDecodesUnderStrictJsonWithEmptyV6Rules() {
        val strictJson = Json { ignoreUnknownKeys = false; encodeDefaults = true }
        val versionFive = """
            {"backupFormatVersion":5,"exportedAt":1700000000000,"appVersion":"0.6.2","data":{
              "ledgers":[
                {"id":"l1","name":"个人账本","baseCurrency":"CNY","createdAt":1,"updatedAt":1,"isArchived":false}
              ],
              "accounts":[
                {"id":"a1","name":"微信零钱","type":"WECHAT","currency":"CNY","initialBalance":1000,
                 "initialBalanceTime":1,"createdAt":1,"updatedAt":1,"isArchived":false}
              ],
              "merchants":[
                {"id":"m1","ledgerId":"l1","name":"瑞幸咖啡","createdAt":1,"isArchived":false}
              ]
            }}
        """.trimIndent()

        val decoded = strictJson.decodeFromString(BackupFile.serializer(), versionFive)

        assertEquals(5, decoded.backupFormatVersion)
        assertEquals(1, decoded.data.ledgers.size)
        assertEquals(1, decoded.data.accounts.size)
        assertEquals(1, decoded.data.merchants.size)
        assertTrue(decoded.data.merchantAliases.isEmpty())
        assertTrue(decoded.data.channelAccountMappings.isEmpty())
    }

    @Test
    fun versionSixRoundTripsMerchantAliasesAndChannelAccountMappings() {
        val strictJson = Json { prettyPrint = true; ignoreUnknownKeys = false; encodeDefaults = true }
        val alias = MerchantAliasEntity(
            id = "ma1",
            ledgerId = "l1",
            patternKey = "luckin coffee",
            rawSample = "瑞幸咖啡(中关村店)",
            merchantId = "m1",
            hitCount = 4,
            lastUsedAt = 2000L,
            createdAt = 1000L,
            updatedAt = 2000L,
        )
        val mapping = ChannelAccountMappingEntity(
            channelKey = "wechat_pay",
            currency = "CNY",
            accountId = "a1",
            updatedAt = 2500L,
        )
        val backup = BackupFile(
            exportedAt = 3000L,
            appVersion = "0.7.0-beta.2",
            data = BackupData(
                merchantAliases = listOf(alias.toDto()),
                channelAccountMappings = listOf(mapping.toDto()),
            ),
        )

        val encoded = strictJson.encodeToString(BackupFile.serializer(), backup)
        val decoded = strictJson.decodeFromString(BackupFile.serializer(), encoded)

        assertEquals(BackupConstants.FORMAT_VERSION, decoded.backupFormatVersion)
        assertFalse(encoded.contains("pendingPayment"))
        assertFalse(encoded.contains("pending_payment"))
        assertEquals(listOf(alias), decoded.data.merchantAliases.map { it.toEntity() })
        assertEquals(listOf(mapping), decoded.data.channelAccountMappings.map { it.toEntity() })
    }

    @Test
    fun versionSevenRoundTripsCheckpointsAndInterestSettings() {
        val strictJson = Json { prettyPrint = true; ignoreUnknownKeys = false; encodeDefaults = true }
        val account = AccountEntity(
            "a1", "零钱通", AccountType.WECHAT, "CNY", 100L, 1L, 1L, 2L, false,
            isInterestBearing = true, annualRateBps = 185,
        )
        val checkpoint = BalanceCheckpointEntity("k1", "a1", -250L, 1_500L, null, 1_500L, 1_600L)
        val backup = BackupFile(
            exportedAt = 1L,
            appVersion = "0.7.1",
            data = BackupData(accounts = listOf(account.toDto()), balanceCheckpoints = listOf(checkpoint.toDto())),
        )
        val decoded = strictJson.decodeFromString(
            BackupFile.serializer(),
            strictJson.encodeToString(BackupFile.serializer(), backup),
        )

        assertEquals(7, BackupConstants.FORMAT_VERSION)
        assertEquals(7, decoded.backupFormatVersion)
        assertEquals(account, decoded.data.accounts.single().toEntity())
        assertEquals(listOf(checkpoint), decoded.data.balanceCheckpoints.map { it.toEntity() })
    }

    @Test
    fun versionSixBackupDefaultsToNoCheckpointsAndOrdinaryAccounts() {
        val versionSix = """
            {"backupFormatVersion":6,"exportedAt":1,"appVersion":"0.7.0","data":{
              "accounts":[{"id":"a1","name":"零钱","type":"WECHAT","currency":"CNY","initialBalance":0,
                "initialBalanceTime":1,"createdAt":1,"updatedAt":1,"isArchived":false}],
              "merchantAliases":[],"channelAccountMappings":[]
            }}
        """.trimIndent()
        val decoded = Json { ignoreUnknownKeys = false }.decodeFromString(BackupFile.serializer(), versionSix)
        assertTrue(decoded.data.balanceCheckpoints.isEmpty())
        val account = decoded.data.accounts.single().toEntity()
        assertFalse(account.isInterestBearing)
        assertNull(account.annualRateBps)
    }

    @Test
    fun invalidAnnualRateIsDroppedInsteadOfBlockingRestore() {
        val dto = AccountEntity("a1", "卡", AccountType.BANK, "CNY", 0L, 1L, 1L, 1L, false).toDto()
        assertNull(dto.copy(isInterestBearing = true, annualRateBps = 0).toEntity().annualRateBps)
        assertNull(dto.copy(isInterestBearing = true, annualRateBps = 99_999).toEntity().annualRateBps)
        assertNull(dto.copy(isInterestBearing = false, annualRateBps = 200).toEntity().annualRateBps)
        assertEquals(200, dto.copy(isInterestBearing = true, annualRateBps = 200).toEntity().annualRateBps)
    }
}
