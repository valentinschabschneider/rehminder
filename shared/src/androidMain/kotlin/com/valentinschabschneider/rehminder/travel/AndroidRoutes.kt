package com.valentinschabschneider.rehminder.travel

import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import java.security.MessageDigest

/**
 * Google's Routes API with a key that is restricted to this app. Unlike the Places SDK, a web request has to name
 * the app and its signing certificate itself.
 */
fun androidRoutes(context: Context, apiKey: String) = GoogleRoutes(
    apiKey,
    headers = mapOf(
        "X-Android-Package" to context.packageName,
        "X-Android-Cert" to signingCertificate(context),
    ),
    log = { Log.w("Rehminder", it) },
)

/** The SHA-1 of the signing certificate, in hex without colons, as Google Cloud shows it. */
private fun signingCertificate(context: Context): String {
    val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
    val certificate = info.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray() ?: return ""
    return MessageDigest.getInstance("SHA-1").digest(certificate).joinToString("") { "%02X".format(it) }
}
