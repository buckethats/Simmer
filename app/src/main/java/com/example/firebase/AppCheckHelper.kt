package com.example.firebase

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.example.R
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"

object AppCheckStatus {
    @Volatile
    var isProviderConfigured: Boolean = false
        internal set
}

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        if (BuildConfig.DEBUG) {
            val intentToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)?.trim().orEmpty()
            val resToken = context.getString(R.string.firebase_appcheck_debug_token).trim()
            val debugToken = intentToken.ifEmpty { resToken }

            if (debugToken.isNotEmpty()) {
                val persistenceKey = FirebaseApp.getInstance().persistenceKey
                val prefs = context.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE
                )
                // Synchronous commit() ensures the debug secret is persisted before provider init.
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                AppCheckStatus.isProviderConfigured = true
                Log.d(TAG, "DebugAppCheckProviderFactory installed with configured debug token.")
            } else {
                // Do not install DebugAppCheckProviderFactory without a registered token, otherwise
                // Firebase receives a random unregistered UUID and rejects requests with 403.
                AppCheckStatus.isProviderConfigured = false
                Log.i(TAG, "No App Check debug token configured; skipping DebugAppCheckProviderFactory.")
            }
        } else {
            val siteKey = context.getString(R.string.recaptcha_site_key).trim()
            if (siteKey.isNotEmpty()) {
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                )
                AppCheckStatus.isProviderConfigured = true
                Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
            } else {
                AppCheckStatus.isProviderConfigured = false
                Log.i(TAG, "recaptcha_site_key not configured; skipping RecaptchaAppCheckProviderFactory.")
            }
        }
    } catch (e: Exception) {
        AppCheckStatus.isProviderConfigured = false
        Log.w(TAG, "Firebase App Check unavailable; falling back to local parsing.", e)
    }
}
