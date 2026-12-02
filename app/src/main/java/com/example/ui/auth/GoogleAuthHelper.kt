package com.example.ui.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import java.security.MessageDigest
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

import kotlinx.coroutines.withTimeoutOrNull

private const val REGISTERED_FIREBASE_SHA1 =
    "7A:81:27:24:05:97:4A:97:B6:85:BC:05:E8:08:B6:11:98:4D:6C:A3"

internal fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope
) {
    if (Firebase.auth.currentUser != null) {
        onAuthSuccess()
        return
    }
    val clientId = getDefaultWebClientId(context)
    if (clientId == null) {
        onUnauthenticated()
        return
    }

    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()

    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()

    scope.launch {
        try {
            val activityContext = context.findActivity() ?: context
            val response = withTimeoutOrNull(3_500L) {
                credentialManager.getCredential(activityContext, request)
            }
            val cred = response?.credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (_: Exception) {
            onUnauthenticated()
        }
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: (String) -> Unit = {}
) {
    val clientId = getDefaultWebClientId(context)
    if (clientId == null) {
        onAuthError("Google Sign-In Konfiguration fehlt (default_web_client_id).")
        return
    }

    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()

    scope.launch {
        try {
            val activityContext = context.findActivity() ?: context
            val cred = credentialManager.getCredential(activityContext, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                val authResult = Firebase.auth.signInWithCredential(
                    GoogleAuthProvider.getCredential(token, null)
                ).await()
                if (authResult.user != null || Firebase.auth.currentUser != null) {
                    onAuthSuccess()
                } else {
                    onAuthError("Firebase-Sitzung konnte nach Google-Login nicht gestartet werden.")
                }
            } else {
                onAuthError("Unerwarteter Anmeldetyp erhalten (${cred.type}).")
            }
        } catch (e: GetCredentialCancellationException) {
            val sha1 = getAppSigningSha1(context) ?: "unbekannt"
            val detail = e.errorMessage?.toString()?.takeIf { it.isNotBlank() } ?: e.message ?: "abgebrochen"
            Log.w("Auth", "Google Sign-In flow cancelled or rejected ($detail), sha1=$sha1", e)
            val msg = if (!sha1.equals(REGISTERED_FIREBASE_SHA1, ignoreCase = true) && sha1 != "unbekannt") {
                "Diese APK wurde mit einem nicht registrierten Schlüssel signiert.\n" +
                    "Deinstalliere aaZar zuerst vom Handy und installiere dann die 'aazar-debug-apk'.\n" +
                    "APK SHA-1: $sha1"
            } else {
                "Google-Anmeldung abgebrochen ($detail).\nAPK SHA-1: $sha1"
            }
            onAuthCancelled(msg)
        } catch (e: NoCredentialException) {
            val sha1 = getAppSigningSha1(context) ?: "unbekannt"
            Log.w("Auth", "No Google credential available: ${e.message}, sha1=$sha1", e)
            val msg = if (!sha1.equals(REGISTERED_FIREBASE_SHA1, ignoreCase = true) && sha1 != "unbekannt") {
                "Signatur stimmt nicht mit Firebase überein! Installiere die 'aazar-debug-apk' neu.\nAPK SHA-1: $sha1"
            } else {
                "Kein passendes Google-Konto auf diesem Gerät gefunden oder Play-Dienste blockiert.\nAPK SHA-1: $sha1"
            }
            onAuthError(msg)
        } catch (e: GetCredentialException) {
            val sha1 = getAppSigningSha1(context) ?: "unbekannt"
            Log.e("Auth", "CredentialManager error (${e.type}): ${e.message}, sha1=$sha1", e)
            onAuthError(
                "Google Sign-In Fehler (${e.type}): ${e.errorMessage ?: e.localizedMessage ?: "Unbekannt"}\nAPK SHA-1: $sha1"
            )
        } catch (e: Exception) {
            Log.e("Auth", "Google Sign-In failed", e)
            onAuthError("Anmeldung fehlgeschlagen: ${e.localizedMessage ?: e.javaClass.simpleName}")
        }
    }
}

fun signOutUser(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onBeforeAuthSignOut: suspend () -> Unit = {},
    onSignOutComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                onBeforeAuthSignOut()
            } catch (e: Exception) {
                Log.w("Auth", "Pre-signout cleanup warning: ${e.message}")
            }
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w("Auth", "Failed to clear credential state: ${e.message}")
            } finally {
                Firebase.auth.signOut()
                onSignOutComplete()
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun getDefaultWebClientId(context: Context): String? {
    val resId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        .takeIf { it != 0 }
        ?: context.resources.getIdentifier("default_web_client_id", "string", "com.example")
    if (resId == 0) return null
    return runCatching { context.getString(resId) }.getOrNull()?.takeIf { it.isNotBlank() }
}

@Suppress("DEPRECATION")
private fun getAppSigningSha1(context: Context): String? = runCatching {
    val pm = context.packageManager
    val certBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val signers = info.signingInfo?.apkContentsSigners ?: info.signingInfo?.signingCertificateHistory
        signers?.firstOrNull()?.toByteArray()
    } else {
        val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
        info.signatures?.firstOrNull()?.toByteArray()
    } ?: return null
    val digest = MessageDigest.getInstance("SHA-1").digest(certBytes)
    digest.joinToString(":") { "%02X".format(it) }
}.getOrNull()
