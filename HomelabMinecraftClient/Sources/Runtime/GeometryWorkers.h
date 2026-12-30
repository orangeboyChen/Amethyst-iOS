#pragma once
#include <dispatch/dispatch.h>
#include "../Rendering/GeometryKernel.h"

// Commands are already range checked. Each worker owns a contiguous range
// of vertices. Gaps stay untouched and the vertex index remains job-relative.
typedef struct {
    const int32_t *jobs, *data;
    const float *states;
    void *out;
    int count, vertices;
    const int32_t *resident;
} GeometryWork;

// GCD schedules on the available cores. Subdivide larger batches further
// so a single expensive mesh does not leave the other workers idle.
static inline size_t geometryLanes(int vertices) {
    return vertices >= 65536 ? 8 : vertices >= 32768 ? 6 : 4;
}

static void geometrySlice(void *context, size_t lane) {
    const GeometryWork *work = context;
    size_t lanes = geometryLanes(work->vertices);
    int start = (int)(work->vertices * lane / lanes);
    int stop = (int)(work->vertices * (lane+1) / lanes);
    for (int k=0; k<work->count && stop>0; k++) {
        const int32_t *job = work->jobs + 8*k;
        int limit = stop < job[2] ? stop : job[2];
        for (int i=start > 0 ? start : 0; i<limit; i++)
            geoVertex(job, work->states, job[4] < 0 ? work->resident : work->data, work->out, i);
        start -= job[2];
        stop -= job[2];
    }
}

static inline void geometryParallel(GeometryWork *work) {
    dispatch_apply_f(geometryLanes(work->vertices), DISPATCH_APPLY_AUTO, work, geometrySlice);
}
