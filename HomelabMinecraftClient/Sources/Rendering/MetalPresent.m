#import <UIKit/UIKit.h>
#import <Foundation/Foundation.h>
#import <Metal/Metal.h>
#import <QuartzCore/CAMetalLayer.h>
#import <EGL/egl.h>
#import <EGL/eglext.h>
#define GL_GLEXT_PROTOTYPES
#include <GL/gl.h>
#include <GL/glext.h>
#include <stdio.h>

enum {
    HomelabMetalTexture = 0x34A7,    // EGL_ANGLE_metal_texture_client_buffer
    HomelabMetalFence = 0x34D8,      // EGL_ANGLE_metal_shared_event_sync
    HomelabMetalSignaled = 0x34DC
};

@interface SurfaceViewController : NSObject
+ (UIView *)surface;
@end

@interface HomelabPresenter : NSObject
@property(nonatomic, strong) id<MTLCommandQueue> queue;
@property(nonatomic, strong) id<MTLRenderPipelineState> pipeline;
@property(nonatomic, strong) id<MTLTexture> scene;
@property(nonatomic) GLuint texture;
@property(nonatomic) GLuint framebuffer;
@property(nonatomic) EGLContext context;
@end

static PFNEGLCREATESYNCKHRPROC newFence;
static PFNEGLDESTROYSYNCKHRPROC destroyFence;
static PFNEGLWAITSYNCKHRPROC waitFence;
static void *(*copyEvent)(EGLDisplay,EGLSyncKHR);
static PFNEGLCREATEIMAGEKHRPROC makeImage;
static PFNEGLDESTROYIMAGEKHRPROC freeImage;
static void (*importTexture)(GLenum,void *);
static _Thread_local BOOL submitted;

static BOOL wantsTerrain;
static void attachTerrain(int w, int h, BOOL enabled);

@implementation HomelabPresenter
- (instancetype)initWithLayer:(CAMetalLayer *)layer display:(EGLDisplay)d {
    if (!(self = [super init])) return nil;
    const char *extensions = eglQueryString(d,EGL_EXTENSIONS);
    if (!extensions || !strstr(extensions,"EGL_ANGLE_metal_texture_client_buffer") ||
        !strstr(extensions,"EGL_ANGLE_metal_shared_event_sync")) return nil;
    newFence = (void *)eglGetProcAddress("eglCreateSyncKHR");
    destroyFence = (void *)eglGetProcAddress("eglDestroySyncKHR");
    waitFence = (void *)eglGetProcAddress("eglWaitSyncKHR");
    copyEvent = (void *)eglGetProcAddress("eglCopyMetalSharedEventANGLE");
    makeImage = (void *)eglGetProcAddress("eglCreateImageKHR");
    freeImage = (void *)eglGetProcAddress("eglDestroyImageKHR");
    importTexture = (void *)eglGetProcAddress("glEGLImageTargetTexture2DOES");
    if (!(newFence && destroyFence && waitFence && copyEvent && makeImage && freeImage && importTexture)) return nil;
    id<MTLDevice> gpu = layer.device;
    if (!gpu) return nil;
    NSError *error = nil;
    NSURL *url = [NSBundle.mainBundle URLForResource:@"Present" withExtension:@"metallib"];
    if (!url) return nil;
    id<MTLLibrary> lib = [gpu newLibraryWithURL:url error:&error];
    if (!lib) { NSLog(@"[Metal] library: %@",error); return nil; }
    MTLRenderPipelineDescriptor *pd = [MTLRenderPipelineDescriptor new];
    pd.vertexFunction = [lib newFunctionWithName:@"homelabVertex"];
    pd.fragmentFunction = [lib newFunctionWithName:@"homelabPixel"];
    pd.colorAttachments[0].pixelFormat = layer.pixelFormat;
    _pipeline = [gpu newRenderPipelineStateWithDescriptor:pd error:&error];
    if (!_pipeline) { NSLog(@"[Metal] pipeline: %@",error); return nil; }
    _queue = [gpu newCommandQueue];
    return _queue ? self : nil;
}

- (BOOL)attach:(GLuint)color fbo:(GLuint)fb width:(int)width height:(int)height {
    _scene = nil;
    if (!color || !fb || width<1 || height<1) return NO;
    MTLTextureDescriptor *td = [MTLTextureDescriptor texture2DDescriptorWithPixelFormat:MTLPixelFormatRGBA8Unorm
        width:width height:height mipmapped:NO];
    td.storageMode = MTLStorageModePrivate;
    td.usage = MTLTextureUsageShaderRead | MTLTextureUsageRenderTarget;
    id<MTLTexture> buffer = [_queue.device newTextureWithDescriptor:td];
    if (!buffer) return NO;
    EGLDisplay d = eglGetCurrentDisplay();
    EGLint attrs[] = {EGL_IMAGE_PRESERVED_KHR,EGL_TRUE,EGL_NONE};
    EGLImageKHR image = makeImage(d,EGL_NO_CONTEXT,HomelabMetalTexture,(__bridge void *)buffer,attrs);
    if (!image) return NO;
    GLint oldTexture=0,oldFrame=0;
    glGetIntegerv(GL_TEXTURE_BINDING_2D,&oldTexture);
    glGetIntegerv(GL_DRAW_FRAMEBUFFER_BINDING,&oldFrame);
    glBindTexture(GL_TEXTURE_2D,color);
    importTexture(GL_TEXTURE_2D,image);
    freeImage(d,image);
    glBindFramebuffer(GL_DRAW_FRAMEBUFFER,fb);
    glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,color,0);
    BOOL ok = glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER)==GL_FRAMEBUFFER_COMPLETE;
    glBindTexture(GL_TEXTURE_2D,oldTexture);
    if (!ok) {
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER,oldFrame);
        return NO;
    }
    _context = eglGetCurrentContext();
    _scene=buffer; _texture=color; _framebuffer=fb;
    attachTerrain(width, height, wantsTerrain);
    glBindFramebuffer(GL_DRAW_FRAMEBUFFER,oldFrame);
    fprintf(stderr,"[Metal] attached %dx%d\n",width,height);
    return YES;
}

- (BOOL)present:(CAMetalLayer *)layer {
    EGLDisplay d=eglGetCurrentDisplay();
    if (!_scene || !_pipeline || eglGetCurrentContext()!=_context ||
        _pipeline.device!=layer.device) return NO;
    id<CAMetalDrawable> drawable=[layer nextDrawable];
    if (!drawable) return NO;
    // ANGLE signals ready after rendering; Metal signals done after the last
    // read. Queue both waits on the GPU, without reading pixels back to Java.
    EGLint cond[]={EGL_SYNC_CONDITION_KHR,HomelabMetalSignaled,EGL_NONE};
    EGLSyncKHR ready=newFence(d,HomelabMetalFence,NULL);
    EGLSyncKHR done=newFence(d,HomelabMetalFence,cond);
    id<MTLSharedEvent> first=ready?(__bridge_transfer id<MTLSharedEvent>)copyEvent(d,ready):nil;
    id<MTLSharedEvent> last=done?(__bridge_transfer id<MTLSharedEvent>)copyEvent(d,done):nil;
    if (ready) destroyFence(d,ready);
    if (!first || !last) {
        if (done) destroyFence(d,done);
        return NO;
    }
    glFlush();
    id<MTLCommandBuffer> commands=[_queue commandBuffer];
    [commands encodeWaitForEvent:first value:1];
    MTLRenderPassDescriptor *pass=[MTLRenderPassDescriptor renderPassDescriptor];
    pass.colorAttachments[0].texture=drawable.texture;
    pass.colorAttachments[0].loadAction=MTLLoadActionDontCare;
    pass.colorAttachments[0].storeAction=MTLStoreActionStore;
    id<MTLRenderCommandEncoder> enc=[commands renderCommandEncoderWithDescriptor:pass];
    if (!enc) { destroyFence(d,done);return NO; }
    [enc setRenderPipelineState:_pipeline];
    [enc setFragmentTexture:_scene atIndex:0];
    [enc drawPrimitives:MTLPrimitiveTypeTriangle vertexStart:0 vertexCount:3];
    [enc endEncoding];
    [commands encodeSignalEvent:last value:1];
    [commands presentDrawable:drawable];
    [commands commit];
    BOOL ordered=waitFence(d,done,0);
    destroyFence(d,done);
    if (!ordered) { [commands waitUntilCompleted]; _scene=nil; }
    return YES;
}
@end

static HomelabPresenter *presenter;
bool homelabMetalFrame(int color,int fb,int w,int h,bool present) {
    @autoreleasepool {
        CAMetalLayer *layer=(CAMetalLayer *)SurfaceViewController.surface.layer;
        if (![layer isKindOfClass:CAMetalLayer.class]) return false;
        if (!present) {
            if (!presenter) presenter=[[HomelabPresenter alloc] initWithLayer:layer display:eglGetCurrentDisplay()];
            return [presenter attach:color fbo:fb width:w height:h];
        }
        if (submitted || !presenter.scene || color!=presenter.texture || fb!=presenter.framebuffer ||
            w!=presenter.scene.width || h!=presenter.scene.height) return false;
        submitted=[presenter present:layer];
        return submitted;
    }
}

bool homelabTookFrame(void) {
    bool result=submitted;
    submitted=false;
    return result;
}


#include "MetalTerrain.inc"
#include "MetalGeometry.inc"
