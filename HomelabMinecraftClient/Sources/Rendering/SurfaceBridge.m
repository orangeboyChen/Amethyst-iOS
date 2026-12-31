#import <UIKit/UIKit.h>
#import "jni.h"

// The standalone game scene owns the Metal view for the lifetime of the JVM.
static UIView *gameSurface;
void setGameSurface(UIView *surface) { gameSurface = surface; }

@interface SurfaceViewController : UIViewController
+ (UIView *)surface;
@end
@implementation SurfaceViewController
+ (UIView *)surface { return gameSurface; }
@end

@interface MinecraftOptionUtils : NSObject
+ (instancetype)sharedInstance;
@end
@implementation MinecraftOptionUtils
+ (instancetype)sharedInstance { return nil; }
@end

void customNSLog(const char *file, int line, const char *fn, NSString *format, ...) {
    va_list args;
    va_start(args, format);
    NSString *message = [[NSString alloc] initWithFormat:format arguments:args];
    va_end(args);
    fprintf(stderr, "%s\n", message.UTF8String);
}

CGFloat MathUtils_map(CGFloat x, CGFloat a, CGFloat b, CGFloat c, CGFloat d) {
    return c + (x - a) * (d - c) / (b - a);
}

// Clipboard and external navigation are intentionally unavailable in the game bridge.
jstring UIKit_accessClipboard(JNIEnv *env, jint action, jstring src) { return NULL; }
void openLink(UIViewController *vc, NSURL *url) { }

// UIKit owns the observer. Java can switch cursor mode on the render thread.
static void (^grabObserver)(BOOL);
void observeGrab(void (^observer)(BOOL)) {
    NSCAssert(NSThread.isMainThread, @"Bind the surface on the main thread");
    grabObserver = [observer copy];
}

void standaloneGrabChanged(BOOL grabbed) {
    dispatch_async(dispatch_get_main_queue(), ^{
        if (grabObserver) grabObserver(grabbed);
    });
}

// Count successful swaps on the render thread, including periods with no frames.
#import <stdatomic.h>
static atomic_uint submittedFrames;
void standaloneFrameSubmitted(void) {
    atomic_fetch_add_explicit(&submittedFrames, 1, memory_order_relaxed);
}
unsigned int takeSubmittedFrames(void) {
    return atomic_exchange_explicit(&submittedFrames, 0, memory_order_relaxed);
}
