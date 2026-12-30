#include "ShaderTypes.h"
#include <assert.h>
#include <stdio.h>
static void check(const char *source, const char *expected) {
    char *buffer = strdup(source);
    int size = (int)strlen(source)+1;
    for (int i=0;i<2;++i) {
        buffer = explicitShaderTypes(buffer, &size);
        assert(!strcmp(buffer,expected));
        assert(size >= (int)strlen(buffer)+1);
    }
    free(buffer);
}

int main(void) {
    check("vertexPos.z=clamp(vertexPos.z,min(cos(Angle),0),1);",
          "vertexPos.z = clamp(vertexPos.z, min(cos(Angle), 0.0), 1.0);");
    check("vec2 size = textureSize(DiffuseSampler0, 0);\nvec2 size=textureSize(DiffuseSampler0,0);",
          "vec2 size = vec2(textureSize(DiffuseSampler0, 0));\nvec2 size = vec2(textureSize(DiffuseSampler0, 0));");
    check("vec2  size = textureSize ( DiffuseSampler0,  0 ) ; float x;",
          "vec2 size = vec2(textureSize(DiffuseSampler0, 0)); float x;");
    const char *keep[] = {"ivec2 size=textureSize(DiffuseSampler0,0);", "vec2size=textureSize(DiffuseSampler0,0);",
        "vec2 size = textureSize(other,0);", "vec2 size = textureSize(DiffuseSampler0,1);",
        "my_vertexPos.z=clamp(vertexPos.z,min(cos(Angle),0),1);", "vec2 size = textureSize(DiffuseSampler0"};
    for (unsigned i=0; i<sizeof keep/sizeof keep[0]; ++i) check(keep[i],keep[i]);
    puts("PASS GLSL float overloads, texture dimensions, adjacent identifiers, truncation and idempotence");
}
