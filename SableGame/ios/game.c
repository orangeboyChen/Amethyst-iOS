#include <dlfcn.h>
#include <stdio.h>
#include <stdlib.h>
#include <jni.h>

int runGame(int argc, char **argv, int count, char **flags, const char *target, int n, char **game) {
    if (argc != 4) return 2;
    setenv("JAVA_HOME", argv[1], 1);
    setenv("ALSOFT_DRIVERS", "null", 1);
    char *path, *classpath, *home;
    asprintf(&path, "%s/lib/server/libjvm.dylib", argv[1]);
    asprintf(&classpath, "-Djava.class.path=%s", argv[2]);
    asprintf(&home, "-Djava.home=%s", argv[1]);
    void *lib = dlopen(path, RTLD_GLOBAL | RTLD_NOW);
    if (!lib) { fprintf(stderr, "%s\n", dlerror()); return 1; }
    jint (*create)(JavaVM **, void **, void *) = dlsym(lib, "JNI_CreateJavaVM");
    if (!create) { fprintf(stderr, "%s\n", dlerror()); return 1; }
    JavaVMOption opts[128] = {{home}, {"-Xint"}, {"-Xmx4096m"},
        {"-XX:+UnlockExperimentalVMOptions"}, {"-XX:+DisablePrimordialThreadGuardPages"},
        {"-XX:+MirrorMappedCodeCache"}};
    if (count > 122) return 2;
    for (int i=0; i<count; i++) opts[6+i].optionString=flags[i];
    JavaVMInitArgs args = {JNI_VERSION_1_8, 6+count, opts, JNI_FALSE};
    JNIEnv *env;
    JavaVM *vm;
    int status = create(&vm, (void **)&env, &args);
    if (status) return 1;
    jclass voice = (*env)->FindClass(env, "VoiceLoader");
    if (voice) {
        jmethodID check = (*env)->GetStaticMethodID(env, voice, "check", "(Ljava/lang/String;)V");
        if (check) (*env)->CallStaticVoidMethod(env, voice, check, (*env)->NewStringUTF(env, getenv("BUNDLE_PATH")));
    }
    if ((*env)->ExceptionCheck(env)) {
        (*env)->ExceptionDescribe(env);
        (*env)->ExceptionClear(env);
    }
    jclass probe = (*env)->FindClass(env, target);
    if (!probe) goto fail;
    jmethodID main = (*env)->GetStaticMethodID(env, probe, "main", "([Ljava/lang/String;)V");
    if (!main) goto fail;
    jobjectArray input = (*env)->NewObjectArray(env, n, (*env)->FindClass(env, "java/lang/String"), NULL);
    for (int i=0; i<n; i++)
        (*env)->SetObjectArrayElement(env,input,i,(*env)->NewStringUTF(env,game[i]));
    fprintf(stderr, "Launching %s\n",target);
    (*env)->CallStaticVoidMethod(env, probe, main, input);
    if (!(*env)->ExceptionCheck(env)) return 0;
fail:
    (*env)->ExceptionDescribe(env);
    return 1;
}
