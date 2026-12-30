package com.mzgs.purchasehelper

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.annotation.UiThread
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ConsumeParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.android.billingclient.api.UnfetchedProduct

class PurchaseHelper internal constructor(
    private val listener: Listener?,
    billingClientFactory: (PurchasesUpdatedListener) -> BillingClient,
) : PurchasesUpdatedListener {

    constructor(
        context: Context,
        listener: Listener? = null,
        enablePendingPrepaidPlans: Boolean = false,
    ) : this(listener, { updates ->
        val pendingPurchasesParams = PendingPurchasesParams.newBuilder()
            .enableOneTimeProducts()
            .apply { if (enablePendingPrepaidPlans) enablePrepaidPlans() }
            .build()
        BillingClient.newBuilder(context.applicationContext)
            .setListener(updates)
            .enablePendingPurchases(pendingPurchasesParams)
            .enableAutoServiceReconnection()
            .build()
    })

    interface Listener {
        fun onBillingDisconnected() = Unit
        fun onPurchasesUpdated(result: BillingResult, purchases: List<Purchase>) = Unit
        fun onPurchaseCompleted(purchase: Purchase) = Unit
        fun onPurchasePending(purchase: Purchase) = Unit
        fun onPurchaseError(result: BillingResult) = Unit
    }

    data class ProductQueryResult(
        val billingResult: BillingResult,
        val products: List<ProductDetails>,
        val unfetchedProducts: List<UnfetchedProduct>,
    )

    data class PurchasesQueryResult(
        val billingResult: BillingResult,
        val purchases: List<Purchase>,
    )

    data class ActiveProductsResult(
        val billingResult: BillingResult,
        val purchases: List<Purchase>,
        val inAppPurchases: List<Purchase>,
        val subscriptionPurchases: List<Purchase>,
    )

    data class HasPurchasedProductResult(
        val billingResult: BillingResult,
        val hasPurchased: Boolean,
        val purchases: List<Purchase>,
    )

    data class ActiveSubscriptionResult(
        val billingResult: BillingResult,
        val hasActiveSubscription: Boolean,
        val purchases: List<Purchase>,
    )

    companion object {
        @Volatile
        private var instance: PurchaseHelper? = null

        @JvmStatic
        @JvmOverloads
        fun init(
            context: Context,
            listener: Listener? = null,
            enablePendingPrepaidPlans: Boolean = false,
        ): PurchaseHelper {
            val helper = PurchaseHelper(
                context = context,
                listener = listener,
                enablePendingPrepaidPlans = enablePendingPrepaidPlans,
            )
            val previous = synchronized(this) { instance.also { instance = helper } }
            previous?.endConnection()
            helper.startConnection()
            return helper
        }

        @JvmStatic
        fun getInstance(): PurchaseHelper? = instance

        @JvmStatic
        fun requireInstance(): PurchaseHelper = instance
            ?: error("PurchaseHelper.init(context, listener) must be called before using static methods.")

        @JvmStatic
        fun isInitialized(): Boolean = instance != null

        @JvmStatic
        fun clear() {
            val previous = synchronized(this) { instance.also { instance = null } }
            previous?.endConnection()
        }

        val isReady: Boolean
            get() = requireInstance().isReady

        fun startConnection(callback: (BillingResult) -> Unit = {}) {
            requireInstance().startConnection(callback)
        }

        fun endConnection() {
            requireInstance().endConnection()
        }

        fun getProducts(
            productIds: List<String>,
            @BillingClient.ProductType productType: String,
            callback: (ProductQueryResult) -> Unit,
        ) {
            requireInstance().getProducts(productIds, productType, callback)
        }

        fun getInAppProducts(
            productIds: List<String>,
            callback: (ProductQueryResult) -> Unit,
        ) {
            requireInstance().getInAppProducts(productIds, callback)
        }

        fun getSubscriptionProducts(
            productIds: List<String>,
            callback: (ProductQueryResult) -> Unit,
        ) {
            requireInstance().getSubscriptionProducts(productIds, callback)
        }

        @UiThread
        fun buyProduct(
            activity: Activity,
            productDetails: ProductDetails,
            offerToken: String? = null,
            obfuscatedAccountId: String? = null,
            obfuscatedProfileId: String? = null,
        ): BillingResult {
            val helper = requireInstance()
            return helper.buyProduct(
                activity = activity,
                productDetails = productDetails,
                offerToken = offerToken,
                obfuscatedAccountId = obfuscatedAccountId,
                obfuscatedProfileId = obfuscatedProfileId,
            )
        }

        fun buyProduct(
            activity: Activity,
            productId: String,
            @BillingClient.ProductType productType: String,
            offerToken: String? = null,
            obfuscatedAccountId: String? = null,
            obfuscatedProfileId: String? = null,
            callback: (BillingResult) -> Unit,
        ) {
            requireInstance().buyProduct(
                activity = activity,
                productId = productId,
                productType = productType,
                offerToken = offerToken,
                obfuscatedAccountId = obfuscatedAccountId,
                obfuscatedProfileId = obfuscatedProfileId,
                callback = callback,
            )
        }

        fun queryPurchases(
            @BillingClient.ProductType productType: String,
            includeSuspendedSubscriptions: Boolean = false,
            callback: (PurchasesQueryResult) -> Unit,
        ) {
            requireInstance().queryPurchases(productType, includeSuspendedSubscriptions, callback)
        }

        fun getActiveProducts(
            productIds: Set<String> = emptySet(),
            includeInAppProducts: Boolean = true,
            includeSubscriptions: Boolean = true,
            includeSuspendedSubscriptions: Boolean = false,
            callback: (ActiveProductsResult) -> Unit,
        ) {
            requireInstance().getActiveProducts(
                productIds = productIds,
                includeInAppProducts = includeInAppProducts,
                includeSubscriptions = includeSubscriptions,
                includeSuspendedSubscriptions = includeSuspendedSubscriptions,
                callback = callback,
            )
        }

        fun getActiveInAppProducts(
            productIds: Set<String> = emptySet(),
            callback: (PurchasesQueryResult) -> Unit,
        ) {
            requireInstance().getActiveInAppProducts(productIds, callback)
        }

        fun getActiveSubscriptions(
            productIds: Set<String> = emptySet(),
            includeSuspendedSubscriptions: Boolean = false,
            callback: (PurchasesQueryResult) -> Unit,
        ) {
            requireInstance().getActiveSubscriptions(productIds, includeSuspendedSubscriptions, callback)
        }

        fun hasPurchasedProduct(
            productId: String,
            includeInAppProducts: Boolean = true,
            includeSubscriptions: Boolean = true,
            includeSuspendedSubscriptions: Boolean = false,
            callback: (HasPurchasedProductResult) -> Unit,
        ) {
            requireInstance().hasPurchasedProduct(
                productId = productId,
                includeInAppProducts = includeInAppProducts,
                includeSubscriptions = includeSubscriptions,
                includeSuspendedSubscriptions = includeSuspendedSubscriptions,
                callback = callback,
            )
        }

        fun hasPurchasedInAppProduct(
            productId: String,
            callback: (HasPurchasedProductResult) -> Unit,
        ) {
            requireInstance().hasPurchasedInAppProduct(productId, callback)
        }

        fun hasPurchasedSubscription(
            productId: String,
            includeSuspendedSubscriptions: Boolean = false,
            callback: (HasPurchasedProductResult) -> Unit,
        ) {
            requireInstance().hasPurchasedSubscription(productId, includeSuspendedSubscriptions, callback)
        }

        fun hasActiveSubscription(
            callback: (ActiveSubscriptionResult) -> Unit,
        ) {
            requireInstance().hasActiveSubscription(callback)
        }

        fun acknowledgePurchase(
            purchase: Purchase,
            callback: (BillingResult) -> Unit,
        ) {
            requireInstance().acknowledgePurchase(purchase, callback)
        }

        fun consumePurchase(
            purchase: Purchase,
            callback: (BillingResult, purchaseToken: String) -> Unit,
        ) {
            requireInstance().consumePurchase(purchase, callback)
        }
    }

    private val lock = Any()
    private val connectionCallbacks = mutableListOf<(BillingResult) -> Unit>()
    private var isConnecting = false
    @Volatile private var closed = false
    private val billingClient = billingClientFactory(this)

    val isReady: Boolean
        get() = !closed && billingClient.isReady

    fun startConnection(callback: (BillingResult) -> Unit = {}) {
        var shouldStartConnection = false
        var immediateResult: BillingResult? = null
        synchronized(lock) {
            when {
                closed -> immediateResult = closedResult()
                billingClient.isReady -> immediateResult = billingResult(BillingClient.BillingResponseCode.OK, "Billing client is already connected.")
                else -> {
                    connectionCallbacks.add(callback)
                    if (!isConnecting) {
                        isConnecting = true
                        shouldStartConnection = true
                    }
                }
            }
        }
        immediateResult?.let { callback(it); return }

        if (!shouldStartConnection) {
            return
        }

        try {
            billingClient.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(billingResult: BillingResult) {
                    val callbacks = synchronized(lock) {
                        if (closed) return
                        isConnecting = false
                        connectionCallbacks.toList().also { connectionCallbacks.clear() }
                    }
                    callbacks.forEach { it(billingResult) }
                }

                override fun onBillingServiceDisconnected() {
                    val callbacks = synchronized(lock) {
                        if (closed) return
                        isConnecting = false
                        connectionCallbacks.toList().also { connectionCallbacks.clear() }
                    }
                    val result = billingResult(BillingClient.BillingResponseCode.SERVICE_DISCONNECTED, "Billing service disconnected.")
                    callbacks.forEach { it(result) }
                    if (!closed) listener?.onBillingDisconnected()
                }
            })
        } catch (e: RuntimeException) {
            val callbacks = synchronized(lock) {
                isConnecting = false
                connectionCallbacks.toList().also { connectionCallbacks.clear() }
            }
            val result = billingResult(
                BillingClient.BillingResponseCode.BILLING_UNAVAILABLE,
                e.message ?: "Failed to start billing connection.",
            )
            callbacks.forEach { it(result) }
        }
    }

    fun endConnection() {
        val callbacks = synchronized(lock) {
            if (closed) return
            closed = true
            isConnecting = false
            connectionCallbacks.toList().also { connectionCallbacks.clear() }
        }
        try {
            billingClient.endConnection()
        } finally {
            val result = closedResult()
            callbacks.forEach { it(result) }
        }
    }

    private fun closedResult() = billingResult(BillingClient.BillingResponseCode.SERVICE_DISCONNECTED, "PurchaseHelper has been closed. Initialize a new instance.")

    private fun onMain(action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) action()
        else Handler(Looper.getMainLooper()).post { action() }
    }

    fun getProducts(
        productIds: List<String>,
        @BillingClient.ProductType productType: String,
        callback: (ProductQueryResult) -> Unit,
    ) {
        if (productIds.isEmpty()) {
            callback(
                ProductQueryResult(
                    billingResult(BillingClient.BillingResponseCode.OK, "No products requested."),
                    emptyList(),
                    emptyList(),
                )
            )
            return
        }

        executeWhenReady(
            onConnectionFailed = { billingResult ->
                callback(ProductQueryResult(billingResult, emptyList(), emptyList()))
            }
        ) {
            val products = productIds.distinct().map { productId ->
                QueryProductDetailsParams.Product.newBuilder()
                    .setProductId(productId)
                    .setProductType(productType)
                    .build()
            }

            val params = QueryProductDetailsParams.newBuilder()
                .setProductList(products)
                .build()

            billingClient.queryProductDetailsAsync(params) { billingResult, productDetailsResult ->
                callback(
                    if (closed) ProductQueryResult(closedResult(), emptyList(), emptyList()) else ProductQueryResult(
                        billingResult = billingResult,
                        products = productDetailsResult.productDetailsList,
                        unfetchedProducts = productDetailsResult.unfetchedProductList,
                    )
                )
            }
        }
    }

    fun getInAppProducts(
        productIds: List<String>,
        callback: (ProductQueryResult) -> Unit,
    ) = getProducts(productIds, BillingClient.ProductType.INAPP, callback)

    fun getSubscriptionProducts(
        productIds: List<String>,
        callback: (ProductQueryResult) -> Unit,
    ) = getProducts(productIds, BillingClient.ProductType.SUBS, callback)

    @UiThread
    fun buyProduct(
        activity: Activity,
        productDetails: ProductDetails,
        offerToken: String? = null,
        obfuscatedAccountId: String? = null,
        obfuscatedProfileId: String? = null,
    ): BillingResult {
        if (closed) return closedResult()
        if (Looper.myLooper() != Looper.getMainLooper()) {
            return billingResult(BillingClient.BillingResponseCode.DEVELOPER_ERROR, "The ProductDetails overload must be called on the main thread.")
        }
        if (activity.isFinishing || activity.isDestroyed) {
            return billingResult(BillingClient.BillingResponseCode.DEVELOPER_ERROR, "The purchase activity is no longer active.")
        }
        val tokens = productDetails.offerTokens()
        if (offerToken != null && (offerToken.isBlank() || offerToken !in tokens)) {
            return billingResult(BillingClient.BillingResponseCode.DEVELOPER_ERROR, "Select an offer token from this product's available offers.")
        }
        if (offerToken == null && tokens.size > 1) {
            return billingResult(BillingClient.BillingResponseCode.DEVELOPER_ERROR, "Multiple offers are available. Pass the offer token for the plan shown to the user.")
        }
        val selectedToken = offerToken ?: tokens.singleOrNull()
        if (productDetails.productType == BillingClient.ProductType.SUBS && selectedToken == null) {
            return billingResult(BillingClient.BillingResponseCode.ITEM_UNAVAILABLE, "No subscription offers are available.")
        }
        val productDetailsParamsBuilder = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(productDetails)

        if (selectedToken != null) {
            productDetailsParamsBuilder.setOfferToken(selectedToken)
        }

        val billingFlowParamsBuilder = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productDetailsParamsBuilder.build()))

        if (!obfuscatedAccountId.isNullOrBlank()) {
            billingFlowParamsBuilder.setObfuscatedAccountId(obfuscatedAccountId)
        }
        if (!obfuscatedProfileId.isNullOrBlank()) {
            billingFlowParamsBuilder.setObfuscatedProfileId(obfuscatedProfileId)
        }

        return billingClient.launchBillingFlow(activity, billingFlowParamsBuilder.build())
    }

    fun buyProduct(
        activity: Activity,
        productId: String,
        @BillingClient.ProductType productType: String,
        offerToken: String? = null,
        obfuscatedAccountId: String? = null,
        obfuscatedProfileId: String? = null,
        callback: (BillingResult) -> Unit,
    ) {
        onMain {
            getProducts(listOf(productId), productType) { result ->
                onMain launch@ {
                    if (result.billingResult.responseCode != BillingClient.BillingResponseCode.OK) {
                        callback(result.billingResult)
                        return@launch
                    }

                    val productDetails = result.products.firstOrNull()
                    if (productDetails == null) {
                        callback(billingResult(BillingClient.BillingResponseCode.ITEM_UNAVAILABLE, "Product not found: $productId"))
                        return@launch
                    }

                    callback(
                        buyProduct(
                            activity = activity,
                            productDetails = productDetails,
                            offerToken = offerToken,
                            obfuscatedAccountId = obfuscatedAccountId,
                            obfuscatedProfileId = obfuscatedProfileId,
                        )
                    )
                }
            }
        }
    }

    fun queryPurchases(
        @BillingClient.ProductType productType: String,
        includeSuspendedSubscriptions: Boolean = false,
        callback: (PurchasesQueryResult) -> Unit,
    ) {
        executeWhenReady(
            onConnectionFailed = { billingResult ->
                callback(PurchasesQueryResult(billingResult, emptyList()))
            }
        ) {
            val paramsBuilder = QueryPurchasesParams.newBuilder()
                .setProductType(productType)

            if (productType == BillingClient.ProductType.SUBS) {
                paramsBuilder.includeSuspendedSubscriptions(includeSuspendedSubscriptions)
            }

            billingClient.queryPurchasesAsync(paramsBuilder.build()) { billingResult, purchases ->
                callback(if (closed) PurchasesQueryResult(closedResult(), emptyList()) else PurchasesQueryResult(billingResult, purchases))
            }
        }
    }

    fun getActiveProducts(
        productIds: Set<String> = emptySet(),
        includeInAppProducts: Boolean = true,
        includeSubscriptions: Boolean = true,
        includeSuspendedSubscriptions: Boolean = false,
        callback: (ActiveProductsResult) -> Unit,
    ) {
        if (!includeInAppProducts && !includeSubscriptions) {
            val result = billingResult(BillingClient.BillingResponseCode.OK, "No product types requested.")
            callback(ActiveProductsResult(result, emptyList(), emptyList(), emptyList()))
            return
        }

        fun complete(
            inAppResult: PurchasesQueryResult?,
            subscriptionResult: PurchasesQueryResult?,
        ) {
            val inAppPurchases = inAppResult?.purchases.orEmpty()
            val subscriptionPurchases = subscriptionResult?.purchases.orEmpty()
            callback(
                ActiveProductsResult(
                    billingResult = mergeBillingResults(inAppResult?.billingResult, subscriptionResult?.billingResult),
                    purchases = inAppPurchases + subscriptionPurchases,
                    inAppPurchases = inAppPurchases,
                    subscriptionPurchases = subscriptionPurchases,
                )
            )
        }

        if (includeInAppProducts) {
            getActiveInAppProducts(productIds) { inAppResult ->
                if (includeSubscriptions) {
                    getActiveSubscriptions(productIds, includeSuspendedSubscriptions) { subscriptionResult ->
                        complete(inAppResult, subscriptionResult)
                    }
                } else {
                    complete(inAppResult, null)
                }
            }
        } else {
            getActiveSubscriptions(productIds, includeSuspendedSubscriptions) { subscriptionResult ->
                complete(null, subscriptionResult)
            }
        }
    }

    fun getActiveInAppProducts(
        productIds: Set<String> = emptySet(),
        callback: (PurchasesQueryResult) -> Unit,
    ) {
        getActivePurchases(
            productType = BillingClient.ProductType.INAPP,
            productIds = productIds,
            callback = callback,
        )
    }

    fun getActiveSubscriptions(
        productIds: Set<String> = emptySet(),
        includeSuspendedSubscriptions: Boolean = false,
        callback: (PurchasesQueryResult) -> Unit,
    ) {
        getActivePurchases(
            productType = BillingClient.ProductType.SUBS,
            productIds = productIds,
            includeSuspendedSubscriptions = includeSuspendedSubscriptions,
            callback = callback,
        )
    }

    fun hasPurchasedProduct(
        productId: String,
        includeInAppProducts: Boolean = true,
        includeSubscriptions: Boolean = true,
        includeSuspendedSubscriptions: Boolean = false,
        callback: (HasPurchasedProductResult) -> Unit,
    ) {
        getActiveProducts(
            productIds = setOf(productId),
            includeInAppProducts = includeInAppProducts,
            includeSubscriptions = includeSubscriptions,
            includeSuspendedSubscriptions = includeSuspendedSubscriptions,
        ) { result ->
            // Purchases in result.purchases are already verified from an OK query.
            callback(
                HasPurchasedProductResult(
                    billingResult = result.billingResult,
                    hasPurchased = result.purchases.isNotEmpty(),
                    purchases = result.purchases,
                )
            )
        }
    }

    fun hasPurchasedInAppProduct(
        productId: String,
        callback: (HasPurchasedProductResult) -> Unit,
    ) {
        getActiveInAppProducts(setOf(productId)) { result ->
            callback(result.toHasPurchasedProductResult())
        }
    }

    fun hasPurchasedSubscription(
        productId: String,
        includeSuspendedSubscriptions: Boolean = false,
        callback: (HasPurchasedProductResult) -> Unit,
    ) {
        getActiveSubscriptions(setOf(productId), includeSuspendedSubscriptions) { result ->
            callback(result.toHasPurchasedProductResult())
        }
    }

    fun hasActiveSubscription(
        callback: (ActiveSubscriptionResult) -> Unit,
    ) {
        getActiveSubscriptions { result ->
            callback(
                ActiveSubscriptionResult(
                    billingResult = result.billingResult,
                    hasActiveSubscription = result.billingResult.responseCode == BillingClient.BillingResponseCode.OK &&
                        result.purchases.isNotEmpty(),
                    purchases = result.purchases,
                )
            )
        }
    }

    fun acknowledgePurchase(
        purchase: Purchase,
        callback: (BillingResult) -> Unit,
    ) {
        if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED) {
            callback(billingResult(BillingClient.BillingResponseCode.DEVELOPER_ERROR, "Only purchased items can be acknowledged."))
            return
        }

        if (purchase.isAcknowledged) {
            callback(billingResult(BillingClient.BillingResponseCode.OK, "Purchase is already acknowledged."))
            return
        }

        executeWhenReady(callback) {
            val params = AcknowledgePurchaseParams.newBuilder()
                .setPurchaseToken(purchase.purchaseToken)
                .build()

            billingClient.acknowledgePurchase(params, callback)
        }
    }

    fun consumePurchase(
        purchase: Purchase,
        callback: (BillingResult, purchaseToken: String) -> Unit,
    ) {
        if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED) {
            callback(billingResult(BillingClient.BillingResponseCode.DEVELOPER_ERROR, "Only purchased items can be consumed."), purchase.purchaseToken)
            return
        }
        executeWhenReady({ callback(it, purchase.purchaseToken) }) {
            val params = ConsumeParams.newBuilder()
                .setPurchaseToken(purchase.purchaseToken)
                .build()

            billingClient.consumeAsync(params, callback)
        }
    }

    override fun onPurchasesUpdated(billingResult: BillingResult, purchases: MutableList<Purchase>?) {
        if (closed) return
        val purchaseList = purchases.orEmpty()
        val result = when {
            billingResult.responseCode != BillingClient.BillingResponseCode.OK -> billingResult
            purchaseList.isEmpty() -> billingResult(BillingClient.BillingResponseCode.ERROR, "Google Play returned no purchases.")
            purchaseList.all { it.isSuspended } -> billingResult(BillingClient.BillingResponseCode.ERROR, "The returned subscriptions are suspended.")
            else -> billingResult
        }
        listener?.onPurchasesUpdated(result, purchaseList)
        if (closed) return

        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            listener?.onPurchaseError(result)
            return
        }

        purchaseList.forEach { purchase ->
            if (closed) return
            when (purchase.purchaseState) {
                Purchase.PurchaseState.PURCHASED -> if (!purchase.isSuspended) listener?.onPurchaseCompleted(purchase)
                Purchase.PurchaseState.PENDING -> listener?.onPurchasePending(purchase)
                else -> Unit
            }
        }
    }

    private fun executeWhenReady(
        onConnectionFailed: (BillingResult) -> Unit,
        block: () -> Unit,
    ) {
        if (isReady) {
            block()
            return
        }

        startConnection { billingResult ->
            if (closed) {
                onConnectionFailed(closedResult())
            } else if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                block()
            } else {
                onConnectionFailed(billingResult)
            }
        }
    }

    private fun getActivePurchases(
        @BillingClient.ProductType productType: String,
        productIds: Set<String>,
        includeSuspendedSubscriptions: Boolean = false,
        callback: (PurchasesQueryResult) -> Unit,
    ) {
        queryPurchases(productType, includeSuspendedSubscriptions) { result ->
            callback(
                PurchasesQueryResult(
                    billingResult = result.billingResult,
                    purchases = if (result.billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                        result.purchases.filter { purchase -> purchase.isActive(productIds) }
                    } else {
                        emptyList()
                    },
                )
            )
        }
    }

    private fun Purchase.isActive(productIds: Set<String>): Boolean =
        purchaseState == Purchase.PurchaseState.PURCHASED && !isSuspended &&
            (productIds.isEmpty() || products.any(productIds::contains))

    private fun PurchasesQueryResult.toHasPurchasedProductResult(): HasPurchasedProductResult =
        HasPurchasedProductResult(
            billingResult = billingResult,
            hasPurchased = billingResult.responseCode == BillingClient.BillingResponseCode.OK &&
                purchases.isNotEmpty(),
            purchases = purchases,
        )

    private fun mergeBillingResults(
        first: BillingResult?,
        second: BillingResult?,
    ): BillingResult {
        val results = listOfNotNull(first, second)
        val ok = results.firstOrNull { it.responseCode == BillingClient.BillingResponseCode.OK }
        val nonOk = results.filter { it.responseCode != BillingClient.BillingResponseCode.OK }
        if (ok != null && nonOk.all { it.responseCode == BillingClient.BillingResponseCode.FEATURE_NOT_SUPPORTED }) {
            return ok
        }
        return nonOk.firstOrNull()
            ?: ok
            ?: billingResult(BillingClient.BillingResponseCode.OK, "No product types requested.")
    }

    private fun ProductDetails.offerTokens(): List<String> =
        (if (productType == BillingClient.ProductType.SUBS) subscriptionOfferDetails.orEmpty().map { it.offerToken }
        else oneTimePurchaseOfferDetailsList?.mapNotNull { it.offerToken }
            ?: listOfNotNull(oneTimePurchaseOfferDetails?.offerToken))
            .filter { it.isNotBlank() }.distinct()

    private fun billingResult(
        responseCode: Int,
        debugMessage: String,
    ): BillingResult = BillingResult.newBuilder()
        .setResponseCode(responseCode)
        .setDebugMessage(debugMessage)
        .build()
}
