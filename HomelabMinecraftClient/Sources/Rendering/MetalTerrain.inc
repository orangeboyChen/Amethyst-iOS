#include "TerrainVisibility.h"
// Included by MetalPresent.m so the native terrain pass shares its GL
// context, Metal command queue and existing EGL image/synchronization API.
typedef struct {
    GLfloat projection[16], view[16], origin[4], fog[4], range[4], shrink[4];
} TerrainState;

static id<MTLTexture> shareTexture(id<MTLDevice> gpu, GLuint name, MTLPixelFormat format, int w, int h) {
    MTLTextureDescriptor *td = [MTLTextureDescriptor texture2DDescriptorWithPixelFormat:format
        width:w height:h mipmapped:NO];
    td.storageMode = MTLStorageModePrivate;
    td.usage = MTLTextureUsageShaderRead | MTLTextureUsageRenderTarget;
    id<MTLTexture> texture = [gpu newTextureWithDescriptor:td];
    if (!texture) return nil;
    EGLDisplay d = eglGetCurrentDisplay();
    EGLint attrs[] = {EGL_IMAGE_PRESERVED_KHR, EGL_TRUE, EGL_NONE};
    EGLImageKHR image = makeImage(d, EGL_NO_CONTEXT, HomelabMetalTexture, (__bridge void *)texture, attrs);
    if (!image) return nil;
    GLint old;
    glGetIntegerv(GL_TEXTURE_BINDING_2D, &old);
    glBindTexture(GL_TEXTURE_2D, name);
    importTexture(GL_TEXTURE_2D, image);
    freeImage(d, image);
    glBindTexture(GL_TEXTURE_2D, old);
    return texture;
}

// These outlive main-target resizes. Only standard, unmipped block atlases
// and the vanilla light map can use the precompiled terrain pipeline.
static id<MTLTexture> sharedAtlas, sharedLight;
static GLuint atlasID, lightID;

static id<MTLTexture> shareEmptyStorage(GLuint name) {
    if (!name || !presenter || presenter.context != eglGetCurrentContext()) return nil;
    GLint old, w = 0, h = 0;
    glGetIntegerv(GL_TEXTURE_BINDING_2D, &old);
    glBindTexture(GL_TEXTURE_2D, name);
    glGetTexLevelParameteriv(GL_TEXTURE_2D, 0, GL_TEXTURE_WIDTH, &w);
    glGetTexLevelParameteriv(GL_TEXTURE_2D, 0, GL_TEXTURE_HEIGHT, &h);
    glBindTexture(GL_TEXTURE_2D, old);
    if (w < 1 || h < 1 || w > 4096 || h > 4096) return nil;
    id<MTLTexture> image = shareTexture(presenter.queue.device, name, MTLPixelFormatRGBA8Unorm, w, h);
    if (image) fprintf(stderr, "[Terrain] shared image id=%u size=%dx%d\n", name, w, h);
    return image;
}

#include "TerrainIndices.h"

@interface TerrainPass : NSObject {
    id<MTLRenderPipelineState> pipeline;
    id<MTLDepthStencilState> depthTest;
    id<MTLTexture> depth;
    GLuint depthName;
    id<MTLComputePipelineState> reduction;
    id<MTLBuffer> tiles;
    id<MTLCommandBuffer> snapshot;
    TerrainState captured;
    unsigned checked, culled, pending, mismatched;
    NSMutableDictionary<NSNumber *, id<MTLBuffer>> *buffers;
    NSCache<NSData *, id<MTLBuffer>> *indexCache;
    uint64_t indexHits, indexBatches, indexDraws;
    NSUInteger storage;
    id<MTLCommandBuffer> commands;
    id<MTLRenderCommandEncoder> encoder;
    PFNEGLCREATESYNCPROC createSync;
    id<MTLSharedEvent> glReady, metalReady, finished;
    uint64_t sequence, signalValue;
    TerrainState regionState;
    GLint regionProgram, regionLocation;
    EGLSyncKHR done;
    EGLDisplay display;
    int phase;
    unsigned batches, passes, rejected;
}
@end

@implementation TerrainPass
- (instancetype)initWithDepth:(GLuint)name width:(int)w height:(int)h {
    if (!(self = [super init])) return nil;
    id<MTLDevice> gpu = presenter.queue.device;
    NSError *error = nil;
    NSURL *url = [NSBundle.mainBundle URLForResource:@"Present" withExtension:@"metallib"];
    id<MTLLibrary> library = [gpu newLibraryWithURL:url error:&error];
    if (!library) return nil;
    MTLRenderPipelineDescriptor *pd = [MTLRenderPipelineDescriptor new];
    pd.vertexFunction = [library newFunctionWithName:@"homelabTerrainVertex"];
    pd.fragmentFunction = [library newFunctionWithName:@"homelabTerrainPixel"];
    pd.colorAttachments[0].pixelFormat = MTLPixelFormatRGBA8Unorm;
    pd.depthAttachmentPixelFormat = MTLPixelFormatDepth32Float;
    pipeline = [gpu newRenderPipelineStateWithDescriptor:pd error:&error];
    if (!pipeline) { NSLog(@"[Terrain] %@", error); return nil; }
    MTLDepthStencilDescriptor *dd = [MTLDepthStencilDescriptor new];
    dd.depthWriteEnabled = YES;
    dd.depthCompareFunction = MTLCompareFunctionLessEqual;
    depthTest = [gpu newDepthStencilStateWithDescriptor:dd];
    if (!depthTest) return nil;
    depth = shareTexture(gpu, name, MTLPixelFormatDepth32Float, w, h);
    if (!depth) return nil;
    depthName = name;
    id<MTLFunction> kernel = [library newFunctionWithName:@"homelabDepthTiles"];
    if (kernel && !getenv("HOMELAB_DISABLE_OCCLUSION")) {
        reduction = [gpu newComputePipelineStateWithFunction:kernel error:NULL];
        tiles = [gpu newBufferWithLength:((w+7)/8)*((h+7)/8)*sizeof(float)
                                 options:MTLResourceStorageModeShared];
    }
    glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, name, 0);
    if (glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) return nil;
    buffers = [NSMutableDictionary dictionary];
    if (!getenv("HOMELAB_DISABLE_TERRAIN_INDICES")) {
        indexCache = [NSCache new];
        indexCache.totalCostLimit = 8 << 20;
        indexCache.countLimit = 32;
    }
    display = eglGetCurrentDisplay();
    createSync = (void *)eglGetProcAddress("eglCreateSync");
    if (createSync) {
        glReady = [gpu newSharedEvent];
        metalReady = [gpu newSharedEvent];
    }
    fprintf(stderr, "[Terrain] shared depth %dx%d id=%u\n", w, h, name);
    return self;
}

// Sodium's arena may be reallocated or recycled on a chunk upload. Mirror a
// buffer only once per generation. In-flight command buffers retain the old data.
- (id<MTLBuffer>)mesh:(GLuint)name {
    id<MTLBuffer> result = buffers[@(name)];
    if (result) return result;
    GLint old, size = 0;
    glGetIntegerv(GL_COPY_READ_BUFFER_BINDING, &old);
    glBindBuffer(GL_COPY_READ_BUFFER, name);
    glGetBufferParameteriv(GL_COPY_READ_BUFFER, GL_BUFFER_SIZE, &size);
    if (size > 0 && size <= (32 << 20) && storage + size <= (96 << 20)) {
        void *data = glMapBufferRange(GL_COPY_READ_BUFFER, 0, size, GL_MAP_READ_BIT);
        if (data) {
            result = [pipeline.device newBufferWithBytes:data length:size options:MTLResourceStorageModeShared];
            if (!glUnmapBuffer(GL_COPY_READ_BUFFER)) result = nil;
        }
    }
    glBindBuffer(GL_COPY_READ_BUFFER, old);
    if (result) {
        buffers[@(name)] = result;
        storage += size;
    }
    return result;
}

// EGL_ANGLE_metal_shared_event_sync requires pointer-sized attributes for
// imported events. Give each producer its own monotonically increasing timeline.
- (EGLSyncKHR)fenceFor:(id<MTLSharedEvent>)event condition:(EGLint)condition {
    enum { EventObject = 0x34D9, SignalLow = 0x34DA, SignalHigh = 0x34DB };
    EGLAttrib attrs[] = {EventObject, (EGLAttrib)(__bridge void *)event,
        SignalLow, (uint32_t)sequence, SignalHigh, sequence >> 32,
        EGL_SYNC_CONDITION_KHR, condition, EGL_NONE};
    return createSync(display, HomelabMetalFence, attrs);
}

- (id<MTLSharedEvent>)prepareEvents {
    if (glReady && metalReady) {
        ++sequence;
        EGLSyncKHR ready = [self fenceFor:glReady condition:EGL_SYNC_PRIOR_COMMANDS_COMPLETE_KHR];
        if (ready) {
            destroyFence(display, ready);
            done = [self fenceFor:metalReady condition:HomelabMetalSignaled];
            if (done) {
                signalValue = sequence;
                finished = metalReady;
                return glReady;
            }
        }
        // Some EGL implementations only support creating their own events.
        fprintf(stderr, "[Terrain] event import unavailable (0x%x)\n", eglGetError());
        glReady = nil;
        metalReady = nil;
    }
    signalValue = 1;
    EGLint attrs[] = {EGL_SYNC_CONDITION_KHR, HomelabMetalSignaled, EGL_NONE};
    EGLSyncKHR ready = newFence(display, HomelabMetalFence, NULL);
    done = newFence(display, HomelabMetalFence, attrs);
    id<MTLSharedEvent> start = ready ? (__bridge_transfer id<MTLSharedEvent>)copyEvent(display,ready) : nil;
    finished = done ? (__bridge_transfer id<MTLSharedEvent>)copyEvent(display,done) : nil;
    if (ready) destroyFence(display, ready);
    return start;
}

// Keep all sprite copies on the same ordered timeline as terrain. Validate
// the whole list before making a submission so GL can replay a rejected batch.
- (BOOL)uploadAtlas:(id<MTLTexture>)texture queue:(id<MTLCommandQueue>)queue
              bytes:(const void *)bytes size:(size_t)capacity rects:(const int *)r count:(int)n stream:(BOOL)stream {
    if (encoder || done || !texture || !queue || !bytes || !r || n <= 0 || n > 256) return NO;
    size_t length = 0;
    for (int i=0; i<4*n; i+=4) {
        int x=r[i], y=r[i+1], w=r[i+2], h=r[i+3];
        if (w<1 || w>128 || h<1 || h>128 || x<0 || y<0 ||
            (NSUInteger)x+w > texture.width || (NSUInteger)y+h > texture.height) return NO;
        length += 4*w*h;
        if (length > capacity) return NO;
    }
    if (stream) {
        // The terrain pass already waits for ANGLE. Submit through its unpack
        // queue instead of flushing GL and crossing queues twice per atlas.
        GLint previous = 0;
        glGetIntegerv(GL_PIXEL_UNPACK_BUFFER_BINDING, &previous);
        if (previous) return NO;
        GLuint staging = 0;
        glGenBuffers(1, &staging);
        if (!staging) return NO;
        glBindBuffer(GL_PIXEL_UNPACK_BUFFER, staging);
        glBufferData(GL_PIXEL_UNPACK_BUFFER, length, bytes, GL_STREAM_DRAW);
        GLint size = 0;
        glGetBufferParameteriv(GL_PIXEL_UNPACK_BUFFER, GL_BUFFER_SIZE, &size);
        if (size == length) {
            GLenum stores[] = { GL_UNPACK_ROW_LENGTH, GL_UNPACK_SKIP_PIXELS, GL_UNPACK_SKIP_ROWS, GL_UNPACK_ALIGNMENT };
            GLint old[4];
            for (int j=0; j<4; ++j) {
                if (texture != sharedLight) glGetIntegerv(stores[j], &old[j]);
                glPixelStorei(stores[j], j == 3 ? 4 : 0);
            }
            uintptr_t offset = 0;
            for (int i=0; i<4*n; i+=4) {
                glTexSubImage2D(GL_TEXTURE_2D, 0, r[i], r[i+1], r[i+2], r[i+3],
                                GL_RGBA, GL_UNSIGNED_BYTE, (const void *)offset);
                offset += 4*r[i+2]*r[i+3];
            }
            if (texture != sharedLight)
                for (int j=0; j<4; ++j) glPixelStorei(stores[j], old[j]);
        }
        glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
        glDeleteBuffers(1, &staging);
        return size == length;
    }
    id<MTLBuffer> input = [queue.device newBufferWithBytes:bytes length:length
                                                   options:MTLResourceStorageModeShared];
    if (!input) return NO;
    id<MTLSharedEvent> start = [self prepareEvents];
    id<MTLCommandBuffer> upload = nil;
    id<MTLBlitCommandEncoder> blit = nil;
    if (start && finished) {
        glFlush();
        upload = [queue commandBuffer];
        upload.label = @"Animated block sprites";
        [upload encodeWaitForEvent:start value:signalValue];
        blit = [upload blitCommandEncoder];
    }
    if (!blit) {
        if (done) destroyFence(display, done);
        finished = nil;
        done = NULL;
        return NO;
    }
    NSUInteger offset = 0;
    for (int i=0; i<4*n; i+=4) {
        int w=r[i+2], h=r[i+3];
        [blit copyFromBuffer:input sourceOffset:offset sourceBytesPerRow:w*4 sourceBytesPerImage:w*h*4
                  sourceSize:MTLSizeMake(w,h,1) toTexture:texture destinationSlice:0 destinationLevel:0
           destinationOrigin:MTLOriginMake(r[i],r[i+1],0)];
        offset += 4*w*h;
    }
    [blit endEncoding];
    [upload encodeSignalEvent:finished value:signalValue];
    [upload commit];
    if (!waitFence(display,done,0)) [upload waitUntilCompleted];
    destroyFence(display,done);
    done = NULL;
    finished = nil;
    return YES;
}

- (BOOL)begin {
    if (!sharedAtlas || !sharedLight) return NO;
    GLint active, blocks, lighting;
    glGetIntegerv(GL_ACTIVE_TEXTURE, &active);
    glActiveTexture(GL_TEXTURE0);
    glGetIntegerv(GL_TEXTURE_BINDING_2D, &blocks);
    glActiveTexture(GL_TEXTURE1);
    glGetIntegerv(GL_TEXTURE_BINDING_2D, &lighting);
    glActiveTexture(active);
    if (blocks != atlasID || lighting != lightID) return NO;
    id<MTLSharedEvent> start = [self prepareEvents];
    if (start && finished) {
        glFlush();
        commands = [presenter.queue commandBuffer];
        commands.label = @"Homelab terrain";
        [commands encodeWaitForEvent:start value:signalValue];
        MTLRenderPassDescriptor *pass = [MTLRenderPassDescriptor renderPassDescriptor];
        pass.colorAttachments[0].texture = presenter.scene;
        pass.colorAttachments[0].loadAction = MTLLoadActionLoad;
        pass.colorAttachments[0].storeAction = MTLStoreActionStore;
        pass.depthAttachment.texture = depth;
        pass.depthAttachment.loadAction = MTLLoadActionLoad;
        pass.depthAttachment.storeAction = MTLStoreActionStore;
        encoder = [commands renderCommandEncoderWithDescriptor:pass];
    }
    if (!encoder) {
        if (done) destroyFence(display, done);
        done = NULL;
        commands = nil;
        finished = nil;
        return NO;
    }
    [encoder setRenderPipelineState:pipeline];
    [encoder setDepthStencilState:depthTest];
    [encoder setVertexTexture:sharedLight atIndex:0];
    [encoder setFragmentTexture:sharedAtlas atIndex:0];
    [encoder setFrontFacingWinding:MTLWindingClockwise];
    [encoder setCullMode:glIsEnabled(GL_CULL_FACE) ? MTLCullModeBack : MTLCullModeNone];
    return YES;
}

- (void)finish {
    if (!encoder) return;
    [encoder endEncoding];
    if (phase == 2 && reduction && tiles) {
        id<MTLComputeCommandEncoder> reduce = [commands computeCommandEncoder];
        if (reduce) {
            [reduce setComputePipelineState:reduction];
            [reduce setTexture:depth atIndex:0];
            [reduce setBuffer:tiles offset:0 atIndex:0];
            [reduce dispatchThreadgroups:MTLSizeMake((depth.width+63)/64,(depth.height+63)/64,1)
                   threadsPerThreadgroup:MTLSizeMake(8,8,1)];
            [reduce endEncoding];
            captured = regionState;
            snapshot = commands;
        }
    }
    [commands encodeSignalEvent:finished value:signalValue];
    [commands commit];
    if (!waitFence(display,done,0)) [commands waitUntilCompleted];
    destroyFence(display,done);
    encoder = nil;
    commands = nil;
    finished = nil;
    done = NULL;
    if (++passes <= 2 || passes % 1200 == 0)
        fprintf(stderr, "[Terrain] phase=%d passes=%u batches=%u fallback=%u timeline=%llu meshMB=%lu\n",
            phase, passes, batches, rejected, (unsigned long long)sequence, (unsigned long)(storage >> 20));
}

- (void)stage:(int)next buffer:(int)name {
    if (next == -1) {
        storage -= buffers[@(name)].length;
        [buffers removeObjectForKey:@(name)];
        return;
    }
    [self finish];
    if (next == 1 || next == 2 || next == -5) snapshot = nil;
    phase = next < 0 ? 0 : next;
}

// The index pattern depends only on counts and bases. Always validate the
// current vertex buffer first. Cached index buffers are immutable, so arena
// replacement and eviction cannot invalidate commands already in flight.
- (id<MTLBuffer>)indices:(const GLsizei *)counts bases:(const GLint *)bases
                  draws:(GLsizei)draws total:(NSUInteger)total {
    if (!indexCache || !total || total > 262144 || draws > 4096) return nil;
    NSMutableData *key = [NSMutableData dataWithCapacity:draws * (sizeof(*counts) + sizeof(*bases))];
    [key appendBytes:counts length:draws * sizeof(*counts)];
    [key appendBytes:bases length:draws * sizeof(*bases)];
    id<MTLBuffer> result = [indexCache objectForKey:key];
    if (result) {
        ++indexHits;
    } else {
        result = [pipeline.device newBufferWithLength:total * sizeof(uint32_t) options:MTLResourceStorageModeShared];
        if (!result) return nil;
        terrainIndices(result.contents, counts, bases, draws);
        [indexCache setObject:result forKey:key cost:result.length + key.length];
    }
    ++indexBatches;
    indexDraws += draws;
    if ((indexBatches == 1 || indexBatches % 4800 == 0) && getenv("HOMELAB_PROFILE"))
        fprintf(stderr, "[TerrainIndices] ranges=%llu batches=%llu hits=%llu\n", indexDraws, indexBatches, indexHits);
    return result;
}

- (BOOL)draw:(const GLsizei *)counts offsets:(const GLvoid *const *)offsets
       draws:(GLsizei)draws bases:(const GLint *)bases {
    if (phase <= 0 || presenter.context != eglGetCurrentContext()) return NO;
    GLint fb, color, z, program, vb, stride, viewport[4], func, writes;
    glGetIntegerv(GL_DRAW_FRAMEBUFFER_BINDING, &fb);
    if (fb != presenter.framebuffer || glIsEnabled(GL_BLEND) || glIsEnabled(GL_SCISSOR_TEST)
            || !glIsEnabled(GL_DEPTH_TEST) || glIsEnabled(GL_STENCIL_TEST)) return NO;
    glGetFramebufferAttachmentParameteriv(GL_DRAW_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME,&color);
    glGetFramebufferAttachmentParameteriv(GL_DRAW_FRAMEBUFFER,GL_DEPTH_ATTACHMENT,GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME,&z);
    glGetIntegerv(GL_VIEWPORT,viewport);
    glGetIntegerv(GL_DEPTH_FUNC,&func);
    glGetIntegerv(GL_DEPTH_WRITEMASK,&writes);
    if (color != presenter.texture || z != depthName || func != GL_LEQUAL || !writes ||
        viewport[0] || viewport[1] || viewport[2] != depth.width || viewport[3] != depth.height) return NO;
    glGetIntegerv(GL_CURRENT_PROGRAM,&program);
    glGetVertexAttribiv(0, GL_VERTEX_ATTRIB_ARRAY_BUFFER_BINDING, &vb);
    glGetVertexAttribiv(0, GL_VERTEX_ATTRIB_ARRAY_STRIDE, &stride);
    if (!vb || (stride != 20 && stride != 24)) return NO;
    TerrainState s = {0};
    // Sodium changes only the region offset between regions in the same
    // terrain pass. Never reuse uniform locations across encoders or programs.
    if (encoder && program == regionProgram) {
        s = regionState;
        GLfloat offset[16] = {0};
        glGetUniformfv(program, regionLocation, offset);
        memcpy(s.origin, offset, 3 * sizeof(GLfloat));
    } else {
        const char *names[] = {"u_RegionOffset","u_ProjectionMatrix","u_ModelViewMatrix","u_FogColor",
                               "u_FogStart","u_FogEnd","u_FogShape","u_TexCoordShrink"};
        float *values[] = {s.origin, s.projection, s.view, s.fog, s.range, s.range+1, s.range+2, s.shrink};
        const int lengths[] = {3, 16, 16, 4, 1, 1, 1, 2};
        for (int i = 0; i < 8; i++) {
            GLint loc = glGetUniformLocation(program, names[i]);
            if (loc < 0) return NO;
            if (!i) regionLocation = loc;
            GLfloat value[16] = {0};
            glGetUniformfv(program, loc, value);
            memcpy(values[i], value, lengths[i] * sizeof(GLfloat));
        }
        regionState = s;
        regionProgram = program;
    }
    s.range[3] = phase == 2;
    s.shrink[2] = stride / 4;
    id<MTLBuffer> mesh = [self mesh:vb];
    if (!mesh) return NO;
    NSUInteger total = 0;
    for (int i = 0; i < draws; i++) {
        if (offsets[i] || bases[i] < 0 || counts[i] < 0 || counts[i] % 6 ||
            (uint64_t)bases[i] + (uint64_t)counts[i] / 6 * 4 > mesh.length / stride) return NO;
        total += counts[i];
    }
    if (!encoder && ![self begin]) return NO;
    id<MTLBuffer> indices = [self indices:counts bases:bases draws:draws total:total];
    s.shrink[3] = indices ? 1.f : 0.f;
    [encoder setVertexBytes:&s length:sizeof(s) atIndex:1];
    [encoder setFragmentBytes:&s length:sizeof(s) atIndex:1];
    if (indices) {
        [encoder setVertexBuffer:mesh offset:0 atIndex:0];
        [encoder drawIndexedPrimitives:MTLPrimitiveTypeTriangle indexCount:total indexType:MTLIndexTypeUInt32
                          indexBuffer:indices indexBufferOffset:0];
    } else {
        for (int i = 0; i < draws; i++) {
            if (!counts[i]) continue;
            [encoder setVertexBuffer:mesh offset:(NSUInteger)bases[i] * stride atIndex:0];
            [encoder drawPrimitives:MTLPrimitiveTypeTriangle vertexStart:0 vertexCount:counts[i]];
        }
    }
    batches++;
    return YES;
}

- (BOOL)hidden:(const float *)matrices x:(float)x y:(float)y z:(float)z radius:(float)radius {
    if (!snapshot) return NO;
    // Never stall the render thread or use depth from a previous frame.
    BOOL hidden = NO;
    if (snapshot.status != MTLCommandBufferStatusCompleted) pending++;
    else if (memcmp(matrices, captured.projection, 64) || memcmp(matrices+16, captured.view, 64)) mismatched++;
    else hidden = terrainHidden(tiles.contents, (int)depth.width, (int)depth.height, matrices, x,y,z,radius);
    if (hidden) culled++;
    if (++checked % 1000 == 0 && getenv("HOMELAB_PROFILE"))
        fprintf(stderr, "[Occlusion] tested=%u culled=%u pending=%u mismatched=%u\n",
                checked, culled, pending, mismatched);
    return hidden;
}

- (void)fallback {
    if (phase <= 0) return;
    [self finish];
    if (++rejected <= 3) fprintf(stderr, "[Terrain] fallback phase=%d\n", phase);
    phase = 0;
}
@end

static TerrainPass *terrainPass;
static void attachTerrain(int w, int h, BOOL enabled) {
    terrainPass = nil;
    if (!enabled) return;
    GLint depthID = 0, kind = 0, stencil = 0;
    glGetFramebufferAttachmentParameteriv(GL_DRAW_FRAMEBUFFER,GL_DEPTH_ATTACHMENT,GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE,&kind);
    glGetFramebufferAttachmentParameteriv(GL_DRAW_FRAMEBUFFER,GL_STENCIL_ATTACHMENT,GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE,&stencil);
    if (kind != GL_TEXTURE || stencil != GL_NONE) return;
    glGetFramebufferAttachmentParameteriv(GL_DRAW_FRAMEBUFFER,GL_DEPTH_ATTACHMENT,GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME,&depthID);
    if (depthID) terrainPass = [[TerrainPass alloc] initWithDepth:depthID width:w height:h];
}

void homelabMetalTerrainStage(int phase, int buffer) {
    if (phase == -2) { wantsTerrain = YES; return; }
    @autoreleasepool {
        if (phase == -3) { atlasID = buffer; sharedAtlas = shareEmptyStorage(buffer); }
        else if (phase == -4) { lightID = buffer; sharedLight = shareEmptyStorage(buffer); }
        else [terrainPass stage:phase buffer:buffer];
    }
}

bool homelabMetalTerrainBatch(GLenum mode, const GLsizei *count, GLenum type,
                            const GLvoid *const *offsets, GLsizei draws, const GLint *bases) {
    if (!terrainPass) return false;
    @autoreleasepool {
        if (mode == GL_TRIANGLES && type == GL_UNSIGNED_INT && draws > 0 &&
            [terrainPass draw:count offsets:offsets draws:draws bases:bases]) return true;
        [terrainPass fallback];
        return false;
    }
}


bool homelabTerrainHiddenBounds(const float *matrices, float x, float y, float z, float radius) {
    return [terrainPass hidden:matrices x:x y:y z:z radius:radius];
}

bool homelabMetalAtlas(int name, const void *bytes, size_t capacity, const int *rects, int count) {
    if (!terrainPass || !name || name == INT_MIN || !presenter ||
        presenter.context != eglGetCurrentContext()) return false;
    BOOL stream = name < 0;
    if (stream) name = -name;
    BOOL light = stream && (GLuint)name == lightID;
    if (light) {
        if (!sharedLight || sharedLight.width != 16 || sharedLight.height != 16 || count != 1 ||
            !rects || rects[0] || rects[1] || rects[2] != 16 || rects[3] != 16) return false;
    } else if (!sharedAtlas || (GLuint)name != atlasID) return false;
    @autoreleasepool {
        GLint bound=0;
        glGetIntegerv(GL_TEXTURE_BINDING_2D, &bound);
        if (bound != name || ![terrainPass uploadAtlas:(light ? sharedLight : sharedAtlas) queue:presenter.queue
                        bytes:bytes size:capacity rects:rects count:count stream:stream]) return false;
        // NativeImage.upload(false, false) selects nearest filtering.
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        if (stream) {
            static unsigned sends, updates, lights;
            if (light) ++lights; else updates += count;
            if ((++sends < 3 || sends % 500 == 0) && getenv("HOMELAB_PROFILE"))
                fprintf(stderr,"[AtlasStream] sprites=%u lights=%u\n", updates, lights);
            return true;
        }
        static unsigned batches, sprites;
        sprites += count;
        if ((++batches == 1 || batches % 500 == 0) && getenv("HOMELAB_PROFILE"))
            fprintf(stderr,"[MetalAtlas] batches=%u sprites=%u\n",batches,sprites);
        return true;
    }
}
