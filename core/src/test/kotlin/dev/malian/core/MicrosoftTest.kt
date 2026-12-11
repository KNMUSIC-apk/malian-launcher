package dev.malian.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Trả về các phản hồi đã xếp hàng theo URL. Ghi lại body của mọi POST. */
private class FakeHttp(routes: Map<String, List<HttpResponse>>) : HttpTransport {
    private val queues = routes.mapValues { ArrayDeque(it.value) }
    val posted = mutableMapOf<String, String>()

    private fun next(url: String): HttpResponse {
        val queue = queues[url] ?: error("Không có route cho $url")
        return if (queue.size > 1) queue.removeFirst() else queue.first()
    }

    override fun post(url: String, body: String, contentType: String, headers: Map<String, String>): HttpResponse {
        posted[url] = body
        return next(url)
    }

    override fun get(url: String, headers: Map<String, String>): HttpResponse = next(url)
}

private fun ok(body: String) = HttpResponse(200, body)

private const val XBL_OK = """{"Token":"xbl-token","DisplayClaims":{"xui":[{"uhs":"uhs-1"}]}}"""
private const val XSTS_OK = """{"Token":"xsts-token","DisplayClaims":{"xui":[{"uhs":"uhs-1"}]}}"""

class MicrosoftAuthTest {
    @Test
    fun deviceCodeIsParsed() {
        val http = FakeHttp(
            mapOf(
                DEVICE_CODE_URL to listOf(
                    ok("""{"device_code":"dc","user_code":"ABCD-1234","verification_uri":"https://www.microsoft.com/link","expires_in":900,"interval":5}"""),
                ),
            ),
        )
        val code = MicrosoftAuth(http).startDeviceCode("11111111-2222-3333-4444-555555555555")
        assertEquals("ABCD-1234", code.userCode)
        assertEquals(5, code.interval)
    }

    @Test
    fun pollReturnsPendingThenToken() {
        val http = FakeHttp(
            mapOf(
                TOKEN_URL to listOf(
                    ok("""{"error":"authorization_pending"}"""),
                    ok("""{"access_token":"at","refresh_token":"rt","expires_in":3600}"""),
                ),
            ),
        )
        val auth = MicrosoftAuth(http)
        assertEquals(PollResult.Pending, auth.pollToken("cid", "dc"))
        val done = auth.pollToken("cid", "dc")
        assertTrue(done is PollResult.Done)
        assertEquals("at", (done as PollResult.Done).token.accessToken)
    }

    @Test
    fun expiredDeviceCodeIsAnError() {
        val http = FakeHttp(
            mapOf(TOKEN_URL to listOf(ok("""{"error":"expired_token","error_description":"expired"}"""))),
        )
        assertFailsWith<AuthException> { MicrosoftAuth(http).pollToken("cid", "dc") }
    }

    @Test
    fun signInRunsWholeChainAndBuildsDashedUuid() {
        val http = FakeHttp(
            mapOf(
                "$XBL_URL/user/authenticate" to listOf(ok(XBL_OK)),
                "$XSTS_URL/xsts/authorize" to listOf(ok(XSTS_OK)),
                "$MC_URL/authentication/login_with_xbox" to listOf(ok("""{"access_token":"mc-token","expires_in":86400}""")),
                "$MC_URL/minecraft/profile" to listOf(ok("""{"id":"0123456789abcdef0123456789abcdef","name":"Steve"}""")),
            ),
        )
        val session = MicrosoftAuth(http, now = { 1_000L }).signIn("ms-access", "ms-refresh")
        assertEquals("Steve", session.name)
        assertEquals("01234567-89ab-cdef-0123-456789abcdef", session.uuid)
        assertEquals("mc-token", session.accessToken)
        assertEquals("ms-refresh", session.msRefreshToken)
        assertEquals(1_000L + 86_400_000L, session.expiresAt)
        assertTrue(http.posted.getValue("$MC_URL/authentication/login_with_xbox").contains("XBL3.0 x=uhs-1;xsts-token"))
    }

    @Test
    fun xstsErrorExplainsMissingXboxProfile() {
        val http = FakeHttp(
            mapOf(
                "$XBL_URL/user/authenticate" to listOf(ok(XBL_OK)),
                "$XSTS_URL/xsts/authorize" to listOf(HttpResponse(401, """{"Identity":"0","XErr":2148916233}""")),
            ),
        )
        val ex = assertFailsWith<AuthException> { MicrosoftAuth(http).signIn("ms-access", "ms-refresh") }
        assertTrue(ex.message!!.contains("hồ sơ Xbox"))
    }

    @Test
    fun clientIdFormatIsChecked() {
        assertTrue(isValidAzureClientId("11111111-2222-3333-4444-555555555555"))
        assertFalse(isValidAzureClientId("not-a-guid"))
    }
}
