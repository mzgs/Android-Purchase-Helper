package com.mzgs.purchasehelper

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import android.os.ResultReceiver
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.ProxyBillingActivity

/** Keeps malformed SDK launches from crashing before a purchase result can be delivered. */
class GuardedBillingActivity : ProxyBillingActivity() {
    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        val key = if (intent.hasExtra("BUY_INTENT")) "BUY_INTENT" else "IN_APP_MESSAGE_INTENT"
        if (savedInstanceState != null || intent.getParcelableExtra<PendingIntent>(key) != null) {
            super.onCreate(savedInstanceState)
            return
        }

        // Billing 9.1.0 skips launch for restored state; let it initialize and clean up normally.
        super.onCreate(Bundle())
        if (key == "IN_APP_MESSAGE_INTENT" && intent.hasExtra(key)) {
            intent.getParcelableExtra<ResultReceiver>("in_app_message_result_receiver")?.send(0, null)
        } else {
            sendBroadcast(Intent("com.android.vending.billing.LOCAL_BROADCAST_PURCHASES_UPDATED")
                .setPackage(packageName)
                .putExtra("RESPONSE_CODE", BillingClient.BillingResponseCode.ERROR)
                .putExtra("DEBUG_MESSAGE", "Google Play returned no purchase intent. Please retry.")
                .putExtra("INTENT_SOURCE", "LAUNCH_BILLING_FLOW")
                .putExtra("billingClientTransactionId", intent.getLongExtra("billingClientTransactionId", 0))
                .putExtra("wasServiceAutoReconnected", intent.getBooleanExtra("wasServiceAutoReconnected", false)))
        }
        finish()
    }
}
