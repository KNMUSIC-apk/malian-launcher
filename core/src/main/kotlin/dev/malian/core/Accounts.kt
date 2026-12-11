package dev.malian.core

import java.util.UUID

/**
 * Tài khoản offline. UUID theo đúng cách Minecraft tính cho chế độ offline,
 * nên cùng một tên luôn ra cùng một UUID.
 */
object OfflineAccounts {
    private val NAME = Regex("[A-Za-z0-9_]{3,16}")

    fun isValidName(name: String): Boolean = NAME.matches(name)

    fun uuidFor(name: String): String =
        UUID.nameUUIDFromBytes("OfflinePlayer:$name".toByteArray(Charsets.UTF_8)).toString()
}
