package com.example.dianzicheng.data.sync

import android.util.Base64
import com.example.dianzicheng.data.local.AppLogger
import com.example.dianzicheng.data.local.PreferenceManager
import com.example.dianzicheng.domain.BodyMeasurement
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * 小米健康（Mi Fitness 中国区）私有云同步管理器。
 *
 * 按 HuaMi Health Bridge 的实现复刻：
 * 1. 二维码登录：GET `account.xiaomi.com/longPolling/loginUrl`，再长轮询 `lp`。
 * 2. 从登录响应提取 ssecurity/userId/passToken/cUserId，并跟随 location 获取 serviceToken。
 * 3. 调用 STS 交换接口后，用 RC4 + SHA1 签名请求 `hlth.io.mi.com` 私有接口。
 * 4. 体重记录通过 `/app/v1/data/up_fitness_data` 写入，`key=weight`。
 *
 * 这些接口是非公开接口，可能随服务端变化而失效；token 只保存在本机 DataStore。
 */
class MiHealthSyncManager(
    private val preferenceManager: PreferenceManager
) {
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private val apiClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    @Volatile
    private var cachedToken: MiHealthToken? = null

    @Volatile
    private var tokenRequestLock: Any? = null

    data class MiHealthToken(
        val userId: String = "",
        val cUserId: String = "",
        val serviceToken: String = "",
        val ssecurity: String = "",
        val passToken: String = "",
        val deviceId: String = ""
    ) {
        val isAuthenticated: Boolean get() = serviceToken.isNotBlank() && ssecurity.isNotBlank()
        val canRefresh: Boolean get() = passToken.isNotBlank() && userId.isNotBlank()
    }

    data class QrLoginSession(
        val qrImageUrl: String,
        val loginUrl: String,
        val longPollingUrl: String,
        val timeoutSeconds: Long,
        val deviceId: String,
        val cookieJar: Map<String, String> = emptyMap()
    )

    suspend fun loadStoredToken(): MiHealthToken {
        cachedToken?.let { return it }
        val token = MiHealthToken(
            userId = preferenceManager.miHealthUserId.first(),
            cUserId = preferenceManager.miHealthCUserId.first(),
            serviceToken = preferenceManager.miHealthServiceToken.first(),
            ssecurity = preferenceManager.miHealthSsecurity.first(),
            passToken = preferenceManager.miHealthPassToken.first(),
            deviceId = preferenceManager.miHealthDeviceId.first()
        )
        cachedToken = token
        return token
    }

    private suspend fun saveToken(token: MiHealthToken) {
        cachedToken = token
        preferenceManager.saveMiHealthToken(
            userId = token.userId,
            cUserId = token.cUserId,
            serviceToken = token.serviceToken,
            ssecurity = token.ssecurity,
            passToken = token.passToken,
            deviceId = token.deviceId
        )
    }

    suspend fun clearToken() {
        cachedToken = null
        preferenceManager.clearMiHealthToken()
    }

    /**
     * 获取二维码长轮询信息，并下载二维码图片字节供 UI 展示。
     */
    suspend fun createQrSession(): Pair<QrLoginSession, ByteArray> = withContext(Dispatchers.IO) {
        val deviceId = loadStoredToken().deviceId.ifBlank { generateDeviceId() }.also {
            if (it.isNotBlank()) {
                val current = loadStoredToken()
                if (current.deviceId.isBlank()) saveToken(current.copy(deviceId = it))
            }
        }
        val params = linkedMapOf(
            "_qrsize" to "480",
            "qs" to "%3Fsid%3D${SERVICE_SID_HEALTH}%26_json%3Dtrue",
            "callback" to STS_HEALTH_URL,
            "_hasLogo" to "false",
            "sid" to SERVICE_SID_HEALTH,
            "serviceParam" to "",
            "_locale" to "zh_CN",
            "_dc" to System.currentTimeMillis().toString()
        )
        val url = QR_LOGIN_URL.toHttpUrl().newBuilder().apply {
            params.forEach { (k, v) -> addQueryParameter(k, v) }
        }.build()
        val commonCookies = linkedMapOf<String, String>("deviceId" to deviceId)
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", LOGIN_USER_AGENT)
            .header("deviceId", deviceId)
            .header("Cookie", commonCookies.entries.joinToString("; ") { "${it.key}=${it.value}" })
            .get()
            .build()
        val response = client.newCall(request).execute()
        response.headers.values("Set-Cookie").forEach { header ->
            val pair = header.substringBefore(';')
            val idx = pair.indexOf('=')
            if (idx > 0) commonCookies[pair.substring(0, idx)] = pair.substring(idx + 1)
        }
        val body = response.body?.string().orEmpty()
        if (!response.isSuccessful) {
            throw IllegalStateException("获取二维码失败：HTTP ${response.code}")
        }
        val data = parseMiResponse(body)
        val qrImageUrl = data.optString("qr")
        val longPollingUrl = data.optString("lp")
        if (qrImageUrl.isBlank() || longPollingUrl.isBlank()) {
            throw IllegalStateException("获取二维码失败：响应缺少 qr/lp")
        }
        val imageRequest = Request.Builder()
            .url(qrImageUrl)
            .header("User-Agent", LOGIN_USER_AGENT)
            .get()
            .build()
        val imageResponse = client.newCall(imageRequest).execute()
        if (!imageResponse.isSuccessful) {
            throw IllegalStateException("下载二维码图片失败：HTTP ${imageResponse.code}")
        }
        val imageBytes = imageResponse.body?.bytes() ?: ByteArray(0)
        QrLoginSession(
            qrImageUrl = qrImageUrl,
            loginUrl = data.optString("loginUrl"),
            longPollingUrl = longPollingUrl,
            timeoutSeconds = data.optLong("timeout", 300L).coerceIn(10L, 300L),
            deviceId = deviceId,
            cookieJar = commonCookies
        ) to imageBytes
    }

    /**
     * 长轮询等待扫码，成功后提取凭证并保存。
     */
    suspend fun pollQrLogin(session: QrLoginSession): Result<MiHealthToken> =
        withContext(Dispatchers.IO) {
            val deadline = System.currentTimeMillis() + session.timeoutSeconds * 1000L
            var lastError: Exception? = null
            while (System.currentTimeMillis() < deadline) {
                currentCoroutineContext().ensureActive()
                try {
                    val request = Request.Builder()
                        .url(session.longPollingUrl)
                        .header("User-Agent", LOGIN_USER_AGENT)
                        .header("Cookie", session.cookieJar.entries.joinToString("; ") { "${it.key}=${it.value}" })
                        .get()
                        .build()
                    val response = client.newCall(request).execute()
                    val body = response.body?.string().orEmpty()
                    if (response.code == 200 && body.isNotBlank()) {
                        val data = parseMiResponse(body)
                        val cookies = session.cookieJar.toMutableMap()
                        response.headers.values("Set-Cookie").forEach { header ->
                            val pair = header.substringBefore(';')
                            val idx = pair.indexOf('=')
                            if (idx > 0) cookies[pair.substring(0, idx)] = pair.substring(idx + 1)
                        }
                        val token = extractCredentials(data, session.deviceId, cookies)
                        saveToken(token)
                        stsExchange(token)
                        AppLogger.i(
                            "MiHealthSync",
                            "小米健康扫码登录成功: userId=${token.userId} serviceTokenLen=${token.serviceToken.length} ssecurityLen=${token.ssecurity.length}"
                        )
                        return@withContext Result.success(token)
                    }
                    if (response.code == 404 || response.code == 408 || response.code == 499) {
                        delay(2000)
                        continue
                    }
                    if (!response.isSuccessful) {
                        lastError = IllegalStateException("扫码轮询返回 HTTP ${response.code}")
                        delay(2000)
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    lastError = e
                    delay(2000)
                }
            }
            Result.failure(lastError ?: IllegalStateException("二维码扫码超时，请重新获取"))
        }

    /**
     * 使用 passToken 刷新 serviceToken/ssecurity，逻辑对齐 华米项目依赖的 mi-fitness。
     */
    suspend fun refreshToken(stored: MiHealthToken): Result<MiHealthToken> =
        withContext(Dispatchers.IO) {
            try {
                if (!stored.canRefresh) {
                    return@withContext Result.failure(IllegalStateException("缺少 passToken/userId，无法刷新小米健康登录"))
                }
                val deviceId = stored.deviceId.ifBlank { generateDeviceId() }
                val cookie = buildString {
                    append("passToken=${stored.passToken}; ")
                    append("deviceId=$deviceId; ")
                    append("userId=${stored.userId}; ")
                    append("cUserId=${stored.cUserId}")
                }
                val url = XIAOMI_LOGIN_URL.toHttpUrl().newBuilder()
                    .addQueryParameter("_json", "true")
                    .addQueryParameter("sid", SERVICE_SID_HEALTH)
                    .build()
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", LOGIN_USER_AGENT)
                    .header("Cookie", cookie)
                    .get()
                    .build()
                val response = client.newCall(request).execute()
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("刷新登录失败：HTTP ${response.code}"))
                }
                val data = parseMiResponse(body)
                val ssecurity = data.optString("ssecurity")
                if (ssecurity.isBlank()) {
                    return@withContext Result.failure(IllegalStateException("刷新登录失败：响应缺少 ssecurity"))
                }
                var refreshed = stored.copy(
                    deviceId = deviceId,
                    ssecurity = ssecurity,
                    cUserId = data.optString("cUserId", stored.cUserId),
                    userId = data.optString("userId", stored.userId).ifBlank { stored.userId },
                    passToken = data.optString("passToken", stored.passToken).ifBlank { stored.passToken }
                )
                val location = data.optString("location")
                if (location.isNotBlank()) {
                    val signed = signLocation(location, data.optString("nonce"), ssecurity)
                    val serviceToken = extractServiceToken(signed, cookie)
                    AppLogger.i("MiHealthSync", "刷新登录提取 serviceToken 长度=${serviceToken.length}")
                    refreshed = refreshed.copy(serviceToken = serviceToken)
                }
                if (!refreshed.isAuthenticated) {
                    return@withContext Result.failure(IllegalStateException("刷新登录失败：未获取 serviceToken"))
                }
                saveToken(refreshed)
                stsExchange(refreshed)
                Result.success(refreshed)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun uploadMeasurement(
        measurement: BodyMeasurement,
        requireEnabled: Boolean = false
    ): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                if (requireEnabled && !preferenceManager.miHealthSyncEnabled.first()) {
                    return@withContext Result.failure(IllegalStateException("小米健康同步未开启"))
                }
                val token = ensureAuthenticatedToken()
                val record = buildWeightRecord(measurement)
                val params = JSONObject().apply {
                    put("phone_id", token.deviceId)
                    put("data_list", JSONArray().put(record))
                }
                encryptedRequest("POST", UPLOAD_FITNESS_PATH, token, params)
                AppLogger.i(
                    "MiHealthSync",
                    "小米健康体重同步成功: ${measurement.weightKg}kg, time=${record.optLong("time")}"
                )
                Result.success("同步成功")
            } catch (e: Exception) {
                AppLogger.e("MiHealthSync", "小米健康同步异常: ${e.message}")
                Result.failure(e)
            }
        }

    suspend fun uploadMeasurements(
        measurements: List<BodyMeasurement>,
        requireEnabled: Boolean = false
    ): Pair<Int, Int> =
        withContext(Dispatchers.IO) {
            if (measurements.isEmpty()) return@withContext Pair(0, 0)
            try {
                if (requireEnabled && !preferenceManager.miHealthSyncEnabled.first()) {
                    return@withContext Pair(0, measurements.size)
                }
                val token = ensureAuthenticatedToken()
                var success = 0
                var failed = 0
                measurements.chunked(200).forEach { batch ->
                    try {
                        val array = JSONArray()
                        batch.forEach { array.put(buildWeightRecord(it)) }
                        val params = JSONObject().apply {
                            put("phone_id", token.deviceId)
                            put("data_list", array)
                        }
                        encryptedRequest("POST", UPLOAD_FITNESS_PATH, token, params)
                        success += batch.size
                    } catch (e: Exception) {
                        AppLogger.e("MiHealthSync", "批量上传失败: ${e.message}")
                        failed += batch.size
                    }
                }
                Pair(success, failed)
            } catch (e: Exception) {
                AppLogger.e("MiHealthSync", "批量上传初始化失败: ${e.message}")
                Pair(0, measurements.size)
            }
        }

    suspend fun verifyConnection(): Result<String> = withContext(Dispatchers.IO) {
        try {
            val token = ensureAuthenticatedToken()
            val nowSeconds = System.currentTimeMillis() / 1000L
            val params = JSONObject().apply {
                put("key", "weight")
                put("start_time", nowSeconds - 86400L * 365L)
                put("end_time", nowSeconds + 3600L)
                put("reverse", true)
                put("limit", 1)
            }
            encryptedRequest("POST", GET_FITNESS_BY_TIME_PATH, token, params)
            Result.success("连接成功，userId=${token.userId}")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun ensureAuthenticatedToken(): MiHealthToken {
        var token = loadStoredToken()
        if (token.isAuthenticated) return token
        if (token.canRefresh) {
            val refreshed = refreshToken(token)
            if (refreshed.isSuccess) {
                token = refreshed.getOrThrow()
                cachedToken = token
                return token
            }
        }
        throw IllegalStateException("尚未登录小米健康，请先扫码登录")
    }

    private suspend fun extractCredentials(
        data: JSONObject,
        deviceId: String,
        cookieJar: Map<String, String>
    ): MiHealthToken {
        val ssecurity = data.optString("ssecurity")
        if (ssecurity.isBlank()) throw IllegalStateException("扫码响应缺少 ssecurity")
        var token = MiHealthToken(
            userId = data.optString("userId"),
            cUserId = data.optString("cUserId"),
            ssecurity = ssecurity,
            passToken = data.optString("passToken"),
            deviceId = deviceId
        )
        val location = data.optString("location")
        if (location.isNotBlank()) {
            val cookie = cookieJar.entries.joinToString("; ") { "${it.key}=${it.value}" }
            val serviceToken = extractServiceToken(location, cookie)
            AppLogger.i("MiHealthSync", "扫码登录提取 serviceToken 长度=${serviceToken.length}")
            token = token.copy(serviceToken = serviceToken)
        }
        if (!token.isAuthenticated) throw IllegalStateException("扫码成功但未获取 serviceToken")
        return token
    }

    private fun extractServiceToken(location: String, cookie: String): String {
        var current = location
        var currentCookie = cookie
        var attempts = 0
        while (attempts < 4) {
            attempts++
            val request = Request.Builder()
                .url(current)
                .header("User-Agent", LOGIN_USER_AGENT)
                .header("Cookie", currentCookie)
                .get()
                .build()
            val response = client.newCall(request).execute()
            val setCookies = response.headers.values("Set-Cookie")
            for (header in setCookies) {
                val match = Regex("serviceToken=([^;]+)").find(header)
                if (match != null && match.groupValues[1].isNotBlank()) {
                    return match.groupValues[1]
                }
            }
            val locate = response.header("Location").orEmpty()
            if (locate.isBlank()) {
                attempts = 4
                continue
            }
            val query = locate.substringAfter("?", "")
            query.split("&").forEach { pair ->
                val parts = pair.split("=", limit = 2)
                if (parts.size == 2 && parts[0] == "serviceToken" && parts[1].isNotBlank()) {
                    return URLDecoder.decode(parts[1], "UTF-8")
                }
            }
            val merged = linkedMapOf<String, String>()
            currentCookie.split("; ").forEach { item ->
                val idx = item.indexOf('=')
                if (idx > 0) merged[item.substring(0, idx)] = item.substring(idx + 1)
            }
            setCookies.forEach { header ->
                val pair = header.substringBefore(';')
                val idx = pair.indexOf('=')
                if (idx > 0) merged[pair.substring(0, idx)] = pair.substring(idx + 1)
            }
            currentCookie = merged.entries.joinToString("; ") { "${it.key}=${it.value}" }
            if (locate.startsWith("http")) {
                current = locate
            } else {
                val base = current.toHttpUrl()
                current = base.resolve(locate)?.toString() ?: run {
                    attempts = 4
                    current
                }
            }
        }
        throw IllegalStateException("未能获取 serviceToken")
    }

    private suspend fun stsExchange(token: MiHealthToken) {
        try {
            val url = STS_HEALTH_URL.toHttpUrl().newBuilder()
                .addQueryParameter("d", token.deviceId)
                .addQueryParameter("ticket", "0")
                .addQueryParameter("pwd", "0")
                .addQueryParameter("p_ts", System.currentTimeMillis().toString())
                .addQueryParameter("fid", "0")
                .addQueryParameter("p_lm", "2")
                .addQueryParameter("p_ur", "CN")
                .build()
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", LOGIN_USER_AGENT)
                .header("Cookie", "deviceId=${token.deviceId}")
                .get()
                .build()
            val response = client.newCall(request).execute()
            val body = response.body?.string().orEmpty()
            if (body.trim() != "ok") {
                AppLogger.w("MiHealthSync", "STS 交换响应: ${body.take(100)}")
            }
        } catch (e: Exception) {
            AppLogger.w("MiHealthSync", "STS 交换失败（非致命）: ${e.message}")
        }
    }

    internal fun buildWeightRecord(measurement: BodyMeasurement): JSONObject {
        val timestampSeconds = measurement.measuredAtEpochMs / 1000L
        val zone = TimeZone.getDefault()
        val value = JSONObject().apply {
            put("time", timestampSeconds)
            put("weight", measurement.weightKg)
            if (measurement.bmi > 0.0) put("bmi", measurement.bmi)
            if (measurement.bodyFatPct > 0.0) {
                put("body_fat_rate", measurement.bodyFatPct)
                put("muscle_mass", measurement.muscleKg)
                put("bone_mass", measurement.boneMassKg)
                put("moisture_rate", measurement.waterPct)
                put("body_moisture_mass", measurement.weightKg * measurement.waterPct / 100.0)
                put("protein_rate", measurement.proteinPct)
                put("protein_mass", measurement.weightKg * measurement.proteinPct / 100.0)
                put("fat_mass", measurement.weightKg * measurement.bodyFatPct / 100.0)
                put("lean_body_mass", measurement.weightKg * (1.0 - measurement.bodyFatPct / 100.0))
                put("fat_free_body", measurement.weightKg * (1.0 - measurement.bodyFatPct / 100.0))
            }
        }
        return JSONObject().apply {
            put("sid", "default")
            put("key", "weight")
            put("time", timestampSeconds)
            put("value", value.toString())
            put("zone_offset", zone.rawOffset / 1000)
            put("zone_name", zone.id)
            put("deleted", false)
        }
    }

    private suspend fun encryptedRequest(
        method: String,
        path: String,
        token: MiHealthToken,
        params: JSONObject
    ): JSONObject {
        var lastFailure: Exception? = null
        for (attempt in 0 until 3) {
            try {
                return encryptedRequestOnce(method, path, token, params)
            } catch (e: TokenExpiredException) {
                if (attempt > 0 || !token.canRefresh) throw e
                val refreshed = refreshToken(token)
                if (refreshed.isFailure) throw e
                return encryptedRequestOnce(method, path, refreshed.getOrThrow(), params)
            } catch (e: Exception) {
                lastFailure = e
                val message = e.message.orEmpty()
                if (attempt == 2 || !(message.contains("429") || message.contains("500") || message.contains("502") || message.contains("503") || message.contains("504"))) {
                    throw e
                }
                Thread.sleep(if (message.contains("429")) 2000L else 1000L shl attempt)
            }
        }
        throw lastFailure ?: IllegalStateException("小米健康请求失败")
    }

    private fun encryptedRequestOnce(
        method: String,
        path: String,
        token: MiHealthToken,
        params: JSONObject
    ): JSONObject {
        if (!token.isAuthenticated) throw IllegalStateException("尚未登录小米健康，请先扫码登录")
        val encrypted = buildEncryptedParams(method, path, token.ssecurity, params.toString())
        val nonce = encrypted.getValue("_nonce")
        AppLogger.d(
            "MiHealthSync",
            "请求 $method $path userId=${token.userId} cUserIdLen=${token.cUserId.length} " +
                "serviceTokenLen=${token.serviceToken.length} ssecurityLen=${token.ssecurity.length} nonceLen=${nonce.length}"
        )
        val builder = Request.Builder()
            .url(HEALTH_API_BASE + path)
            .header("User-Agent", DEFAULT_USER_AGENT)
            .header("region_tag", "cn")
            .header("handleparams", "true")
            .header("Cookie", "cUserId=${token.cUserId}; serviceToken=${token.serviceToken}")
        val request = if (method.equals("GET", ignoreCase = true)) {
            val url = (HEALTH_API_BASE + path).toHttpUrl().newBuilder().apply {
                encrypted.forEach { (k, v) -> addQueryParameter(k, v) }
            }.build()
            builder.url(url).get().build()
        } else {
            val body = FormBody.Builder().apply {
                encrypted.forEach { (k, v) -> add(k, v) }
            }.build()
            builder.post(body).build()
        }
        val response = apiClient.newCall(request).execute()
        val responseBody = response.body?.string().orEmpty()
        if (response.code == 401) {
            AppLogger.w("MiHealthSync", "HTTP 401 $method $path body=${responseBody.take(300)}")
            throw TokenExpiredException("小米健康登录已过期(HTTP 401): ${responseBody.take(200)}")
        }
        if (response.code != 200) {
            throw IllegalStateException("小米健康请求失败：HTTP ${response.code} ${responseBody.take(200)}")
        }
        val decrypted = decryptResponse(token.ssecurity, nonce, responseBody)
        val result = if (decrypted.startsWith("{")) JSONObject(decrypted) else JSONObject()
        val code = result.optInt("code", -1)
        if (code != 0) {
            val message = listOf("message", "msg", "desc", "description")
                .firstNotNullOfOrNull { result.optString(it).ifBlank { null } } ?: "未知错误"
            AppLogger.w("MiHealthSync", "业务错误 $method $path code=$code msg=$message")
            if (code == 401 || message.contains("token", ignoreCase = true) || message.contains("过期")) {
                throw TokenExpiredException("小米健康登录已过期(code=$code)：$message")
            }
            throw IllegalStateException("小米健康业务错误(code=$code): $message")
        }
        return result
    }

    internal fun buildEncryptedParams(
        method: String,
        path: String,
        ssecurity: String,
        plaintext: String
    ): Map<String, String> {
        val nonce = generateNonce()
        val signedNonce = computeSignedNonce(ssecurity, nonce)
        val rawTree = sortedMapOf("data" to plaintext)
        val rc4Hash = sha1Base64(buildSignatureMessage(method, path, rawTree, signedNonce))
        rawTree["rc4_hash__"] = rc4Hash
        val encryptedValues = rc4StreamEncryptValues(
            keyBytes = Base64.decode(signedNonce, Base64.NO_WRAP),
            entries = rawTree.entries.map { it.key to it.value }
        )
        val signature = sha1Base64(buildSignatureMessage(method, path, encryptedValues, signedNonce))
        return encryptedValues + mapOf("signature" to signature, "_nonce" to nonce)
    }

    internal fun decryptResponse(ssecurity: String, nonce: String, ciphertextBase64: String): String {
        val signedNonce = computeSignedNonce(ssecurity, nonce)
        val key = Base64.decode(signedNonce, Base64.NO_WRAP)
        val cipherText = Base64.decode(ciphertextBase64, Base64.NO_WRAP)
        return String(rc4Crypt(key, cipherText, skip = 1024), Charsets.UTF_8)
    }

    internal fun buildSignatureMessage(
        method: String,
        path: String,
        params: Map<String, String>,
        signedNonce: String
    ): String {
        val normalizedPath = if (path.startsWith("/")) path else "/$path"
        val parts = mutableListOf(method.uppercase(Locale.ROOT), normalizedPath)
        params.toSortedMap().forEach { (k, v) -> parts += "$k=$v" }
        parts += signedNonce
        return parts.joinToString("&")
    }

    internal fun rc4StreamEncryptValues(
        keyBytes: ByteArray,
        entries: List<Pair<String, String>>
    ): Map<String, String> {
        val sorted = entries.sortedBy { it.first }
        val plain = sorted.joinToString("") { it.second }.toByteArray(Charsets.UTF_8)
        val encrypted = rc4Crypt(keyBytes, plain, skip = 1024)
        val result = linkedMapOf<String, String>()
        var offset = 0
        for ((key, value) in sorted) {
            val length = value.toByteArray(Charsets.UTF_8).size
            result[key] = Base64.encodeToString(encrypted.copyOfRange(offset, offset + length), Base64.NO_WRAP)
            offset += length
        }
        return result
    }

    internal fun rc4Crypt(key: ByteArray, data: ByteArray, skip: Int = 1024): ByteArray {
        val state = IntArray(256) { it }
        var j = 0
        for (i in 0 until 256) {
            j = (j + state[i] + (key[i % key.size].toInt() and 0xFF)) and 0xFF
            val tmp = state[i]
            state[i] = state[j]
            state[j] = tmp
        }
        var i = 0
        j = 0
        repeat(skip) {
            i = (i + 1) and 0xFF
            j = (j + state[i]) and 0xFF
            val tmp = state[i]
            state[i] = state[j]
            state[j] = tmp
        }
        val result = ByteArray(data.size)
        for (index in data.indices) {
            i = (i + 1) and 0xFF
            j = (j + state[i]) and 0xFF
            val tmp = state[i]
            state[i] = state[j]
            state[j] = tmp
            result[index] = (data[index].toInt() xor state[(state[i] + state[j]) and 0xFF]).toByte()
        }
        return result
    }

    internal fun computeSignedNonce(ssecurity: String, nonce: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(
            Base64.decode(ssecurity, Base64.NO_WRAP) + Base64.decode(nonce, Base64.NO_WRAP)
        )
        return Base64.encodeToString(digest, Base64.NO_WRAP)
    }

    internal fun generateNonce(): String {
        val random = ByteArray(8).also { SecureRandom().nextBytes(it) }
        val minutes = (System.currentTimeMillis() / 60000L).toInt()
        val timeBytes = byteArrayOf(
            (minutes ushr 24).toByte(),
            (minutes ushr 16).toByte(),
            (minutes ushr 8).toByte(),
            minutes.toByte()
        )
        return Base64.encodeToString(random + timeBytes, Base64.NO_WRAP)
    }

    internal fun sha1Base64(message: String): String =
        Base64.encodeToString(MessageDigest.getInstance("SHA-1").digest(message.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)

    internal fun signLocation(location: String, nonce: String, ssecurity: String): String {
        val signature = Base64.encodeToString(
            MessageDigest.getInstance("SHA-1").digest("nonce=$nonce&$ssecurity".toByteArray(Charsets.UTF_8)),
            Base64.NO_WRAP
        ).replace("+", "%2B").replace("=", "%3D")
        val separator = if (location.contains("?")) "&" else "?"
        return "$location${separator}clientSign=$signature"
    }

    internal fun parseMiResponse(text: String): JSONObject {
        val body = if (text.startsWith("&&&START&&&")) text.removePrefix("&&&START&&&") else text
        return JSONObject(body)
    }

    private fun generateDeviceId(): String {
        val bytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
        return "an_" + bytes.joinToString("") { "%02x".format(it) }
    }

    private class TokenExpiredException(message: String) : IllegalStateException(message)

    companion object {
        private const val SERVICE_SID_HEALTH = "miothealth"
        private const val QR_LOGIN_URL = "https://account.xiaomi.com/longPolling/loginUrl"
        private const val XIAOMI_LOGIN_URL = "https://account.xiaomi.com/pass/serviceLogin"
        private const val STS_HEALTH_URL = "https://sts-hlth.io.mi.com/healthapp/sts"
        private const val HEALTH_API_BASE = "https://hlth.io.mi.com"
        private const val UPLOAD_FITNESS_PATH = "/app/v1/data/up_fitness_data"
        private const val GET_FITNESS_BY_TIME_PATH = "/app/v1/data/get_fitness_data_by_time"
        private const val LOGIN_USER_AGENT =
            "Dalvik/2.1.0 (Linux; U; Android 12; V2284A Build/ab8c0d1.1) APP/mi.health APPV/353001 MK/VjIyODRB SDKV/5.3.0.release.68 CPN/com.mi.health PassportSDK/"
        private const val DEFAULT_USER_AGENT = "Android-12-3.53.1-vivo-V2284A"
    }
}
