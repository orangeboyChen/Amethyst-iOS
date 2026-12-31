#import "LaunchProgress.h"
#import <QuartzCore/QuartzCore.h>

// Milestones are based on completed game work. The clock keeps running even
// when Zero spends a long time in a single mod and there are no new log lines.
@implementation LaunchProgress {
    UILabel *_step;
    UILabel *_clock;
    UILabel *_detail;
    UIProgressView *_bar;
    NSTimer *_timer;
    double _start;
    NSUInteger _stage;
    NSFileHandle *_file;
    NSData *_tail;
}

- (instancetype)initWithFrame:(CGRect)frame {
    if (!(self = [super initWithFrame:frame])) return nil;
    self.autoresizingMask = UIViewAutoresizingFlexibleWidth | UIViewAutoresizingFlexibleHeight;
    self.backgroundColor = [UIColor colorWithRed:0.052 green:0.072 blue:0.094 alpha:1];
    UIColor *lime = [UIColor colorWithRed:0.55 green:0.86 blue:0.39 alpha:1];
    UILabel *title = [UILabel new];
    title.font = [UIFont systemFontOfSize:25 weight:UIFontWeightBold];
    title.textColor = UIColor.whiteColor;
    title.text = @"正在启动 Minecraft";
    _bar = [[UIProgressView alloc] initWithProgressViewStyle:UIProgressViewStyleDefault];
    _bar.progressTintColor = lime;
    _bar.trackTintColor = [UIColor colorWithWhite:1 alpha:0.16];
    _bar.accessibilityLabel = @"启动进度";
    [_bar.heightAnchor constraintEqualToConstant:6].active = YES;
    _step = [UILabel new];
    _step.font = [UIFont systemFontOfSize:15 weight:UIFontWeightMedium];
    _step.textColor = [UIColor colorWithWhite:1 alpha:0.9];
    _step.adjustsFontSizeToFitWidth = YES;
    _clock = [UILabel new];
    _clock.font = [UIFont monospacedDigitSystemFontOfSize:15 weight:UIFontWeightMedium];
    _clock.textColor = lime;
    _detail = [UILabel new];
    _detail.font = [UIFont systemFontOfSize:14 weight:UIFontWeightRegular];
    _detail.textColor = [UIColor colorWithWhite:1 alpha:0.72];
    _detail.lineBreakMode = NSLineBreakByTruncatingTail;
    _detail.accessibilityIdentifier = @"launch.detail";
    [_detail setContentCompressionResistancePriority:UILayoutPriorityDefaultLow forAxis:UILayoutConstraintAxisHorizontal];
    UIStackView *row = [[UIStackView alloc] initWithArrangedSubviews:@[_step, _clock]];
    row.spacing = 12;
    UIStackView *stack = [[UIStackView alloc] initWithArrangedSubviews:@[title, _bar, row, _detail]];
    stack.axis = UILayoutConstraintAxisVertical;
    stack.spacing = 15;
    [stack setCustomSpacing:24 afterView:title];
    [stack setCustomSpacing:6 afterView:row];
    stack.translatesAutoresizingMaskIntoConstraints = NO;
    [self addSubview:stack];
    NSLayoutConstraint *preferred = [stack.widthAnchor constraintEqualToAnchor:self.safeAreaLayoutGuide.widthAnchor multiplier:0.62];
    preferred.priority = UILayoutPriorityDefaultHigh;
    [NSLayoutConstraint activateConstraints:@[
        [stack.centerXAnchor constraintEqualToAnchor:self.safeAreaLayoutGuide.centerXAnchor],
        [stack.centerYAnchor constraintEqualToAnchor:self.safeAreaLayoutGuide.centerYAnchor],
        preferred,
        [stack.widthAnchor constraintLessThanOrEqualToConstant:660]
    ]];
    self.userInteractionEnabled = NO;
    return self;
}

- (void)stage:(NSUInteger)next detail:(NSString *)detail {
    if (next < _stage) return;
    if (next > _stage) {
        NSArray *stages = @[@"准备游戏文件", @"启动 Java", @"加载 NeoForge", @"初始化客户端",
                            @"加载模组", @"加载模型与纹理", @"准备进入游戏"];
        _stage = next;
        _step.text = [NSString stringWithFormat:@"%lu / %lu   %@", (unsigned long)next,
            (unsigned long)stages.count, stages[next - 1]];
        [_bar setProgress:(float)next / (stages.count + 1) animated:next > 1];
        _bar.accessibilityValue = _step.text;
    }
    _detail.text = detail;
}

- (void)task:(NSString *)task {
    // The loader can continue client setup in parallel with resource reload.
    // Do not let late worker messages overwrite the resource stage.
    if (_stage > 5) return;
    NSArray<NSString *> *parts = [task componentsSeparatedByString:@"|"];
    NSDictionary *actions = @{
        @"Mod Construction": @"初始化模组", @"Registry initialization": @"初始化注册表",
        @"Registration events": @"注册游戏内容", @"Config loading": @"读取配置",
        @"Common setup": @"通用设置", @"Sided setup": @"客户端设置",
        @"Enqueue IMC": @"准备模组通信", @"Process IMC": @"处理模组通信",
        @"done": @"完成模组初始化"
    };
    NSString *phase = [parts.firstObject stringByReplacingOccurrencesOfString:@": Deferred Queue" withString:@""];
    NSString *action = actions[phase];
    if (!action) return;
    NSString *name = parts.count == 2 ? parts.lastObject : nil;
    if (name.length && name.length <= 120 &&
        [name rangeOfCharacterFromSet:NSCharacterSet.controlCharacterSet].location == NSNotFound) {
        action = [NSString stringWithFormat:@"%@ · %@", action, name];
    }
    [self stage:5 detail:action];
}

- (void)line:(NSString *)line {
    if ([line containsString:@"JVM returned"] || [line containsString:@"Invalid game launch profile"] ||
        [line containsString:@"#@!@# Game crashed"] || [line containsString:@"A fatal error has been detected"]) {
        [self finish];
        _step.text = @"启动失败，请查看 game.log";
        _detail.text = nil;
        return;
    }
    if ([line containsString:@"[HOMELAB] interactive"] || [line containsString:@"ConnectScreen]: Connecting to "] ||
        [line containsString:@"AdvancementTree]: Loaded "] || [line containsString:@"[HOMELAB] disconnected"]) {
        [self removeFromSuperview];
        return;
    }
    NSString *prefix = @"[LaunchTask] ";
    if ([line hasPrefix:prefix]) {
        [self task:[line substringFromIndex:prefix.length]];
        return;
    }
    // Match known milestones only. Never display arbitrary game log lines,
    // launch arguments, paths or login information.
    static NSArray *events;
    static dispatch_once_t once;
    dispatch_once(&once, ^{
        events = @[
            @[@"Starting OpenJDK Mobile Zero", @2, @"创建 Java 虚拟机"],
            @[@"Java VM initialized", @3, @"启动模组加载器"],
            @[@"ModLauncher ", @3, @"查找模组和依赖库"],
            @[@"Found mod file ", @3, @"扫描模组文件"],
            @[@"JarInJarDependencyLocator", @3, @"解析模组依赖"],
            @[@"Compatibility level set to", @3, @"准备 Mixin"],
            @[@"Launching target", @4, @"加载 Minecraft 客户端"],
            @[@"Initializing MixinExtras", @4, @"应用模组扩展"],
            @[@"Datafixer optimizations took", @4, @"初始化方块与物品"],
            @[@"[HOMELAB] preloaded shapes=", @4, @"准备方块状态与碰撞形状"],
            @[@"Backend library: LWJGL", @4, @"创建渲染窗口"],
            @[@"OpenGL Renderer:", @5, @"准备模组运行环境"],
            @[@"[HOMELAB] shape hits=", @5, @"更新方块形状缓存"],
            @[@"Reloading ResourceManager:", @6, @"读取资源包"],
            @[@"[UnihexProvider]: Found unifont", @6, @"加载字体和纹理"],
            @[@"[HOMELAB] model batches=", @6, @"解析方块模型与依赖"],
            @[@"[HOMELAB] reused multipart parents=", @6, @"生成方块与物品模型"],
            @[@"[HOMELAB] multipart reused=", @6, @"整理模型缓存"],
            @[@"[HOMELAB] quads loaded=", @6, @"准备渲染资源"],
            @[@"Sound engine started", @7, @"准备游戏画面"],
            @[@"[TextureAtlas]: Created:", @7, @"上传纹理图集"]
        ];
    });
    for (NSArray *event in events) {
        if ([line containsString:event[0]]) {
            [self stage:[event[1] unsignedIntegerValue] detail:event[2]];
            break;
        }
    }
}

- (void)update {
    @autoreleasepool {
        NSInteger seconds = (NSInteger)(CACurrentMediaTime() - _start);
        _clock.text = [NSString stringWithFormat:@"%02ld:%02ld", (long)seconds / 60, (long)seconds % 60];
        if (!_stage) [self stage:1 detail:@"读取启动配置"];
        NSData *data = [_file readDataOfLength:65536];
        if (!data.length) return;
        NSMutableData *window = [_tail mutableCopy] ?: [NSMutableData data];
        [window appendData:data];
        const unsigned char *bytes = window.bytes;
        NSUInteger start = 0;
        for (NSUInteger i = 0; i < window.length; i++) {
            if (bytes[i] != '\n') continue;
            NSString *line = [[NSString alloc] initWithBytes:bytes+start length:i-start encoding:NSUTF8StringEncoding];
            if (line.length) [self line:line];
            if (!_file) return;
            start = i + 1;
        }
        // Keep split multibyte names intact, bounding malformed log lines.
        _tail = [window subdataWithRange:NSMakeRange(start, MIN(window.length - start, 8192))];
    }
}

- (void)follow:(NSString *)path {
    _start = CACurrentMediaTime();
    _file = [NSFileHandle fileHandleForReadingAtPath:path];
    __weak LaunchProgress *weak = self;
    _timer = [NSTimer scheduledTimerWithTimeInterval:0.25 repeats:YES block:^(NSTimer *t) {
        [weak update];
    }];
    [self update];
}

- (void)finish {
    [_timer invalidate];
    _timer = nil;
    [_file closeFile];
    _file = nil;
}

- (void)removeFromSuperview {
    [self finish];
    [super removeFromSuperview];
}

- (void)dealloc {
    [_timer invalidate];
}
@end
