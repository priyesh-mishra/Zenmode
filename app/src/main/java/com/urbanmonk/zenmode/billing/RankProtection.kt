package com.urbanmonk.zenmode.billing

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.urbanmonk.zenmode.BuildConfig
import com.urbanmonk.zenmode.session.SessionHistory

/**
 * Rank protection: a one-time Play purchase. Missed days use up to five streak
 * freezes a month, and past those the streak only drops back to the start of
 * its rank, so a rank is never lost. Without it, a missed day ends the streak.
 *
 * The owned state is cached on the device so the app works offline, and is
 * re-checked with Play each time a screen connects: a refunded purchase is
 * taken away there, and a purchase made on another device is restored.
 */
object RankProtection {
    const val PRODUCT_ID = "rank_protection"

    private const val PREFS_NAME = "zen_billing"
    private const val KEY_OWNED = "rank_protection_owned"
    // Debug builds only: lets tests turn protection on without Play.
    private const val KEY_DEBUG_FORCE = "debug_force_protection"

    /** True when ranks are kept after a missed day. */
    var active by mutableStateOf(false)
        private set

    /** Localised price from Play, or null until it has loaded. */
    var price by mutableStateOf<String?>(null)
        internal set

    private var loaded = false

    /** Non-Compose check, for code outside the UI (the streak, the widget). */
    fun isOwned(context: Context): Boolean {
        val prefs = prefs(context)
        return prefs.getBoolean(KEY_OWNED, false) ||
            (BuildConfig.DEBUG && prefs.getBoolean(KEY_DEBUG_FORCE, false))
    }

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        active = isOwned(context)
    }

    internal fun setOwned(context: Context, owned: Boolean) {
        val was = isOwned(context)
        prefs(context).edit().putBoolean(KEY_OWNED, owned).apply()
        // A new purchase brings back a rank a missed day took away.
        if (owned && !was) SessionHistory(context).restoreProtectedRank()
        active = isOwned(context)
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}

/**
 * Talks to Play for [RankProtection]. One per screen that can sell it: call
 * [connect] when the screen opens and [close] when it goes away.
 */
class RankProtectionBilling(context: Context) : PurchasesUpdatedListener {

    private val app = context.applicationContext
    private val client = BillingClient.newBuilder(app)
        .setListener(this)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .build()
    private var product: ProductDetails? = null

    fun connect() {
        RankProtection.load(app)
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                    Log.i(TAG, "Billing unavailable: ${result.responseCode}")
                    return
                }
                refreshOwned()
                loadProduct()
            }

            override fun onBillingServiceDisconnected() {
                // Auto-reconnection retries on the next call.
            }
        })
    }

    fun close() {
        client.endConnection()
    }

    /**
     * Opens Play's purchase sheet. Returns false when the product could not be
     * loaded (no Play Store, offline, or not set up in Play Console yet).
     */
    fun buy(activity: Activity): Boolean {
        val details = product ?: return false
        val params = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(
                listOf(BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(details).build())
            )
            .build()
        return client.launchBillingFlow(activity, params).responseCode == BillingClient.BillingResponseCode.OK
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> purchases?.let { handle(it, complete = false) }
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> refreshOwned()
            else -> Log.i(TAG, "Purchase not completed: ${result.responseCode}")
        }
    }

    private fun refreshOwned() {
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()
        client.queryPurchasesAsync(params) { result, purchases ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) handle(purchases, complete = true)
        }
    }

    /**
     * @param complete true when [purchases] is everything the account owns, so a
     *   missing purchase means it was refunded or never made.
     */
    private fun handle(purchases: List<Purchase>, complete: Boolean) {
        val owned = purchases.filter {
            RankProtection.PRODUCT_ID in it.products && it.purchaseState == Purchase.PurchaseState.PURCHASED
        }
        owned.filterNot { it.isAcknowledged }.forEach { purchase ->
            // Unacknowledged purchases are refunded by Play after three days.
            val ack = AcknowledgePurchaseParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()
            client.acknowledgePurchase(ack) { r -> Log.i(TAG, "Acknowledge: ${r.responseCode}") }
        }
        if (owned.isNotEmpty()) RankProtection.setOwned(app, true)
        else if (complete) RankProtection.setOwned(app, false)
    }

    private fun loadProduct() {
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(
                listOf(
                    QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(RankProtection.PRODUCT_ID)
                        .setProductType(BillingClient.ProductType.INAPP)
                        .build()
                )
            )
            .build()
        client.queryProductDetailsAsync(params) { result, details ->
            if (result.responseCode != BillingClient.BillingResponseCode.OK) return@queryProductDetailsAsync
            product = details.productDetailsList.firstOrNull()
            RankProtection.price = product?.oneTimePurchaseOfferDetails?.formattedPrice
        }
    }

    private companion object {
        const val TAG = "RankProtection"
    }
}
