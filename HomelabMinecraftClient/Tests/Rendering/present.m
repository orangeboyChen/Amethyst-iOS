#import <Foundation/Foundation.h>
#import <Metal/Metal.h>
#include <stdio.h>
#include <string.h>

// A GL framebuffer begins with its bottom row. The drawable starts at the
// top and uses BGRA. Distinct corners also catch an accidental x flip.
static int check(NSString *path) {
    id<MTLDevice> gpu = MTLCreateSystemDefaultDevice();
    if (!gpu) return 2;
    NSError *error = nil;
    id<MTLLibrary> lib = [gpu newLibraryWithURL:[NSURL fileURLWithPath:path] error:&error];
    if (!lib) { NSLog(@"%@", error); return 3; }
    MTLRenderPipelineDescriptor *descriptor = [MTLRenderPipelineDescriptor new];
    descriptor.vertexFunction = [lib newFunctionWithName:@"homelabVertex"];
    descriptor.fragmentFunction = [lib newFunctionWithName:@"homelabPixel"];
    descriptor.colorAttachments[0].pixelFormat = MTLPixelFormatBGRA8Unorm;
    id<MTLRenderPipelineState> pipeline = [gpu newRenderPipelineStateWithDescriptor:descriptor error:&error];
    if (!pipeline) { NSLog(@"%@", error); return 4; }

    MTLTextureDescriptor *texture = [MTLTextureDescriptor texture2DDescriptorWithPixelFormat:MTLPixelFormatRGBA8Unorm
        width:2 height:2 mipmapped:NO];
    texture.storageMode = MTLStorageModeShared;
    texture.usage = MTLTextureUsageShaderRead;
    id<MTLTexture> source = [gpu newTextureWithDescriptor:texture];
    texture.pixelFormat = MTLPixelFormatBGRA8Unorm;
    texture.usage = MTLTextureUsageRenderTarget;
    id<MTLTexture> output = [gpu newTextureWithDescriptor:texture];
    if (!source || !output) return 5;
    MTLRegion square = MTLRegionMake2D(0, 0, 2, 2);
    const uint8_t input[] = {255,0,0,0, 0,255,0,0, 0,0,255,0, 255,255,255,0};
    [source replaceRegion:square mipmapLevel:0 withBytes:input bytesPerRow:8];

    id<MTLCommandQueue> queue = [gpu newCommandQueue];
    id<MTLCommandBuffer> commands = [queue commandBuffer];
    MTLRenderPassDescriptor *pass = [MTLRenderPassDescriptor renderPassDescriptor];
    pass.colorAttachments[0].texture = output;
    pass.colorAttachments[0].loadAction = MTLLoadActionClear;
    pass.colorAttachments[0].storeAction = MTLStoreActionStore;
    id<MTLRenderCommandEncoder> encoder = [commands renderCommandEncoderWithDescriptor:pass];
    [encoder setRenderPipelineState:pipeline];
    [encoder setFragmentTexture:source atIndex:0];
    [encoder drawPrimitives:MTLPrimitiveTypeTriangle vertexStart:0 vertexCount:3];
    [encoder endEncoding];
    [commands commit];
    [commands waitUntilCompleted];
    if (commands.status != MTLCommandBufferStatusCompleted) { NSLog(@"%@", commands.error); return 6; }

    uint8_t pixels[16] = {0};
    [output getBytes:pixels bytesPerRow:8 fromRegion:square mipmapLevel:0];
    const uint8_t expected[] = {255,0,0,255, 255,255,255,255, 0,0,255,255, 0,255,0,255};
    if (memcmp(pixels, expected, sizeof(expected))) {
        fprintf(stderr, "Metal output differs from the expected upright, opaque image\n");
        return 1;
    }
    puts("PASS Metal screen orientation, RGBA to BGRA conversion and opaque alpha");
    return 0;
}

int main(int argc, char **argv) {
    @autoreleasepool {
        return argc == 2 ? check([NSString stringWithUTF8String:argv[1]]) : 2;
    }
}
