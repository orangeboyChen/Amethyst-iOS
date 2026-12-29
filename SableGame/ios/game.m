#import <UIKit/UIKit.h>
#include <dlfcn.h>
#import "account.h"
int runGame(int, char **, int, char **, const char *, int, char **);
typedef void (*Cursor)(char, CGFloat, CGFloat);
typedef void (*Button)(int, int, int);
static Cursor moveCursor;
static Button mouseButton;
static NSString *frameSize;

@interface MetalView : UIView
@end
@implementation MetalView
+ (Class)layerClass { return CAMetalLayer.class; }
- (void)touchesBegan:(NSSet<UITouch *> *)touches withEvent:(UIEvent *)event {
    if (!moveCursor || !mouseButton) return;
    CGPoint point = [touches.anyObject locationInView:self];
    moveCursor(0, point.x * self.layer.contentsScale, point.y * self.layer.contentsScale);
    mouseButton(0, 1, 0);
}
- (void)touchesEnded:(NSSet<UITouch *> *)touches withEvent:(UIEvent *)event {
    if (mouseButton) mouseButton(0, 0, 0);
}
- (void)touchesCancelled:(NSSet<UITouch *> *)touches withEvent:(UIEvent *)event {
    [self touchesEnded:touches withEvent:event];
}
@end
@interface Scene : UIResponder <UIWindowSceneDelegate>
@property(nonatomic,strong) UIWindow *window;
@end
@implementation Scene
- (void)scene:(UIScene *)scene willConnectToSession:(UISceneSession *)session options:(UISceneConnectionOptions *)options {
    self.window = [[UIWindow alloc] initWithWindowScene:(UIWindowScene *)scene];
    UIViewController *vc = [UIViewController new];
    UITextView *view = [UITextView new];
    view.editable = NO;
    view.textColor = UIColor.whiteColor;
    view.font = [UIFont monospacedSystemFontOfSize:12 weight:UIFontWeightRegular];
    view.text = @"Minecraft 1.21.1 · NeoForge 21.1.267";
    vc.view = [MetalView new];
    view.frame = vc.view.bounds;
    view.autoresizingMask = UIViewAutoresizingFlexibleWidth | UIViewAutoresizingFlexibleHeight;
    view.userInteractionEnabled = NO;
    view.backgroundColor = UIColor.clearColor;
    [vc.view addSubview:view];
    self.window.rootViewController = vc;
    [self.window makeKeyAndVisible];
    NSString *saved = [NSUserDefaults.standardUserDefaults stringForKey:@"lastServer"] ?: @"";
    NSString *server = NSProcessInfo.processInfo.environment[@"SABLE_SERVER"] ?: saved;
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
    moveCursor = dlsym(bridge,"CallbackBridge_nativeSendCursorPos");
    mouseButton = dlsym(bridge,"CallbackBridge_nativeSendMouseButton");
    if (!resize || !moveCursor || !mouseButton) { view.text = @"GLFW bridge unavailable"; return; }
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
    [NSTimer scheduledTimerWithTimeInterval:1 repeats:YES block:^(NSTimer *timer){
        NSString *s = [NSString stringWithContentsOfFile:log encoding:NSUTF8StringEncoding error:NULL];
        if ([s containsString:@"OpenGL Renderer:"]) {
            view.hidden = YES;
            [timer invalidate];
        }
        if (s.length) view.text = [s substringFromIndex:MAX((NSInteger)s.length-1400,0)];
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
        NSDictionary *identity = profile.count ? profile : @{
            @"--username": @"SableProbe", @"--uuid": @"00000000000040008000000000000001",
            @"--accessToken": @"offline", @"--userType": @"legacy"
        };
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
