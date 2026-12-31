#import "Touch.h"

@interface GameControls : NSObject
- (instancetype)initOnView:(UIView *)view input:(TouchInput *)input;
- (void)setPlaying:(BOOL)playing;
- (void)reset;
@end
