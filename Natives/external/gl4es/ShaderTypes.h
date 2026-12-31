#pragma once
#include <ctype.h>
#include <limits.h>
#include <stdlib.h>
#include <string.h>

// The desktop GLSL compiler implicitly promotes these arguments. ANGLE
// otherwise emits ambiguous Metal overloads or an int2 -> float2 assignment.
// Match whole statements, tolerating formatting from Veil's preprocessor.
static inline char *explicitShaderTypes(char *source, int *size) {
    static const struct { const char *key, *pattern, *typed; } cases[] = {
        {"vertexPos", "vertexPos . z = clamp ( vertexPos . z , min ( cos ( Angle ) , 0 ) , 1 ) ;",
         "vertexPos.z = clamp(vertexPos.z, min(cos(Angle), 0.0), 1.0);"},
        {"vec2", "vec2 size = textureSize ( DiffuseSampler0 , 0 ) ;",
         "vec2 size = vec2(textureSize(DiffuseSampler0, 0));"}
    };
    for (unsigned i = 0; i < sizeof cases / sizeof cases[0]; ++i) {
        const char *key = cases[i].key;
        if (i == 1 && !strstr(source, "DiffuseSampler0")) continue;
        char *p = source;
        while ((p = strstr(p, key))) {
            char *start = p;
            p += strlen(key);
            if ((start != source && (isalnum((unsigned char)start[-1]) || start[-1] == '_' || start[-1] == '.'))
                || isalnum((unsigned char)*p) || *p == '_') continue;
            const char *pattern = cases[i].pattern, *cursor = start;
            while (*pattern) {
                if (*pattern == ' ') {
                    while (isspace((unsigned char)*cursor)) ++cursor;
                } else if (*cursor == *pattern) {
                    ++cursor;
                } else break;
                ++pattern;
            }
            if (*pattern) continue;
            size_t span = (size_t)(cursor-start);
            size_t offset = (size_t)(start-source), length = strlen(source);
            size_t replacement = strlen(cases[i].typed);
            size_t required = length - (size_t)span + replacement + 1;
            if (required > INT_MAX) return source;
            if (required > (size_t)*size) {
                char *grown = realloc(source, required);
                if (!grown) return source;
                source = grown;
                *size = (int)required;
            }
            start = source+offset;
            memmove(start+replacement, start+span, length-offset-span+1);
            memcpy(start, cases[i].typed, replacement);
            p = start+replacement;
        }
    }
    return source;
}
