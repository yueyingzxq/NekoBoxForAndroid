package io.nekohasekai.sagernet.utils

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.telephony.TelephonyManager
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.bg.proto.TestInstance
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.ProfileManager
import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.ktx.Logs
import io.nekohasekai.sagernet.ktx.onMainDispatcher
import io.nekohasekai.sagernet.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.lang.ref.WeakReference

object SmartNodeAdvisor {

    private const val COOLDOWN_MS = 15 * 60 * 1000L
    private const val MAX_CANDIDATES = 6
    private const val FAST_ENOUGH_MS = 150

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null
    private val lastHintTimeByNetwork = HashMap<String, Long>()

    fun cancel() {
        activeJob?.cancel()
        activeJob = null
    }

    fun detectNetworkLabel(context: Context): Pair<String, String> {
        val cm = SagerNet.connectivity
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val caps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
            if (caps != null) {
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                    return "wifi" to context.getString(R.string.network_wifi)
                }
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                    val operator = (context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager)
                        ?.networkOperatorName
                        ?.trim()
                    return if (!operator.isNullOrBlank()) {
                        "cell:$operator" to operator
                    } else {
                        "cell" to context.getString(R.string.network_cellular)
                    }
                }
            }
        } else {
            @Suppress("DEPRECATION")
            val info = cm.activeNetworkInfo
            @Suppress("DEPRECATION")
            if (info?.type == ConnectivityManager.TYPE_WIFI) {
                return "wifi" to context.getString(R.string.network_wifi)
            }
        }
        return "other" to context.getString(R.string.network_cellular)
    }

    fun maybeRecommendBetterNode(activity: MainActivity) {
        if (!DataStore.smartNodeHint || !DataStore.serviceState.connected || DataStore.runningTest) {
            return
        }
        val (networkKey, networkLabel) = detectNetworkLabel(activity)
        val now = System.currentTimeMillis()
        synchronized(lastHintTimeByNetwork) {
            val last = lastHintTimeByNetwork[networkKey] ?: 0L
            if (now - last < COOLDOWN_MS) return
        }

        val activityRef = WeakReference(activity)
        activeJob?.cancel()
        activeJob = scope.launch {
            delay(2500L)
            val act = activityRef.get() ?: return@launch
            if (act.isFinishing || act.isDestroyed || !DataStore.serviceState.connected || !DataStore.smartNodeHint) {
                return@launch
            }

            val currentId = DataStore.selectedProxy
            val currentProfile = SagerDatabase.proxyDao.getById(currentId) ?: return@launch
            val currentLat = runCatching { act.urlTest() }.getOrDefault(-1)

            if (currentLat in 1 until FAST_ENOUGH_MS) {
                synchronized(lastHintTimeByNetwork) {
                    lastHintTimeByNetwork[networkKey] = System.currentTimeMillis()
                }
                return@launch
            }

            val candidates = SagerDatabase.proxyDao.getByGroup(currentProfile.groupId)
                .filter { it.id != currentId }
                .take(MAX_CANDIDATES)
            if (candidates.isEmpty()) return@launch

            val testUrl = DataStore.connectionTestURL
            val semaphore = Semaphore(3)
            val results = candidates.map { candidate ->
                async {
                    semaphore.withPermit {
                        if (!DataStore.serviceState.connected) return@withPermit candidate to -1
                        val lat = runCatching {
                            TestInstance(candidate, testUrl, 2000).doTest()
                        }.getOrDefault(-1)
                        candidate to lat
                    }
                }
            }.awaitAll()

            val best: Pair<ProxyEntity, Int>? = results
                .filter { it.second > 0 }
                .minByOrNull { it.second }

            if (best == null) return@launch
            val (bestProfile, bestLat) = best

            val shouldRecommend = currentLat <= 0 ||
                (bestLat < (currentLat * 0.65).toInt() && (currentLat - bestLat) >= 60)
            if (!shouldRecommend) return@launch

            synchronized(lastHintTimeByNetwork) {
                lastHintTimeByNetwork[networkKey] = System.currentTimeMillis()
            }

            Logs.i("SmartNodeAdvisor: [$networkLabel] recommend ${bestProfile.displayName()} (${bestLat}ms vs ${currentLat}ms)")

            onMainDispatcher {
                val target = activityRef.get() ?: return@onMainDispatcher
                if (target.isFinishing || target.isDestroyed || !DataStore.serviceState.connected) {
                    return@onMainDispatcher
                }
                val message = if (currentLat <= 0) {
                    target.getString(
                        R.string.smart_node_hint_message_offline,
                        networkLabel,
                        bestProfile.displayName(),
                        bestLat
                    )
                } else {
                    target.getString(
                        R.string.smart_node_hint_message,
                        networkLabel,
                        bestProfile.displayName(),
                        bestLat,
                        currentLat
                    )
                }
                target.snackbar(message).setAction(R.string.smart_node_hint_switch) {
                    val oldId = DataStore.selectedProxy
                    DataStore.selectedProxy = bestProfile.id
                    scope.launch {
                        ProfileManager.postUpdate(oldId, true)
                        ProfileManager.postUpdate(bestProfile.id, true)
                    }
                    SagerNet.reloadService()
                }.show()
            }
        }
    }
}
