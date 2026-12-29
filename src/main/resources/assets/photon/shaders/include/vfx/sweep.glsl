// contacts closer than this are touches, not overlaps: it keeps what lies on one block from catching on the next
const float PD_SKIN = 1e-3;
// what gets less deep than this in a step slides along
const float PD_SLIDE = 1e-4;

// how far a box reaches along the world's axes, from half its edges and where they point
vec3 pd_boxReach(mat3 axes, vec3 half_) {
    return abs(axes[0]) * half_.x + abs(axes[1]) * half_.y + abs(axes[2]) * half_.z;
}

struct PD_Hit {
    // how far along the way, more than 1 when nothing was hit
    float time;
    vec3 normal;
    // how deep it was inside to begin with
    float depth;
    // that of what was hit, in blocks a second
    vec3 velocity;
};

const PD_Hit PD_MISS = PD_Hit(2.0, vec3(0.0, 1.0, 0.0), 0.0, vec3(0.0));

void pd_nearer(float time, vec3 normal, float depth, inout PD_Hit hit) {
    if (time > 1.0 || time > hit.time || time == hit.time && depth <= hit.depth) return;
    hit = PD_Hit(time, normal, depth, vec3(0.0));
}

// it was inside to begin with, and does not get out by itself
void pd_stuck(vec3 way, vec3 normal, float depth, inout PD_Hit hit) {
    if (dot(way, normal) < depth) pd_nearer(0.0, normal, depth, hit);
}

// A point against a box. Of the sides something may leave through that begins inside, those in closed are left out:
// bits 0 to 2 for the far ones, 3 to 5 for the near ones.
void pd_sweepBox(vec3 from, vec3 way, vec3 lo, vec3 hi, uint closed, inout PD_Hit hit) {
    vec3 below = lo - from;
    vec3 above = from - hi;
    vec3 outside = max(below, above);
    vec3 side = mix(vec3(1.0), vec3(-1.0), greaterThan(below, above));
    float enter = -1.0;
    float leave = 1e9;
    int axis = -1;
    for (int a = 0; a < 3; a++) {
        if (outside[a] >= -PD_SKIN) {
            float toward = -way[a] * side[a];
            if (toward <= PD_SLIDE) return;
            float t = max(outside[a], 0.0) / toward;
            if (t > enter) {
                enter = t;
                axis = a;
            }
            leave = min(leave, (outside[a] + hi[a] - lo[a]) / toward);
        } else if (way[a] != 0.0) {
            leave = min(leave, ((way[a] > 0.0 ? hi[a] - from[a] : from[a] - lo[a]) - PD_SKIN) / abs(way[a]));
        }
    }
    if (axis >= 0) {
        vec3 normal = vec3(0.0);
        normal[axis] = side[axis];
        if (enter < leave) pd_nearer(enter, normal, 0.0, hit);
        return;
    }
    // it began inside: out the shortest way
    float best = 1e9;
    vec3 direction = vec3(0.0);
    for (int a = 0; a < 3; a++) {
        vec3 next = vec3(0.0);
        next[a] = 1.0;
        if (-above[a] < best && (closed >> uint(a) & 1u) == 0u) {
            best = -above[a];
            direction = next;
        }
        if (-below[a] < best && (closed >> uint(a) & 8u) == 0u) {
            best = -below[a];
            direction = -next;
        }
    }
    if (best < 1e8) pd_stuck(way, direction, best, hit);
}

// a ball around the origin; what it hits, or more than 1
float pd_enterBall(vec3 from, vec3 way, float radius) {
    float a = dot(way, way);
    float b = dot(from, way);
    float h = b * b - a * (dot(from, from) - radius * radius);
    return a <= 0.0 || b >= 0.0 || h < 0.0 ? 2.0 : max(0.0, (-b - sqrt(h)) / a);
}

// a point against a ball stretched along y, that far either way
void pd_sweepCapsule(vec3 from, vec3 way, float reach, float radius, inout PD_Hit hit) {
    vec3 out_ = from - vec3(0.0, clamp(from.y, -reach, reach), 0.0);
    float distance = length(out_) - radius;
    if (distance < -PD_SKIN) {
        pd_stuck(way, pv_direction(out_), -distance, hit);
        return;
    }
    vec3 end = vec3(0.0, reach, 0.0);
    float time = min(pd_enterBall(from - end, way, radius), pd_enterBall(from + end, way, radius));
    float a = dot(way.xz, way.xz);
    float b = dot(from.xz, way.xz);
    float h = b * b - a * (dot(from.xz, from.xz) - radius * radius);
    if (a > 0.0 && b < 0.0 && h >= 0.0) {
        float t = max(0.0, (-b - sqrt(h)) / a);
        if (abs(from.y + way.y * t) <= reach) time = min(time, t);
    }
    vec3 at = from + way * time;
    vec3 normal = pv_direction(at - vec3(0.0, clamp(at.y, -reach, reach), 0.0));
    if (dot(way, normal) < -PD_SLIDE) pd_nearer(time, normal, 0.0, hit);
}

void pd_sweepGround(vec3 from, vec3 way, float height, inout PD_Hit hit) {
    float before = from.y - height;
    if (before < -PD_SKIN) {
        pd_stuck(way, vec3(0.0, 1.0, 0.0), -before, hit);
    } else if (way.y < -PD_SLIDE) {
        pd_nearer(max(before, 0.0) / -way.y, vec3(0.0, 1.0, 0.0), 0.0, hit);
    }
}

struct PD_Body {
    vec3 center;
    // 0 box, 1 ball or capsule along its y axis, 2 everything below its x-z plane
    int shape;
    vec4 turn;
    // half the size of a box; how far a capsule reaches either way, in y
    vec3 extent;
    float radius;
    // of its center
    vec3 velocity;
    int kind;
    // the axis it turns around, as long as the radians a second
    vec3 spin;
    int unused_;
    // where a limb ends; the center of all else
    vec3 end;
    int unused2_;
};

// how fast it is at a place in or on it
vec3 pd_bodyVelocity(PD_Body body, vec3 point) {
    return body.velocity + cross(body.spin, point - body.center);
}

// what a ball meets on its way while the body goes its own
void pd_sweepBody(PD_Body body, vec3 from, vec3 to, float radius, float dt, inout PD_Hit hit) {
    vec4 back = pv_conjugate(body.turn);
    vec3 a = pv_rotate(back, from - body.center + pd_bodyVelocity(body, from) * dt);
    vec3 way = pv_rotate(back, to - body.center) - a;
    PD_Hit own = hit;
    own.velocity = vec3(1e9);
    if (body.shape == 0) {
        pd_sweepBox(a, way, -body.extent - radius, body.extent + radius, 0u, own);
    } else if (body.shape == 1) {
        pd_sweepCapsule(a, way, body.extent.y, body.radius + radius, own);
    } else {
        pd_sweepGround(a, way, radius, own);
    }
    if (own.velocity.x > 1e8) return;
    hit = PD_Hit(own.time, pv_rotate(body.turn, own.normal), own.depth, pd_bodyVelocity(body, mix(from, to, own.time)));
}

// how far a point is from its surface, below zero inside
float pd_bodyDistance(PD_Body body, vec3 point) {
    vec3 p = pv_rotate(pv_conjugate(body.turn), point - body.center);
    if (body.shape == 2) return p.y;
    if (body.shape == 1) return length(p - vec3(0.0, clamp(p.y, -body.extent.y, body.extent.y), 0.0)) - body.radius;
    vec3 q = abs(p) - body.extent;
    return length(max(q, 0.0)) + min(max(q.x, max(q.y, q.z)), 0.0);
}

// how far it goes from its middle in a direction, at least a little
float pd_bodyReach(PD_Body body, vec3 way) {
    vec3 w = abs(pv_rotate(pv_conjugate(body.turn), way));
    return max(body.shape == 0 ? dot(w, body.extent) : w.y * body.extent.y + body.radius, 1e-3);
}
