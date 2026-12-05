package au.com.thesoloserviceprovider.solo

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClient.ProductType
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.android.billingclient.api.queryProductDetails
import com.android.billingclient.api.queryPurchasesAsync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Google Play Billing for SOLO AI Pro. It only reads offers and purchases and opens Play's
 * purchase sheet: the SOLO server checks and acknowledges every purchase, so nothing here
 * acknowledges or consumes. Any failure (no Play Store, Play switched off) reads as
 * "not available"; it never crashes the app.
 */
class PlayBilling(context: Context) : BillingGateway, PurchasesUpdatedListener {
  private val app = context.applicationContext
  @Volatile private var listener: ((PurchaseEvent) -> Unit)? = null
  /** The SOLO AI Pro product from the last offers query; the purchase sheet needs it. */
  @Volatile private var product: ProductDetails? = null
  private val connecting = Mutex()

  private val clientHolder = lazy {
    BillingClient.newBuilder(app)
      .setListener(this)
      .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
      .enableAutoServiceReconnection()
      .build()
  }
  private val client: BillingClient by clientHolder

  override fun setListener(listener: (PurchaseEvent) -> Unit) {
    this.listener = listener
  }

  /** Connects to Google Play if needed. False when billing isn't available on this phone. */
  private suspend fun ready(): Boolean = connecting.withLock {
    try {
      if (client.isReady) return@withLock true
      withTimeoutOrNull(CONNECT_TIMEOUT_MS) {
        suspendCancellableCoroutine<Boolean> { cont ->
          client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
              if (cont.isActive) cont.resume(result.responseCode == BillingResponseCode.OK)
            }

            override fun onBillingServiceDisconnected() {
              if (cont.isActive) cont.resume(false)
            }
          })
        }
      } ?: false
    } catch (e: RuntimeException) {
      false
    }
  }

  override suspend fun loadPlans(): List<PlanOffer>? {
    if (!ready()) return null
    return try {
      val params = QueryProductDetailsParams.newBuilder().setProductList(listOf(
        QueryProductDetailsParams.Product.newBuilder().setProductId(ProProduct.ID).setProductType(ProductType.SUBS).build(),
      )).build()
      val result = client.queryProductDetails(params)
      if (result.billingResult.responseCode != BillingResponseCode.OK) return null
      val details = result.productDetailsList.orEmpty().firstOrNull { it.productId == ProProduct.ID } ?: return emptyList()
      product = details
      details.subscriptionOfferDetails.orEmpty().map { offer ->
        PlanOffer(
          basePlanId = offer.basePlanId,
          offerId = offer.offerId,
          offerToken = offer.offerToken,
          phases = offer.pricingPhases.pricingPhaseList.map { p ->
            PlanPhase(p.formattedPrice, p.priceAmountMicros, p.billingPeriod, p.billingCycleCount, p.recurrenceMode)
          },
        )
      }
    } catch (e: RuntimeException) {
      null
    }
  }

  override suspend fun purchases(): List<OwnedPurchase>? {
    if (!ready()) return null
    return try {
      val result = client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(ProductType.SUBS).build())
      if (result.billingResult.responseCode != BillingResponseCode.OK) null
      else result.purchasesList.map { it.toOwned() }
    } catch (e: RuntimeException) {
      null
    }
  }

  override suspend fun launch(activity: Activity, offer: PlanOffer, accountId: String?): PurchaseEvent? {
    if (!ready()) return PurchaseEvent.Failed(BillingMessages.UNAVAILABLE)
    val details = product
    if (details == null || details.subscriptionOfferDetails.orEmpty().none { it.offerToken == offer.offerToken }) {
      return PurchaseEvent.Failed("This plan isn't available right now.")
    }
    return try {
      val builder = BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(
        BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(details).setOfferToken(offer.offerToken).build(),
      ))
      BillingPolicy.accountIdForPlay(accountId)?.let { builder.setObfuscatedAccountId(it) }
      val result = withContext(Dispatchers.Main) {
        if (activity.isFinishing || activity.isDestroyed) null else client.launchBillingFlow(activity, builder.build())
      } ?: return PurchaseEvent.Cancelled
      when (result.responseCode) {
        BillingResponseCode.OK -> null
        BillingResponseCode.USER_CANCELED -> PurchaseEvent.Cancelled
        BillingResponseCode.ITEM_ALREADY_OWNED -> PurchaseEvent.AlreadyOwned
        else -> PurchaseEvent.Failed(BillingMessages.failure(result.responseCode, result.onPurchasesUpdatedSubResponseCode))
      }
    } catch (e: RuntimeException) {
      PurchaseEvent.Failed(BillingMessages.UNAVAILABLE)
    }
  }

  override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
    val event = when (result.responseCode) {
      BillingResponseCode.OK -> PurchaseEvent.Updated(purchases.orEmpty().map { it.toOwned() })
      BillingResponseCode.USER_CANCELED -> PurchaseEvent.Cancelled
      BillingResponseCode.ITEM_ALREADY_OWNED -> PurchaseEvent.AlreadyOwned
      else -> PurchaseEvent.Failed(BillingMessages.failure(result.responseCode, result.onPurchasesUpdatedSubResponseCode))
    }
    listener?.invoke(event)
  }

  override fun end() {
    listener = null
    if (clientHolder.isInitialized()) {
      try { client.endConnection() } catch (e: RuntimeException) { /* already closed */ }
    }
  }

  private fun Purchase.toOwned() = OwnedPurchase(
    token = purchaseToken,
    products = products.toList(),
    state = when (purchaseState) {
      Purchase.PurchaseState.PURCHASED -> OwnedPurchase.State.PURCHASED
      Purchase.PurchaseState.PENDING -> OwnedPurchase.State.PENDING
      else -> OwnedPurchase.State.OTHER
    },
    acknowledged = isAcknowledged,
    autoRenewing = isAutoRenewing,
  )

  private companion object {
    const val CONNECT_TIMEOUT_MS = 15_000L
  }
}
