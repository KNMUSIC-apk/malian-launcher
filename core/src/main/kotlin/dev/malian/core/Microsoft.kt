package dev.malian.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.net.URLEncoder

internal const val DEVICE_CODE_URL = "https://login.microsoftonline.com/consumers/oauth2/v2.0/devicecode"
internal const val TOKEN_URL = "https://login.microsoftonline.com/consumers/oauth2/v2.0/token"
internal const val XBL_URL = "https://user.auth.xboxlive.com"
internal const val XSTS_URL = "https://xsts.auth.xboxlive.com"
internal const val MC_URL = "https://api.minecraftservices.com"
private const val SCOPE = "XboxLive.signin offline_access"
private const val DEVICE_GRANT = "urn:ietf:params:oauth:grant-type:device_code"
private const val JSON_TYPE = "application/json"
private const val FORM_TYPE = "application/x-www-form-urlencoded"
private val GUID = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")

/** Client ID của ứng dụng Azure do người dùng đăng ký. */
fun isValidAzureClientId(id: String): Boolean = GUID.matches(id)

class AuthException(message: String) : Exception(message)

data class HttpResponse(val code: Int, val body: String)

/** Lớp HTTP tách ra để test chuỗi đăng nhập bằng dữ liệu giả. */
interface HttpTransport {
    fun post(url: String, body: String, contentType: String, headers: Map<String, String> = emptyMap()): HttpResponse
    fun get(url: String, headers: Map<String, String> = emptyMap()): HttpResponse
}

object SystemHttp : HttpTransport {
    override fun post(url: String, body: String, contentType: String, headers: Map<String, String>): HttpResponse {
        val conn = Net.open(url)
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", contentType)
            conn.setRequestProperty("Accept", JSON_TYPE)
            headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            return read(conn)
        } finally {
            conn.disconnect()
        }
    }

    override fun get(url: String, headers: Map<String, String>): HttpResponse {
        val conn = Net.open(url)
        try {
            conn.requestMethod = "GET"
            conn.setRequestProperty("Accept", JSON_TYPE)
            headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
            return read(conn)
        } finally {
            conn.disconnect()
        }
    }

    private fun read(conn: java.net.HttpURLConnection): HttpResponse {
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        return HttpResponse(code, text)
    }
}

@Serializable
data class DeviceCode(
    @SerialName("device_code") val deviceCode: String,
    @SerialName("user_code") val userCode: String,
    @SerialName("verification_uri") val verificationUri: String,
    @SerialName("expires_in") val expiresIn: Int,
    val interval: Int = 5,
)

/** Phiên đăng nhập Minecraft. Làm mới bằng refresh token của Microsoft khi hết hạn. */
@Serializable
data class MicrosoftSession(
    val name: String,
    val uuid: String,
    val accessToken: String,
    val msRefreshToken: String,
    val expiresAt: Long,
)

data class MsToken(val accessToken: String, val refreshToken: String)

sealed interface PollResult {
    data object Pending : PollResult
    data object SlowDown : PollResult
    data class Done(val token: MsToken) : PollResult
}

@Serializable
private data class MsTokenResponse(
    @SerialName("access_token") val accessToken: String? = null,
    @SerialName("refresh_token") val refreshToken: String? = null,
    val error: String? = null,
    @SerialName("error_description") val errorDescription: String? = null,
)

@Serializable
private data class XboxUser(val uhs: String)

@Serializable
private data class XboxClaims(val xui: List<XboxUser>)

@Serializable
private data class XboxResponse(
    @SerialName("Token") val token: String,
    @SerialName("DisplayClaims") val claims: XboxClaims,
)

@Serializable
private data class XstsError(@SerialName("XErr") val xErr: Long? = null)

@Serializable
private data class McLoginResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("expires_in") val expiresIn: Long = 0L,
)

@Serializable
private data class McProfile(val id: String, val name: String)

/** Chuỗi đăng nhập: device code, Xbox Live, XSTS, Minecraft Services, profile. */
class MicrosoftAuth(
    private val http: HttpTransport,
    private val now: () -> Long = System::currentTimeMillis,
) {

    fun startDeviceCode(clientId: String): DeviceCode {
        val res = http.post(DEVICE_CODE_URL, formBody("client_id" to clientId, "scope" to SCOPE), FORM_TYPE)
        if (res.code != 200) throw AuthException("Không lấy được mã đăng nhập (HTTP ${res.code}). Kiểm tra Client ID.")
        return MalianJson.decodeFromString(res.body)
    }

    fun pollToken(clientId: String, deviceCode: String): PollResult {
        val res = http.post(
            TOKEN_URL,
            formBody("grant_type" to DEVICE_GRANT, "client_id" to clientId, "device_code" to deviceCode),
            FORM_TYPE,
        )
        val body = MalianJson.decodeFromString<MsTokenResponse>(res.body)
        return when (body.error) {
            null -> PollResult.Done(
                MsToken(requireNotNull(body.accessToken), requireNotNull(body.refreshToken)),
            )
            "authorization_pending" -> PollResult.Pending
            "slow_down" -> PollResult.SlowDown
            "authorization_declined" -> throw AuthException("Bạn đã từ chối đăng nhập")
            "expired_token" -> throw AuthException("Mã đăng nhập đã hết hạn, hãy thử lại")
            else -> throw AuthException(body.errorDescription ?: "Đăng nhập Microsoft lỗi: ${body.error}")
        }
    }

    fun refresh(clientId: String, refreshToken: String): MsToken {
        val res = http.post(
            TOKEN_URL,
            formBody(
                "grant_type" to "refresh_token",
                "client_id" to clientId,
                "refresh_token" to refreshToken,
                "scope" to SCOPE,
            ),
            FORM_TYPE,
        )
        val body = MalianJson.decodeFromString<MsTokenResponse>(res.body)
        if (body.error != null) throw AuthException("Phiên Microsoft đã hết hạn, hãy đăng nhập lại")
        return MsToken(requireNotNull(body.accessToken), body.refreshToken ?: refreshToken)
    }

    fun signIn(msAccessToken: String, msRefreshToken: String): MicrosoftSession {
        val (xblToken, xblUhs) = xboxLive(msAccessToken)
        val (xstsToken, xstsUhs) = xsts(xblToken)
        val mc = minecraftLogin(xstsUhs, xstsToken)
        val profile = minecraftProfile(mc.accessToken)
        return MicrosoftSession(
            name = profile.name,
            uuid = dashUuid(profile.id),
            accessToken = mc.accessToken,
            msRefreshToken = msRefreshToken,
            expiresAt = now() + mc.expiresIn * 1000L,
        )
    }

    private fun xboxLive(msAccessToken: String): Pair<String, String> {
        val body = buildJsonObject {
            putJsonObject("Properties") {
                put("AuthMethod", "RPS")
                put("SiteName", "user.auth.xboxlive.com")
                put("RpsTicket", "d=$msAccessToken")
            }
            put("RelyingParty", "http://auth.xboxlive.com")
            put("TokenType", "JWT")
        }.toString()
        val res = http.post("$XBL_URL/user/authenticate", body, JSON_TYPE)
        if (res.code != 200) throw AuthException("Xbox Live từ chối đăng nhập (HTTP ${res.code})")
        val parsed = MalianJson.decodeFromString<XboxResponse>(res.body)
        return parsed.token to parsed.claims.xui.first().uhs
    }

    private fun xsts(xblToken: String): Pair<String, String> {
        val body = buildJsonObject {
            putJsonObject("Properties") {
                put("SandboxId", "RETAIL")
                putJsonArray("UserTokens") { add(JsonPrimitive(xblToken)) }
            }
            put("RelyingParty", "rp://api.minecraftservices.com/")
            put("TokenType", "JWT")
        }.toString()
        val res = http.post("$XSTS_URL/xsts/authorize", body, JSON_TYPE)
        if (res.code != 200) {
            val xErr = runCatching { MalianJson.decodeFromString<XstsError>(res.body).xErr }.getOrNull()
            throw AuthException(xstsMessage(xErr))
        }
        val parsed = MalianJson.decodeFromString<XboxResponse>(res.body)
        return parsed.token to parsed.claims.xui.first().uhs
    }

    private fun minecraftLogin(uhs: String, xstsToken: String): McLoginResponse {
        val body = buildJsonObject { put("identityToken", "XBL3.0 x=$uhs;$xstsToken") }.toString()
        val res = http.post("$MC_URL/authentication/login_with_xbox", body, JSON_TYPE)
        if (res.code != 200) throw AuthException("Minecraft từ chối đăng nhập (HTTP ${res.code})")
        return MalianJson.decodeFromString(res.body)
    }

    private fun minecraftProfile(accessToken: String): McProfile {
        val res = http.get("$MC_URL/minecraft/profile", mapOf("Authorization" to "Bearer $accessToken"))
        if (res.code == 404) throw AuthException("Tài khoản này chưa sở hữu Minecraft Java Edition")
        if (res.code != 200) throw AuthException("Không lấy được hồ sơ Minecraft (HTTP ${res.code})")
        return MalianJson.decodeFromString(res.body)
    }

    private fun xstsMessage(code: Long?): String = when (code) {
        2148916233L -> "Tài khoản Microsoft này chưa có hồ sơ Xbox"
        2148916235L -> "Xbox Live không khả dụng ở khu vực của bạn"
        2148916236L, 2148916237L -> "Tài khoản cần xác minh độ tuổi trên Xbox"
        2148916238L -> "Tài khoản trẻ em cần được thêm vào nhóm gia đình"
        else -> "Xbox từ chối đăng nhập (mã ${code ?: "không rõ"})"
    }

    private fun formBody(vararg pairs: Pair<String, String>): String =
        pairs.joinToString("&") { (k, v) -> "${enc(k)}=${enc(v)}" }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    private fun dashUuid(raw: String): String {
        require(raw.length == 32) { "UUID không hợp lệ: $raw" }
        return "${raw.substring(0, 8)}-${raw.substring(8, 12)}-${raw.substring(12, 16)}-" +
            "${raw.substring(16, 20)}-${raw.substring(20)}"
    }
}
