#import <UIKit/UIKit.h>

@interface SableLogin : UIViewController
- (instancetype)initWithServer:(NSString *)server
                         start:(void (^)(NSDictionary<NSString *, NSString *> *profile, NSString *server))start;
@end
