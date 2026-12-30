// Exercise Veil's first-person depth allocation through the packaged desktop GL adapter.
#include <EGL/egl.h>
#define GL_GLEXT_PROTOTYPES
#include <GL/gl.h>
#include <GL/glext.h>
#include <dlfcn.h>
#include <stdio.h>
#include <stdlib.h>

static void require(int ok, const char *stage) {
    if (!ok) {
        fprintf(stderr, "Failed at %s\n", stage);
        exit(1);
    }
}

int main(int argc, char **argv) {
    if (argc != 2) return 2;
    void *adapter = dlopen(argv[1], RTLD_NOW | RTLD_LOCAL);
    if (!adapter) {
        fprintf(stderr, "%s\n", dlerror());
        return 1;
    }
    __typeof__(&glTexImage2D) image = dlsym(adapter, "glTexImage2D");
    require(image != NULL, "GL adapter");

    EGLDisplay display = eglGetDisplay(EGL_DEFAULT_DISPLAY);
    require(eglInitialize(display, NULL, NULL), "ANGLE display");
    const EGLint attrs[] = { EGL_SURFACE_TYPE, EGL_WINDOW_BIT, EGL_RENDERABLE_TYPE, EGL_OPENGL_BIT, EGL_NONE };
    EGLConfig config;
    EGLint count;
    require(eglChooseConfig(display, attrs, &config, 1, &count) && count, "window configuration");
    require(eglBindAPI(EGL_OPENGL_API), "OpenGL binding");
    const EGLint contextAttrs[] = { EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE };
    EGLContext context = eglCreateContext(display, config, EGL_NO_CONTEXT, contextAttrs);
    require(context && eglMakeCurrent(display, EGL_NO_SURFACE, EGL_NO_SURFACE, context), "surfaceless context");

    GLuint textures[2], fbo;
    glGenFramebuffers(1, &fbo);
    glBindFramebuffer(GL_FRAMEBUFFER, fbo);
    glGenTextures(2, textures);
    glBindTexture(GL_TEXTURE_2D, textures[0]);
    image(GL_TEXTURE_2D, 0, GL_RGBA8, 96, 48, 0, GL_RGBA, GL_UNSIGNED_BYTE, NULL);
    glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, textures[0], 0);
    require(glGetError() == GL_NO_ERROR, "color attachment");
    glBindTexture(GL_TEXTURE_2D, textures[1]);
    image(GL_TEXTURE_2D, 0, GL_DEPTH_COMPONENT, 96, 48, 0, GL_DEPTH_COMPONENT, GL_UNSIGNED_BYTE, NULL);
    GLenum error = glGetError();
    glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, textures[1], 0);
    GLenum status = glCheckFramebufferStatus(GL_FRAMEBUFFER);
    printf("Depth allocation error=0x%x framebuffer=0x%x\n", error, status);
    if (error != GL_NO_ERROR || status != GL_FRAMEBUFFER_COMPLETE) return 1;

    // Sodium draws chunk sections with different vertex bases from a shared index buffer.
    PFNGLMULTIDRAWELEMENTSBASEVERTEXPROC draw = dlsym(adapter, "glMultiDrawElementsBaseVertex");
    require(draw != NULL, "multi-draw entry point");
    const char *vs = "#version 330 core\nlayout(location=0) in vec2 p; void main(){gl_Position=vec4(p,0,1);}";
    const char *fs = "#version 330 core\nout vec4 c; void main(){c=vec4(1,0,0,1);}";
    GLuint vert = glCreateShader(GL_VERTEX_SHADER), frag = glCreateShader(GL_FRAGMENT_SHADER);
    glShaderSource(vert, 1, &vs, NULL);
    glShaderSource(frag, 1, &fs, NULL);
    glCompileShader(vert);
    glCompileShader(frag);
    GLuint program = glCreateProgram();
    glAttachShader(program, vert);
    glAttachShader(program, frag);
    glLinkProgram(program);
    GLint linked;
    glGetProgramiv(program, GL_LINK_STATUS, &linked);
    require(linked, "test shader");
    glUseProgram(program);
    GLuint vao, buffers[2];
    glGenVertexArrays(1, &vao);
    glBindVertexArray(vao);
    glGenBuffers(2, buffers);
    const GLfloat xy[] = {-1,-1, 0,-1, -0.5,1, 0,-1, 1,-1, 0.5,1};
    const GLuint indices[] = {0,1,2};
    glBindBuffer(GL_ARRAY_BUFFER, buffers[0]);
    glBufferData(GL_ARRAY_BUFFER, sizeof(xy), xy, GL_STATIC_DRAW);
    glVertexAttribPointer(0, 2, GL_FLOAT, GL_FALSE, 0, NULL);
    glEnableVertexAttribArray(0);
    glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, buffers[1]);
    glBufferData(GL_ELEMENT_ARRAY_BUFFER, sizeof(indices), indices, GL_STATIC_DRAW);
    glViewport(0, 0, 96, 48);
    glClearColor(0, 0, 1, 1);
    glClear(GL_COLOR_BUFFER_BIT);
    const GLsizei counts[] = {3,3};
    const GLint bases[] = {0,3};
    const void *offsets[] = {NULL,NULL};
    require(glGetError() == GL_NO_ERROR, "batch setup");
    draw(GL_TRIANGLES, counts, GL_UNSIGNED_INT, offsets, 2, bases);
    require(glGetError() == GL_NO_ERROR, "multi-draw");
    GLubyte pixels[3][4] = {0};
    for (int i = 0; i < 3; ++i)
        glReadPixels(24 + i * 24, 16, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixels[i]);
    printf("Red samples: %d %d %d\n", pixels[0][0], pixels[1][0], pixels[2][0]);
    return glGetError() != GL_NO_ERROR || pixels[0][0] != 255 || pixels[1][2] != 255 || pixels[2][0] != 255;
}
