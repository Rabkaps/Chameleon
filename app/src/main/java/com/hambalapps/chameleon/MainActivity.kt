package com.hambalapps.chameleon

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import com.hambalapps.chameleon.theme.ChameleonTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import com.hambalapps.chameleon.vpn.VpnServiceWrapper
import com.hambalapps.chameleon.vpn.getHostAndPortFromLink
import com.hambalapps.chameleon.vpn.getNodeConnectionInfo
import com.hambalapps.chameleon.vpn.measurePingDelay
import com.hambalapps.chameleon.data.SettingsManager
import com.google.android.material.color.DynamicColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File

class MainActivity : ComponentActivity() {

  override fun attachBaseContext(newBase: android.content.Context) {
    val language = newBase.getSharedPreferences("locale_prefs", android.content.Context.MODE_PRIVATE)
      .getString("app_language", "system") ?: "system"
    val locale = when (language) {
      "en" -> java.util.Locale.ENGLISH
      "fa" -> java.util.Locale("fa")
      else -> java.util.Locale.getDefault()
    }
    java.util.Locale.setDefault(locale)
    val resources = newBase.resources
    val config = resources.configuration
    config.setLocale(locale)
    config.setLayoutDirection(locale)
    val context = newBase.createConfigurationContext(config)
    super.attachBaseContext(context)
  }

  private val requestPermissionLauncher = registerForActivityResult(
    ActivityResultContracts.RequestPermission()
  ) { isGranted: Boolean ->
    if (isGranted) {
      VpnServiceWrapper.log("Notification permission granted")
    } else {
      VpnServiceWrapper.log("Notification permission denied")
    }
  }

  private val activityScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

  override fun onCreate(savedInstanceState: Bundle?) {
    DynamicColors.applyToActivityIfAvailable(this)
    super.onCreate(savedInstanceState)
    com.hambalapps.chameleon.vpn.CensorshipDiagnostics.init(applicationContext)
    com.hambalapps.chameleon.vpn.privilege.SheveryBridge.init(applicationContext)

    val action = intent?.action
    if (action == "com.hambalapps.chameleon.ACTION_SHORTCUT_DISCONNECT") {
      handleShortcutAction(action)
      finish()
      return
    }
    if (action == "com.hambalapps.chameleon.ACTION_SHORTCUT_CONNECT") {
      val sm = SettingsManager(applicationContext)
      val skipVpnConsent = runBlocking { sm.rootMode.first() || sm.globalProxyMode.first() }
      if (!skipVpnConsent && android.net.VpnService.prepare(applicationContext) != null) {
        Toast.makeText(applicationContext, "Please open the app to grant VPN permission", Toast.LENGTH_LONG).show()
      } else {
        handleShortcutAction(action)
        finish()
        return
      }
    }

    registerShortcuts()

    // Uncaught exception handler to log JVM crashes
    val originalHandler = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
      try {
        val crashFile = File(cacheDir, "crash.log")
        crashFile.writeText("Crash in thread ${thread.name}:\n" + throwable.stackTraceToString())
      } catch (e: Exception) {
        // Ignore
      }
      originalHandler?.uncaughtException(thread, throwable)
    }

    // Check for previous crash log and sync locale cache on background thread
    lifecycleScope.launch(Dispatchers.IO) {
      try {
        VpnServiceWrapper.checkAndLoadCrashLog(applicationContext)
      } catch (e: Exception) {
        // Ignore
      }
      try {
        val lang = SettingsManager(applicationContext).appLanguage.first()
        applicationContext.getSharedPreferences("locale_prefs", android.content.Context.MODE_PRIVATE)
          .edit()
          .putString("app_language", lang)
          .apply()
      } catch (_: Exception) {}
      try {
        if (VpnServiceWrapper.vpnState.value == "DISCONNECTED") {
          val dirtyProxy = com.hambalapps.chameleon.vpn.privilege.GlobalProxyController.hasStaleManagedState(applicationContext)
          val dirtyDns = com.hambalapps.chameleon.vpn.privilege.PrivateDnsController.hasStaleManagedState(applicationContext)
          if (dirtyProxy || dirtyDns) {
            val status = com.hambalapps.chameleon.vpn.privilege.SheveryBridge.connectAndRefresh(applicationContext)
            if (status is com.hambalapps.chameleon.vpn.privilege.SheveryStatus.Ready) {
              if (dirtyProxy) {
                com.hambalapps.chameleon.vpn.privilege.GlobalProxyController.clearIfManaged(applicationContext)
              }
              if (dirtyDns) {
                com.hambalapps.chameleon.vpn.privilege.PrivateDnsController.restoreIfManaged(applicationContext)
              }
            }
          }
        }
      } catch (_: Exception) {}
    }

    // Request notification permission on Android 13+ (API 33+)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
        requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
      }
    }

    enableEdgeToEdge()
    setContent {
      @OptIn(ExperimentalMaterial3ExpressiveApi::class)
      ChameleonTheme { Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { MainNavigation() } }
    }
    handleImportIntent(intent)
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    val action = intent.action
    if (action == "com.hambalapps.chameleon.ACTION_SHORTCUT_DISCONNECT") {
      handleShortcutAction(action)
      finish()
    } else if (action == "com.hambalapps.chameleon.ACTION_SHORTCUT_CONNECT") {
      val sm = SettingsManager(applicationContext)
      val skipVpnConsent = runBlocking { sm.rootMode.first() || sm.globalProxyMode.first() }
      if (!skipVpnConsent && android.net.VpnService.prepare(applicationContext) != null) {
        Toast.makeText(applicationContext, "Please open the app to grant VPN permission", Toast.LENGTH_LONG).show()
      } else {
        handleShortcutAction(action)
        finish()
      }
    } else {
      handleImportIntent(intent)
    }
  }

  private fun handleImportIntent(intent: Intent?) {
    val dataStr = intent?.dataString ?: return
    if (dataStr.isEmpty()) return
    activityScope.launch(Dispatchers.IO) {
      val parsed = com.hambalapps.chameleon.ui.main.parseSubscriptionUrls(dataStr)
      if (parsed.isNotEmpty()) {
        val settingsManager = com.hambalapps.chameleon.data.SettingsManager(applicationContext)
        var addedCount = 0
        for (subInfo in parsed) {
          try {
            val result = com.hambalapps.chameleon.ui.main.fetchSubscription(subInfo.url)
            if (result.servers.isNotEmpty()) {
              val subName = subInfo.name ?: (result.profileName?.ifEmpty { "Subscription" } ?: "Subscription")
              val newSub = com.hambalapps.chameleon.data.Subscription(
                id = java.util.UUID.randomUUID().toString(),
                name = subName,
                url = subInfo.url,
                servers = result.servers.joinToString("\n")
              )
              val currentSubs = settingsManager.settings.first().deserializedSubscriptions.filter { it.id != "manual" }.toMutableList()
              currentSubs.removeAll { it.url == newSub.url }
              currentSubs.add(0, newSub)
              settingsManager.setSubscriptionList(com.hambalapps.chameleon.data.serializeSubscriptions(currentSubs))
              settingsManager.setSubscriptionServers(currentSubs.joinToString("\u001e") { it.servers })
              if (newSub.servers.isNotEmpty()) {
                val firstServer = result.servers.first()
                settingsManager.setActiveProfile(firstServer)
                settingsManager.setActiveSubId(newSub.id)
              }
              addedCount += result.servers.size
            }
          } catch (e: Exception) {
            e.printStackTrace()
          }
        }
        kotlinx.coroutines.withContext(Dispatchers.Main) {
          if (addedCount > 0) {
            Toast.makeText(applicationContext, "Imported $addedCount nodes successfully!", Toast.LENGTH_LONG).show()
          } else {
            Toast.makeText(applicationContext, "Subscription imported", Toast.LENGTH_SHORT).show()
          }
        }
      }
    }
  }

  private fun handleShortcutAction(action: String) {
    val context = applicationContext
    val settingsManager = SettingsManager(context)

    if (action == "com.hambalapps.chameleon.ACTION_SHORTCUT_CONNECT") {
      Toast.makeText(context, "Finding fastest node and connecting...", Toast.LENGTH_SHORT).show()
      activityScope.launch {
        val currentSettings = settingsManager.settings.first()
        val list = currentSettings.deserializedSubscriptions
          .flatMap { it.servers.split("\n") }
          .map { it.trim() }
          .filter { it.isNotEmpty() }
          .distinct()

        if (list.isEmpty()) {
          Toast.makeText(context, "No server nodes available to connect", Toast.LENGTH_LONG).show()
          return@launch
        }

        var bestLink: String? = null
        var bestLatency = Int.MAX_VALUE
        val proxyChainsRaw = currentSettings.proxyChains

        // Ping servers with bounded concurrency to stay within the
        // ForegroundService exemption window on Android 12+ without saturating NAT.
        kotlinx.coroutines.withContext(Dispatchers.IO) {
          val semaphore = Semaphore(16)
          val scope = this
          val results = list.map { link ->
            scope.async {
              semaphore.withPermit {
                val nodeInfo = getNodeConnectionInfo(link, proxyChainsRaw)
                if (nodeInfo != null) {
                  val latency = measurePingDelay(nodeInfo.host, nodeInfo.port, nodeInfo.sni)
                  if (latency >= 0) Pair(link, latency) else null
                } else null
              }
            }
          }.awaitAll().filterNotNull()
          val best = results.minByOrNull { it.second }
          if (best != null) {
            bestLink = best.first
            bestLatency = best.second
          }
        }

        val target = bestLink ?: list.first()
        settingsManager.setActiveProfile(target)

        val subscriptions = settingsManager.settings.first().deserializedSubscriptions
        val parentSub = subscriptions.find { it.servers.split("\n").map { s -> s.trim() }.contains(target.trim()) }
        val newSubId = parentSub?.id ?: "manual"
        settingsManager.setActiveSubId(newSubId)

        val startIntent = Intent(context, VpnServiceWrapper::class.java).apply {
          this.action = VpnServiceWrapper.ACTION_START
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
          context.startForegroundService(startIntent)
        } else {
          context.startService(startIntent)
        }
        Toast.makeText(context, "VPN connecting...", Toast.LENGTH_SHORT).show()
      }
    } else if (action == "com.hambalapps.chameleon.ACTION_SHORTCUT_DISCONNECT") {
      activityScope.launch {
        val stopIntent = Intent(context, VpnServiceWrapper::class.java).apply {
          this.action = VpnServiceWrapper.ACTION_STOP
          putExtra("force_stop", true)
        }
        context.startService(stopIntent)
        Toast.makeText(context, "VPN Disconnected", Toast.LENGTH_SHORT).show()
      }
    }
  }

  private fun registerShortcuts() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) {
      val shortcutManager = getSystemService(ShortcutManager::class.java) ?: return

      val connectIntent = Intent(applicationContext, MainActivity::class.java).apply {
        action = "com.hambalapps.chameleon.ACTION_SHORTCUT_CONNECT"
      }
      val connectShortcut = ShortcutInfo.Builder(applicationContext, "shortcut_connect")
        .setShortLabel("Connect Fastest")
        .setLongLabel("Connect to the fastest proxy node")
        .setIcon(Icon.createWithResource(applicationContext, R.drawable.ic_vpn_tile))
        .setIntent(connectIntent)
        .build()

      val disconnectIntent = Intent(applicationContext, MainActivity::class.java).apply {
        action = "com.hambalapps.chameleon.ACTION_SHORTCUT_DISCONNECT"
      }
      val disconnectShortcut = ShortcutInfo.Builder(applicationContext, "shortcut_disconnect")
        .setShortLabel("Disconnect")
        .setLongLabel("Disconnect VPN")
        .setIcon(Icon.createWithResource(applicationContext, R.drawable.ic_power))
        .setIntent(disconnectIntent)
        .build()

      try {
        shortcutManager.dynamicShortcuts = listOf(connectShortcut, disconnectShortcut)
      } catch (e: Exception) {
        // Ignore shortcut registry exceptions
      }
    }
  }
}
