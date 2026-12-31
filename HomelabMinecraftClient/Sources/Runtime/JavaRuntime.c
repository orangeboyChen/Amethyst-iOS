#include <dlfcn.h>
#include <math.h>
#include <stdbool.h>
#include <stdio.h>
#include <stdlib.h>
#include <unistd.h>
#include <jni.h>
#include "JavaRuntime.h"
#include "BiomeCorner.h"
#include "BiomeColors.h"
#include "MeshBatch.h"
#include "GeometryBatch.h"
#include "RemoteMotion.h"
#include "CollisionScan.h"
#include "QuadSort.h"
#include "ModScanCompare.h"
#include "LightGrid.h"
#include "MapPixels.h"
#include "IngredientSearch.h"
#include "QuadLookup.h"

static jdouble JNICALL vectorRoot(JNIEnv *env, jclass cls, jdouble value) {
    (void)env;
    (void)cls;
    return sqrt(value);
}

static jint JNICALL nearestCorner(JNIEnv *env, jclass cls, jlong seed, jint x, jint y, jint z) {
    return nearestBiomeCorner(seed, x, y, z);
}

// The bridge has already been loaded with RTLD_GLOBAL by the game scene.
static void (*terrainStage)(int, int);
static void JNICALL setTerrainStage(JNIEnv *env, jclass cls, jint phase, jint buffer) {
    if (terrainStage) terrainStage(phase, buffer);
}

static bool (*uploadAtlas)(int, const void *, size_t, const int *, int);
static jboolean JNICALL updateAtlas(JNIEnv *env, jclass cls, jint texture, jobject pixels, jintArray regions, jint count) {
    if (!uploadAtlas || !pixels || !regions || count < 1 || count > 256 ||
        (*env)->GetArrayLength(env, regions) < count*4) return JNI_FALSE;
    jlong capacity = (*env)->GetDirectBufferCapacity(env, pixels);
    void *src = (*env)->GetDirectBufferAddress(env, pixels);
    if (!src || capacity <= 0 || capacity > 524288) return JNI_FALSE;
    jint rects[256*4];
    (*env)->GetIntArrayRegion(env, regions, 0, count*4, rects);
    return !(*env)->ExceptionCheck(env) && uploadAtlas(texture, src, (size_t)capacity, rects, count);
}

static bool (*terrainHidden)(const float *, float, float, float, float);
static jboolean JNICALL isHidden(JNIEnv *env, jclass cls, jfloatArray matrices, jfloat x, jfloat y, jfloat z, jfloat radius) {
    if (!terrainHidden || !matrices || (*env)->GetArrayLength(env, matrices) != 32) return JNI_FALSE;
    float m[32];
    (*env)->GetFloatArrayRegion(env, matrices, 0, 32, m);
    return !(*env)->ExceptionCheck(env) && terrainHidden(m, x,y,z,radius);
}

static bool (*metalFrame)(int, int, int, int, bool);
static jboolean JNICALL submitFrame(JNIEnv *env, jclass cls, jint color, jint fbo,
                                    jint w, jint h, jboolean present) {
    return metalFrame && metalFrame(color, fbo, w, h, present);
}

int runGame(int argc, char **argv, int count, char **flags, const char *target, int n, char **game) {
    if (argc != 4) return 2;
    setenv("JAVA_HOME", argv[1], 1);
    char *classpath, *home;
    asprintf(&classpath, "-Djava.class.path=%s", argv[2]);
    asprintf(&home, "-Djava.home=%s", argv[1]);
    // Use the same static interpreter on simulator and device. HotSpot with
    // -Xint still emits executable JNI stubs, so never fall back to libjvm.
    extern void loadfunctions(void);
    loadfunctions();
    char heap[32];
    long pages = sysconf(_SC_PHYS_PAGES);
    long pageSize = sysconf(_SC_PAGESIZE);
    long mb = pages > 0 && pageSize > 0 ? (long long)pages * pageSize / (4LL << 20) : 1536;
    if (mb > 2048) mb = 2048;
    snprintf(heap, sizeof(heap), "-Xmx%ldm", mb);
    JavaVMOption opts[128] = {{home}, {"-Xint"}, {heap}, {"-Xms128m"},
        {"-XX:-UseCompressedClassPointers"}};
    const int baseCount = 5;
    fprintf(stderr, "Starting OpenJDK Mobile Zero (%s)\n", heap);
    if (count < 0 || count > 128 - baseCount) return 2;
    for (int i=0; i<count; i++) opts[baseCount+i].optionString = flags[i];
    JavaVMInitArgs args = {JNI_VERSION_1_8, baseCount+count, opts, JNI_FALSE};
    JNIEnv *env;
    JavaVM *vm;
    int status = JNI_CreateJavaVM(&vm, (void **)&env, &args);
    if (status) return 1;
    fprintf(stderr,"Java VM initialized\n");
    jclass quads = (*env)->FindClass(env, "QuadLookup");
    JNINativeMethod slot = {"slot", "([I[I[F[I)I", (void *)quadSlot};
    if (!quads || (*env)->RegisterNatives(env, quads, &slot, 1) != JNI_OK) goto fail;
    jclass search = (*env)->FindClass(env, "IngredientSearch");
    JNINativeMethod match = {"match", "([C[IILjava/lang/String;[I)I", (void *)matchIngredients};
    if (!search || (*env)->RegisterNatives(env, search, &match, 1) != JNI_OK) goto fail;
    jclass vectors = (*env)->FindClass(env, "VectorMath");
    JNINativeMethod root = {"sqrt", "(D)D", (void *)vectorRoot};
    if (!vectors || (*env)->RegisterNatives(env, vectors, &root, 1) != JNI_OK) goto fail;
    jclass grid = (*env)->FindClass(env, "LightGrid");
    JNINativeMethod fill = {"fill", "([FLjava/nio/ByteBuffer;)Z", (void *)fillLightGrid};
    if (!grid || (*env)->RegisterNatives(env, grid, &fill, 1) != JNI_OK) goto fail;
    jclass compare = (*env)->FindClass(env, "ModScanCompare");
    JNINativeMethod equal = {"equal", "(Ljava/nio/ByteBuffer;Ljava/nio/ByteBuffer;)Z", (void *)modScanEqual};
    if (!compare || (*env)->RegisterNatives(env, compare, &equal, 1) != JNI_OK) goto fail;
    JNINativeMethod map = {"map", "([B[ILjava/nio/ByteBuffer;)Z", (void *)mapPixels};
    if ((*env)->RegisterNatives(env, grid, &map, 1) != JNI_OK) goto fail;
    jclass collisions = (*env)->FindClass(env, "CollisionScan");
    JNINativeMethod scan = {"first", "([JI[BIIIIIII)I", (void *)collisionFirst};
    if (!collisions || (*env)->RegisterNatives(env, collisions, &scan, 1) != JNI_OK) goto fail;
    JNINativeMethod contact = {"contact", "([JI[JIIIIIIDDD)I", (void *)collisionContact};
    if ((*env)->RegisterNatives(env, collisions, &contact, 1) != JNI_OK) goto fail;
    JNINativeMethod floorScan = {"floor", "([JI[BIIIII)Z", (void *)collisionFloor};
    if ((*env)->RegisterNatives(env, collisions, &floorScan, 1) != JNI_OK) goto fail;
    JNINativeMethod dry = {"dry", "([JI[BIIIIII)Z", (void *)collisionDry};
    if ((*env)->RegisterNatives(env, collisions, &dry, 1) != JNI_OK) goto fail;
    JNINativeMethod section = {"section", "([BI[BI[I)Z", (void *)sectionLights};
    if ((*env)->RegisterNatives(env, grid, &section, 1) != JNI_OK) goto fail;
    jclass sorting = (*env)->FindClass(env, "QuadSort");
    JNINativeMethod sort = {"sort", "(Ljava/nio/ByteBuffer;IIIZLjava/nio/ByteBuffer;)Z", (void *)quadSort};
    if (!sorting || (*env)->RegisterNatives(env, sorting, &sort, 1) != JNI_OK) goto fail;
    jclass motion = (*env)->FindClass(env, "RemoteMotion");
    JNINativeMethod step = {"step", "([DII)Z", (void *)remoteMotion};
    if (!motion || (*env)->RegisterNatives(env, motion, &step, 1) != JNI_OK) goto fail;
    jclass mesh = (*env)->FindClass(env, "MeshBatch");
    JNINativeMethod transform = {"transform", "([I[FIIILjava/nio/ByteBuffer;)Z", (void *)meshBatch};
    if (!mesh || (*env)->RegisterNatives(env, mesh, &transform, 1) != JNI_OK) goto fail;
    computeGeometry = dlsym(RTLD_DEFAULT, "homelabComputeGeometry");
    allocateGeometry = dlsym(RTLD_DEFAULT, "homelabGeometryAllocate");
    releaseGeometry = dlsym(RTLD_DEFAULT, "homelabGeometryRelease");
    JNINativeMethod storage[] = {
        {"retainTemplate", "([I)I", (void *)geometryRetainTemplate},
        {"allocate", "(I)J", (void *)geometryAllocate},
        {"release", "(J)Z", (void *)geometryRelease}
    };
    if ((*env)->RegisterNatives(env, mesh, storage, 3) != JNI_OK) goto fail;
    JNINativeMethod geometry = {"geometry", "([II[FI[IILjava/nio/ByteBuffer;)Z", (void *)geometryBatch};
    if ((*env)->RegisterNatives(env, mesh, &geometry, 1) != JNI_OK) goto fail;
    jclass biome = (*env)->FindClass(env, "BiomeCorner");
    JNINativeMethod corner = {"nearest", "(JIII)I", (void *)nearestCorner};
    if (!biome || (*env)->RegisterNatives(env, biome, &corner, 1) != JNI_OK) goto fail;
    JNINativeMethod blend = {"sample", "(DDD[B[DI[D)Z", (void *)biomeColors};
    if ((*env)->RegisterNatives(env, biome, &blend, 1) != JNI_OK) goto fail;
    jclass frame = (*env)->FindClass(env, "MetalFrame");
    metalFrame = dlsym(RTLD_DEFAULT, "homelabMetalFrame");
    terrainStage = dlsym(RTLD_DEFAULT, "homelabMetalTerrainStage");
    terrainHidden = dlsym(RTLD_DEFAULT, "homelabTerrainHiddenBounds");
    JNINativeMethod hidden = {"hidden", "([FFFFF)Z", (void *)isHidden};
    if (!frame || (*env)->RegisterNatives(env, frame, &hidden, 1) != JNI_OK) goto fail;
    uploadAtlas = dlsym(RTLD_DEFAULT, "homelabMetalAtlas");
    JNINativeMethod atlas = {"atlas", "(ILjava/nio/ByteBuffer;[II)Z", (void *)updateAtlas};
    if ((*env)->RegisterNatives(env, frame, &atlas, 1) != JNI_OK) goto fail;
    JNINativeMethod stage = {"terrain", "(II)V", (void *)setTerrainStage};
    if (!frame || (*env)->RegisterNatives(env, frame, &stage, 1) != JNI_OK) goto fail;
    JNINativeMethod method = {"frame", "(IIIIZ)Z", (void *)submitFrame};
    if (!frame || (*env)->RegisterNatives(env, frame, &method, 1) != JNI_OK) goto fail;
    extern jstring JNICALL homelabReadText(JNIEnv *, jclass, jstring, jboolean);
    jclass prompt = (*env)->FindClass(env, "KeyboardPrompt");
    JNINativeMethod textMethod = {"read", "(Ljava/lang/String;Z)Ljava/lang/String;", (void *)homelabReadText};
    if (!prompt || (*env)->RegisterNatives(env, prompt, &textMethod, 1) != JNI_OK) goto fail;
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
