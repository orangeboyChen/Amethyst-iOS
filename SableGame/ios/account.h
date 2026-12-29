#import <UIKit/UIKit.h>

@interface SableLogin : UIViewController
- (instancetype)initWithStart:(void (^)(NSDictionary<NSString *, NSString *> *profile, NSString *server))start;
@end
