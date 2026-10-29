package com.mzgs.purchasehelper

import android.app.Activity
import android.app.Application
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.os.ResultReceiver
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.ProxyBillingActivity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class GuardedBillingActivityTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val action = "com.android.vending.billing.LOCAL_BROADCAST_PURCHASES_UPDATED"
    private fun results() = shadowOf(app).broadcastIntents.filter { it.action == action }
    private fun pendingIntent() = PendingIntent.getActivity(app, 0,
        Intent(app, Activity::class.java), PendingIntent.FLAG_IMMUTABLE)

    @Test fun originalSdkCrashesWithTheReportedNullIntent() {
        val error = assertThrows(NullPointerException::class.java) {
            Robolectric.buildActivity(ProxyBillingActivity::class.java,
                Intent().putExtra("BUY_INTENT", null as PendingIntent?)).create()
        }
        assertEquals("onCreate", error.stackTrace.first().methodName)
    }

    @Test fun sdkComponentResolvesToThePrivateGuard() {
        val info = app.packageManager.getActivityInfo(ComponentName(app, ProxyBillingActivity::class.java), 0)
        assertEquals(GuardedBillingActivity::class.java.name, info.targetActivity)
        assertFalse(info.exported)
    }

    @Test fun nullPurchaseIntentFinishesAndReportsOneError() {
        val intent = Intent().putExtra("BUY_INTENT", null as PendingIntent?)
            .putExtra("billingClientTransactionId", 123L)
        val controller = Robolectric.buildActivity(GuardedBillingActivity::class.java, intent).create()
        assertTrue(controller.get().isFinishing)
        assertNull(shadowOf(controller.get()).lastIntentSenderRequest)
        controller.destroy()
        val result = results().single()
        assertEquals(app.packageName, result.`package`)
        assertEquals(BillingClient.BillingResponseCode.ERROR, result.getIntExtra("RESPONSE_CODE", -1))
        assertEquals(123L, result.getLongExtra("billingClientTransactionId", -1))
    }

    @Test fun missingExtrasAlsoFinishWithoutCrashing() {
        val controller = Robolectric.buildActivity(GuardedBillingActivity::class.java).create()
        assertTrue(controller.get().isFinishing)
        controller.destroy()
        assertEquals(1, results().size)
    }

    @Test
    @Config(sdk = [24, 35])
    fun validPurchaseIntentReachesTheSdkUnchanged() {
        val pending = pendingIntent()
        val controller = Robolectric.buildActivity(GuardedBillingActivity::class.java,
            Intent().putExtra("BUY_INTENT", pending)).create()
        assertFalse(controller.get().isFinishing)
        assertEquals(pending.intentSender, shadowOf(controller.get()).lastIntentSenderRequest.intentSender)
        assertTrue(results().isEmpty())
    }

    @Test fun restoredActivityDoesNotRelaunchThePurchase() {
        val controller = Robolectric.buildActivity(GuardedBillingActivity::class.java).create(Bundle())
        assertFalse(controller.get().isFinishing)
        assertNull(shadowOf(controller.get()).lastIntentSenderRequest)
        assertTrue(results().isEmpty())
    }

    @Test fun nullMessageIntentReturnsThroughItsOwnReceiver() {
        var response: Int? = null
        val receiver = object : ResultReceiver(null) {
            override fun onReceiveResult(resultCode: Int, resultData: Bundle?) { response = resultCode }
        }
        val controller = Robolectric.buildActivity(GuardedBillingActivity::class.java,
            Intent().putExtra("IN_APP_MESSAGE_INTENT", null as PendingIntent?)
                .putExtra("in_app_message_result_receiver", receiver)).create()
        assertTrue(controller.get().isFinishing)
        assertEquals(0, response)
        controller.destroy()
        assertTrue(results().isEmpty())
    }
}
