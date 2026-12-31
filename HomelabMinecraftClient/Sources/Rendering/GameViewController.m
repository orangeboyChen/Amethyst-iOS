#import "GameViewController.h"
#import <GameController/GameController.h>

@implementation GameViewController
- (BOOL)prefersHomeIndicatorAutoHidden { return YES; }

- (void)viewDidAppear:(BOOL)animated {
    [super viewDidAppear:animated];
    [self setNeedsUpdateOfHomeIndicatorAutoHidden];
}
- (BOOL)prefersPointerLocked { return self.lockPointer && GCMouse.current != nil; }
@end
