#import <UIKit/UIKit.h>

typedef void (*Cursor)(char, CGFloat, CGFloat);
typedef void (*Scroll)(CGFloat, CGFloat);
typedef void (*Button)(int, int, int);
typedef void (*Key)(int, int, int, int);
typedef void (^GrabChange)(BOOL);
typedef void (*ObserveGrab)(GrabChange);

@interface TouchInput : NSObject
@property(nonatomic, readonly) BOOL grabbed;
@property(nonatomic) Scroll scroll;
@property(nonatomic) CGFloat pixelsPerPoint;
@property(nonatomic) CGSize viewport;
- (void)mouseAt:(CGPoint)point;
- (void)mouseDelta:(CGVector)delta;
- (void)mouseButton:(int)button down:(BOOL)down;
- (instancetype)initWithCursor:(Cursor)cursor button:(Button)button key:(Key)key;
- (void)setGrabbed:(BOOL)grabbed;
- (void)begin:(CGPoint)point;
- (void)move:(CGPoint)point;
- (void)end:(CGPoint)point;
- (void)cancel;
- (void)escape;
- (void)moveStick:(CGVector)offset;
- (void)holdKey:(int)code down:(BOOL)down;
- (void)useItem:(BOOL)down;
- (void)releaseControls;
@end
