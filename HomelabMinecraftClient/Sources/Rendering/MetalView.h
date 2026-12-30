#import "../Input/Controls.h"
#import "GameViewController.h"

typedef unsigned int (*TakeFrames)(void);

@interface MetalView : UIView
@property(nonatomic, strong) TouchInput *input;
@property(nonatomic, strong) GameControls *controls;
@property(nonatomic, readonly) CGSize gameSize;
@property(nonatomic, weak) GameViewController *controller;
- (void)updateDrawable:(void (*)(int, int))resize;
- (void)setupFPS:(TakeFrames)take;
- (void)setupDevices;
- (void)releaseTouch;
- (void)clearPhysicalInput;
@end
