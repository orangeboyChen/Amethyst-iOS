// Exercise the production native bridge. No JVM, account, audio device or server required.
#import "../ios/Touch.h"
#include <assert.h>
#include <dlfcn.h>

static int down, up, escape, motions;
static CGPoint cursor;
static void mouse(void *win, int btn, int action, int mods) {
    assert(btn == 0);
    if (action) down++; else up++;
}
static void position(void *win, double x, double y) {
    cursor = CGPointMake(x, y);
    motions++;
}
static void key(void *win, int code, int scan, int action, int mods) {
    assert(code == 256);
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
        assert(grab && grabbed && observe);
        flush(lib);
        CGPoint a = CGPointMake(50,70);
        CGPoint b = CGPointMake(80,83);
        [input begin:a];
        flush(lib);
        assert(down == 1 && up == 0 && CGPointEqualToPoint(cursor,a));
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
                grab(NULL,NULL,0,0,0);
                dispatch_async(dispatch_get_main_queue(), ^{
                    assert(!input.grabbed && !grabbed(NULL,NULL));
                    [input begin:a];
                    [input move:b];
                    [input cancel];
                    flush(lib);
                    assert(down == 3 && up == 3 && CGPointEqualToPoint(cursor,b));
                    grab(NULL,NULL,1,0,0);
                    dispatch_async(dispatch_get_main_queue(), ^{
                        assert(input.grabbed && changes == 3);
                        [input begin:b];
                        [input cancel];
                        [input end:a];
                        flush(lib);
                        assert(up == 3 && down == 3 && motions >= 2);
                        observe(nil);
                        grab(NULL,NULL,0,0,0);
                        dispatch_async(dispatch_get_main_queue(), ^{
                            assert(changes == 3 && !grabbed(NULL,NULL));
                            puts("PASS menu -> world -> pause -> resume -> detach; cursor, click, cancel, Escape");
                            exit(0);
                        });
                    });
                });
            });
        });
        while (YES) [NSRunLoop.mainRunLoop runUntilDate:[NSDate dateWithTimeIntervalSinceNow:0.05]];
    }
}
