#import <UIKit/UIKit.h>

@class MetalView;

@interface GameViewController : UIViewController
@property(nonatomic) BOOL lockPointer;
@property(nonatomic) MetalView *surface;
@end
