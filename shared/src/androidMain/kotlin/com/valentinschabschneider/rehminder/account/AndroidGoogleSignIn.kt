package com.valentinschabschneider.rehminder.account

import android.app.Activity
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Google's account picker through the Credential Manager. Google gets only the hash of a new random nonce
 * and writes it into the ID token. Supabase gets the nonce itself and checks it against the token, so a
 * token that was caught somewhere can't be used again.
 */
class AndroidGoogleSignIn(private val activity: Activity, private val webClientId: String) : GoogleSignIn {
    override suspend fun signIn(): GoogleCredential? {
        val rawNonce = ByteArray(32).also(SecureRandom()::nextBytes).toHex()
        val hashedNonce = MessageDigest.getInstance("SHA-256").digest(rawNonce.toByteArray()).toHex()
        val option = GetSignInWithGoogleOption.Builder(webClientId).setNonce(hashedNonce).build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()

        val credential = try {
            CredentialManager.create(activity).getCredential(activity, request).credential
        } catch (_: GetCredentialCancellationException) {
            return null
        }
        check(credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            "Unexpected credential ${credential.type}"
        }
        return GoogleCredential(GoogleIdTokenCredential.createFrom(credential.data).idToken, rawNonce)
    }

    private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
}
