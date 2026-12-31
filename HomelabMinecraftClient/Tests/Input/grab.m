// Exercise the production native bridge. No JVM, account, audio device or server required.
#import "../../Sources/Input/Touch.h"
#include <assert.h>
#include <dlfcn.h>

static int down, up, escape, motions;
static int held[512], use;
static int slots[9];
static int logicalSize, framebufferSize;
static void windowResized(void *win, int w, int h) {
    assert(w == 1174 && h == 540);
    logicalSize++;
}
static void framebufferResized(void *win, int w, int h) {
    assert(w == 1174 && h == 540);
    framebufferSize++;
}
static int wheel;
static void scroll(void *win, double dx, double dy) {
    assert(dx == 0);
    wheel += dy;
}
static CGPoint cursor;
static void mouse(void *win, int btn, int action, int mods) {
    if (btn == 1) { use += action ? 1 : -1; return; }
    assert(btn == 0);
    if (action) down++; else up++;
}
static void position(void *win, double x, double y) {
    cursor = CGPointMake(x, y);
    motions++;
}
static void key(void *win, int code, int scan, int action, int mods) {
    if (code != 256) {
        assert(code >= 0 && code < 512 && held[code] != action);
        if (code >= '1' && code <= '9' && action) ++slots[code-'1'];
        held[code] = action;
        return;
    }
    escape += action ? 1 : 2;
}
static void flush(void *handle) {
    ((void (*)(void *))dlsym(handle, "pojavPumpEvents"))(NULL);
    ((void (*)(void))dlsym(handle, "pojavRewindEvents"))();
}

int main(int argc, char **argv) {
    @autoreleasepool {
        assert(argc == 2);
        void *lib = dlopen(argv[1], RTLD_LAZY | RTLD_GLOBAL);
        if (!lib) { fprintf(stderr, "%s\n",dlerror()); return 2; }
        *(void (**)(void *, double, double))dlsym(lib,"GLFW_invoke_CursorPos") = position;
        *(void (**)(void *, int, int, int))dlsym(lib,"GLFW_invoke_MouseButton") = mouse;
        *(void (**)(void *, int, int, int, int))dlsym(lib,"GLFW_invoke_Key") = key;
        *(void (**)(void *, double, double))dlsym(lib,"GLFW_invoke_Scroll") = scroll;
        *(void (**)(void *, int, int))dlsym(lib,"GLFW_invoke_WindowSize") = windowResized;
        *(void (**)(void *, int, int))dlsym(lib,"GLFW_invoke_FramebufferSize") = framebufferResized;
        ((void (*)(int,int))dlsym(lib,"CallbackBridge_nativeSendScreenSize"))(1174,540);
        static char keys[512];
        *(char **)dlsym(lib,"keyDownBuffer") = keys;
        *(bool *)dlsym(lib,"isUseStackQueueCall") = true;
        void (*grab)(void *,void *,unsigned char,float,float) =
            dlsym(lib, "Java_org_lwjgl_glfw_CallbackBridge_nativeSetGrabbing");
        unsigned char (*grabbed)(void *,void *) =
            dlsym(lib, "Java_org_lwjgl_glfw_CallbackBridge_nativeIsGrabbing");
        ObserveGrab observe = dlsym(lib, "observeGrab");
        TouchInput *input = [[TouchInput alloc]
            initWithCursor:dlsym(lib,"CallbackBridge_nativeSendCursorPos")
                    button:dlsym(lib,"CallbackBridge_nativeSendMouseButton")
                       key:dlsym(lib,"CallbackBridge_nativeSendKey")];
        input.scroll = dlsym(lib, "CallbackBridge_nativeSendScroll");
        unsigned int (*frames)(void) = dlsym(lib,"takeSubmittedFrames");
        void (*swap)(void) = dlsym(lib,"standaloneFrameSubmitted");
        assert(grab && grabbed && observe && input.scroll && frames && swap);
        swap();
        swap();
        assert(frames()==2 && frames()==0);
        flush(lib);
        // An initial framebuffer-only notification leaves MouseHandler using
        // the launcher's default 854x480 logical size despite the larger HUD.
        assert(framebufferSize == 1 && logicalSize == 1);
        CGPoint a = CGPointMake(50,70);
        CGPoint b = CGPointMake(80,83);
        input.pixelsPerPoint = 1.5;
        [input begin:a];
        [input move:CGPointMake(52, 34)];
        [input end:CGPointMake(52, -8)];
        flush(lib);
        assert(down == 0 && up == 0 && wheel == -2 && CGPointEqualToPoint(cursor,a));
        [input begin:a];
        [input end:a];
        flush(lib);
        assert(down == 1 && up == 1 && CGPointEqualToPoint(cursor,a));
        __block int changes = 0;
        observe(^(BOOL mode) {
            [input setGrabbed:mode];
            changes++;
        });
        dispatch_async(dispatch_get_global_queue(QOS_CLASS_USER_INITIATED,0), ^{
            grab(NULL,NULL,1,0,0);
            assert(grabbed(NULL,NULL));
            dispatch_async(dispatch_get_main_queue(), ^{
                flush(lib);
                assert(changes == 1 && input.grabbed && down == up);
                [input moveStick:CGVectorMake(0, -1)];
                [input holdKey:32 down:YES];
                flush(lib);
                assert(held['W'] && held[32] && !held['D'] && !held['S'] && !held['A']);
                [input moveStick:CGVectorMake(1, -1)];
                [input moveStick:CGVectorMake(1, -1)];
                flush(lib);
                assert(held['W'] && held['D'] && held[32]);
                [input moveStick:CGVectorMake(0.1, 0.1)];
                flush(lib);
                assert(!held['W'] && !held['D'] && held[32]);
                [input holdKey:32 down:NO];
                [input moveStick:CGVectorMake(-1, 1)];
                [input useItem:YES];
                flush(lib);
                assert(!held[32] && held['A'] && held['S'] && use == 1);
                [input end:b]; // Ignore the old menu touch after entering the world.
                [input begin:a];
                [input move:CGPointMake(64,76)];
                [input end:b];
                flush(lib);
                assert(down == 1 && up == 1 && CGPointEqualToPoint(cursor,b));
                [input begin:b];
                [input end:b];
                [input escape];
                flush(lib);
                assert(escape == 3 && down == 2 && up == 2);
                assert(!held['A'] && !held['S'] && use == 0);
                grab(NULL,NULL,0,0,0);
                dispatch_async(dispatch_get_main_queue(), ^{
                    assert(!input.grabbed && !grabbed(NULL,NULL));
                    [input escape];
                    [input moveStick:CGVectorMake(0,-1)];
                    flush(lib);
                    assert(escape == 6 && !held['W']);
                    [input begin:a];
                    [input move:b];
                    [input cancel];
                    flush(lib);
                    assert(down == 3 && up == 3 && CGPointEqualToPoint(cursor,b));
                    grab(NULL,NULL,1,0,0);
                    dispatch_async(dispatch_get_main_queue(), ^{
                        assert(input.grabbed && changes == 3);
                        [input mouseButton:1 down:YES];
                        [input mouseDelta:CGVectorMake(3, 7)];
                        flush(lib);
                        assert(use == 1);
                        [input releaseControls];
                        flush(lib);
                        assert(!use);
                        [input begin:b];
                        [input cancel];
                        [input end:a];
                        flush(lib);
                        assert(up == 3 && down == 3 && motions >= 2);
                        input.viewport = CGSizeMake(1248, 540);
                        for (int i=0; i<9; i++) {
                            CGPoint slot = CGPointMake(624+(i-4)*40,520);
                            [input begin:slot];
                            [input end:slot];
                            flush(lib);
                            assert(slots[i] == 1 && !held['1'+i] && down == 3 && up == 3);
                        }
                        [input begin:CGPointMake(624,520)];
                        [input move:CGPointMake(624,461)];
                        [input end:CGPointMake(624,461)];
                        flush(lib);
                        assert(slots[4]==1 && up==3 && down==3);
                        observe(nil);
                        grab(NULL,NULL,0,0,0);
                        dispatch_async(dispatch_get_main_queue(), ^{
                            assert(changes == 3 && !grabbed(NULL,NULL));
                            puts("PASS initial window + framebuffer, 9 hotbar taps, scroll without click, FPS counter, stick, keyboard, mouse; menu -> world -> pause -> resume -> detach; cursor, click, cancel, Escape");
                            exit(0);
                        });
                    });
                });
            });
        });
        while (YES) [NSRunLoop.mainRunLoop runUntilDate:[NSDate dateWithTimeIntervalSinceNow:0.05]];
    }
}
