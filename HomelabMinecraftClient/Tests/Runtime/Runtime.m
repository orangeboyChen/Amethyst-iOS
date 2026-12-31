#import <Foundation/Foundation.h>
#include <jni.h>
#include <stdio.h>
#include <unistd.h>
#include <stdlib.h>
extern void loadfunctions(void);

int checkZero(void) {
    NSString *app = NSBundle.mainBundle.bundlePath;
    NSString *home = [app stringByAppendingPathComponent:@"zero"];
    NSString *work = [NSHomeDirectory() stringByAppendingPathComponent:@"Documents"];
    chdir(work.fileSystemRepresentation);
    freopen("zero.log", "w", stdout);
    dup2(fileno(stdout), STDERR_FILENO);
    setbuf(stdout, NULL);
    fprintf(stdout, "Opening OpenJDK Mobile Zero\n");
    setenv("JAVA_HOME", home.UTF8String, 1);
    NSString *cp = [NSString stringWithFormat:@"-Djava.class.path=%@/runtimecheck.jar:%@/libraries/cpw/mods/bootstraplauncher/2.0.2/bootstraplauncher-2.0.2.jar", app, app];
    NSString *mods = [NSString stringWithFormat:@"-Dhomelab.mods=%@/mods", app];
    NSString *javaHome = [@"-Djava.home=" stringByAppendingString:home];
    JavaVMOption options[] = {
        {(char *)cp.UTF8String}, {(char *)mods.UTF8String}, {(char *)javaHome.UTF8String}, {"-Xms32m"}, {"-Xmx512m"},
        {"-XX:-UseCompressedClassPointers"}, {"-Xint"}, {"-Djava.awt.headless=true"}
    };
    loadfunctions();
    JavaVMInitArgs args = {JNI_VERSION_1_8, sizeof(options) / sizeof(options[0]), options, JNI_FALSE};
    JNIEnv *env;
    JavaVM *vm;
    int status = JNI_CreateJavaVM(&vm, (void **)&env, &args);
    fprintf(stdout, "JNI_CreateJavaVM %d\n", status);
    if (status != JNI_OK) return 1;
    jclass target = (*env)->FindClass(env,"RuntimeCheck");
    if (!target) goto fail;
    jmethodID main = (*env)->GetStaticMethodID(env,target,"main","([Ljava/lang/String;)V");
    if (!main) goto fail;
    jobjectArray input = (*env)->NewObjectArray(env,0,(*env)->FindClass(env,"java/lang/String"),NULL);
    (*env)->CallStaticVoidMethod(env,target,main,input);
    if (!(*env)->ExceptionCheck(env)) return 0;
fail:
    (*env)->ExceptionDescribe(env);
    return 2;
}
