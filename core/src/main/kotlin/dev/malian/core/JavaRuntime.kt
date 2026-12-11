package dev.malian.core

import java.io.File
import java.io.IOException
import java.util.zip.ZipInputStream

/** Đường dẫn tới libjli.so và libjvm.so của một JRE đã cài. */
data class JavaLibs(val jli: File, val jvm: File)

/**
 * Quản lý JRE chạy trên Android. Người dùng cung cấp URL tới một file zip JRE ARM64,
 * launcher tải về, giải nén vào thư mục riêng và kiểm tra có đủ libjli và libjvm không.
 */
class JavaRuntimes(dirs: GameDirs) {
    private val root = File(dirs.data, "runtimes")
    private val home = File(root, NAME)

    fun installed(): JavaLibs? {
        if (!File(home, MARKER).isFile) return null
        val jli = findFile(home, "libjli.so") ?: return null
        val jvm = findFile(home, "libjvm.so") ?: return null
        return JavaLibs(jli, jvm)
    }

    /** Tải zip từ [url] (kiểm tra SHA-1 nếu [sha1] không rỗng) rồi giải nén. */
    fun install(url: String, sha1: String?, onBytes: (Long) -> Unit = {}): JavaLibs {
        require(url.startsWith("https://") || url.startsWith("http://")) { "URL JRE phải bắt đầu bằng http(s)://" }
        root.mkdirs()
        val zip = File(root, "$NAME.zip")
        downloadFile(url, zip, sha1?.takeIf { it.isNotBlank() }, 0L, onBytes)
        try {
            return installFromZip(zip, url)
        } finally {
            zip.delete()
        }
    }

    /** Giải nén zip JRE đã có sẵn trên máy (ví dụ file người dùng chọn từ bộ nhớ). File zip do bên gọi quản lý. */
    fun installFromZip(zip: File, source: String): JavaLibs {
        home.deleteRecursively()
        extractZip(zip, home)
        val libs = findFile(home, "libjli.so")?.let { jli ->
            findFile(home, "libjvm.so")?.let { jvm -> JavaLibs(jli, jvm) }
        } ?: run {
            home.deleteRecursively()
            throw IOException("Zip này không phải JRE hợp lệ: thiếu libjli.so hoặc libjvm.so")
        }
        File(home, MARKER).writeText(source)
        return libs
    }

    fun remove() {
        home.deleteRecursively()
    }

    private fun findFile(dir: File, name: String): File? =
        dir.walkTopDown().firstOrNull { it.isFile && it.name == name }

    companion object {
        const val NAME = "default"
        private const val MARKER = ".complete"
    }
}

/** Giải nén zip vào [dest]. Từ chối đường dẫn thoát ra ngoài [dest] (zip-slip). */
internal fun extractZip(zip: File, dest: File) {
    dest.mkdirs()
    val base = dest.canonicalFile
    ZipInputStream(zip.inputStream().buffered()).use { zis ->
        while (true) {
            val entry = zis.nextEntry ?: break
            val out = File(base, entry.name).canonicalFile
            if (out != base && !out.path.startsWith(base.path + File.separator)) {
                throw IOException("Đường dẫn không hợp lệ trong JRE: ${entry.name}")
            }
            if (entry.isDirectory) {
                out.mkdirs()
            } else {
                out.parentFile?.mkdirs()
                out.outputStream().use { zis.copyTo(it) }
                // Zip không giữ quyền thực thi. Các file trong bin/ cần quyền này.
                if (entry.name.startsWith("bin/") || entry.name.contains("/bin/")) {
                    out.setExecutable(true, false)
                }
            }
            zis.closeEntry()
        }
    }
}

/** Dựng tham số cho JLI_Launch, phần đầu là tên chương trình như java thật. */
object JvmCommand {
    fun versionCheck(): List<String> = listOf("java", "-version")

    fun launch(
        mainClass: String,
        classpath: List<String>,
        jvmArgs: List<String>,
        appArgs: List<String>,
    ): List<String> = buildList {
        add("java")
        addAll(jvmArgs)
        add("-cp")
        add(classpath.joinToString(":"))
        add(mainClass)
        addAll(appArgs)
    }
}
