#pragma once
#include <jni.h>
#include <stdlib.h>

// One JNI call per search. Scan only within each UTF-16 key, preserving aliases
// and literal wildcard characters. KMP bounds the cost of repeated prefixes.
static jint JNICALL matchIngredients(JNIEnv *env, jclass owner, jcharArray text,
        jintArray ends, jint count, jstring query, jintArray hits) {
    if (!text || !ends || !query || !hits || count < 0 ||
        count > (*env)->GetArrayLength(env, ends) || count > (*env)->GetArrayLength(env, hits)) return -1;
    if (!count) return 0;
    jsize capacity = (*env)->GetArrayLength(env, text);
    jsize len = (*env)->GetStringLength(env, query);
    if (len > 32766) return 0;
    jint found = -1;
    const jchar *pattern = NULL;
    jchar *chars = NULL;
    jint *limits = NULL;
    jint *rows = malloc(sizeof(jint) * (size_t)count);
    jint *prefix = calloc((size_t)len + 1, sizeof(jint));
    if (!prefix || !rows) goto finish;
    pattern = (*env)->GetStringChars(env, query, NULL);
    if (!pattern) goto finish;
    limits = (*env)->GetIntArrayElements(env, ends, NULL);
    if (!limits) goto finish;
    chars = (*env)->GetCharArrayElements(env, text, NULL);
    if (!chars) goto finish;
    for (jint i = 1, j = 0; i < len; i++) {
        while (j && pattern[i] != pattern[j]) j = prefix[j-1];
        if (pattern[i] == pattern[j]) ++j;
        prefix[i] = j;
    }
    found = 0;
    for (jint row = 0, start = 0; row < count; row++) {
        jint end = limits[row];
        if (end < start || end > capacity) { found = -1; goto finish; }
        jint matched = 0;
        for (jint i = start; i < end && matched < len; i++) {
            while (matched && chars[i] != pattern[matched]) matched = prefix[matched-1];
            if (chars[i] == pattern[matched]) ++matched;
        }
        if (matched == len) rows[found++] = row;
        start = end;
    }
    if (found) (*env)->SetIntArrayRegion(env, hits, 0, found, rows);
finish:
    if (chars) (*env)->ReleaseCharArrayElements(env, text, chars, JNI_ABORT);
    if (limits) (*env)->ReleaseIntArrayElements(env, ends, limits, JNI_ABORT);
    if (pattern) (*env)->ReleaseStringChars(env, query, pattern);
    free(rows);
    free(prefix);
    return found;
}
