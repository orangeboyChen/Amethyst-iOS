#import "Controls.h"
#import "../../../Natives/glfw_keycodes.h"

// The launcher layout editor expects a launcher window. Keep the standalone
// stick in its own responder so another finger can still turn the camera.
@interface MovementStick : UIControl
@property(nonatomic) TouchInput *input;
@property(nonatomic) UIView *thumb;
@end

@implementation MovementStick
- (instancetype)initWithFrame:(CGRect)frame {
    if ((self = [super initWithFrame:frame])) {
        self.accessibilityLabel = @"移动";
        self.layer.cornerRadius = frame.size.width / 2;
        self.layer.borderWidth = 1;
        self.layer.borderColor = [UIColor.whiteColor colorWithAlphaComponent:0.54].CGColor;
        self.backgroundColor = [UIColor.blackColor colorWithAlphaComponent:0.26];
        _thumb = [[UIView alloc] initWithFrame:CGRectMake(0, 0, 42, 42)];
        _thumb.userInteractionEnabled = NO;
        _thumb.layer.cornerRadius = 21;
        _thumb.backgroundColor = [UIColor.whiteColor colorWithAlphaComponent:0.64];
        [self addSubview:_thumb];
        [self reset];
    }
    return self;
}

- (void)track:(UITouch *)touch {
    CGPoint p = [touch locationInView:self];
    CGFloat center = CGRectGetMidX(self.bounds);
    CGFloat radius = center - CGRectGetMidX(self.thumb.bounds);
    CGFloat dx = p.x - center, dy = p.y - center;
    CGFloat scale = MAX(radius, hypot(dx, dy));
    self.thumb.center = CGPointMake(center + radius * dx / scale, center + radius * dy / scale);
    [self.input moveStick:CGVectorMake(dx / scale, dy / scale)];
}

- (BOOL)beginTrackingWithTouch:(UITouch *)touch withEvent:(UIEvent *)event {
    [self track:touch];
    return YES;
}

- (BOOL)continueTrackingWithTouch:(UITouch *)touch withEvent:(UIEvent *)event {
    [self track:touch];
    return YES;
}

- (void)reset {
    self.thumb.center = CGPointMake(CGRectGetMidX(self.bounds), CGRectGetMidY(self.bounds));
    [self.input moveStick:CGVectorMake(0, 0)];
}

- (void)endTrackingWithTouch:(UITouch *)touch withEvent:(UIEvent *)event { [self reset]; }
- (void)cancelTrackingWithEvent:(UIEvent *)event { [self reset]; }
@end

@implementation GameControls {
    MovementStick *_stick;
    NSArray<UIButton *> *_actions;
    TouchInput *_input;
}

- (instancetype)initOnView:(UIView *)view input:(TouchInput *)input {
    if ((self = [super init])) {
        _input = input;
        UILayoutGuide *area = view.safeAreaLayoutGuide;
        _stick = [[MovementStick alloc] initWithFrame:CGRectMake(0, 0, 122, 122)];
        _stick.input = input;
        _stick.translatesAutoresizingMaskIntoConstraints = NO;
        [view addSubview:_stick];
        [NSLayoutConstraint activateConstraints:@[
            [_stick.leadingAnchor constraintEqualToAnchor:area.leadingAnchor constant:22],
            [_stick.widthAnchor constraintEqualToConstant:122],
            [_stick.heightAnchor constraintEqualToConstant:122],
            [_stick.bottomAnchor constraintEqualToAnchor:area.bottomAnchor constant:-22]
        ]];
        _actions = @[
            [self button:view symbol:@"arrow.up" label:@"跳跃" code:GLFW_KEY_SPACE right:18 bottom:22],
            [self button:view symbol:@"cube.fill" label:@"使用或放置" code:-1 right:84 bottom:22],
            [self button:view symbol:@"arrow.down" label:@"潜行" code:GLFW_KEY_LEFT_SHIFT right:18 bottom:88],
            [self button:view symbol:@"backpack.fill" label:@"背包" code:GLFW_KEY_E right:18 bottom:154],
        ];
        [self setPlaying:NO];
    }
    return self;
}

- (UIButton *)button:(UIView *)view symbol:(NSString *)symbol label:(NSString *)label
                code:(int)code right:(CGFloat)right bottom:(CGFloat)bottom {
    UIButtonConfiguration *config = UIButtonConfiguration.filledButtonConfiguration;
    config.image = [UIImage systemImageNamed:symbol];
    config.baseForegroundColor = UIColor.whiteColor;
    config.baseBackgroundColor = [UIColor.blackColor colorWithAlphaComponent:0.36];
    config.cornerStyle = UIButtonConfigurationCornerStyleCapsule;
    UIButton *button = [UIButton buttonWithConfiguration:config primaryAction:nil];
    button.accessibilityLabel = label;
    button.translatesAutoresizingMaskIntoConstraints = NO;
    [view addSubview:button];
    CGFloat size = code == GLFW_KEY_SPACE ? 60 : 48;
    [NSLayoutConstraint activateConstraints:@[
        [button.trailingAnchor constraintEqualToAnchor:view.safeAreaLayoutGuide.trailingAnchor constant:-right],
        [button.bottomAnchor constraintEqualToAnchor:view.safeAreaLayoutGuide.bottomAnchor constant:-bottom],
        [button.widthAnchor constraintEqualToConstant:size],
        [button.heightAnchor constraintEqualToConstant:size]
    ]];
    TouchInput *input = _input;
    void (^send)(BOOL) = ^(BOOL down) {
        if (code == -1) [input useItem:down];
        else [input holdKey:code down:down];
    };
    [button addAction:[UIAction actionWithHandler:^(UIAction *action) { send(YES); }]
        forControlEvents:UIControlEventTouchDown | UIControlEventTouchDragEnter];
    [button addAction:[UIAction actionWithHandler:^(UIAction *action) { send(NO); }]
        forControlEvents:UIControlEventTouchUpInside | UIControlEventTouchUpOutside |
                         UIControlEventTouchDragExit | UIControlEventTouchCancel];
    return button;
}

- (void)setPlaying:(BOOL)playing {
    if (!playing) [self reset];
    _stick.hidden = !playing;
    for (UIButton *button in _actions) button.hidden = !playing;
}

- (void)reset {
    [_stick reset];
    [_input releaseControls];
}
@end
