@file:Suppress("DEPRECATION")
package com.ivor.ivormusic.data

import android.app.AlertDialog
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import com.ivor.ivormusic.BuildConfig
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

internal object AppUpdates {
    private val downloading = AtomicBoolean()
    private val client by lazy { OkHttpClient.Builder().followSslRedirects(false)
        .callTimeout(120, TimeUnit.SECONDS).build() }

    fun checkTv(activity: ComponentActivity) {
        if (BuildConfig.DEBUG || !BuildConfig.IS_TV) return
        activity.lifecycleScope.launch {
            val result = UpdateRepository().checkForUpdate(BuildConfig.UPDATE_REPO, BuildConfig.VERSION_NAME)
            if (result !is UpdateResult.UpdateAvailable || downloading.get()) return@launch
            val prompts = UpdatePromptStore(activity)
            if (!prompts.shouldPromptFor(result.latestVersion)) return@launch
            activity.lifecycle.withResumed {
                prompts.markPrompted(result.latestVersion)
                AlertDialog.Builder(activity)
                    .setTitle("ADiOS TV " + result.latestVersion + " is available")
                    .setMessage("Download the signed update from GitHub? Fire TV will ask you to confirm installation.")
                    .setNegativeButton("Later", null)
                    .setPositiveButton("Update") { _, _ -> install(activity, result) }
                    .show()
            }
        }
    }

    private tailrec fun activity(context: Context): ComponentActivity? = when (context) {
        is ComponentActivity -> context
        is ContextWrapper -> activity(context.baseContext)
        else -> null
    }

    fun install(context: Context, result: UpdateResult.UpdateAvailable): Boolean {
        val host = activity(context) ?: return false
        val asset = result.apkAssets.singleOrNull() ?: return false
        if (!downloading.compareAndSet(false,true)) return true
        host.lifecycleScope.launch {
            val dialog = AlertDialog.Builder(host).setTitle("Updating ADiOS")
                .setMessage("Downloading and checking the update…").setCancelable(false)
                .setNegativeButton("Cancel") { _, _ -> cancel() }.show()
            try {
                val file = withContext(Dispatchers.IO) { download(host,asset,result.latestVersion) }
                host.lifecycle.withResumed {
                    val uri = FileProvider.getUriForFile(host,host.packageName + ".fileprovider",file)
                    host.startActivity(Intent(Intent.ACTION_VIEW)
                        .setDataAndType(uri,"application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                Toast.makeText(host, "Update unavailable. Try again or use the ADiOS GitHub release.", Toast.LENGTH_LONG).show()
            } finally {
                downloading.set(false)
                dialog.dismiss()
            }
        }
        return true
    }

    private suspend fun download(context: Context, apk: ApkAsset, version: String): File {
        val folder = File(context.cacheDir,"updates").apply { mkdirs() }
        val temp = File.createTempFile("update-", ".apk", folder)
        try {
            val hash = MessageDigest.getInstance("SHA-256")
            val request = Request.Builder().url(apk.downloadUrl).build()
            client.newCall(request).execute().use { response ->
                check(response.isSuccessful && response.request.url.isHttps)
                val input = requireNotNull(response.body).byteStream()
                temp.outputStream().use { output ->
                    val block = ByteArray(65536)
                    var total = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(block)
                        if (n < 0) break
                        total += n
                        check(total <= apk.size)
                        output.write(block,0,n)
                        hash.update(block,0,n)
                    }
                    check(total == apk.size)
                }
            }
            if (apk.digest != null) check(apk.digest == "sha256:" + hash.digest().joinToString("") { "%02x".format(it) })
            val pm = context.packageManager
            val candidate = requireNotNull(pm.getPackageArchiveInfo(temp.path,PackageManager.GET_SIGNATURES))
            val installed = pm.getPackageInfo(context.packageName,PackageManager.GET_SIGNATURES)
            check(candidate.packageName == context.packageName && candidate.versionName == version)
            check(candidate.versionCode > installed.versionCode && requireNotNull(candidate.applicationInfo).minSdkVersion <= Build.VERSION.SDK_INT)
            val signatures = requireNotNull(installed.signatures).toSet()
            check(signatures.isNotEmpty() && signatures == candidate.signatures?.toSet())
            val ready = File(folder,"adios.apk")
            check(temp.renameTo(ready))
            return ready
        } finally {
            temp.delete()
        }
    }
}
