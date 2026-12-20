package com.dangerfield.movingeyes.libraries.billing.impl

import android.content.Context
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient as PlayBilling
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryProductDetailsResult
import com.android.billingclient.api.QueryPurchasesParams
import com.android.billingclient.api.UnfetchedProduct
import com.android.billingclient.api.acknowledgePurchase
import com.android.billingclient.api.queryPurchasesAsync
import com.dangerfield.movingeyes.libraries.billing.BillingClient
import com.dangerfield.movingeyes.libraries.billing.BillingPlatform
import com.dangerfield.movingeyes.libraries.billing.BillingProduct
import com.dangerfield.movingeyes.libraries.billing.CatalogError
import com.dangerfield.movingeyes.libraries.billing.ConnectionState
import com.dangerfield.movingeyes.libraries.billing.PurchaseRecord
import com.dangerfield.movingeyes.libraries.billing.PurchaseResult
import com.dangerfield.movingeyes.libraries.billing.QueryOwnedResult
import com.dangerfield.movingeyes.libraries.billing.QueryProductsResult
import com.dangerfield.movingeyes.libraries.movingeyes.ActivityProvider
import com.dangerfield.movingeyes.libraries.core.Catching
import com.dangerfield.movingeyes.libraries.core.logging.KLog
import com.dangerfield.movingeyes.libraries.flowroutines.DispatcherProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.coroutines.resume

/**
 * Play Billing v9, driving a single non-consumable.
 *
 * Two mechanics worth knowing:
 *
 *  - [purchase] needs the foreground Activity, and Play reports its result
 *    through a listener rather than the call. A [CompletableDeferred] bridges
 *    that back to a suspend function, and a [Mutex] serialises purchases so
 *    two fast taps can't cross their callbacks.
 *  - [queryOwnedSkus] is `queryPurchasesAsync`, which reads the signed-in
 *    Google account's owned products. It doesn't prompt, so it's safe to run
 *    silently at launch — that's what makes a reinstall Just Work.
 */
internal class RealPlayBillingClient(
    private val context: Context,
    private val activityProvider: ActivityProvider,
    private val dispatchers: DispatcherProvider,
) : BillingClient {

    private val logger = KLog.withTag("PlayBillingClient")

    private val _connectionState = MutableStateFlow(ConnectionState.Disconnected)
    override val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val connectionMutex = Mutex()
    private val purchaseMutex = Mutex()
    @Volatile
    private var pendingPurchase: CompletableDeferred<Pair<BillingResult, List<Purchase>?>?>? = null

    private val purchasesListener = PurchasesUpdatedListener { result, purchases ->
        pendingPurchase?.complete(result to purchases)
    }

    private val billing: PlayBilling by lazy {
        PlayBilling.newBuilder(context)
            .setListener(purchasesListener)
            .enablePendingPurchases(
                PendingPurchasesParams.newBuilder().enableOneTimeProducts().build(),
            )
            .build()
    }

    override suspend fun connect(): ConnectionState = connectionMutex.withLock {
        if (billing.isReady) {
            _connectionState.value = ConnectionState.Connected
            return ConnectionState.Connected
        }
        _connectionState.value = ConnectionState.Connecting
        val setup = CompletableDeferred<ConnectionState>()
        val state = withTimeoutOrNull(15.seconds) {
            withContext(dispatchers.io) {
                billing.startConnection(object : BillingClientStateListener {
                    override fun onBillingSetupFinished(result: BillingResult) {
                        if (result.responseCode == PlayBilling.BillingResponseCode.OK) {
                            setup.complete(ConnectionState.Connected)
                        } else {
                            logger.w { "Play setup ${result.responseCode}: ${result.debugMessage}" }
                            setup.complete(ConnectionState.Unavailable)
                        }
                    }

                    override fun onBillingServiceDisconnected() {
                        _connectionState.value = ConnectionState.Disconnected
                        setup.complete(ConnectionState.Disconnected)
                        pendingPurchase?.complete(null)
                    }
                })
            }
            setup.await()
        } ?: ConnectionState.Unavailable
        _connectionState.value = state
        state
    }

    override suspend fun queryProducts(skus: Set<String>): QueryProductsResult {
        if (!billing.isReady) return QueryProductsResult.NotConnected
        if (skus.isEmpty()) return QueryProductsResult.Success(emptyMap())

        val details = queryDetails(skus) { return it }
        return QueryProductsResult.Success(details.mapNotNull { it.toBillingProduct() }.associateBy { it.sku })
    }

    private suspend inline fun queryDetails(
        skus: Set<String>,
        failed: (QueryProductsResult.Failed) -> Nothing,
    ): List<ProductDetails> {
        val (result, catalog) = Catching {
            withTimeoutOrNull(15.seconds) {
                suspendCancellableCoroutine<Pair<BillingResult, QueryProductDetailsResult>> { cont ->
                    billing.queryProductDetailsAsync(productDetailsParams(skus)) { response, products ->
                        cont.resume(response to products)
                    }
                }
            } ?: failed(QueryProductsResult.Failed("Play product lookup timed out"))
        }.getOrElse { failed(QueryProductsResult.Failed(it.message ?: "Play product lookup failed")) }
        if (result.responseCode != PlayBilling.BillingResponseCode.OK) failed(result.catalogFailure())
        val products = catalog.productDetailsList.filter {
            it.productId in skus && it.oneTimePurchaseOfferDetails?.formattedPrice?.isNotBlank() == true
        }
        if (products.isEmpty()) {
            val status = catalog.unfetchedProductList.firstOrNull { it.productId in skus }?.statusCode
            val category = when (status) {
                UnfetchedProduct.StatusCode.UNKNOWN -> CatalogError.Temporary
                UnfetchedProduct.StatusCode.NO_ELIGIBLE_OFFER -> CatalogError.Ineligible
                UnfetchedProduct.StatusCode.INVALID_PRODUCT_ID_FORMAT -> CatalogError.Configuration
                else -> CatalogError.MissingProduct
            }
            failed(QueryProductsResult.Failed("Play returned no matching one-time offer", category, status))
        }
        return products
    }

    private fun BillingResult.catalogFailure(): QueryProductsResult.Failed {
        val category = when (responseCode) {
            PlayBilling.BillingResponseCode.FEATURE_NOT_SUPPORTED,
            PlayBilling.BillingResponseCode.BILLING_UNAVAILABLE -> CatalogError.Unsupported
            PlayBilling.BillingResponseCode.ITEM_UNAVAILABLE -> CatalogError.MissingProduct
            PlayBilling.BillingResponseCode.DEVELOPER_ERROR -> CatalogError.Configuration
            else -> CatalogError.Temporary
        }
        return QueryProductsResult.Failed(debugMessage, category, responseCode)
    }

    override suspend fun purchase(sku: String): PurchaseResult = purchaseMutex.withLock {
        if (!billing.isReady) return PurchaseResult.NotConnected
        val details = queryDetails(setOf(sku)) { return PurchaseResult.CatalogUnavailable(it) }.first()
        val deferred = CompletableDeferred<Pair<BillingResult, List<Purchase>?>?>()
        try {
            val launch = Catching {
                withContext(dispatchers.main) {
                    val activity = activityProvider.currentActivity()
                    if (activity == null || activity.isFinishing || activity.isDestroyed) return@withContext null
                    val product = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(details)
                    details.oneTimePurchaseOfferDetails?.offerToken?.takeIf { it.isNotBlank() }?.let {
                        product.setOfferToken(it)
                    }
                    val params = BillingFlowParams.newBuilder()
                        .setProductDetailsParamsList(listOf(product.build()))
                        .build()
                    pendingPurchase = deferred
                    billing.launchBillingFlow(activity, params)
                }
            }.getOrElse { return PurchaseResult.Failed(it.message ?: "Play checkout did not open") }
                ?: return PurchaseResult.NotConnected
            if (launch.responseCode != PlayBilling.BillingResponseCode.OK) {
                return launch.toPurchaseResult(sku, purchases = null)
            }
            val (response, purchases) = withTimeoutOrNull(5.minutes) { deferred.await() }
                ?: return PurchaseResult.CheckOwnership
            response.toPurchaseResult(sku, purchases)
        } finally {
            pendingPurchase = null
        }
    }

    override suspend fun queryOwnedSkus(): QueryOwnedResult {
        if (!billing.isReady) return QueryOwnedResult.NotConnected

        val params = QueryPurchasesParams.newBuilder()
            .setProductType(PlayBilling.ProductType.INAPP)
            .build()

        return Catching {
            withContext(dispatchers.io) { billing.queryPurchasesAsync(params) }
        }.fold(
            onSuccess = { result ->
                if (result.billingResult.responseCode != PlayBilling.BillingResponseCode.OK) {
                    QueryOwnedResult.Failed(result.billingResult.debugMessage)
                } else {
                    // PENDING purchases are not yet paid for (slow card, cash
                    // at a kiosk). Granting on one would hand out the unlock
                    // for free if the payment never lands.
                    val purchased = result.purchasesList
                        .filter { it.purchaseState == Purchase.PurchaseState.PURCHASED }
                    QueryOwnedResult.Success(
                        skus = purchased.flatMap { it.products }.toSet(),
                        purchases = purchased.flatMap { it.toRecords() },
                    )
                }
            },
            onFailure = { QueryOwnedResult.Failed(it.message ?: "queryPurchases failed") },
        )
    }

    override suspend fun acknowledge(purchaseToken: String): Boolean {
        if (!billing.isReady) return false
        val params = AcknowledgePurchaseParams.newBuilder()
            .setPurchaseToken(purchaseToken)
            .build()
        return Catching {
            withContext(dispatchers.io) { billing.acknowledgePurchase(params) }
        }.getOrNull()?.responseCode == PlayBilling.BillingResponseCode.OK
    }

    private fun productDetailsParams(skus: Set<String>): QueryProductDetailsParams =
        QueryProductDetailsParams.newBuilder()
            .setProductList(
                skus.map { sku ->
                    QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(sku)
                        .setProductType(PlayBilling.ProductType.INAPP)
                        .build()
                },
            )
            .build()

    private fun BillingResult.toPurchaseResult(sku: String, purchases: List<Purchase>?): PurchaseResult =
        when (responseCode) {
            PlayBilling.BillingResponseCode.OK -> {
                val record = purchases
                    ?.firstOrNull { sku in it.products && it.purchaseState == Purchase.PurchaseState.PURCHASED }
                    ?.toRecords()?.firstOrNull { it.sku == sku }
                when {
                    record != null -> PurchaseResult.Success(record)

                    // OK with a PENDING item is a deferred payment method:
                    // cash at a shop, a bank transfer, a carrier bill. The
                    // order is real and the money has not arrived. This used
                    // to fall into the branch below and tell a customer in
                    // Barcelona, mid-payment, that their purchase failed.
                    //
                    // The client opts into these at construction with
                    // enablePendingPurchases, so receiving one is a state we
                    // asked for rather than a surprise.
                    purchases?.any { sku in it.products && it.purchaseState == Purchase.PurchaseState.PENDING } == true -> {
                        logger.i { "Purchase pending: the store is waiting on payment" }
                        PurchaseResult.Pending
                    }

                    else -> {
                        // Say what did arrive. The first report of this, from
                        // a customer in Barcelona on 2026-10-25, could not be
                        // diagnosed from the event: the old line said only
                        // that nothing was PURCHASED, so whether the list held
                        // a PENDING item or was empty stayed unknown.
                        val states = purchases?.map { it.purchaseState }
                        logger.w { "Purchase OK but nothing usable. states=$states, count=${purchases?.size ?: 0}" }
                        PurchaseResult.Failed(
                            "No completed purchase in store response (states=$states)",
                        )
                    }
                }
            }

            PlayBilling.BillingResponseCode.USER_CANCELED -> PurchaseResult.UserCancelled

            PlayBilling.BillingResponseCode.ITEM_ALREADY_OWNED -> PurchaseResult.CheckOwnership

            PlayBilling.BillingResponseCode.FEATURE_NOT_SUPPORTED,
            PlayBilling.BillingResponseCode.BILLING_UNAVAILABLE,
            PlayBilling.BillingResponseCode.ITEM_UNAVAILABLE,
            PlayBilling.BillingResponseCode.NETWORK_ERROR,
            PlayBilling.BillingResponseCode.SERVICE_DISCONNECTED,
            PlayBilling.BillingResponseCode.SERVICE_UNAVAILABLE,
            -> PurchaseResult.CatalogUnavailable(catalogFailure())

            else -> PurchaseResult.Failed("Play response $responseCode: $debugMessage")
        }

    /** One Play purchase can cover several products, hence a list. */
    private fun Purchase.toRecords(): List<PurchaseRecord> = products.map { sku ->
        PurchaseRecord(
            sku = sku,
            orderId = orderId.orEmpty(),
            purchaseToken = purchaseToken,
            platform = BillingPlatform.Google,
            purchasedAtEpochMs = purchaseTime,
            isAcknowledged = isAcknowledged,
        )
    }

    private fun ProductDetails.toBillingProduct(): BillingProduct? {
        val offer = oneTimePurchaseOfferDetails ?: return null
        return BillingProduct(
            sku = productId,
            displayPrice = offer.formattedPrice,
            currencyCode = offer.priceCurrencyCode,
            priceMicros = offer.priceAmountMicros,
        )
    }
}
