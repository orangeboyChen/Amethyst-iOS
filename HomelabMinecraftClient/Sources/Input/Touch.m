#import "Touch.h"
#import "../../../Natives/glfw_keycodes.h"
#import "../../../Natives/customcontrols/JoystickDirection.h"

@implementation TouchInput {
    Cursor _cursor;
    Button _button;
    Key _key;
    NSMutableIndexSet *_held;
    BOOL _usingItem;
    BOOL _active;
    BOOL _pressed;
    BOOL _dragged;
    BOOL _scrolling;
    CGFloat _wheel;
    unsigned int _mouseButtons;
    CGPoint _anchor;
    CGPoint _previous;
}

- (instancetype)initWithCursor:(Cursor)cursor button:(Button)button key:(Key)key {
    if ((self = [super init])) {
        _held = [NSMutableIndexSet indexSet];
        _pixelsPerPoint = 1;
        _cursor = cursor;
        _button = button;
        _key = key;
    }
    return self;
}

- (void)setGrabbed:(BOOL)grabbed {
    if (_grabbed == grabbed) return;
    [self cancel];
    [self releaseControls];
    _grabbed = grabbed;
}

- (void)begin:(CGPoint)point {
    [self cancel];
    _anchor = _previous = point;
    _active = YES;
    _dragged = _scrolling = NO;
    _wheel = 0;
    if (!_grabbed) {
        _cursor(0, point.x, point.y); // ACTION_DOWN, absolute menu coordinates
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
        CGFloat dx = point.x - _anchor.x, dy = point.y - _anchor.y;
        if (!_scrolling && !_pressed && hypot(dx, dy) >= 6 * _pixelsPerPoint) {
            _scrolling = _scroll && fabs(dy) > fabs(dx);
            if (!_scrolling) {
                _pressed = YES;
                _button(0, 1, 0);
            }
        }
        if (_scrolling) {
            // Keep the cursor over the list under the finger, including embedded Sodium panes.
            _wheel += (point.y - _previous.y) / (26 * _pixelsPerPoint);
            CGFloat ticks = trunc(_wheel);
            if (ticks != 0) {
                _scroll(0, ticks);
                _wheel -= ticks;
            }
        } else {
            _cursor(2, point.x, point.y);
        }
    }
    _previous = point;
}

- (void)end:(CGPoint)point {
    if (!_active) return;
    [self move:point];
    if (_grabbed && !_dragged && _viewport.width > 0 && _viewport.height > 0) {
        // Vanilla auto GUI scale, in framebuffer pixels. Only the nine slots
        // consume taps. A drag starting on the hotbar still turns the camera.
        int scale = MAX(1, floor(MIN(_viewport.width / 320, _viewport.height / 240)));
        CGFloat slot = 20 * scale;
        CGFloat x = point.x - (floor(ceil(_viewport.width / scale) / 2) - 90) * scale;
        if (x >= 0 && x < slot * 9 && point.y >= _viewport.height - 22 * scale && point.y < _viewport.height) {
            int key = GLFW_KEY_1 + (int)(x / slot);
            [self holdKey:key down:YES];
            [self holdKey:key down:NO];
            [self cancel];
            return;
        }
    }
    if (!_pressed && !_scrolling && !_dragged) {
        if (!_grabbed) _cursor(2, point.x, point.y);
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

- (void)mouseAt:(CGPoint)point {
    if (!_grabbed) _cursor(2, point.x, point.y);
}

- (void)mouseDelta:(CGVector)delta {
    if (_grabbed) _cursor(3, delta.dx, -delta.dy);
}

- (void)mouseButton:(int)button down:(BOOL)down {
    if (button < 0 || button > GLFW_MOUSE_BUTTON_LAST) return;
    unsigned int bit = 1u << button;
    if (!!(_mouseButtons & bit) == down) return;
    if (down) _mouseButtons |= bit;
    else _mouseButtons &= ~bit;
    _button(button, down, 0);
}

- (void)holdKey:(int)code down:(BOOL)down {
    if (!_grabbed || [_held containsIndex:code] == down) return;
    if (down) [_held addIndex:code];
    else [_held removeIndex:code];
    _key(code, 0, down, 0);
}

- (void)moveStick:(CGVector)offset {
    int dir = hypot(offset.dx, offset.dy) < 0.35 ? -1 : joystickDirection(offset.dx, -offset.dy);
    [self holdKey:GLFW_KEY_W down:dir >= DIRECTION_NORTH_EAST && dir <= DIRECTION_NORTH_WEST];
    [self holdKey:GLFW_KEY_A down:dir >= DIRECTION_NORTH_WEST && dir <= DIRECTION_SOUTH_WEST];
    [self holdKey:GLFW_KEY_S down:dir >= DIRECTION_SOUTH_WEST && dir <= DIRECTION_SOUTH_EAST];
    [self holdKey:GLFW_KEY_D down:dir == DIRECTION_SOUTH_EAST || dir == DIRECTION_EAST || dir == DIRECTION_NORTH_EAST];
}

- (void)useItem:(BOOL)down {
    if (!_grabbed || _usingItem == down) return;
    _usingItem = down;
    _button(GLFW_MOUSE_BUTTON_RIGHT, down, 0);
}

- (void)releaseControls {
    for (int i = 0; i <= GLFW_MOUSE_BUTTON_LAST; ++i) [self mouseButton:i down:NO];
    while (_held.count) [self holdKey:(int)_held.firstIndex down:NO];
    [self useItem:NO];
}

- (void)escape {
    [self cancel];
    [self releaseControls];
    _key(GLFW_KEY_ESCAPE, 0, 1, 0);
    _key(GLFW_KEY_ESCAPE, 0, 0, 0);
}
@end
