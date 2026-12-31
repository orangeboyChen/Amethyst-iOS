#import <UIKit/UIKit.h>

@interface HomelabLogin : UIViewController
- (instancetype)initWithStart:(void (^)(NSDictionary<NSString *, NSString *> *profile, NSString *server))start;
@end
