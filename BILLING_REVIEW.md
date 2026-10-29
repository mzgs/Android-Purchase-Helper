# Billing review — 2026-10-29

What this repo does: It wraps Google Play Billing product queries, checkout,
purchase restoration, acknowledgement, and consumption. This review assumes one
Android app process with one user, asynchronous SDK callbacks, and Activity or
helper teardown while requests are running.

Reviewed the helper's complete source, public companion wrappers, README,
manifests, build/publishing configuration, example app, and existing tests. Also
traced the video editor's Application initialization, paywall, selected offers,
purchase launch, restoration, and purchase callbacks.

## Must fix — fixed in this working tree

1. **The SDK crashes on a missing purchase intent.**
   - **What this is:** Google Billing launches its own activity to open checkout.
   - **Problem:** Both 8.3.0 and 9.1.0 dereference a null `PendingIntent`. A successful
     billing response can be forwarded without a valid `BUY_INTENT`; an activity
     launched without the required extras has the same failure. The supplied
     report does not identify which event produced the missing intent.
   - **Fix:** Upgrade to 9.1.0 and route the SDK component through the private
     `GuardedBillingActivity` alias. Valid intents and saved state use the SDK
     unchanged. Invalid purchase launches finish with one error broadcast; invalid
     in-app messages return through their result receiver.
   - **If we skip it:** Updating the SDK alone leaves this crash path present.

2. **Suspended subscriptions can appear active.**
   - **What this is:** Active-purchase helpers decide whether purchases qualify
     for access; the caller still verifies and grants the entitlement.
   - **Problem:** With `includeSuspendedSubscriptions = true`, a `PURCHASED` but
     suspended subscription passed the active filter. Purchase updates could also
     report it through `onPurchaseCompleted`.
   - **Fix:** Exclude `isSuspended` from active results and completion events.
     Updates containing only suspended subscriptions report an error so checkout
     can stop waiting. `queryPurchases` remains available for inspecting them.
   - **If we skip it:** A caller trusting these active results can grant access
     while a subscription is suspended.

3. **An empty successful update leaves checkout waiting.**
   - **What this is:** The video editor clears its purchasing state on completion,
     pending payment, or error callbacks.
   - **Problem:** `OK` with a null or empty purchase list emitted none of those
     terminal callbacks.
   - **Fix:** Convert that malformed update to `ERROR` and notify the listener.
   - **If we skip it:** A caller can keep its purchase button disabled indefinitely.

4. **Closed helpers can still return stale queries and completion events.**
   - **What this is:** Product and purchase queries finish later,
     after the caller may have closed or replaced the helper.
   - **Problem:** Those callbacks returned the old client's data
     after closure. A listener closing the helper from `onPurchasesUpdated` could
     still receive a completion event from that same update.
   - **Fix:** Late queries return `SERVICE_DISCONNECTED` and empty data. Recheck
     closure before dispatching purchase completion events. Already-submitted
     acknowledgement and consumption callbacks retain the actual SDK result;
     a payment operation that succeeded must not be misreported as a failure.
   - **If we skip it:** An old helper can update the new session's UI or access
     state after teardown.

5. **Checkout can launch against an Activity that has closed.**
   - **What this is:** The product-ID purchase overload retains the host Activity
     while its asynchronous product query runs.
   - **Problem:** The user can leave that Activity before the query finishes;
     checkout was then launched using the destroyed or finishing host.
   - **Fix:** Check the host immediately before `launchBillingFlow` and return
     `DEVELOPER_ERROR` when it is no longer active.
   - **If we skip it:** Checkout can open after navigation or fail against a stale
     Activity.

## Should fix — fixed in this working tree

6. **Consumption lacks the purchase-state check used by acknowledgement.**
   - **What this is:** Consumption releases a purchased consumable for purchase again.
   - **Problem:** The wrapper forwarded pending or unspecified purchases to the
     SDK instead of rejecting them, unlike `acknowledgePurchase`.
   - **Fix:** Return `DEVELOPER_ERROR` without calling the SDK unless the state is
     `PURCHASED`. Google Play also enforces eligibility; this fixes the wrapper's
     inconsistent validation.
   - **If we skip it:** Callers submit invalid consumption requests and depend on
     the SDK to reject them.

## Validation and limits

- 25 tests pass: 17 helper tests and 8 Robolectric activity tests.
- The activity tests reproduce the unguarded SDK crash, validate the manifest
  alias, verify a single error without a duplicate cancellation, exercise saved
  state and the message-error receiver, and check valid launches on API 24 and 35.
- `:purchasehelper:assembleRelease` succeeds; `:purchasehelper:lintDebug` reports
  no issues.
- The video editor's 105 unit tests pass. Its merged release manifest contains
  the private guard alias and Billing 9.1.0 metadata. The SDK supplies a
  `-keepnames` rule for `ProxyBillingActivity`, preserving the component name used
  by its explicit launch intent after release shrinking.
- The video editor's optimized release APK builds successfully. R8 still reports
  third-party optional/legacy class warnings; no blanket warning suppression was
  added for this change.
- The video editor uses the rebuilt AAR and an explicit Billing 9.1.0 dependency.
  A local AAR has no Maven metadata, so that explicit dependency is required.
- The video editor's Pangle dependency brought in TikTok's purchase tracker
  `com.pangle.global:tiktok-business-android-sdk-comp:1.6.1`. That version routes
  Billing 9 into a proxy using removed billing APIs. The app now requests 1.7.0,
  whose factory explicitly selects a compatible proxy for Billing 9.
- The guard uses Billing 9.1.0's restoration and broadcast contract. Re-run these
  activity tests when changing Billing versions; remove the workaround when the
  SDK handles invalid intents itself.

Verdict: The identified wrapper bugs and the reported SDK crash path are addressed.

Not checked: Live Google Play payment, renewal, refund, expiry, or restoration on a
license-test account. Purchase verification and entitlement persistence remain the
consuming application's responsibility, as documented in the README. No claim is
made that the original missing-intent trigger has been reproduced.
