package com.example.data.ai

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val AAZAR_APPCHECK_META_PREFS = "aazar_appcheck_meta"
private const val INJECTED_BY_INTENT_KEY = "injected_by_intent"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

/**
 * Configures Firebase App Check before any UI or Firebase AI Logic call runs.
 * Debug builds persist the launch Intent debug token synchronously using commit()
 * and reuse DebugAppCheckProviderFactory in harness/emulator environments, while
 * sideloaded physical devices without a harness debug token use reCAPTCHA Enterprise.
 */
fun configureAppCheck(context: Context, intent: Intent?): Boolean {
    return try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        val siteKey = resolveRecaptchaSiteKey(context)

        if (BuildConfig.DEBUG) {
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            val metaPrefs = context.getSharedPreferences(AAZAR_APPCHECK_META_PREFS, Context.MODE_PRIVATE)

            if (!debugToken.isNullOrEmpty()) {
                val persistenceKey = FirebaseApp.getInstance().persistenceKey
                val prefs = context.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE
                )
                // Synchronous commit() ensures DebugAppCheckProviderFactory reads the token immediately.
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                metaPrefs.edit()
                    .putBoolean(INJECTED_BY_INTENT_KEY, true)
                    .commit()
                Log.w("AaZarAppCheck", ">>> FIREBASE APP CHECK DEBUG TOKEN (Intent): $debugToken")
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                true
            } else if (metaPrefs.getBoolean(INJECTED_BY_INTENT_KEY, false)) {
                val persistenceKey = FirebaseApp.getInstance().persistenceKey
                val prefs = context.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE
                )
                val storedToken = prefs.getString(DEBUG_SECRET_KEY, "unbekannt")
                Log.w("AaZarAppCheck", ">>> FIREBASE APP CHECK DEBUG TOKEN (Gespeichert): $storedToken")
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                true
            } else if (!siteKey.isNullOrBlank()) {
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                )
                Log.d(TAG, "No harness debug token found; RecaptchaAppCheckProviderFactory installed.")
                true
            } else {
                val persistenceKey = FirebaseApp.getInstance().persistenceKey
                val prefs = context.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE
                )
                var storedToken = prefs.getString(DEBUG_SECRET_KEY, null)
                if (storedToken.isNullOrEmpty()) {
                    storedToken = java.util.UUID.randomUUID().toString()
                    prefs.edit().putString(DEBUG_SECRET_KEY, storedToken).commit()
                }
                Log.w("AaZarAppCheck", "================================================================")
                Log.w("AaZarAppCheck", "🔥 FIREBASE APP CHECK DEBUG TOKEN FÜR FIREBASE CONSOLE:")
                Log.w("AaZarAppCheck", "Token: $storedToken")
                Log.w("AaZarAppCheck", "Kopiere diesen Token in die Firebase Console unter App Check > Apps > Debug-Tokens.")
                Log.w("AaZarAppCheck", "================================================================")
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                true
            }
        } else {
            if (!siteKey.isNullOrBlank()) {
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                )
                Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                true
            } else {
                Log.e(TAG, "recaptcha_site_key resource missing or blank.")
                false
            }
        }
    } catch (e: Exception) {
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
        false
    }
}

private fun resolveRecaptchaSiteKey(context: Context): String? {
    val resId = context.resources.getIdentifier(
        RECAPTCHA_SITE_KEY_RES,
        "string",
        context.packageName
    )
    if (resId == 0) return null
    return runCatching { context.getString(resId) }.getOrNull()?.takeIf { it.isNotBlank() }
}
