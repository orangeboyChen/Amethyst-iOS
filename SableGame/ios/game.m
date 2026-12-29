#import <UIKit/UIKit.h>
#include <dlfcn.h>
#import "account.h"
int runGame(int, char **, int, char **, const char *, int, char **);
#import "Touch.h"
static NSString *frameSize;

@interface MetalView : UIView
@property(nonatomic, strong) TouchInput *input;
@property(nonatomic, weak) UITouch *primary;
@end

@implementation MetalView
+ (Class)layerClass { return CAMetalLayer.class; }

- (CGPoint)pixel:(UITouch *)touch {
    CGPoint point = [touch locationInView:self];
    return CGPointMake(point.x * self.layer.contentsScale, point.y * self.layer.contentsScale);
}

- (void)touchesBegan:(NSSet<UITouch *> *)touches withEvent:(UIEvent *)event {
    if (self.primary) return;
    self.primary = touches.anyObject;
    [self.input begin:[self pixel:self.primary]];
}

- (void)touchesMoved:(NSSet<UITouch *> *)touches withEvent:(UIEvent *)event {
    if (self.primary && [touches containsObject:self.primary]) [self.input move:[self pixel:self.primary]];
}

- (void)touchesEnded:(NSSet<UITouch *> *)touches withEvent:(UIEvent *)event {
    if (!self.primary || ![touches containsObject:self.primary]) return;
    [self.input end:[self pixel:self.primary]];
    self.primary = nil;
}

- (void)touchesCancelled:(NSSet<UITouch *> *)touches withEvent:(UIEvent *)event {
    if (self.primary && [touches containsObject:self.primary]) [self releaseTouch];
}

- (void)releaseTouch {
    [self.input cancel];
    self.primary = nil;
}

- (void)willMoveToWindow:(UIWindow *)window {
    if (!window) [self releaseTouch];
    [super willMoveToWindow:window];
}
@end
@interface Scene : UIResponder <UIWindowSceneDelegate>
@property(nonatomic,strong) UIWindow *window;
@end
@implementation Scene
- (void)sceneWillResignActive:(UIScene *)scene {
    MetalView *surface = (MetalView *)self.window.rootViewController.view;
    [surface releaseTouch];
}

- (void)scene:(UIScene *)scene willConnectToSession:(UISceneSession *)session options:(UISceneConnectionOptions *)options {
    self.window = [[UIWindow alloc] initWithWindowScene:(UIWindowScene *)scene];
    UIViewController *vc = [UIViewController new];
    UITextView *view = [UITextView new];
    view.editable = NO;
    view.textColor = UIColor.whiteColor;
    view.font = [UIFont monospacedSystemFontOfSize:12 weight:UIFontWeightRegular];
    view.text = @"";
    vc.view = [MetalView new];
    view.frame = vc.view.bounds;
    view.autoresizingMask = UIViewAutoresizingFlexibleWidth | UIViewAutoresizingFlexibleHeight;
    view.userInteractionEnabled = NO;
    view.backgroundColor = UIColor.clearColor;
    [vc.view addSubview:view];
    self.window.rootViewController = vc;
    [self.window makeKeyAndVisible];
    NSString *saved = [NSUserDefaults.standardUserDefaults stringForKey:@"lastServer"] ?: @"";
    NSString *preset = [NSBundle.mainBundle objectForInfoDictionaryKey:@"SableServer"] ?: @"";
    NSString *server = NSProcessInfo.processInfo.environment[@"SABLE_SERVER"];
    if (!server.length) server = saved.length ? saved : preset;
    SableLogin *login = [[SableLogin alloc] initWithServer:server start:^(NSDictionary *profile, NSString *address) {
        if (profile.count) [NSUserDefaults.standardUserDefaults setObject:address forKey:@"lastServer"];
        [self startClient:vc logView:view profile:profile server:address];
    }];
    [vc presentViewController:login animated:NO completion:nil];
}

- (void)startClient:(UIViewController *)vc logView:(UITextView *)view
            profile:(NSDictionary *)profile server:(NSString *)server {
    NSString *root = NSBundle.mainBundle.bundlePath;
    void *bridge = dlopen([root stringByAppendingPathComponent:@"AngelAuraAmethyst"].fileSystemRepresentation, RTLD_GLOBAL | RTLD_LAZY);
    if (!bridge) { view.text = @(dlerror()); return; }
    void (*setSurface)(UIView *) = dlsym(bridge, "setGameSurface");
    if (!setSurface) { view.text = @"Missing Metal surface bridge"; return; }
    setSurface(vc.view);
    void (*resize)(int,int) = dlsym(bridge, "CallbackBridge_nativeSendScreenSize");
    Cursor cursor = dlsym(bridge, "CallbackBridge_nativeSendCursorPos");
    Button button = dlsym(bridge, "CallbackBridge_nativeSendMouseButton");
    Key key = dlsym(bridge, "CallbackBridge_nativeSendKey");
    ObserveGrab observe = dlsym(bridge, "observeGrab");
    if (!resize || !cursor || !button || !key || !observe) { view.text = @"GLFW bridge unavailable"; return; }
    MetalView *metal = (MetalView *)vc.view;
    metal.input = [[TouchInput alloc] initWithCursor:cursor button:button key:key];
    UIButton *pause = [UIButton buttonWithConfiguration:UIButtonConfiguration.grayButtonConfiguration primaryAction:nil];
    [pause setImage:[UIImage systemImageNamed:@"pause.fill"] forState:UIControlStateNormal];
    pause.accessibilityLabel = @"暂停游戏";
    pause.hidden = YES;
    pause.translatesAutoresizingMaskIntoConstraints = NO;
    [metal addSubview:pause];
    [NSLayoutConstraint activateConstraints:@[
        [pause.topAnchor constraintEqualToAnchor:metal.safeAreaLayoutGuide.topAnchor constant:6],
        [pause.centerXAnchor constraintEqualToAnchor:metal.centerXAnchor],
        [pause.widthAnchor constraintGreaterThanOrEqualToConstant:44],
        [pause.heightAnchor constraintGreaterThanOrEqualToConstant:44]
    ]];
    __weak MetalView *weakMetal = metal;
    [pause addAction:[UIAction actionWithHandler:^(UIAction *action) {
        [weakMetal.input escape];
    }] forControlEvents:UIControlEventTouchUpInside];
    observe(^(BOOL grabbed) {
        MetalView *surface = weakMetal;
        if (!surface || surface.input.grabbed == grabbed) return;
        [surface releaseTouch];
        [surface.input setGrabbed:grabbed];
        pause.hidden = !grabbed;
    });
    vc.view.layer.contentsScale = 1;
    CGSize size = vc.view.bounds.size;
    int w = (int)size.width & ~1, h = (int)size.height & ~1;
    resize(w,h);
    frameSize = [NSString stringWithFormat:@"%dx%d",w,h];
    NSString *work = [NSHomeDirectory() stringByAppendingPathComponent:@"Documents"];
    NSString *log = [work stringByAppendingPathComponent:@"game.log"];
    freopen(log.fileSystemRepresentation,"w",stdout);
    freopen(log.fileSystemRepresentation,"a",stderr);
    setbuf(stdout,NULL);
    chdir(work.fileSystemRepresentation);
    NSFileManager *fm = NSFileManager.defaultManager;
    [fm createDirectoryAtPath:@"assets" withIntermediateDirectories:YES attributes:NULL error:NULL];
    [fm createDirectoryAtPath:@"config" withIntermediateDirectories:YES attributes:NULL error:NULL];
    if (![fm fileExistsAtPath:@"config/fml.toml"]) {
        [@"earlyWindowControl = false\n" writeToFile:@"config/fml.toml" atomically:YES encoding:NSUTF8StringEncoding error:NULL];
    }
    if (![fm fileExistsAtPath:@"mods"]) [fm copyItemAtPath:[root stringByAppendingPathComponent:@"mods"] toPath:@"mods" error:NULL];
    if ([NSProcessInfo.processInfo.arguments containsObject:@"--voice-test"]) {
        [fm createDirectoryAtPath:@"config/voicechat" withIntermediateDirectories:YES attributes:NULL error:NULL];
        NSError *error = nil;
        NSString *profile = [root stringByAppendingPathComponent:@"voicechat-client.properties"];
        NSData *settings = [NSData dataWithContentsOfFile:profile];
        if (![settings writeToFile:@"config/voicechat/voicechat-client.properties" options:NSDataWritingAtomic error:&error]) {
            view.text = error.localizedDescription ?: @"无法写入静音配置";
            return;
        }
        if (![fm fileExistsAtPath:@"mods/voicechat-neoforge-1.21.1-2.6.22.jar"]) {
            [fm copyItemAtPath:[root stringByAppendingPathComponent:@"voice.jar"]
                        toPath:@"mods/voicechat-neoforge-1.21.1-2.6.22.jar" error:&error];
            if (error) { view.text = error.localizedDescription; return; }
        }
    }
    [@"version:3955\nonboardAccessibility:false\nsoundCategory_master:0.0\n" writeToFile:@"options.txt" atomically:YES encoding:NSUTF8StringEncoding error:NULL];
    UIActivityIndicatorView *loading = [[UIActivityIndicatorView alloc] initWithActivityIndicatorStyle:UIActivityIndicatorViewStyleLarge];
    loading.center = metal.center;
    loading.autoresizingMask = UIViewAutoresizingFlexibleLeftMargin | UIViewAutoresizingFlexibleRightMargin |
                               UIViewAutoresizingFlexibleTopMargin | UIViewAutoresizingFlexibleBottomMargin;
    [metal addSubview:loading];
    [loading startAnimating];
    [NSTimer scheduledTimerWithTimeInterval:1 repeats:YES block:^(NSTimer *timer){
        NSString *s = [NSString stringWithContentsOfFile:log encoding:NSUTF8StringEncoding error:NULL];
        if ([s containsString:@"OpenGL Renderer:"]) {
            [loading removeFromSuperview];
            view.hidden = YES;
            [timer invalidate];
        }
        if ([s containsString:@"JVM returned"] || [s containsString:@"Invalid game launch profile"]) {
            [loading removeFromSuperview];
            view.text = @"启动失败";
            [timer invalidate];
        }
    }];
    dispatch_async(dispatch_get_global_queue(QOS_CLASS_USER_INITIATED,0), ^{
        NSString *config = [NSString stringWithContentsOfFile:[root stringByAppendingPathComponent:@"launch.json"] encoding:NSUTF8StringEncoding error:NULL];
        config = [[config stringByReplacingOccurrencesOfString:@"@APP" withString:root] stringByReplacingOccurrencesOfString:@"@WORK" withString:work];
        config = [config stringByReplacingOccurrencesOfString:@"844x390" withString:frameSize];
        NSArray *a = [NSJSONSerialization JSONObjectWithData:[config dataUsingEncoding:NSUTF8StringEncoding] options:0 error:NULL];
        if (!a || a.count != 3 || [a[0] count] > 122 || [a[2] count] > 112) {
            fprintf(stderr, "Invalid game launch profile\n");
            return;
        }
        NSMutableArray *params = [a[2] mutableCopy];
        if (!server.length || !profile.count) return;
        NSDictionary *identity = profile;
        for (NSString *key in @[@"--username", @"--uuid", @"--accessToken", @"--userType"]) {
            if (![identity[key] length]) return;
            [params addObjectsFromArray:@[key,identity[key]]];
        }
        a = @[a[0],a[1],params];
        if (server.length) {
            NSArray *quickPlay = [a[2] arrayByAddingObjectsFromArray:@[@"--quickPlayMultiplayer",server]];
            a = @[a[0],a[1],quickPlay];
        }
        setenv("RENDERER","libtinygl4angle.dylib",1);
        setenv("BUNDLE_PATH",root.UTF8String,1);
        setenv("AME_HOME",work.UTF8String,1);
        NSString *home = [root stringByAppendingPathComponent:@"java-21-openjdk"];
        char *args[] = {"java",(char*)home.UTF8String,"",""};
        char *flags[128], *game[128];
        for (NSArray *items in @[a[0],a[2]]) {
            char **dest = items==a[0] ? flags : game;
            for (NSString *item in items) *dest++ = (char*)item.UTF8String;
        }
        int rc=runGame(4,args,(int)[a[0] count],flags,[a[1] UTF8String],(int)[a[2] count],game);
        fprintf(stderr,"JVM returned %d\n",rc);
    });
}
@end
@interface App : UIResponder <UIApplicationDelegate>
@end
@implementation App
@end
int main(int argc,char **argv) {
    @autoreleasepool { return UIApplicationMain(argc,argv,nil,NSStringFromClass(App.class)); }
}
