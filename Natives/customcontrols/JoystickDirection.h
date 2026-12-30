#pragma once
#include <math.h>

// Left thumbstick directions
#define DIRECTION_EAST 0
#define DIRECTION_NORTH_EAST 1
#define DIRECTION_NORTH 2
#define DIRECTION_NORTH_WEST 3
//#define DIRECTION_WEST 4
#define DIRECTION_SOUTH_WEST 5
//#define DIRECTION_SOUTH 6
#define DIRECTION_SOUTH_EAST 7

// x points right and y points forward. A centered stick releases all keys.
static inline int joystickDirection(double x, double y) {
    if (x == 0 && y == 0) return -1;
    double angle = atan2(y, x) * (180.0 / M_PI);
    if (angle < 0) angle += 360;
    return (int)((angle + 22.5) / 45.0) % 8;
}
