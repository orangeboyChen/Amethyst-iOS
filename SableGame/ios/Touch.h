#import <UIKit/UIKit.h>

typedef void (*Cursor)(char, CGFloat, CGFloat);
typedef void (*Button)(int, int, int);
typedef void (*Key)(int, int, int, int);
typedef void (^GrabChange)(BOOL);
typedef void (*ObserveGrab)(GrabChange);

@interface TouchInput : NSObject
@property(nonatomic, readonly) BOOL grabbed;
- (instancetype)initWithCursor:(Cursor)cursor button:(Button)button key:(Key)key;
- (void)setGrabbed:(BOOL)grabbed;
- (void)begin:(CGPoint)point;
- (void)move:(CGPoint)point;
- (void)end:(CGPoint)point;
- (void)cancel;
- (void)escape;
@end
