#import "LaunchProgress.h"
#import "../Account/LoginView.h"
#import "../Rendering/GameViewController.h"
#import "../Rendering/MetalView.h"
#import "../Runtime/JavaRuntime.h"
#import "../../../Natives/glfw_keycodes.h"
#import <AVFAudio/AVAudioSession.h>
#include <dlfcn.h>

// LWJGL owns the OpenAL context and opens the framework lazily. Never load a
// second copy, open a device, or keep a pointer across a game sound reload.
static void pauseGameOutput(BOOL pause) {
    NSString *path = [NSBundle.mainBundle.privateFrameworksPath stringByAppendingPathComponent:@"libopenal.framework/libopenal"];
    void *library = dlopen(path.fileSystemRepresentation, RTLD_NOLOAD | RTLD_LAZY);
    if (!library) return;
    void *(*current)(void) = dlsym(library, "alcGetCurrentContext");
    void *(*deviceFor)(void *) = dlsym(library, "alcGetContextsDevice");
    void (*change)(void *) = dlsym(library, pause ? "alcDevicePauseSOFT" : "alcDeviceResumeSOFT");
    void *context = current ? current() : NULL;
    void *device = context && deviceFor ? deviceFor(context) : NULL;
    if (device && change) change(device);
    dlclose(library);
}

@interface Scene : UIResponder <UIWindowSceneDelegate>
@property(nonatomic,strong) UIWindow *window;
@property(nonatomic) BOOL gameAudioEnabled;
@property(nonatomic) BOOL gameAudioActive;
@end
@implementation Scene
- (void)resumeGameAudio {
    if (!self.gameAudioEnabled || self.gameAudioActive ||
        self.window.windowScene.activationState != UISceneActivationStateForegroundActive) return;
    AVAudioSession *session = AVAudioSession.sharedInstance;
    NSError *error = nil;
    // Game output is audible with the Ring/Silent switch set to silent.
    // Leave other apps playing and never request a microphone or change volume.
    if (![session setCategory:AVAudioSessionCategoryPlayback mode:AVAudioSessionModeDefault
                  options:AVAudioSessionCategoryOptionMixWithOthers error:&error] ||
        ![session setActive:YES error:&error]) {
        fprintf(stderr, "[Audio] activation failed: %s\n", error.localizedDescription.UTF8String);
        return;
    }
    self.gameAudioActive = YES;
    pauseGameOutput(NO);
    fprintf(stderr, "[Audio] playback active, output=%s\n",
            session.currentRoute.outputs.firstObject.portType.UTF8String ?: "unavailable");
}

- (void)pauseGameAudio {
    if (!self.gameAudioActive) return;
    self.gameAudioActive = NO;
    pauseGameOutput(YES);
}

- (void)audioSessionChanged:(NSNotification *)note {
    if (!NSThread.isMainThread) {
        dispatch_async(dispatch_get_main_queue(), ^{ [self audioSessionChanged:note]; });
        return;
    }
    if (!self.gameAudioEnabled) return;
#if __IPHONE_OS_VERSION_MAX_ALLOWED >= 270000
    if (@available(iOS 27.0, *)) {
        if ([note.name isEqualToString:AVAudioSessionDidBecomeInactiveNotification]) {
            AVAudioSessionDeactivationContext *info = note.userInfo[AVAudioSessionDeactivationContextKey];
            if (info.source == AVAudioSessionDeactivationSourceSystem) [self pauseGameAudio];
        } else {
            AVAudioSessionResumptionContext *info = note.userInfo[AVAudioSessionResumptionContextKey];
            if (info.recommendation == AVAudioSessionResumptionRecommendationShouldResume) [self resumeGameAudio];
        }
        return;
    }
#endif
    if ([note.userInfo[AVAudioSessionInterruptionTypeKey] unsignedIntegerValue] == AVAudioSessionInterruptionTypeBegan) {
        [self pauseGameAudio];
    } else if ([note.userInfo[AVAudioSessionInterruptionOptionKey] unsignedIntegerValue] &
               AVAudioSessionInterruptionOptionShouldResume) {
        [self resumeGameAudio];
    }
}

- (void)beginGameAudio {
    self.gameAudioEnabled = YES;
    NSNotificationCenter *center = NSNotificationCenter.defaultCenter;
    AVAudioSession *session = AVAudioSession.sharedInstance;
#if __IPHONE_OS_VERSION_MAX_ALLOWED >= 270000
    if (@available(iOS 27.0, *)) {
        [center addObserver:self selector:@selector(audioSessionChanged:)
                       name:AVAudioSessionDidBecomeInactiveNotification object:session];
        [center addObserver:self selector:@selector(audioSessionChanged:)
                       name:AVAudioSessionResumptionRecommendationNotification object:session];
    } else
#endif
    {
        [center addObserver:self selector:@selector(audioSessionChanged:)
                       name:AVAudioSessionInterruptionNotification object:session];
    }
    [self resumeGameAudio];
}

- (void)deactivateGameAudio {
    if (!self.gameAudioActive) return;
    [self pauseGameAudio];
    NSError *error = nil;
    if (![AVAudioSession.sharedInstance setActive:NO error:&error])
        fprintf(stderr, "[Audio] deactivation failed: %s\n", error.localizedDescription.UTF8String);
}

- (void)sceneDidEnterBackground:(UIScene *)scene {
    [self deactivateGameAudio];
}

- (void)sceneDidBecomeActive:(UIScene *)scene {
    [self resumeGameAudio];
}

- (void)sceneWillResignActive:(UIScene *)scene {
    MetalView *surface = ((GameViewController *)self.window.rootViewController).surface;
    [surface releaseTouch];
    [surface clearPhysicalInput];
}

- (void)scene:(UIScene *)scene willConnectToSession:(UISceneSession *)session options:(UISceneConnectionOptions *)options {
    self.window = [[UIWindow alloc] initWithWindowScene:(UIWindowScene *)scene];
    GameViewController *vc = [GameViewController new];
    UITextView *view = [UITextView new];
    view.editable = NO;
    view.textColor = UIColor.whiteColor;
    view.font = [UIFont monospacedSystemFontOfSize:12 weight:UIFontWeightRegular];
    view.text = @"";
    vc.view.backgroundColor = UIColor.blackColor;
    vc.surface = [MetalView new];
    [vc.view addSubview:vc.surface];
    view.frame = vc.surface.bounds;
    view.autoresizingMask = UIViewAutoresizingFlexibleWidth | UIViewAutoresizingFlexibleHeight;
    view.userInteractionEnabled = NO;
    view.backgroundColor = UIColor.clearColor;
    [vc.surface addSubview:view];
    self.window.rootViewController = vc;
    [self.window makeKeyAndVisible];
    [vc.view layoutIfNeeded];
    vc.surface.frame = vc.view.bounds;
    vc.surface.autoresizingMask = UIViewAutoresizingFlexibleWidth | UIViewAutoresizingFlexibleHeight;
    view.frame = vc.surface.bounds;
    // Older versions could cache a test endpoint supplied by the launcher.
    [NSUserDefaults.standardUserDefaults removeObjectForKey:@"lastServer"];
    HomelabLogin *login = [[HomelabLogin alloc] initWithStart:^(NSDictionary *profile, NSString *address) {
        [self startClient:vc logView:view profile:profile server:address];
    }];
    [vc presentViewController:login animated:NO completion:nil];
}

- (void)startClient:(GameViewController *)vc logView:(UITextView *)view
            profile:(NSDictionary *)profile server:(NSString *)server {
    CFTimeInterval launchTime = CACurrentMediaTime();
    __block BOOL recordedWorldInput = NO;
    NSString *root = NSBundle.mainBundle.bundlePath;
    void *bridge = dlopen([root stringByAppendingPathComponent:@"Frameworks/HomelabBridge.framework/HomelabBridge"].fileSystemRepresentation, RTLD_GLOBAL | RTLD_LAZY);
    if (!bridge) { view.text = @(dlerror()); return; }
    void (*setSurface)(UIView *) = dlsym(bridge, "setGameSurface");
    if (!setSurface) { view.text = @"Missing Metal surface bridge"; return; }
    setSurface(vc.surface);
    void (*resize)(int,int) = dlsym(bridge, "CallbackBridge_nativeSendScreenSize");
    Cursor cursor = dlsym(bridge, "CallbackBridge_nativeSendCursorPos");
    Button button = dlsym(bridge, "CallbackBridge_nativeSendMouseButton");
    Key key = dlsym(bridge, "CallbackBridge_nativeSendKey");
    ObserveGrab observe = dlsym(bridge, "observeGrab");
    if (!resize || !cursor || !button || !key || !observe) { view.text = @"GLFW bridge unavailable"; return; }
    MetalView *metal = vc.surface;
    metal.input = [[TouchInput alloc] initWithCursor:cursor button:button key:key];
    metal.input.scroll = dlsym(bridge, "CallbackBridge_nativeSendScroll");
    metal.controller = (GameViewController *)vc;
    [metal setupFPS:dlsym(bridge, "takeSubmittedFrames")];
    [metal setupDevices];
    metal.multipleTouchEnabled = YES;
    metal.controls = [[GameControls alloc] initOnView:metal input:metal.input];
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
    UIButton *chat = [UIButton buttonWithConfiguration:UIButtonConfiguration.grayButtonConfiguration
                                   primaryAction:[UIAction actionWithHandler:^(UIAction *action) {
        key(GLFW_KEY_T, 0, 1, 0);
        key(GLFW_KEY_T, 0, 0, 0);
    }]];
    [chat setImage:[UIImage systemImageNamed:@"keyboard"] forState:UIControlStateNormal];
    chat.accessibilityLabel = @"聊天键盘";
    chat.hidden = YES;
    chat.translatesAutoresizingMaskIntoConstraints = NO;
    [metal addSubview:chat];
    [NSLayoutConstraint activateConstraints:@[
        [chat.leadingAnchor constraintEqualToAnchor:pause.trailingAnchor constant:8],
        [chat.centerYAnchor constraintEqualToAnchor:pause.centerYAnchor],
        [chat.widthAnchor constraintGreaterThanOrEqualToConstant:44],
        [chat.heightAnchor constraintGreaterThanOrEqualToConstant:44]
    ]];
    __weak MetalView *weakMetal = metal;
    [pause addAction:[UIAction actionWithHandler:^(UIAction *action) {
        [weakMetal.input escape];
    }] forControlEvents:UIControlEventTouchUpInside];
    NSInteger hz = metal.window.screen.maximumFramesPerSecond;
    NSString *refreshRate = @(hz > 0 ? hz : 60).stringValue;
    [metal updateDrawable:resize];
    int w = (int)metal.gameSize.width;
    int h = (int)metal.gameSize.height;
    NSString *frameSize = [NSString stringWithFormat:@"%dx%d", w, h];
    observe(^(BOOL grabbed) {
        MetalView *surface = weakMetal;
        if (!surface || surface.input.grabbed == grabbed) return;
        [surface releaseTouch];
        [surface clearPhysicalInput];
        [surface.input setGrabbed:grabbed];
        if (grabbed && !recordedWorldInput) {
            recordedWorldInput = YES;
            fprintf(stderr, "[HOMELAB] first cursor grab after %.3f s\n", CACurrentMediaTime() - launchTime);
        }
        CGRect viewport = surface.controller.view.bounds;
        if (grabbed) {
            viewport.size.height -= MAX(24, surface.controller.view.safeAreaInsets.bottom);
        }
        surface.frame = viewport;
        [surface updateDrawable:resize];
        surface.controller.lockPointer = grabbed;
        [surface.controller setNeedsUpdateOfPrefersPointerLocked];
        [surface.controls setPlaying:grabbed];
        // Escape also backs out of a submenu when the cursor is released.
        chat.hidden = !grabbed;
        pause.hidden = NO;
        [pause setImage:[UIImage systemImageNamed:grabbed ? @"pause.fill" : @"arrow.uturn.backward"] forState:UIControlStateNormal];
        pause.accessibilityLabel = grabbed ? @"暂停游戏" : @"返回";
    });
    NSString *work = [NSHomeDirectory() stringByAppendingPathComponent:@"Documents"];
    NSString *log = [work stringByAppendingPathComponent:@"game.log"];
    [NSData.data writeToFile:log atomically:YES];
    freopen(log.fileSystemRepresentation,"a",stdout);
    freopen(log.fileSystemRepresentation,"a",stderr);
    setbuf(stdout,NULL);
    setbuf(stderr,NULL);
    chdir(work.fileSystemRepresentation);
    NSFileManager *fm = NSFileManager.defaultManager;
    [fm createDirectoryAtPath:@"assets" withIntermediateDirectories:YES attributes:NULL error:NULL];
    [fm createDirectoryAtPath:@"config" withIntermediateDirectories:YES attributes:NULL error:NULL];
    if (![fm fileExistsAtPath:@"config/fml.toml"]) {
        [@"earlyWindowControl = false\n" writeToFile:@"config/fml.toml" atomically:YES encoding:NSUTF8StringEncoding error:NULL];
    }
    if (![fm fileExistsAtPath:@"mods"]) [fm copyItemAtPath:[root stringByAppendingPathComponent:@"mods"] toPath:@"mods" error:NULL];
    // Existing profiles already have a mods directory. Update only our bundled client mod.
    NSString *perfPath = @"mods/homelabclientperf.jar";
    NSData *perf = [NSData dataWithContentsOfFile:[root stringByAppendingPathComponent:@"homelabclientperf.jar"]];
    if (!perf || (![perf isEqualToData:[NSData dataWithContentsOfFile:perfPath]] &&
                  ![perf writeToFile:perfPath options:NSDataWritingAtomic error:NULL])) {
        view.text = @"无法安装客户端性能模组";
        return;
    }
    BOOL voiceTest = [NSProcessInfo.processInfo.arguments containsObject:@"--voice-test"];
    if (voiceTest) {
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
    // Seed the first launch only. Keep the player's in-game performance settings on relaunch.
    if (![fm fileExistsAtPath:@"options.txt"]) {
        NSString *defaults = @"version:3955\nonboardAccessibility:false\n"
                             @"soundCategory_master:0.4\nsoundCategory_music:0.0\n"
                             @"renderClouds:\"false\"\ngraphicsMode:0\nrenderDistance:3\n"
                             @"particles:2\nentityShadows:false\nbiomeBlendRadius:0\nmipmapLevels:0\n";
        [defaults writeToFile:@"options.txt" atomically:YES encoding:NSUTF8StringEncoding error:NULL];
    }
    view.hidden = YES;
    LaunchProgress *progress = [[LaunchProgress alloc] initWithFrame:metal.bounds];
    [metal addSubview:progress];
    [progress follow:log];
    dispatch_async(dispatch_get_global_queue(QOS_CLASS_USER_INITIATED,0), ^{
        NSString *config = [NSString stringWithContentsOfFile:[root stringByAppendingPathComponent:@"launch.json"] encoding:NSUTF8StringEncoding error:NULL];
        config = [[config stringByReplacingOccurrencesOfString:@"@APP" withString:root] stringByReplacingOccurrencesOfString:@"@WORK" withString:work];
        config = [config stringByReplacingOccurrencesOfString:@"-DUIScreen.maximumFramesPerSecond=60"
                                              withString:[@"-DUIScreen.maximumFramesPerSecond=" stringByAppendingString:refreshRate]];
        config = [config stringByReplacingOccurrencesOfString:@"844x390" withString:frameSize];
        NSArray *a = [NSJSONSerialization JSONObjectWithData:[config dataUsingEncoding:NSUTF8StringEncoding] options:0 error:NULL];
        if (!a || a.count != 3 || [a[0] count] > 120 || [a[2] count] > 112) {
            fprintf(stderr, "Invalid game launch profile\n");
            return;
        }
        if (voiceTest) {
            a = @[[a[0] arrayByAddingObject:@"-Dhomelab.voiceTest=true"], a[1], a[2]];
        }
        NSMutableArray *params = [a[2] mutableCopy];
        // Give the initial NeoForge window the same size as the framebuffer,
        // even when it is created after the first GLFW event pump.
        [params addObjectsFromArray:@[@"--width", @(w).stringValue, @"--height", @(h).stringValue]];
        if (!server.length || !profile.count) {
            fprintf(stderr,"Invalid game launch profile\n");
            return;
        }
        NSDictionary *identity = profile;
        for (NSString *key in @[@"--username", @"--uuid", @"--accessToken", @"--userType"]) {
            if (![identity[key] length]) {
                fprintf(stderr,"Invalid game launch profile\n");
                return;
            }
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
        NSString *home = [root stringByAppendingPathComponent:@"lib"];
        char *args[] = {"java",(char*)home.UTF8String,"",""};
        char *flags[128], *game[128];
        for (NSArray *items in @[a[0],a[2]]) {
            char **dest = items==a[0] ? flags : game;
            for (NSString *item in items) *dest++ = (char*)item.UTF8String;
        }
        if (!voiceTest) dispatch_sync(dispatch_get_main_queue(), ^{ [self beginGameAudio]; });
        int rc=runGame(4,args,(int)[a[0] count],flags,[a[1] UTF8String],(int)[a[2] count],game);
        if (!voiceTest) dispatch_async(dispatch_get_main_queue(), ^{
            self.gameAudioEnabled = NO;
            [NSNotificationCenter.defaultCenter removeObserver:self name:nil object:AVAudioSession.sharedInstance];
            [self deactivateGameAudio];
        });
        fprintf(stderr,"JVM returned %d\n",rc);
    });
}
@end
