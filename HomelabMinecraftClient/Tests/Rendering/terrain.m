#include "../../Sources/Rendering/TerrainIndices.h"
#include "../../Sources/Rendering/TerrainVisibility.h"
#import <Metal/Metal.h>
#include <stdio.h>

// Draw a Veil-format red quad above a green quad, then try to cover them
// with a farther blue one. Row zero in the shared attachment is GL's bottom.
static void vertex(uint32_t *v, int x, int y, int z, uint32_t color) {
    uint32_t a = (8+x)*32768, b = (8+y)*32768, c = (8+z)*32768;
    v[0] = (a>>10) | ((b>>10)<<10) | ((c>>10)<<20);
    v[1] = (a&1023) | ((b&1023)<<10) | ((c&1023)<<20);
    v[2] = color;
    v[3] = 0x40004000;
    v[4] = 0x00008080;
    v[5] = 0xdeadbeef;
}

static int draw(int argc, char **argv, int indexed) {
    @autoreleasepool {
        if (argc != 2) return 2;
        id<MTLDevice> gpu = MTLCreateSystemDefaultDevice();
        NSURL *url = [NSURL fileURLWithPath:[NSString stringWithUTF8String:argv[1]]];
        NSError *error = nil;
        id<MTLLibrary> lib = [gpu newLibraryWithURL:url error:&error];
        if (!lib) { NSLog(@"%@", error); return 3; }
        MTLRenderPipelineDescriptor *pd = [MTLRenderPipelineDescriptor new];
        pd.vertexFunction = [lib newFunctionWithName:@"homelabTerrainVertex"];
        pd.fragmentFunction = [lib newFunctionWithName:@"homelabTerrainPixel"];
        pd.colorAttachments[0].pixelFormat = MTLPixelFormatRGBA8Unorm;
        pd.depthAttachmentPixelFormat = MTLPixelFormatDepth32Float;
        id<MTLRenderPipelineState> pipe = [gpu newRenderPipelineStateWithDescriptor:pd error:&error];
        if (!pipe) { NSLog(@"%@", error); return 4; }
        MTLTextureDescriptor *desc = [MTLTextureDescriptor texture2DDescriptorWithPixelFormat:MTLPixelFormatRGBA8Unorm
            width:2 height:2 mipmapped:NO];
        desc.storageMode = MTLStorageModeShared;
        desc.usage = MTLTextureUsageShaderRead | MTLTextureUsageRenderTarget;
        id<MTLTexture> source = [gpu newTextureWithDescriptor:desc];
        id<MTLTexture> scene = [gpu newTextureWithDescriptor:desc];
        desc.storageMode = MTLStorageModePrivate;
        desc.pixelFormat = MTLPixelFormatDepth32Float;
        id<MTLTexture> depth = [gpu newTextureWithDescriptor:desc];
        MTLRegion area = MTLRegionMake2D(0,0,2,2);
        uint32_t pixels[4] = {~0u,~0u,~0u,~0u};
        [source replaceRegion:area mipmapLevel:0 withBytes:pixels bytesPerRow:8];
        MTLDepthStencilDescriptor *dd = [MTLDepthStencilDescriptor new];
        dd.depthWriteEnabled = YES;
        dd.depthCompareFunction = MTLCompareFunctionLessEqual;
        id<MTLCommandQueue> queue = [gpu newCommandQueue];
        id<MTLCommandBuffer> cb = [queue commandBuffer];
        MTLRenderPassDescriptor *pass = [MTLRenderPassDescriptor renderPassDescriptor];
        pass.colorAttachments[0].texture = scene;
        pass.colorAttachments[0].loadAction = MTLLoadActionClear;
        pass.colorAttachments[0].storeAction = MTLStoreActionStore;
        pass.depthAttachment.texture = depth;
        pass.depthAttachment.loadAction = MTLLoadActionClear;
        pass.depthAttachment.storeAction = MTLStoreActionStore;
        pass.depthAttachment.clearDepth = 1;
        id<MTLRenderCommandEncoder> enc = [cb renderCommandEncoderWithDescriptor:pass];
        [enc setRenderPipelineState:pipe];
        [enc setDepthStencilState:[gpu newDepthStencilStateWithDescriptor:dd]];
        [enc setFrontFacingWinding:MTLWindingClockwise];
        [enc setCullMode:MTLCullModeBack];
        [enc setVertexTexture:source atIndex:0];
        [enc setFragmentTexture:source atIndex:0];
        float uniforms[48] = {0};
        for (int i=0; i<4; ++i) uniforms[i*5] = uniforms[16+i*5] = 1;
        uniforms[40] = 4;
        uniforms[41] = 6;
        uniforms[46] = 6;
        uniforms[47] = indexed;
        [enc setVertexBytes:uniforms length:sizeof(uniforms) atIndex:1];
        [enc setFragmentBytes:uniforms length:sizeof(uniforms) atIndex:1];
        uint32_t vertices[12][6];
        for (int i=0; i<3; ++i) {
            int low = i==0 ? 0 : -1, high = i==1 ? 0 : 1;
            uint32_t color = 0xff000000 | (0xff << (i*8));
            int z = i==2 ? 0 : -1;
            vertex(vertices[4*i], -1,low,z,color);
            vertex(vertices[4*i+1], 1,low,z,color);
            vertex(vertices[4*i+2], 1,high,z,color);
            vertex(vertices[4*i+3], -1,high,z,color);
        }
        [enc setVertexBytes:vertices length:sizeof(vertices) atIndex:0];
        if (indexed) {
            // Non-contiguous bases and an empty range in the middle.
            int32_t counts[] = {6,0,6,6}, bases[] = {4,0,0,8};
            uint32_t ids[18];
            terrainIndices(ids,counts,bases,4);
            const uint32_t expected[] = {4,5,6,6,7,4,0,1,2,2,3,0,8,9,10,10,11,8};
            if (memcmp(expected,ids,sizeof(ids))) return 19;
            id<MTLBuffer> indices = [gpu newBufferWithBytes:ids length:sizeof(ids)
                                                  options:MTLResourceStorageModeShared];
            [enc drawIndexedPrimitives:MTLPrimitiveTypeTriangle indexCount:18
                             indexType:MTLIndexTypeUInt32 indexBuffer:indices indexBufferOffset:0];
        } else {
            [enc drawPrimitives:MTLPrimitiveTypeTriangle vertexStart:0 vertexCount:18];
        }
        [enc endEncoding];
        id<MTLComputePipelineState> reduce = [gpu newComputePipelineStateWithFunction:
            [lib newFunctionWithName:@"homelabDepthTiles"] error:&error];
        if (!reduce) { NSLog(@"%@", error); return 6; }
        id<MTLBuffer> tiles = [gpu newBufferWithLength:4 options:MTLResourceStorageModeShared];
        *(float *)tiles.contents = 1;
        id<MTLComputeCommandEncoder> compute = [cb computeCommandEncoder];
        [compute setComputePipelineState:reduce];
        [compute setTexture:depth atIndex:0];
        [compute setBuffer:tiles offset:0 atIndex:0];
        [compute dispatchThreadgroups:MTLSizeMake(1,1,1) threadsPerThreadgroup:MTLSizeMake(8,8,1)];
        [compute endEncoding];
        [cb commit];
        [cb waitUntilCompleted];
        if (cb.status != MTLCommandBufferStatusCompleted) { NSLog(@"%@", cb.error); return 5; }
        [scene getBytes:pixels bytesPerRow:8 fromRegion:area mipmapLevel:0];
        for (int i=0; i<4; ++i) {
            if (pixels[i] != (i<2 ? 0xff00ff00 : 0xff0000ff)) {
                fprintf(stderr,"Unexpected terrain pixel %d = %08x\n",i,pixels[i]);
                return 1;
            }
        }
        if (*(float *)tiles.contents != 0) return 7;
        float z[16] = {0};
        uniforms[0] = uniforms[5] = uniforms[10] = .125f;
        if (!terrainHidden(z, 32,32, uniforms, 0,0,0,2)) return 8;
        z[5] = 1; // One uncovered tile must prevent rejection.
        if (terrainHidden(z, 32,32, uniforms, 0,0,0,2)) return 9;
        z[5] = .375f;
        if (terrainHidden(z, 32,32, uniforms, 0,0,0,2)) return 10;
        z[5] = 0;
        if (terrainHidden(z, 32,32, uniforms, 0,0,-7,2)) return 11;
        // A path crossing a visible tile cannot be culled just because the
        // factory panel at its origin is hidden.
        z[0] = 1;
        if (!terrainHidden(z,32,32,uniforms,0,0,0,2) ||
                terrainHidden(z,32,32,uniforms,0,0,0,4.5f)) return 12;
        z[0] = 0;
        if (!terrainHidden(z,32,32,uniforms,0,0,0,4.5f) ||
                terrainHidden(z,32,32,uniforms,0,0,0,NAN) ||
                terrainHidden(z,32,32,uniforms,0,0,0,1)) return 13;
        if (!terrainHidden(z,32,32,uniforms,0,0,0,1.25f)) return 14;
        z[5] = 1;
        if (terrainHidden(z,32,32,uniforms,0,0,0,1.25f)) return 15;
        z[5] = .4f; // in front of the small box but intersects the larger one
        if (!terrainHidden(z,32,32,uniforms,0,0,0,1.25f)
                || terrainHidden(z,32,32,uniforms,0,0,0,2)) return 16;
        for (int i=0; i<16; i++) z[i] = 1;
        if (!terrainHidden(z,32,32,uniforms,16,0,0,1.5f) ||
            !terrainHidden(z,32,32,uniforms,0,-16,0,1.5f) ||
            terrainHidden(z,32,32,uniforms,9,0,0,1.5f) ||
            terrainHidden(z,32,32,uniforms,9,0,0,5.f) ||
            terrainHidden(z,32,32,uniforms,NAN,0,0,2.f)) return 17;
        // Perspective clip w = -z. Retain boxes crossing the eye plane.
        uniforms[11] = -1; uniforms[15] = 0;
        if (!terrainHidden(z,32,32,uniforms,0,0,6,2) ||
            terrainHidden(z,32,32,uniforms,0,0,-1,2) ||
            terrainHidden(z,32,32,uniforms,0,0,-6,2)) return 18;
        printf("PASS Metal terrain %s format, winding, orientation, depth tiles, occlusion bounds and color\n",
               indexed ? "indexed" : "expanded");
        return 0;
    }
}

int main(int argc, char **argv) {
    int result = draw(argc,argv,0);
    return result ? result : draw(argc,argv,1);
}
