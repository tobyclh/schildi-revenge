package chat.schildi.revenge.push

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import chat.schildi.lib.platform.platformDeviceName
import chat.schildi.lib.preferences.ScPrefs
import chat.schildi.lib.preferences.safeLookup
import chat.schildi.revenge.RevengeApplication
import chat.schildi.revenge.ScCoroutines
import chat.schildi.revenge.UiState
import chat.schildi.revenge.androidWindowManager
import chat.schildi.revenge.database.push.PushRegistrationEntity
import chat.schildi.revenge.database.revengeDatabase
import chat.schildi.revenge.glue.RevengeOkHttpClient
import chat.schildi.revenge.preferences.RevengePrefs
import co.touchlab.kermit.Logger
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.pusher.SetHttpPusherData
import io.element.android.libraries.matrix.api.pusher.UnsetHttpPusherData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import org.unifiedpush.android.connector.UnifiedPush
import org.unifiedpush.android.connector.data.PushEndpoint
import java.net.URI
import java.security.MessageDigest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.uuid.Uuid

const val DEFAULT_GATEWAY = "https://up.schildi.chat/_matrix/push/v1/notify"
const val MATRIX_NOTIFY_PATH = "/_matrix/push/v1/notify"
val DEFINITE_NON_GATEWAY_CODES = setOf(401, 403, 404, 405, 406)

@OptIn(ExperimentalAtomicApi::class)
object AndroidPushRegistrationHandler {

    private const val NOTIFICATION_PERMISSION_REQUEST_CODE = 1

    private val log = Logger.withTag("AndroidPushRegistration")

    private val pushAppId = RevengeApplication.instance.packageName

    private val isLaunched = AtomicBoolean(false)
    private val notificationPermissionRequested = AtomicBoolean(false)
    private val scope = ScCoroutines.scope(Dispatchers.IO, "AndroidPushRegistration")

    private val pushDao = revengeDatabase.pushNotificationDao()

    private const val LOCAL_GATEWAY = "https://schildi-push:8443/_matrix/push/v1/notify"
    private const val VAPID = "BNHLLr-7OBjySz0wOkqLrHjLb6HEAKMY4cwC3VqS1x6Xp-FEZ0L3gvlPXgeRIyietnn2aeF6ywgN4cS2vlxUUAg"
    private const val FCM = "https://fcm.googleapis.com/fcm/send/"
    private val migration = RevengeApplication.instance.getSharedPreferences("spinny-push", 0)
    private val registrationLock = Mutex()

    private fun PushRegistrationEntity.localAccount() =
        pushAppId == "chat.schildi.revenge.debug" && sessionId.endsWith(":spinny.tail3cab2.ts.net")

    private fun PushRegistrationEntity.legacy() =
        localAccount() && endpoint?.startsWith("https://up.spiritcroc.de/wpfcm?") == true

    // A different VAPID sender needs a distinct GMS subtype. Keep the old
    // instance usable until the new subscription has received ciphertext.
    private fun PushRegistrationEntity.needsMigration() = legacy() ||
        (gateway == LOCAL_GATEWAY && !migration.getBoolean("active:$clientSecret", false))

    private fun pendingInstance(current: PushRegistrationEntity): String {
        val key = "pending:${current.clientSecret}"
        migration.getString(key, null)?.let { return it }
        val next = Uuid.random().toString()
        check(migration.edit().putString(key, next).putString("old:$next", current.clientSecret).commit())
        return next
    }

    private val deviceName = platformDeviceName ?: "Android"

    fun launch() {
        if (!isLaunched.exchange(true)) {
            loopRegisterUnifiedPush()
        }
    }

    private fun loopRegisterUnifiedPush() {
        combine(
            RevengePrefs.combinedSettingFlow { lookup ->
                Pair(
                    ScPrefs.PUSH_NOTIFICATIONS.safeLookup(lookup),
                    ScPrefs.FORCE_FCM_DISTRIBUTOR.safeLookup(lookup),
                )
            },
            androidWindowManager.resumedActivity,
            UiState.knownSessionIds,
            UiState.mutedAccounts,
        ) { (enabled, forceFcm), resumed, sessionIds, muted ->
            if (resumed == null || muted == null) {
                return@combine
            }
            val notifiableSessions = sessionIds.mapNotNull { if (it in muted) null else it.value }.toSet()
            val activity = resumed.get() ?: return@combine

            val currentRegistrations = pushDao.getPushRegistrations()

            if (!enabled) {
                currentRegistrations.forEach {
                    unregisterPush(it, unregisterUnifiedPush = false)
                }
                UnifiedPush.removeDistributor(RevengeApplication.instance)
                return@combine
            }

            if (notifiableSessions.isNotEmpty()) {
                requestNotificationPermissionIfNeeded(activity)
            }

            val registeredSessions = currentRegistrations.map { it.sessionId }.toSet()
            val needsRegistration = notifiableSessions - registeredSessions
            val newRegistrations = needsRegistration.map { sessionId ->
                PushRegistrationEntity(
                    sessionId = sessionId,
                    clientSecret = Uuid.random().toString(),
                )
            }
            val needsEndpoint = currentRegistrations.filter {
                it.sessionId in notifiableSessions && (it.endpoint == null || it.needsMigration() || !it.homeserverRegistered)
            } + newRegistrations
            val needsUnregistration = currentRegistrations.filter { it.sessionId !in notifiableSessions }
            log.v { "Push state: registered=${registeredSessions.size}, adding=${needsRegistration.size}, removing=${needsUnregistration.size}" }
            if (needsEndpoint.isNotEmpty()) {
                log.i { "Try registering push endpoints for ${needsEndpoint.size} sessions" }
                val selected = if (forceFcm) {
                    UnifiedPush.saveDistributor(RevengeApplication.instance, pushAppId)
                    true
                } else {
                    tryUseCurrentOrDefaultDistributor(activity)
                }
                if (selected) {
                    newRegistrations.forEach { registration ->
                        pushDao.insertPushRegistration(registration)
                    }
                    needsEndpoint.forEach { registration ->
                        val app = RevengeApplication.instance
                        val local = registration.localAccount() && (forceFcm || UnifiedPush.getSavedDistributor(app) == pushAppId)
                        val instance = if (local && registration.needsMigration()) pendingInstance(registration)
                            else registration.clientSecret
                        UnifiedPush.register(app, instance = instance, vapid = if (local) VAPID else null)
                    }
                } else {
                    log.w { "No UnifiedPush distributor selected" }
                }
            }
            if (needsUnregistration.isNotEmpty()) {
                needsUnregistration.forEach { registration ->
                    log.i { "Unregistering push for ${registration.sessionId}" }
                    unregisterPush(registration)
                }
            }
        }.launchIn(scope)
    }

    private suspend fun requestNotificationPermissionIfNeeded(activity: Activity) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED ||
            notificationPermissionRequested.exchange(true)
        ) {
            return
        }
        withContext(Dispatchers.Main.immediate) {
            activity.requestPermissions(
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                NOTIFICATION_PERMISSION_REQUEST_CODE,
            )
        }
    }

    private suspend fun tryUseCurrentOrDefaultDistributor(activity: Activity): Boolean =
        suspendCancellableCoroutine { continuation ->
            UnifiedPush.tryUseCurrentOrDefaultDistributor(activity) { success ->
                if (continuation.isActive) {
                    continuation.resumeWith(Result.success(success))
                }
            }
        }

    fun onNewEndpoint(endpoint: PushEndpoint, instance: String) {
        scope.launch {
            registrationLock.withLock {
                val old = migration.getString("old:$instance", null)
                val current = pushDao.getPushRegistration(instance)
                    ?: old?.let { pushDao.getPushRegistration(it) }
                    ?: return@withLock
                if (current.localAccount() && endpoint.url.startsWith(FCM)) {
                    val keys = endpoint.pubKeySet ?: return@withLock
                    val token = endpoint.url.removePrefix(FCM)
                    val digest = MessageDigest.getInstance("SHA-256").digest(token.toByteArray())
                    val key = "sc1-" + digest.joinToString("") { "%02x".format(it) }
                    val payload = buildJsonObject {
                        put("token", token)
                        put("p256dh", keys.pubKey)
                        put("auth", keys.auth)
                    }.toString()
                    registerHomeserverPush(current.copy(endpoint = key, clientSecret = instance), payload, current.endpoint)
                } else if (!current.localAccount() || (!endpoint.url.startsWith("https://up.spiritcroc.de/") &&
                        UnifiedPush.getSavedDistributor(RevengeApplication.instance) != pushAppId)) {
                    pushDao.updateEndpoint(instance, endpoint.url)
                    pushDao.getPendingPushRegistration(instance)?.let { registerHomeserverPush(it) }
                }
            }
        }
    }

    // An encrypted receipt proves the new VAPID registration actually works.
    fun confirmDelivery(instance: String) {
        scope.launch {
            registrationLock.withLock {
                val current = pushDao.getPushRegistration(instance) ?: return@withLock
                if (current.gateway == LOCAL_GATEWAY) {
                    retirePrevious(current)
                    val old = migration.getString("old:$instance", null) ?: return@withLock
                    retirePrevious(current.copy(clientSecret = old))
                    if (!migration.contains(instance) && !migration.contains(old)) {
                        UnifiedPush.unregister(RevengeApplication.instance, old)
                        migration.edit().remove("old:$instance").remove("pending:$old")
                            .remove("active:$old").commit()
                    }
                }
            }
        }
    }

    private suspend fun retirePrevious(current: PushRegistrationEntity) {
        val previous = migration.getString(current.clientSecret, null) ?: return
        if (previous == current.endpoint) return
        val client = UiState.currentClientFor(SessionId(current.sessionId)) ?: return
        client.pushersService.unsetHttpPusher(UnsetHttpPusherData(appId = pushAppId, pushKey = previous))
            .onSuccess { migration.edit().remove(current.clientSecret).commit() }
    }

    fun onPushUnregistered(instance: String) {
        log.i { "UnifiedPush unregistered" }
        scope.launch(Dispatchers.IO) {
            val registration = pushDao.getPushRegistration(instance) ?: run {
                log.i { "No matching UnifiedPush registration" }
                return@launch
            }
            unregisterPush(registration, unregisterUnifiedPush = false)
        }
    }

    private suspend fun unregisterPush(
        registration: PushRegistrationEntity,
        unregisterUnifiedPush: Boolean = true,
    ) {
        retirePrevious(registration)
        unregisterPushOnHomeserver(registration)
        if (unregisterUnifiedPush) {
            UnifiedPush.unregister(RevengeApplication.instance, registration.clientSecret)
        }
        pushDao.deletePushRegistration(registration)
    }

    private suspend fun unregisterPushOnHomeserver(registration: PushRegistrationEntity) {
        val pushKey = registration.endpoint ?: run {
            log.i { "Skip Matrix push unregistration for ${registration.sessionId}, no endpoint" }
            return
        }
        val client = UiState.currentClientFor(SessionId(registration.sessionId)) ?: run {
            log.w { "Skip Matrix push unregistration for ${registration.sessionId}, no client yet" }
            return
        }
        client.pushersService.unsetHttpPusher(
            UnsetHttpPusherData(
                appId = pushAppId,
                pushKey = pushKey,
            )
        ).onSuccess {
            log.i { "Matrix push unregistration successful for ${registration.sessionId}" }
        }.onFailure {
            log.e("Matrix push unregistration failed for ${registration.sessionId}", it)
        }
    }

    // TODO kick on connectivity change too?
    private suspend fun registerHomeserverPush(
        registration: PushRegistrationEntity,
        webPush: String? = null,
        previous: String? = null,
    ) {
        val client = UiState.currentClientFor(SessionId(registration.sessionId)) ?: run {
            log.w { "Skip Matrix push registration for ${registration.sessionId}, no client yet" }
            return
        }
        registration.endpoint ?: run {
            log.e { "Skip Matrix push registration for ${registration.sessionId}, no endpoint" }
            return
        }
        val gateway = if (webPush != null) LOCAL_GATEWAY else resolveGateway(registration.endpoint, registration.gateway)
        val payload = webPush ?: serializeUnifiedPushDefaultPayload(registration.clientSecret)
        if (previous != null && previous != registration.endpoint) {
            if (!migration.edit().putString(registration.clientSecret, previous).commit()) return
        }
        client.pushersService.setHttpPusher(
            SetHttpPusherData(
                pushKey = registration.endpoint,
                appId = pushAppId,
                url = gateway,
                appDisplayName = "SchildiChat Revenge",
                deviceDisplayName = deviceName,
                profileTag = "mobile_",
                lang = "en",
                defaultPayload = payload,
                append = false,
            )
        ).onSuccess {
            if (webPush != null) migration.edit().putBoolean("active:${registration.clientSecret}", true).commit()
            log.i { "Matrix push registration successful for ${registration.sessionId}" }
            pushDao.insertPushRegistration(
                registration.copy(
                    gateway = gateway,
                    homeserverRegistered = true,
                )
            )
        }.onFailure {
            log.e { "Matrix push registration failed" }
            if (webPush != null) pushDao.getPushRegistration(registration.clientSecret)?.let { current ->
                pushDao.insertPushRegistration(current.copy(homeserverRegistered = false))
            }
        }
    }

    private fun resolveGateway(endpoint: String, previousGateway: String?): String {
        val candidate = runCatching {
            val endpointUri = URI(endpoint)
            URI(endpointUri.scheme, null, endpointUri.host, endpointUri.port, MATRIX_NOTIFY_PATH, null, null).toString()
        }.getOrNull() ?: return DEFAULT_GATEWAY
        val request = Request.Builder().url(candidate).get().build()
        return runCatching {
            RevengeOkHttpClient.newCall(request).execute().use { response ->
                when {
                    response.isSuccessful -> {
                        val body = response.body?.string() ?: return@use DEFAULT_GATEWAY
                        val gateway = Json.parseToJsonElement(body).jsonObject["unifiedpush"]
                            ?.jsonObject?.get("gateway")?.jsonPrimitive?.content
                        candidate.takeIf { gateway == "matrix" } ?: DEFAULT_GATEWAY
                    }
                    response.code in DEFINITE_NON_GATEWAY_CODES -> DEFAULT_GATEWAY
                    else -> previousGateway ?: DEFAULT_GATEWAY
                }
            }
        }.getOrElse { previousGateway ?: DEFAULT_GATEWAY }
    }
}
