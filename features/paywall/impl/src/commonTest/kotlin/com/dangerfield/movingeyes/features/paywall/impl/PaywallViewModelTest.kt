package com.dangerfield.movingeyes.features.paywall.impl

import com.dangerfield.movingeyes.libraries.billing.BillingProduct
import com.dangerfield.movingeyes.libraries.billing.Entitlements
import com.dangerfield.movingeyes.libraries.billing.MovingEyesProduct
import com.dangerfield.movingeyes.libraries.billing.PurchaseOutcome
import com.dangerfield.movingeyes.libraries.billing.RestoreOutcome
import com.dangerfield.movingeyes.libraries.flowroutines.testing.CoroutineTest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PaywallViewModelTest : CoroutineTest() {

    @Test
    fun `checking the price never starts checkout and an open paywall follows price changes`() = runUnitTest {
        val store = FakeEntitlements()
        val vm = PaywallViewModel(store)
        assertNull(vm.state.product)
        vm.takeAction(PaywallAction.CheckPrice)
        assertEquals("$0.99", vm.state.product?.displayPrice)
        assertEquals(0, store.purchases)
        assertFalse(vm.state.isWorking)

        store.product.value = store.offer.copy(displayPrice = "$1.29")
        assertEquals("$1.29", vm.state.product?.displayPrice)
        vm.takeAction(PaywallAction.Purchase)
        assertEquals(1, store.purchases)
    }

    @Test
    fun `a stale buy tap cannot start checkout after the price disappears`() = runUnitTest {
        val store = FakeEntitlements()
        val vm = PaywallViewModel(store)
        store.product.value = store.offer
        store.product.value = null
        vm.takeAction(PaywallAction.Purchase)
        assertEquals(0, store.purchases)
        assertEquals(PurchaseOutcome.StoreUnavailable, vm.state.outcome)
    }

    @Test
    fun `a deferred payment clears its dialog when the store confirms ownership`() = runUnitTest {
        val store = FakeEntitlements()
        val vm = PaywallViewModel(store)
        store.product.value = store.offer
        vm.takeAction(PaywallAction.Purchase)
        assertEquals(PurchaseOutcome.Pending, vm.state.outcome)
        store.isUnlocked.value = true
        assertTrue(vm.state.isUnlocked)
        assertNull(vm.state.outcome)
    }

    private class FakeEntitlements : Entitlements {
        val offer = BillingProduct(MovingEyesProduct.UnlockEverything, "$0.99", "USD", 990_000L)
        override val product = MutableStateFlow<BillingProduct?>(null)
        override val isUnlocked = MutableStateFlow(false)
        var purchases = 0

        override suspend fun refresh() {
            product.value = offer
        }

        override suspend fun purchase(): PurchaseOutcome {
            purchases++
            return PurchaseOutcome.Pending
        }

        override suspend fun restore() = RestoreOutcome.NothingToRestore
    }
}
