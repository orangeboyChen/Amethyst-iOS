// Exercise the same event preparation and completion code as the game, with
// an offscreen GL context instead of a UIKit window.
#import "../../Sources/Rendering/MetalPresent.m"
#include <unistd.h>

@implementation SurfaceViewController
+ (UIView *)surface { return nil; }
@end

static void check(BOOL ok, const char *step) {
    if (!ok) {
        fprintf(stderr, "FAIL %s (EGL 0x%x)\n", step, eglGetError());
        exit(1);
    }
}

@implementation TerrainPass (TimelineTest)
- (void)exercise:(id<MTLDevice>)gpu reuse:(BOOL)reuse {
    display = eglGetCurrentDisplay();
    if (reuse) {
        createSync = (void *)eglGetProcAddress("eglCreateSync");
        check(createSync != NULL, "EGL 1.5 sync");
        glReady = [gpu newSharedEvent];
        metalReady = [gpu newSharedEvent];
        sequence = UINT32_MAX - 2;
    }
    id<MTLCommandQueue> queue = [gpu newCommandQueue];
    GLuint image, fb;
    glGenTextures(1, &image);
    glBindTexture(GL_TEXTURE_2D, image);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
    id<MTLTexture> shared = shareTexture(gpu, image, MTLPixelFormatRGBA8Unorm, 4, 4);
    check(shared != nil, "share color");
    glGenFramebuffers(1, &fb);
    glBindFramebuffer(GL_FRAMEBUFFER, fb);
    glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, image, 0);
    check(glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE, "shared framebuffer");
    for (int i = 0; i < 12; ++i) {
        glClearColor(0, 1, 0, 1);
        glClear(GL_COLOR_BUFFER_BIT);
        id<MTLSharedEvent> start = [self prepareEvents];
        check(start && finished && done, "create events");
        if (reuse) check(start == glReady && finished == metalReady && signalValue == sequence, "reuse");
        glFlush();
        commands = [queue commandBuffer];
        [commands encodeWaitForEvent:start value:signalValue];
        MTLRenderPassDescriptor *pass = [MTLRenderPassDescriptor renderPassDescriptor];
        pass.colorAttachments[0].texture = shared;
        pass.colorAttachments[0].loadAction = MTLLoadActionClear;
        pass.colorAttachments[0].storeAction = MTLStoreActionStore;
        pass.colorAttachments[0].clearColor = MTLClearColorMake(i%2, 0, 1-i%2, 1);
        encoder = [commands renderCommandEncoderWithDescriptor:pass];
        check(encoder != nil, "encode clear");
        [self finish];
        GLubyte rgba[4] = {0};
        glReadPixels(1, 1, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, rgba);
        check(glGetError() == GL_NO_ERROR && !rgba[1] && rgba[0] == (i%2)*255 &&
              rgba[2] == (1-i%2)*255, "ANGLE sees the latest Metal clear");
        if (reuse) check(glReady.signaledValue >= sequence && metalReady.signaledValue >= sequence,
                         "64-bit signal");
    }
    const int rects[] = {0,0,2,2, 3,3,1,1, 1,1,1,1};
    uint32_t pixels[] = {1, 2, 3, 4, 5, 6};
    check(![self uploadAtlas:shared queue:queue bytes:pixels size:sizeof(pixels)-1 rects:rects count:3], "truncation");
    int outside[] = {3,2,2,1};
    check(![self uploadAtlas:shared queue:queue bytes:pixels size:sizeof(pixels) rects:outside count:1], "bounds");
    for (int i=0; i<16; i++) {
        glClearColor(0,0,0,0);
        glClear(GL_COLOR_BUFFER_BIT);
        pixels[5] = 0xff010203u + i;
        check([self uploadAtlas:shared queue:queue bytes:pixels size:sizeof(pixels) rects:rects count:3], "blit");
        pixels[5] = 0;
        uint32_t result[16] = {};
        glReadPixels(0,0,4,4,GL_RGBA,GL_UNSIGNED_BYTE,result);
        check(glGetError()==GL_NO_ERROR && result[0]==1 && result[1]==2 && result[4]==3 &&
              result[5]==0xff010203u+i && result[15]==5 && result[6]==0, "atlas bytes/order");
    }
    puts("PASS animated Metal atlas bounds, overlapping sprites and reuse");
    glDeleteFramebuffers(1, &fb);
    glDeleteTextures(1, &image);
}
@end

int main(void) {
    @autoreleasepool {
        alarm(20);
        EGLDisplay d = eglGetDisplay(EGL_DEFAULT_DISPLAY);
        check(eglInitialize(d, NULL, NULL), "display");
        const EGLint attrs[] = {EGL_SURFACE_TYPE, EGL_WINDOW_BIT, EGL_RENDERABLE_TYPE, EGL_OPENGL_BIT, EGL_NONE};
        EGLConfig config;
        EGLint count;
        check(eglChooseConfig(d, attrs, &config, 1, &count) && count, "config");
        check(eglBindAPI(EGL_OPENGL_API), "API");
        const EGLint version[] = {EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE};
        EGLContext ctx = eglCreateContext(d, config, EGL_NO_CONTEXT, version);
        check(ctx && eglMakeCurrent(d, EGL_NO_SURFACE, EGL_NO_SURFACE, ctx), "context");
        newFence = (void *)eglGetProcAddress("eglCreateSyncKHR");
        destroyFence = (void *)eglGetProcAddress("eglDestroySyncKHR");
        waitFence = (void *)eglGetProcAddress("eglWaitSyncKHR");
        copyEvent = (void *)eglGetProcAddress("eglCopyMetalSharedEventANGLE");
        makeImage = (void *)eglGetProcAddress("eglCreateImageKHR");
        freeImage = (void *)eglGetProcAddress("eglDestroyImageKHR");
        importTexture = (void *)eglGetProcAddress("glEGLImageTargetTexture2DOES");
        check(newFence && destroyFence && waitFence && copyEvent && makeImage && freeImage && importTexture,
              "ANGLE event and image functions");
        id<MTLDevice> gpu = MTLCreateSystemDefaultDevice();
        [[TerrainPass new] exercise:gpu reuse:YES];
        [[TerrainPass new] exercise:gpu reuse:NO];
        puts("PASS Metal timeline crossing 32 bits and single-use event fallback");
    }
}
