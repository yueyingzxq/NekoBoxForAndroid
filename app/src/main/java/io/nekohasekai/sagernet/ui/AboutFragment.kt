package io.nekohasekai.sagernet.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.format.Formatter
import android.text.util.Linkify
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.component1
import androidx.activity.result.component2
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.recyclerview.widget.RecyclerView
import com.danielstone.materialaboutlibrary.MaterialAboutFragment
import com.danielstone.materialaboutlibrary.items.MaterialAboutActionItem
import com.danielstone.materialaboutlibrary.model.MaterialAboutCard
import com.danielstone.materialaboutlibrary.model.MaterialAboutList
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.BuildConfig
import io.nekohasekai.sagernet.Key
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.databinding.LayoutAboutBinding
import io.nekohasekai.sagernet.fmt.LOCALHOST
import io.nekohasekai.sagernet.ktx.*
import io.nekohasekai.sagernet.plugin.PluginManager.loadString
import io.nekohasekai.sagernet.utils.PackageCache
import io.nekohasekai.sagernet.widget.ListListener
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import libcore.Libcore
import moe.matsuri.nb4a.plugin.Plugins
import moe.matsuri.nb4a.utils.Util
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL

class AboutFragment : ToolbarFragment(R.layout.layout_about) {

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val binding = LayoutAboutBinding.bind(view)

        ViewCompat.setOnApplyWindowInsetsListener(view, ListListener)
        toolbar.setTitle(R.string.menu_about)

        parentFragmentManager.beginTransaction()
            .replace(R.id.about_fragment_holder, AboutContent())
            .commitAllowingStateLoss()

        runOnDefaultDispatcher {
            val license = view.context.assets.open("LICENSE").bufferedReader().readText()
            onMainDispatcher {
                binding.license.text = license
                Linkify.addLinks(binding.license, Linkify.EMAIL_ADDRESSES or Linkify.WEB_URLS)
            }
        }
    }

    class AboutContent : MaterialAboutFragment() {

        companion object {
            private const val REPO_OWNER_NAME = "yueyingzxq/NekoBoxForAndroid"
            private const val MAX_REDIRECTS = 6
        }

        private data class ApkAsset(val name: String, val downloadUrl: String, val size: Long)

        private var downloadJob: Job? = null
        private var progressDialog: AlertDialog? = null
        private var pendingInstallApk: File? = null

        val requestIgnoreBatteryOptimizations = registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { (resultCode, _) ->
            if (resultCode == Activity.RESULT_OK) {
                parentFragmentManager.beginTransaction()
                    .replace(R.id.about_fragment_holder, AboutContent())
                    .commitAllowingStateLoss()
            }
        }

        private val requestInstallPackagesPermission = registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) {
            val apk = pendingInstallApk ?: return@registerForActivityResult
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && isAdded) {
                val ctx = requireContext()
                if (ctx.packageManager.canRequestPackageInstalls() && apk.exists()) {
                    pendingInstallApk = null
                    launchApkInstaller(ctx, apk)
                }
            }
        }

        override fun getMaterialAboutList(activityContext: Context): MaterialAboutList {
            return MaterialAboutList.Builder()
                .addCard(
                    MaterialAboutCard.Builder()
                        .outline(false)
                        .addItem(
                            MaterialAboutActionItem.Builder()
                                .icon(R.drawable.ic_baseline_update_24)
                                .text(R.string.app_version)
                                .subText(SagerNet.appVersionNameForDisplay)
                                .setOnClickAction {
                                    requireContext().launchCustomTab(
                                        "https://github.com/$REPO_OWNER_NAME/releases"
                                    )
                                }
                                .build())
                        .addItem(
                            MaterialAboutActionItem.Builder()
                                .text(R.string.check_update_release)
                                .setOnClickAction {
                                    checkUpdate(false)
                                }
                                .build())
                        .addItem(
                            MaterialAboutActionItem.Builder()
                                .text(R.string.check_update_preview)
                                .setOnClickAction {
                                    checkUpdate(true)
                                }
                                .build())
                        .addItem(
                            MaterialAboutActionItem.Builder()
                                .icon(R.drawable.ic_baseline_layers_24)
                                .text(getString(R.string.version_x, "sing-box"))
                                .subText(Libcore.versionBox())
                                .setOnClickAction { }
                                .build())
                        .apply {
                            PackageCache.awaitLoadSync()
                            for ((_, pkg) in PackageCache.installedPluginPackages) {
                                try {
                                    val pluginId =
                                        pkg.providers?.get(0)?.loadString(Plugins.METADATA_KEY_ID)
                                    if (pluginId.isNullOrBlank()) continue
                                    addItem(
                                        MaterialAboutActionItem.Builder()
                                            .icon(R.drawable.ic_baseline_nfc_24)
                                            .text(
                                                getString(
                                                    R.string.version_x,
                                                    pluginId
                                                ) + " (${Plugins.displayExeProvider(pkg.packageName)})"
                                            )
                                            .subText("v" + pkg.versionName)
                                            .setOnClickAction {
                                                startActivity(Intent().apply {
                                                    action =
                                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS
                                                    data = Uri.fromParts(
                                                        "package", pkg.packageName, null
                                                    )
                                                })
                                            }
                                            .build())
                                } catch (e: Exception) {
                                    Logs.w(e)
                                }
                            }
                        }
                        .apply {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                val pm = app.getSystemService(Context.POWER_SERVICE) as PowerManager
                                if (!pm.isIgnoringBatteryOptimizations(app.packageName)) {
                                    addItem(
                                        MaterialAboutActionItem.Builder()
                                            .icon(R.drawable.ic_baseline_running_with_errors_24)
                                            .text(R.string.ignore_battery_optimizations)
                                            .subText(R.string.ignore_battery_optimizations_sum)
                                            .setOnClickAction {
                                                requestIgnoreBatteryOptimizations.launch(
                                                    Intent(
                                                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                                        "package:${app.packageName}".toUri()
                                                    )
                                                )
                                            }
                                            .build())
                                }
                            }
                        }
                        .build())
                .addCard(
                    MaterialAboutCard.Builder()
                        .outline(false)
                        .title(R.string.project)
                        .addItem(
                            MaterialAboutActionItem.Builder()
                                .icon(R.drawable.ic_baseline_sanitizer_24)
                                .text(R.string.github)
                                .setOnClickAction {
                                    requireContext().launchCustomTab(
                                        "https://github.com/$REPO_OWNER_NAME"
                                    )
                                }
                                .build())
                        .build())
                .build()

        }

        override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
            super.onViewCreated(view, savedInstanceState)

            view.findViewById<RecyclerView>(R.id.mal_recyclerview).apply {
                overScrollMode = RecyclerView.OVER_SCROLL_NEVER
            }
        }

        override fun onDestroyView() {
            downloadJob?.cancel()
            downloadJob = null
            progressDialog?.dismiss()
            progressDialog = null
            super.onDestroyView()
        }

        private fun selectApkAsset(assets: JSONArray?): ApkAsset? {
            if (assets == null || assets.length() == 0) return null
            val apkList = mutableListOf<ApkAsset>()
            for (i in 0 until assets.length()) {
                val obj = assets.optJSONObject(i) ?: continue
                val name = obj.optString("name")
                val url = obj.optString("browser_download_url")
                if (name.endsWith(".apk", ignoreCase = true) && url.isNotBlank()) {
                    apkList.add(ApkAsset(name, url, obj.optLong("size", -1L)))
                }
            }
            if (apkList.isEmpty()) return null
            for (abi in Build.SUPPORTED_ABIS) {
                apkList.firstOrNull { it.name.contains("-$abi.apk", ignoreCase = true) }?.let {
                    return it
                }
            }
            return apkList.firstOrNull {
                !it.name.contains("arm64-v8a", true) &&
                    !it.name.contains("armeabi-v7a", true) &&
                    !it.name.contains("x86_64", true) &&
                    !it.name.contains("-x86.apk", true)
            }
        }

        fun checkUpdate(checkPreview: Boolean) {
            runOnIoDispatcher {
                try {
                    val client = Libcore.newHttpClient().apply {
                        modernTLS()
                        trySocks5(DataStore.mixedPort)
                    }
                    val response = client.newRequest().apply {
                        if (checkPreview) {
                            setURL("https://api.github.com/repos/$REPO_OWNER_NAME/releases?per_page=1")
                        } else {
                            setURL("https://api.github.com/repos/$REPO_OWNER_NAME/releases/latest")
                        }
                    }.execute()
                    val body = Util.getStringBox(response.contentString)
                    val release = if (checkPreview) {
                        JSONArray(body).optJSONObject(0)
                            ?: error("No releases found")
                    } else {
                        JSONObject(body)
                    }
                    val releaseTag = release.optString("tag_name")
                    val releaseName = release.optString("name").ifBlank { releaseTag }
                    val releaseUrl = release.optString("html_url")
                        .ifBlank { "https://github.com/$REPO_OWNER_NAME/releases" }
                    val matchedApk = selectApkAsset(release.optJSONArray("assets"))
                    val versionTokenRegex = Regex(
                        "(?<![A-Za-z0-9.])${Regex.escape(BuildConfig.VERSION_NAME)}(?![A-Za-z0-9.])"
                    )
                    val isCurrentVersion = versionTokenRegex.containsMatchIn(releaseName) ||
                        versionTokenRegex.containsMatchIn(releaseTag)
                    val haveUpdate = releaseName.isNotBlank() && !isCurrentVersion
                    runOnMainDispatcher {
                        if (!isAdded) return@runOnMainDispatcher
                        if (haveUpdate) {
                            val context = requireContext()
                            MaterialAlertDialogBuilder(context)
                                .setTitle(R.string.update_dialog_title)
                                .setMessage(
                                    context.getString(
                                        R.string.update_dialog_message,
                                        SagerNet.appVersionNameForDisplay,
                                        releaseName
                                    )
                                )
                                .setPositiveButton(R.string.update_download_now) { _, _ ->
                                    if (matchedApk != null) {
                                        downloadAndInstallApk(matchedApk, releaseUrl)
                                    } else {
                                        Toast.makeText(
                                            app,
                                            R.string.update_no_matching_apk,
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, releaseUrl.toUri())
                                        )
                                    }
                                }
                                .setNeutralButton(R.string.update_open_browser) { _, _ ->
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, releaseUrl.toUri())
                                    )
                                }
                                .setNegativeButton(android.R.string.cancel, null)
                                .show()
                        } else {
                            Toast.makeText(app, R.string.check_update_no, Toast.LENGTH_SHORT).show()
                        }
                    }
                } catch (e: Exception) {
                    Logs.w(e)
                    runOnMainDispatcher {
                        Toast.makeText(app, e.readableMessage, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }

        private fun downloadAndInstallApk(asset: ApkAsset, releaseUrl: String) {
            if (!isAdded) return
            downloadJob?.cancel()
            progressDialog?.dismiss()

            val context = requireContext()
            val padH = (24 * context.resources.displayMetrics.density).toInt()
            val padV = (16 * context.resources.displayMetrics.density).toInt()
            val messageView = TextView(context).apply {
                text = if (asset.size > 0) {
                    context.getString(
                        R.string.update_downloading_progress,
                        asset.name,
                        Formatter.formatShortFileSize(context, 0L),
                        Formatter.formatShortFileSize(context, asset.size),
                        0
                    )
                } else {
                    context.getString(
                        R.string.update_downloading_unknown,
                        asset.name,
                        Formatter.formatShortFileSize(context, 0L)
                    )
                }
            }
            val progressBar = ProgressBar(
                context,
                null,
                android.R.attr.progressBarStyleHorizontal
            ).apply {
                max = 100
                isIndeterminate = asset.size <= 0
                progress = 0
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = (12 * context.resources.displayMetrics.density).toInt()
                }
            }
            val container = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(padH, padV, padH, padV / 2)
                addView(messageView)
                addView(progressBar)
            }

            val dialog = MaterialAlertDialogBuilder(context)
                .setTitle(R.string.update_downloading_title)
                .setView(container)
                .setCancelable(false)
                .setNegativeButton(android.R.string.cancel) { _, _ ->
                    downloadJob?.cancel()
                }
                .create()
            progressDialog = dialog
            dialog.show()

            val updateDir = File(app.cacheDir, "update")
            val targetApk = File(updateDir, asset.name)
            val tmpFile = File(updateDir, "${asset.name}.tmp")

            downloadJob = runOnIoDispatcher {
                try {
                    if (!updateDir.exists()) updateDir.mkdirs()
                    updateDir.listFiles()?.forEach { file ->
                        if (file.name.endsWith(".apk", true) || file.name.endsWith(".tmp", true)) {
                            file.delete()
                        }
                    }

                    val proxy = if (
                        DataStore.serviceState.connected &&
                        DataStore.serviceMode == Key.MODE_PROXY
                    ) {
                        Proxy(Proxy.Type.SOCKS, InetSocketAddress(LOCALHOST, DataStore.mixedPort))
                    } else {
                        null
                    }

                    val conn = openWithRedirects(asset.downloadUrl, proxy)
                    try {
                        val contentLength = conn.getHeaderField("Content-Length")?.toLongOrNull() ?: -1L
                        val totalBytes = when {
                            contentLength > 0 -> contentLength
                            asset.size > 0 -> asset.size
                            else -> -1L
                        }
                        var downloaded = 0L
                        var lastUiUpdate = 0L
                        conn.inputStream.use { input ->
                            FileOutputStream(tmpFile).use { output ->
                                val buf = ByteArray(16 * 1024)
                                while (true) {
                                    currentCoroutineContext().ensureActive()
                                    val read = input.read(buf)
                                    if (read == -1) break
                                    output.write(buf, 0, read)
                                    downloaded += read
                                    val now = System.currentTimeMillis()
                                    if (now - lastUiUpdate >= 150L) {
                                        lastUiUpdate = now
                                        val curBytes = downloaded
                                        onMainDispatcher {
                                            if (progressDialog?.isShowing == true && isAdded) {
                                                val ctx = requireContext()
                                                if (totalBytes > 0) {
                                                    val pct = ((curBytes * 100L) / totalBytes)
                                                        .toInt()
                                                        .coerceIn(0, 100)
                                                    progressBar.isIndeterminate = false
                                                    progressBar.progress = pct
                                                    messageView.text = ctx.getString(
                                                        R.string.update_downloading_progress,
                                                        asset.name,
                                                        Formatter.formatShortFileSize(ctx, curBytes),
                                                        Formatter.formatShortFileSize(ctx, totalBytes),
                                                        pct
                                                    )
                                                } else {
                                                    progressBar.isIndeterminate = true
                                                    messageView.text = ctx.getString(
                                                        R.string.update_downloading_unknown,
                                                        asset.name,
                                                        Formatter.formatShortFileSize(ctx, curBytes)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                output.flush()
                            }
                        }
                        if (totalBytes > 0 && downloaded != totalBytes) {
                            error("Incomplete download ($downloaded/$totalBytes)")
                        }
                    } finally {
                        conn.disconnect()
                    }

                    if (!tmpFile.renameTo(targetApk)) {
                        tmpFile.copyTo(targetApk, overwrite = true)
                        tmpFile.delete()
                    }

                    onMainDispatcher {
                        progressDialog?.dismiss()
                        progressDialog = null
                        if (!isAdded) return@onMainDispatcher
                        val ctx = requireContext()
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                            !ctx.packageManager.canRequestPackageInstalls()
                        ) {
                            pendingInstallApk = targetApk
                            Toast.makeText(ctx, R.string.update_install_permission, Toast.LENGTH_LONG)
                                .show()
                            requestInstallPackagesPermission.launch(
                                Intent(
                                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    "package:${BuildConfig.APPLICATION_ID}".toUri()
                                )
                            )
                        } else {
                            launchApkInstaller(ctx, targetApk)
                        }
                    }
                } catch (_: CancellationException) {
                    tmpFile.delete()
                    onMainDispatcher {
                        progressDialog?.dismiss()
                        progressDialog = null
                    }
                } catch (e: Exception) {
                    Logs.w(e)
                    tmpFile.delete()
                    onMainDispatcher {
                        progressDialog?.dismiss()
                        progressDialog = null
                        if (!isAdded) return@onMainDispatcher
                        val ctx = requireContext()
                        MaterialAlertDialogBuilder(ctx)
                            .setTitle(R.string.update_dialog_title)
                            .setMessage(ctx.getString(R.string.update_download_failed, e.readableMessage))
                            .setPositiveButton(R.string.update_open_browser) { _, _ ->
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, releaseUrl.toUri()))
                            }
                            .setNegativeButton(android.R.string.cancel, null)
                            .show()
                    }
                }
            }
        }

        private fun openWithRedirects(startUrl: String, proxy: Proxy?): HttpURLConnection {
            var currentUrl = startUrl
            repeat(MAX_REDIRECTS) {
                val url = URL(currentUrl)
                val conn = (if (proxy != null) {
                    url.openConnection(proxy)
                } else {
                    url.openConnection()
                }) as HttpURLConnection
                conn.instanceFollowRedirects = false
                conn.connectTimeout = 15000
                conn.readTimeout = 30000
                conn.setRequestProperty("User-Agent", "NekoBox/${BuildConfig.VERSION_NAME}")
                val code = conn.responseCode
                if (code in listOf(
                        HttpURLConnection.HTTP_MOVED_PERM,
                        HttpURLConnection.HTTP_MOVED_TEMP,
                        HttpURLConnection.HTTP_SEE_OTHER,
                        307,
                        308
                    )
                ) {
                    val location = conn.getHeaderField("Location")
                    conn.disconnect()
                    if (location.isNullOrBlank()) error("HTTP $code missing Location header")
                    currentUrl = URL(url, location).toString()
                } else if (code in 200..299) {
                    return conn
                } else {
                    conn.disconnect()
                    error("HTTP $code")
                }
            }
            error("Too many redirects")
        }

        private fun launchApkInstaller(context: Context, apkFile: File) {
            val uri = FileProvider.getUriForFile(
                context,
                "${BuildConfig.APPLICATION_ID}.cache",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
        }

    }

}
