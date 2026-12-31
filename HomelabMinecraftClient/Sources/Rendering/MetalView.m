#import "MetalView.h"
#import <GameController/GameController.h>
#import "../../../Natives/input/KeyboardInput.h"
#import "../../../Natives/glfw_keycodes.h"

@interface MetalView ()
@property(nonatomic) CGSize gameSize;
@property(nonatomic) NSMutableDictionary<NSNumber *, UIKey *> *pressedKeys;
@property(nonatomic) UILabel *fpsLabel;
@property(nonatomic) NSTimer *fpsTimer;
@property(nonatomic) CFTimeInterval lastSample;
@property(nonatomic) TakeFrames takeFrames;
@property(nonatomic, weak) UITouch *primary;
@end

@implementation MetalView
- (void)updateDrawable:(void (*)(int, int))resize {
    // Minecraft auto-selects scale 2 at 480px and above. Aim for a 270-unit
    // HUD so menus are legible and still fit the game's 320x240 minimum.
    CGSize size = self.bounds.size;
    CGFloat scale = MIN(self.window.screen.scale, MAX(1.0, 540.0 / MAX(1, size.height)));
    int w = (int)round(size.width * scale / 2) * 2;
    int h = (int)round(size.height * scale / 2) * 2;
    if (CGSizeEqualToSize(self.gameSize, CGSizeMake(w,h))) return;
    self.contentScaleFactor = scale;
    ((CAMetalLayer *)self.layer).drawableSize = CGSizeMake(w, h);
    self.input.pixelsPerPoint = scale;
    self.gameSize = CGSizeMake(w, h);
    self.input.viewport = self.gameSize;
    resize(w,h);
}

+ (Class)layerClass { return CAMetalLayer.class; }

- (CGPoint)pixel:(UITouch *)touch {
    return [self gamePoint:[touch locationInView:self]];
}

- (CGPoint)gamePoint:(CGPoint)point {
    // GLFW uses the even-sized launch window, not UIKit's Retina backing scale.
    CGSize bounds = self.bounds.size;
    return CGPointMake(point.x * self.gameSize.width / MAX(1, bounds.width),
                       point.y * self.gameSize.height / MAX(1, bounds.height));
}

- (void)touchesBegan:(NSSet<UITouch *> *)touches withEvent:(UIEvent *)event {
    if (self.primary) return;
    if (touches.anyObject.type == UITouchTypeIndirectPointer && self.input.grabbed) return;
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
    [self.controller setNeedsUpdateOfHomeIndicatorAutoHidden];
}

- (void)touchesCancelled:(NSSet<UITouch *> *)touches withEvent:(UIEvent *)event {
    if (self.primary && [touches containsObject:self.primary]) [self releaseTouch];
}

- (void)releaseTouch {
    [self.controls reset];
    [self.input cancel];
    self.primary = nil;
}

- (BOOL)canBecomeFirstResponder { return YES; }

- (void)setupFPS:(TakeFrames)take {
    if (!take) return;
    self.takeFrames = take;
    UILabel *label = [UILabel new];
    label.text = @"– FPS";
    label.backgroundColor = [UIColor.blackColor colorWithAlphaComponent:0.46];
    label.textColor = UIColor.whiteColor;
    label.font = [UIFont monospacedDigitSystemFontOfSize:15 weight:UIFontWeightSemibold];
    label.textAlignment = NSTextAlignmentCenter;
    label.layer.cornerRadius = 8;
    label.clipsToBounds = YES;
    label.userInteractionEnabled = NO;
    label.translatesAutoresizingMaskIntoConstraints = NO;
    [self addSubview:label];
    self.fpsLabel = label;
    [NSLayoutConstraint activateConstraints:@[
        [label.leadingAnchor constraintEqualToAnchor:self.safeAreaLayoutGuide.leadingAnchor constant:10],
        [label.topAnchor constraintEqualToAnchor:self.safeAreaLayoutGuide.topAnchor constant:10],
        [label.widthAnchor constraintGreaterThanOrEqualToConstant:78],
        [label.heightAnchor constraintEqualToConstant:28]
    ]];
    self.lastSample = CACurrentMediaTime();
    take();
    __weak MetalView *weak = self;
    self.fpsTimer = [NSTimer timerWithTimeInterval:1 repeats:YES block:^(NSTimer *timer) {
        MetalView *surface = weak;
        if (!surface) { [timer invalidate]; return; }
        CFTimeInterval now = CACurrentMediaTime();
        double delta = now - surface.lastSample;
        surface.lastSample = now;
        if (delta > 0) surface.fpsLabel.text = [NSString stringWithFormat:@"%.1f FPS", surface.takeFrames() / delta];
    }];
    [NSRunLoop.mainRunLoop addTimer:self.fpsTimer forMode:NSRunLoopCommonModes];
}

- (void)pressesBegan:(NSSet<UIPress *> *)presses withEvent:(UIPressesEvent *)event {
    for (UIPress *press in presses) {
        UIKey *key = press.key;
        if (!key || key.keyCode > UIKeyboardHIDUsageKeyboardRightGUI) {
            [super pressesBegan:[NSSet setWithObject:press] withEvent:event];
            continue;
        }
        if (self.pressedKeys[@(key.keyCode)]) continue;
        self.pressedKeys[@(key.keyCode)] = key;
        [NSClassFromString(@"KeyboardInput") sendKeyEvent:key down:YES];
    }
}

- (void)pressesEnded:(NSSet<UIPress *> *)presses withEvent:(UIPressesEvent *)event {
    for (UIPress *press in presses) {
        NSNumber *code = @(press.key.keyCode);
        UIKey *key = self.pressedKeys[code];
        if (!key) {
            [super pressesEnded:[NSSet setWithObject:press] withEvent:event];
            continue;
        }
        [NSClassFromString(@"KeyboardInput") sendKeyEvent:key down:NO];
        [self.pressedKeys removeObjectForKey:code];
    }
}

- (void)pressesCancelled:(NSSet<UIPress *> *)presses withEvent:(UIPressesEvent *)event {
    [self pressesEnded:presses withEvent:event];
}

- (void)clearPhysicalInput {
    for (UIKey *key in self.pressedKeys.allValues) [NSClassFromString(@"KeyboardInput") sendKeyEvent:key down:NO];
    [self.pressedKeys removeAllObjects];
    [self.input releaseControls];
}

- (void)hover:(UIHoverGestureRecognizer *)gesture {
    if (gesture.state == UIGestureRecognizerStateBegan || gesture.state == UIGestureRecognizerStateChanged)
        [self.input mouseAt:[self gamePoint:[gesture locationInView:self]]];
}

- (void)attachMouse:(GCMouse *)mouse {
    GCMouseInput *device = mouse.mouseInput;
    __weak MetalView *weak = self;
    mouse.handlerQueue = dispatch_get_main_queue();
    device.mouseMovedHandler = ^(GCMouseInput *input, float x, float y) {
        [weak.input mouseDelta:CGVectorMake(x, y)];
    };
    NSArray *buttons = @[device.leftButton, device.rightButton, device.middleButton ?: NSNull.null];
    [buttons enumerateObjectsUsingBlock:^(id obj, NSUInteger index, BOOL *stop) {
        if (obj == NSNull.null) return;
        GCControllerButtonInput *button = obj;
        button.pressedChangedHandler = ^(GCControllerButtonInput *b, float value, BOOL down) {
            MetalView *surface = weak;
            if (surface.input.grabbed || !down) [surface.input mouseButton:(int)index down:down];
        };
    }];
    device.scroll.valueChangedHandler = ^(GCControllerDirectionPad *pad, float dx, float dy) {
        TouchInput *input = weak.input;
        if (input.scroll && (dx || dy)) input.scroll(dx, -dy);
    };
    [self.controller setNeedsUpdateOfPrefersPointerLocked];
}

- (void)deviceChanged:(NSNotification *)note {
    if ([note.name isEqualToString:GCMouseDidConnectNotification]) [self attachMouse:note.object];
    else {
        [self clearPhysicalInput];
        [self.controller setNeedsUpdateOfPrefersPointerLocked];
    }
}

- (void)setupDevices {
    self.pressedKeys = [NSMutableDictionary dictionary];
    [NSClassFromString(@"KeyboardInput") initKeycodeTable];
    [self becomeFirstResponder];
    [self addGestureRecognizer:[[UIHoverGestureRecognizer alloc] initWithTarget:self action:@selector(hover:)]];
    NSNotificationCenter *center = NSNotificationCenter.defaultCenter;
    for (NSString *name in @[GCMouseDidConnectNotification, GCMouseDidDisconnectNotification, GCKeyboardDidDisconnectNotification]) {
        [center addObserver:self selector:@selector(deviceChanged:) name:name object:nil];
    }
    for (GCMouse *mouse in GCMouse.mice) [self attachMouse:mouse];
}

- (void)willMoveToWindow:(UIWindow *)window {
    if (!window) {
        [self.fpsTimer invalidate];
        [self clearPhysicalInput];
        [self releaseTouch];
    }
    [super willMoveToWindow:window];
}
@end
