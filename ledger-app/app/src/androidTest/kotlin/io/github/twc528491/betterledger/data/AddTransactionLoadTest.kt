package io.github.twc528491.betterledger.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.twc528491.betterledger.data.repository.AccountRepository
import io.github.twc528491.betterledger.data.repository.BalanceCheckpointRepository
import io.github.twc528491.betterledger.data.repository.CategoryRepository
import io.github.twc528491.betterledger.data.repository.LedgerRepository
import io.github.twc528491.betterledger.data.repository.MerchantRepository
import io.github.twc528491.betterledger.data.repository.TagRepository
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.navigation.AddPrefill
import io.github.twc528491.betterledger.sensing.SensingFixture
import io.github.twc528491.betterledger.viewmodel.AddTransactionViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** 记一笔页：数据还没读完就开始输入。 */
@RunWith(AndroidJUnit4::class)
class AddTransactionLoadTest {
    private val fixture = SensingFixture()

    @Before fun setUp() = fixture.setUp()

    @After fun tearDown() = fixture.tearDown()

    private fun viewModel() = fixture.db.let { db ->
        AddTransactionViewModel(
            LedgerRepository(db.ledgerDao(), db.accountDao(), db.categoryDao(), fixture.settings),
            AccountRepository(db), CategoryRepository(db), MerchantRepository(db), TagRepository(db.tagDao()),
            fixture.transactions, BalanceCheckpointRepository(db, fixture.transactions), fixture.settings,
        )
    }

    @Test
    fun whatIsEnteredWhileLoadingIsKept() = runBlocking {
        val vm = viewModel()
        withContext(Dispatchers.Main) {
            vm.load(null)
            vm.setType(TransactionType.INCOME)
            vm.pressAmount("1")
        }
        withTimeout(5_000) { vm.uiState.first { it.ledgerId != null } }
        withContext(Dispatchers.Main) { vm.pressAmount("2") }
        assertEquals("12", vm.uiState.value.amountText)
        assertEquals(TransactionType.INCOME, vm.uiState.value.type)
    }

    @Test
    fun aPrefilledAmountIsNotReplaced() = runBlocking {
        val vm = viewModel()
        val account = fixture.db.accountDao().getAll().first().id
        withContext(Dispatchers.Main) {
            vm.load(null, AddPrefill(TransactionType.INCOME, 3_550, account))
            vm.pressAmount("1")
        }
        val loaded = withTimeout(5_000) { vm.uiState.first { it.ledgerId != null } }
        assertEquals("35.50", loaded.amountText)
        assertEquals(TransactionType.INCOME, loaded.type)
    }
}
