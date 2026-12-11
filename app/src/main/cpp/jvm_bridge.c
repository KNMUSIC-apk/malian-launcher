/*
 * Cầu nối gọi JVM trên Android.
 *
 * Mở libjvm.so rồi libjli.so của một JRE, lấy JLI_Launch và gọi nó với tham số
 * tương tự launcher java chuẩn. stdout và stderr được chuyển vào một file log
 * để app đọc lại kết quả.
 *
 * Hàm JLI_Launch chặn cho đến khi JVM kết thúc, nên Kotlin phải gọi từ luồng nền.
 */
#include <jni.h>
#include <dlfcn.h>
#include <fcntl.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>
#include <android/log.h>

#define TAG "malianjvm"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

typedef int (*jli_launch_t)(int argc, char **argv,
                            int jargc, const char **jargv,
                            int appclassc, const char **appclassv,
                            const char *fullversion, const char *dotversion,
                            const char *pname, const char *lname,
                            unsigned char javaargs, unsigned char cpwildcard,
                            unsigned char javaw, int ergo);

JNIEXPORT jint JNICALL
Java_dev_malian_launcher_jvm_JvmBridge_runJli(JNIEnv *env, jclass clazz,
                                              jstring jLibJvm, jstring jLibJli,
                                              jstring jLogPath, jobjectArray jArgs) {
    (void)clazz;
    const char *libJvm = (*env)->GetStringUTFChars(env, jLibJvm, NULL);
    const char *libJli = (*env)->GetStringUTFChars(env, jLibJli, NULL);
    const char *logPath = (*env)->GetStringUTFChars(env, jLogPath, NULL);

    /* Chuyển stdout và stderr vào file log. */
    int logFd = open(logPath, O_WRONLY | O_CREAT | O_TRUNC, 0644);
    if (logFd >= 0) {
        dup2(logFd, STDOUT_FILENO);
        dup2(logFd, STDERR_FILENO);
        close(logFd);
    }

    int argc = (*env)->GetArrayLength(env, jArgs);
    char **argv = calloc((size_t)argc + 1, sizeof(char *));
    for (int i = 0; argv && i < argc; i++) {
        jstring s = (jstring)(*env)->GetObjectArrayElement(env, jArgs, i);
        const char *utf = (*env)->GetStringUTFChars(env, s, NULL);
        argv[i] = strdup(utf);
        (*env)->ReleaseStringUTFChars(env, s, utf);
        (*env)->DeleteLocalRef(env, s);
    }

    int rc = -1;
    if (!argv) {
        fprintf(stderr, "malianjvm: hết bộ nhớ\n");
        goto done;
    }

    void *jvm = dlopen(libJvm, RTLD_NOW | RTLD_GLOBAL);
    if (!jvm) {
        fprintf(stderr, "malianjvm: không mở được libjvm: %s\n", dlerror());
        goto done;
    }

    void *jli = dlopen(libJli, RTLD_NOW);
    if (!jli) {
        fprintf(stderr, "malianjvm: không mở được libjli: %s\n", dlerror());
        goto done;
    }

    jli_launch_t launch = (jli_launch_t)dlsym(jli, "JLI_Launch");
    if (!launch) {
        fprintf(stderr, "malianjvm: không tìm thấy JLI_Launch: %s\n", dlerror());
        goto done;
    }

    rc = launch(argc, argv, 0, NULL, 0, NULL,
                "1.8.0-malian", "1.8.0", "java", "java",
                1 /* javaargs */, 0 /* cpwildcard */, 0 /* javaw */, 0 /* ergo */);
    fflush(stdout);
    fflush(stderr);

done:
    if (argv) {
        for (int i = 0; i < argc; i++) free(argv[i]);
        free(argv);
    }
    (*env)->ReleaseStringUTFChars(env, jLibJvm, libJvm);
    (*env)->ReleaseStringUTFChars(env, jLibJli, libJli);
    (*env)->ReleaseStringUTFChars(env, jLogPath, logPath);
    if (rc == -1) LOGE("JLI_Launch không chạy được");
    return (jint)rc;
}
