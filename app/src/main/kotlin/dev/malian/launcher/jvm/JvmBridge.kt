package dev.malian.launcher.jvm

/** Gọi JVM từ native. Mọi hàm đều chặn, phải chạy trên luồng nền. */
object JvmBridge {
    init {
        System.loadLibrary("malianjvm")
    }

    /**
     * Chạy [args] (args[0] là tên chương trình như "java") bằng JRE tại [libJvm] và [libJli].
     * stdout và stderr ghi vào [logPath]. Trả mã thoát, hoặc -1 nếu không khởi động được.
     */
    @JvmStatic
    external fun runJli(libJvm: String, libJli: String, logPath: String, args: Array<String>): Int
}
