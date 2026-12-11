package dev.malian.core

/** Nền tảng đang chạy: tên OS theo cách Mojang gọi ("linux") và kiến trúc CPU. */
data class Platform(val osName: String, val arch: String)

/**
 * Đánh giá luật tải thư viện theo quy tắc của Mojang.
 * Mặc định không cho phép khi có luật; luật khớp sau cùng thắng.
 */
object Rules {
    fun allowed(rules: List<Rule>?, platform: Platform): Boolean {
        if (rules.isNullOrEmpty()) return true
        var allowed = false
        for (rule in rules) {
            if (rule.matches(platform)) allowed = rule.action == "allow"
        }
        return allowed
    }

    private fun Rule.matches(platform: Platform): Boolean {
        val osRule = os
        if (osRule != null) {
            if (osRule.name != null && osRule.name != platform.osName) return false
            if (osRule.arch != null && osRule.arch != platform.arch) return false
        }
        // Launcher không bật tính năng tùy chọn nào (demo, độ phân giải tùy chỉnh...),
        // nên luật đòi một tính năng bật thì không áp dụng.
        val needed = features
        if (needed != null && needed.values.any { it }) return false
        return true
    }
}
