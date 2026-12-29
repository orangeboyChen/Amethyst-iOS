#import "Touch.h"

@implementation TouchInput {
    Cursor _cursor;
    Button _button;
    Key _key;
    BOOL _active;
    BOOL _pressed;
    BOOL _dragged;
    CGPoint _anchor;
    CGPoint _previous;
}

- (instancetype)initWithCursor:(Cursor)cursor button:(Button)button key:(Key)key {
    if ((self = [super init])) {
        _cursor = cursor;
        _button = button;
        _key = key;
    }
    return self;
}

- (void)setGrabbed:(BOOL)grabbed {
    if (_grabbed == grabbed) return;
    [self cancel];
    _grabbed = grabbed;
}

- (void)begin:(CGPoint)point {
    [self cancel];
    _anchor = _previous = point;
    _active = YES;
    _dragged = NO;
    if (!_grabbed) {
        _cursor(0, point.x, point.y); // ACTION_DOWN, absolute menu coordinates
        _pressed = YES;
        _button(0, 1, 0);
    }
}

- (void)move:(CGPoint)point {
    if (!_active || CGPointEqualToPoint(point, _previous)) return;
    if (_grabbed) {
        // Motion is relative to the last touch, not the last frame GLFW pumped.
        if (!_dragged && hypot(point.x - _anchor.x, point.y - _anchor.y) < 4) return;
        _dragged = YES;
        _cursor(3, point.x - _previous.x, point.y - _previous.y); // ACTION_MOVE_MOTION
    } else {
        _cursor(2, point.x, point.y); // ACTION_MOVE
    }
    _previous = point;
}

- (void)end:(CGPoint)point {
    if (!_active) return;
    [self move:point];
    if (_grabbed && !_dragged) {
        _pressed = YES;
        _button(0, 1, 0);
    }
    [self cancel];
}

- (void)cancel {
    BOOL release = _pressed;
    _pressed = _active = NO;
    if (release) _button(0, 0, 0);
}

- (void)escape {
    if (!_grabbed) return;
    [self cancel];
    _key(256, 0, 1, 0);
    _key(256, 0, 0, 0);
}
@end
