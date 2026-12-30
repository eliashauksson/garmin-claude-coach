/* The body of the moving figures: a closed surface around the skeleton of figure.js, with clothes and muscles as regions of that
   same surface, drawn with a depth for every pixel. So nothing that lies behind can appear in front. Own work, no library.
   How it is built: docs/figures.md. */

export const V = {
  add: (a, b) => [a[0] + b[0], a[1] + b[1], a[2] + b[2]],
  sub: (a, b) => [a[0] - b[0], a[1] - b[1], a[2] - b[2]],
  mul: (a, k) => [a[0] * k, a[1] * k, a[2] * k],
  dot: (a, b) => a[0] * b[0] + a[1] * b[1] + a[2] * b[2],
  len: (a) => Math.hypot(a[0], a[1], a[2]),
  cross: (a, b) => [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]],
};
V.norm = (a) => V.mul(a, 1 / (V.len(a) || 1));
V.at = (a, d, k) => V.add(a, V.mul(d, k));
const { add, sub, mul, dot, len, cross, norm, at } = V;
const mix3 = (a, b, u) => a.map((x, i) => x + (b[i] - x) * u),
  clamp = (x, a, b) => Math.max(a, Math.min(b, x)),
  PI = Math.PI,
  deg = PI / 180;
const across = (a, d) => norm(sub(a, mul(d, dot(a, d)))); // the part of a at right angles to d
const wrap = (a) => a - 2 * PI * Math.round(a / (2 * PI));

/* ---- muscles ---- */

/* On a limb a muscle is a spindle: from x0 to x1 along the bone (m), round the angle th (0 is the front, 90 the outer side), half
   as wide as w (degrees), swelling by `up` (m), its fibres slanted by `skew`. On every body, lit or not: only the colour changes. */
const THIGH_M = [
  ['quad', 0.07, 0.365, 2, 25, 0.007, 0],
  ['quad', 0.09, 0.4, 50, 23, 0.008, 1],
  ['quad', 0.2, 0.425, -45, 23, 0.009, -1],
  ['hipfront', 0, 0.17, 4, 26, 0, 0],
  ['inner', 0, 0.25, -64, 20, 0.004, -1],
  ['inner', 0.01, 0.36, -112, 19, 0.004, 0],
  ['glute', -0.07, 0.11, 160, 62, 0, 1.6],
  ['ham', 0.06, 0.415, 153, 25, 0.008, 0],
  ['ham', 0.06, 0.415, -154, 25, 0.008, 0],
];
const SHIN_M = [
  ['calf', 0.02, 0.235, 153, 27, 0.017, 1],
  ['calf', 0.02, 0.26, -153, 27, 0.019, -1],
  ['soleus', 0.12, 0.35, 122, 17, 0.003, 0],
  ['soleus', 0.12, 0.35, -122, 17, 0.003, 0],
  ['soleus', 0.23, 0.38, 180, 34, 0, 0],
  ['shin', 0.04, 0.33, 24, 24, 0.004, 1],
];
const UPPER_M = [
  ['biceps', 0.09, 0.275, 0, 42, 0.009, 0],
  ['triceps', 0.05, 0.235, 148, 31, 0.007, 1],
  ['triceps', 0.05, 0.225, -150, 31, 0.007, -1],
];
// the shoulder's angles count from the side that points away from the trunk: the front of the shoulder is below 0
const DELT_M = [
  ['delt', -0.04, 0.13, -58, 29, 0.003, 1],
  ['delt', -0.05, 0.14, 0, 29, 0.005, 0],
  ['delt', -0.04, 0.13, 58, 29, 0.003, -1],
  ['cuff', -0.05, 0.13, 55, 32, 0, -1],
];

/* h: how far inside (1 the middle, 0 the edge, below 0 outside); f: a number that grows by 1 from fibre to fibre. */
function spindles(list, lit, x, th, th0, out) {
  let up = 0;
  for (const [name, x0, x1, a, w, u, skew] of list) {
    const X = (2 * x - x0 - x1) / (x1 - x0);
    if (X <= -1.6 || X >= 1.6) continue;
    const t = wrap(th - th0 - a * deg) / (w * deg),
      h = 1 - X * X - t * t;
    if (h > 0) up = Math.max(up, u * Math.min(1, h * 1.6));
    if (lit(name) && h > out.h) {
      out.h = h;
      out.f = (t / Math.sqrt(Math.max(0.12, 1 - X * X))) * 3.2 + skew * X * 2;
    }
  }
  return up;
}

/* On the trunk: s is the height above the hips along the spine, a the angle from the front (from the spine for the back). */
function trunkMuscles(lit, s, th, out) {
  const right = th >= 0 ? 1 : 0,
    a = Math.abs(th) / deg,
    b = 180 - a;
  let up = 0;
  const put = (name, h, f, u = 0) => {
    if (h > 0) up = Math.max(up, u * Math.min(1, h * 1.6));
    if (lit(name, right) && h > out.h) {
      out.h = h;
      out.f = f;
    }
  };
  const block = (x, w, y, l) => 1 - (Math.abs(x / w) ** 2.8 + Math.abs(y / l) ** 2.8);
  for (const [c, l] of [
    [0.045, 0.052],
    [0.13, 0.029],
    [0.193, 0.029],
    [0.256, 0.029],
  ])
    put('core', block(a - 15, 12, s - c, l), (a - 15) / 5, 0.004);
  put('core', (1 - ((a - 58) / 27) ** 2 - ((s - 0.155 - (a - 58) * 0.0008) / 0.13) ** 2) * 1.2, s * 34 + a / 11, 0.003);
  put('side', (1 - ((a - 80) / 45) ** 2 - ((s - 0.2) / 0.2) ** 2) * 1.2, s * 30 + a / 10);
  put('hipfront', 1 - ((a - 24 - (0.13 - s) * 90) / 13) ** 2 - ((s - 0.05) / 0.1) ** 2, (a - 24 - (0.13 - s) * 90) / 5);
  // the upper, outer part of the buttock
  put('glute', 1 - ((a - 122) / 42) ** 2 - ((s + 0.02) / 0.075) ** 2, Math.atan2(s + 0.12, (a - 100) / 420) * 9);
  const pa = Math.atan2(s - 0.43, (80 - a) / 420);
  put(
    'chest',
    (1 - ((a - 37) / 32) ** 2 - (Math.abs(s - 0.395 - (a - 37) * 0.0004) / 0.062) ** 2.6) * 1.2,
    pa * 7,
    0.013,
  );
  // broad back: from the lower spine up and out to the armpit
  const edge = 10 + 78 * clamp((s - 0.1) / 0.24, 0, 1) ** 0.8,
    la = Math.atan2(0.44 - s, (98 - b) / 420);
  put(
    'back',
    Math.min((s - 0.1) / 0.05, (0.395 - s - Math.max(0, 40 - b) * 0.0022) / 0.03, (edge - b) / 14, (b - 4) / 5),
    la * 11,
    0.006,
  );
  put('back', Math.min((0.14 - s) / 0.02, (s + 0.01) / 0.03, (b - 4) / 4, (21 - b) / 5), (b - 12) / 4, 0.004); // beside the spine
  put('back', Math.min((46 * (1 - Math.abs(s - 0.405) / 0.115) - b) / 14, (b - 3) / 5), s * 60 - b / 14, 0.003); // between the shoulder blades
  put(
    'cuff',
    (1 - ((b - 47) / 27) ** 2 - ((s - 0.385 - (b - 47) * 0.0006) / 0.055) ** 2) * 1.2,
    Math.atan2(s - 0.43, (90 - b) / 420) * 8,
    0.005,
  );
  return up;
}

/* ---- the surface ---- */

/* Points with what a pixel needs: place, light (from the normal), cover (above 0: the second colour), h and f of the muscle. */
export class Mesh {
  constructor(max = 26000) {
    this.max = max;
    this.p = new Float32Array(max * 3);
    this.n = new Float32Array(max * 3);
    this.q = new Float32Array(max * 3); // cover, h, f
    this.tri = new Uint16Array(max * 6);
    this.part = new Uint8Array(max * 2);
    this.clear();
  }
  clear() {
    this.nv = this.nt = 0;
    this.parts = []; // {name, a, b}: its name and two colours
  }
  /* A skin over n+1 rings of m+1 points. place(i, k, o) sets o.p, and o.c, o.h, o.f. `heart`: a point inside, for a skin that
     isn't closed. */
  loft(part, n, m, place, heart = [0, 0, 0]) {
    const id = this.parts.push(part) - 1,
      v0 = this.nv,
      t0 = this.nt,
      { p, n: N, q } = this,
      o = {};
    for (let i = 0; i <= n; i++)
      for (let k = 0; k <= m; k++) {
        o.c = -1;
        o.h = -1;
        o.f = 0;
        place(i, k, o);
        const v = this.nv++ * 3;
        p[v] = o.p[0];
        p[v + 1] = o.p[1];
        p[v + 2] = o.p[2];
        N[v] = N[v + 1] = N[v + 2] = 0;
        q[v] = o.c;
        q[v + 1] = Math.max(o.h, -1);
        q[v + 2] = o.f;
      }
    let inside = 0;
    const face = (a, b, c) => {
      const A = a * 3,
        B = b * 3,
        C = c * 3,
        ux = p[B] - p[A],
        uy = p[B + 1] - p[A + 1],
        uz = p[B + 2] - p[A + 2],
        wx = p[C] - p[A],
        wy = p[C + 1] - p[A + 1],
        wz = p[C + 2] - p[A + 2],
        x = uy * wz - uz * wy,
        y = uz * wx - ux * wz,
        z = ux * wy - uy * wx;
      for (const e of [A, B, C]) {
        N[e] += x;
        N[e + 1] += y;
        N[e + 2] += z;
      }
      inside += x * (p[A] - heart[0]) + y * (p[A + 1] - heart[1]) + z * (p[A + 2] - heart[2]); // six times the volume, with its sign
      const t = this.nt++;
      this.tri[t * 3] = a;
      this.tri[t * 3 + 1] = b;
      this.tri[t * 3 + 2] = c;
      this.part[t] = id;
    };
    for (let i = 0; i < n; i++)
      for (let k = 0; k < m; k++) {
        const a = v0 + i * (m + 1) + k,
          b = a + m + 1;
        face(a, a + 1, b);
        face(a + 1, b + 1, b);
      }
    const sign = inside < 0 ? -1 : 1;
    if (sign < 0)
      for (let t = t0; t < this.nt; t++) {
        const x = this.tri[t * 3];
        this.tri[t * 3] = this.tri[t * 3 + 1];
        this.tri[t * 3 + 1] = x;
      }
    for (let i = 0; i <= n; i++) {
      // the seam's two rows of points are one, and so are all points of a tip
      const a = (v0 + i * (m + 1)) * 3,
        b = a + m * 3;
      for (let e = 0; e < 3; e++) N[a + e] = N[b + e] = N[a + e] + N[b + e];
      if (i == 0 || i == n)
        for (let e = 0; e < 3; e++) {
          let s = 0;
          for (let k = 0; k < m; k++) s += N[a + k * 3 + e];
          for (let k = 0; k <= m; k++) N[a + k * 3 + e] = s;
        }
    }
    for (let v = v0 * 3; v < this.nv * 3; v += 3) {
      const l = sign / (Math.hypot(N[v], N[v + 1], N[v + 2]) || 1);
      N[v] *= l;
      N[v + 1] *= l;
      N[v + 2] *= l;
    }
  }
  /* Flat faces: each a list of corners in order, seen from both sides. */
  flat(part, faces) {
    const id = this.parts.push({ ...part, flat: 1 }) - 1;
    for (const pts of faces) {
      const v0 = this.nv,
        n = norm(cross(sub(pts[1], pts[0]), sub(pts[2], pts[0])));
      for (const a of pts) {
        const v = this.nv++ * 3;
        this.p.set(a, v);
        this.n.set(n, v);
        this.q.set([-1, -1, 0], v);
      }
      for (let i = 1; i < pts.length - 1; i++) {
        const t = this.nt++;
        this.tri.set([v0, v0 + i, v0 + i + 1], t * 3);
        this.part[t] = id;
      }
    }
  }
}

/* A smooth line through [x, y] pairs. */
function curve(pts) {
  return (x) => {
    if (x <= pts[0][0]) return pts[0][1];
    for (let i = 1; i < pts.length; i++)
      if (x <= pts[i][0]) {
        const [x0, y0] = pts[i - 1],
          [x1, y1] = pts[i],
          u = (x - x0) / (x1 - x0),
          s0 = i > 1 ? (y1 - pts[i - 2][1]) / (x1 - pts[i - 2][0]) : (y1 - y0) / (x1 - x0),
          s1 = i < pts.length - 1 ? (pts[i + 1][1] - y0) / (pts[i + 1][0] - x0) : (y1 - y0) / (x1 - x0),
          h = x1 - x0,
          u2 = u * u,
          u3 = u2 * u;
        return (2 * u3 - 3 * u2 + 1) * y0 + (u3 - 2 * u2 + u) * h * s0 + (3 * u2 - 2 * u3) * y1 + (u3 - u2) * h * s1;
      }
    return pts[pts.length - 1][1];
  };
}
const R_THIGH = curve([
    [0, 0.08],
    [0.1, 0.083],
    [0.22, 0.073],
    [0.34, 0.058],
    [0.43, 0.05],
  ]),
  R_SHIN = curve([
    [0, 0.05],
    [0.08, 0.049],
    [0.2, 0.043],
    [0.32, 0.033],
    [0.43, 0.032],
  ]),
  R_UPPER = curve([
    [0, 0.051],
    [0.08, 0.049],
    [0.18, 0.042],
    [0.29, 0.037],
  ]),
  R_FORE = curve([
    [0, 0.037],
    [0.06, 0.041],
    [0.16, 0.034],
    [0.26, 0.026],
  ]);
// the trunk's half width and half depth, by the height above the hips
const WIDE = curve([
    [-0.09, 0.06],
    [-0.05, 0.14],
    [0, 0.17],
    [0.08, 0.153],
    [0.2, 0.132],
    [0.32, 0.15],
    [0.41, 0.16],
    [0.46, 0.115],
    [0.5, 0.062],
    [0.53, 0.045],
  ]),
  DEEP = curve([
    [-0.09, 0.05],
    [-0.05, 0.085],
    [0, 0.102],
    [0.08, 0.098],
    [0.2, 0.086],
    [0.32, 0.1],
    [0.41, 0.1],
    [0.46, 0.08],
    [0.5, 0.055],
    [0.53, 0.045],
  ]);

/* What is the same in every pose, the shape and the muscles of a part, is worked out once for each set of muscles. */
const shapes = new Map();
function kept(key, size) {
  if (shapes.size > 80) shapes.clear();
  let s = shapes.get(key);
  if (s) return [s, true];
  shapes.set(key, (s = new Float32Array(size * 4)));
  return [s, false];
}
function fixed([s, known], v, o, make) {
  v *= 4;
  if (!known) {
    s[v] = make();
    s[v + 1] = o.c;
    s[v + 2] = o.h;
    s[v + 3] = o.f;
  }
  o.c = s[v + 1];
  o.h = s[v + 2];
  o.f = s[v + 3];
  return s[v];
}

/* A limb from a to b: rings along it, round at both ends. part.keep: the name under which its shape is kept. radius(x, angle, o) may set o.c, o.h and o.f; its angle is 0 at the front and
   90 degrees on the side `outer`. */
function limb(mesh, part, a, b, front, outer, ra, rb, radius, n = 16, m = 18) {
  const L = len(sub(b, a)),
    d = norm(sub(b, a)),
    f = across(front, d),
    o0 = across(outer, d);
  let s = cross(d, f);
  if (dot(s, o0) < 0) s = mul(s, -1);
  const E = 3, // rings of a round end
    shape = part.keep && kept(part.keep, (n + 1) * (m + 1));
  mesh.loft(part, n, m, (i, k, o) => {
    let x, r;
    if (i < E) {
      const w = (i / E) * (PI / 2);
      x = -ra * Math.cos(w);
      r = Math.sin(w);
    } else if (i > n - E) {
      const w = ((n - i) / E) * (PI / 2);
      x = L + rb * Math.cos(w);
      r = Math.sin(w);
    } else {
      x = (L * (i - E)) / (n - 2 * E);
      r = 1;
    }
    const th = wrap((k / m) * 2 * PI),
      angle = k == m ? 0 : th,
      R = r * (shape ? fixed(shape, i * (m + 1) + k, o, () => radius(x, angle, o)) : radius(x, angle, o)),
      c = Math.cos(th) * R,
      e = Math.sin(th) * R;
    o.p = [
      a[0] + d[0] * x + f[0] * c + s[0] * e,
      a[1] + d[1] * x + f[1] * c + s[1] * e,
      a[2] + d[2] * x + f[2] * c + s[2] * e,
    ];
    if (part.above) {
      o.c = part.above(o.p);
      o.h = Math.min(o.h, -o.c * 25); // the muscle ends at the waistband
    }
  });
}
/* A ball stretched along three directions at right angles. */
function ball(mesh, part, c, ax, r, cover, n = 14, m = 20) {
  mesh.loft(part, n, m, (i, k, o) => {
    const v = (i / n) * PI,
      w = (k / m) * 2 * PI,
      q = [Math.cos(v), Math.sin(v) * Math.cos(w), Math.sin(v) * Math.sin(w)];
    let R = r;
    if (cover) R = cover(q, o) || r;
    o.p = add(c, add(mul(ax[0], q[0] * R[0]), add(mul(ax[1], q[1] * R[1]), mul(ax[2], q[2] * R[2]))));
  });
}

const HEM = 0.2, // the trousers end here on the thigh
  SLEEVE = 0.135,
  WAIST = 0.055, // where the shirt ends, above the hips
  CLOTH = 0.004;

/* The whole person. j: the joints (skeleton in figure.js); lit(name, i): does this muscle light up on side i; key: a name for
   what lit answers. */
export function person(mesh, j, lit, feet, key) {
  const { d, f, s, pelvis } = j,
    ss = norm(sub(j.sh[1], j.sh[0]));
  // the trunk along the spine: a curve through hips, waist, ribs and neck
  const chest = at(j.neck, d, -0.09),
    ribs = add(mul(add(chest, j.waist), 0.5), mul(f, -j.round * 0.45)),
    line = [at(pelvis, d, -0.09), pelvis, j.waist, ribs, chest, j.neck, at(j.neck, d, 0.03)],
    where = [-0.09, 0, 0.24, 0.325, 0.41, 0.5, 0.53],
    axis = [0, 1, 2].map((e) => curve(where.map((h, i) => [h, line[i][e]])));
  const N = 40,
    rings = [...Array(N + 1)].map((_, i) => {
      const h = -0.09 + (0.62 * i) / N,
        c = axis.map((g) => g(h)),
        up = norm(
          sub(
            axis.map((g) => g(Math.min(0.53, h + 0.01))),
            axis.map((g) => g(Math.max(-0.09, h - 0.01))),
          ),
        ),
        u = clamp((h - 0.1) / 0.3, 0, 1),
        side = across(mix3(s, ss, u * u * (3 - 2 * u)), up);
      let front = cross(side, up);
      if (dot(front, f) < 0) front = mul(front, -1);
      return { h, c, side, front };
    });
  const trunk = kept('trunk' + key, (N + 1) * 37);
  mesh.loft({ name: 'trunk', a: 'shorts', b: 'shirt' }, N, 36, (i, k, o) => {
    const { h, c, side, front } = rings[i],
      th = wrap((k / 36) * 2 * PI),
      up = fixed(trunk, i * 37 + k, o, () => trunkMuscles(lit, h, th, o)),
      tip = i == 0 || i == N ? 0 : 1,
      x = Math.sin(th),
      y = Math.cos(th);
    // a groove down the spine, and a chest and back flatter than an ellipse
    const spine = 0.006 * Math.exp(-(((180 - Math.abs(th / deg)) / 9) ** 2)) * clamp(h / 0.1, 0, 1),
      R = tip * (1 + (0.09 * (1 - Math.cos(4 * th))) / 2);
    const w = R * WIDE(h) + up * tip,
      e = R * DEEP(h) + (up - spine) * tip;
    o.p = at(at(c, side, x * w), front, y * e);
    o.c = h - WAIST;
  });
  const chosen = (i) => (n) => lit(n, i);
  for (const i of [0, 1]) {
    const k = i ? 1 : -1,
      out = mul(s, k),
      H = j.hip[i],
      K = j.knee[i],
      A = j.ankle[i],
      T = j.toe[i],
      td = norm(sub(K, H)),
      sd = norm(sub(A, K)),
      kf = j.kf[i],
      tf = across(kf, td),
      my = chosen(i);
    // thigh and trouser leg are one surface
    limb(
      mesh,
      { name: 'thigh' + i, a: 'skin', b: 'shorts', keep: 'thigh' + i + key },
      H,
      K,
      tf,
      out,
      0.06,
      0.05,
      (x, th, o) => {
        const up = spindles(THIGH_M, my, x, th, 0, o),
          cap = 0.006 * Math.exp(-(((x - 0.43) / 0.035) ** 2) - (th / 0.6) ** 2);
        o.c = HEM - x;
        return R_THIGH(clamp(x, 0, 0.43)) + up + cap + CLOTH * clamp((HEM - x) / 0.008, 0, 1);
      },
      28,
      26,
    );
    limb(
      mesh,
      { name: 'shin' + i, a: 'skin', b: 'skin', keep: 'shin' + i + key },
      K,
      A,
      across(kf, sd),
      out,
      0.049,
      0.032,
      (x, th, o) => R_SHIN(clamp(x, 0, 0.43)) + spindles(SHIN_M, my, x, th, 0, o),
      24,
      22,
    );
    // the buttock, from the back of the hip to under the thigh
    const back = norm(add(mul(f, -1), mul(tf, -0.9))),
      g0 = at(at(at(H, f, -0.042), d, 0.035), out, -0.018),
      g1 = at(at(H, td, 0.055), tf, -0.03);
    const above = (p) => dot(sub(p, pelvis), d) - WAIST;
    limb(
      mesh,
      { name: 'glute' + i, a: 'shorts', b: 'shirt', above },
      g0,
      g1,
      back,
      out,
      0.066,
      0.062,
      (x, th, o) => {
        const L = len(sub(g1, g0)),
          X = (x - L * 0.45) / (L * 0.5 + 0.066),
          t = (th - 0.2) / 1.6;
        o.h = my('glute') ? 1 - X * X - t * t : -1;
        o.f = t * 4 + X * 3.2;
        return 0.068 + 0.004 * Math.max(0, 1 - X * X - t * t);
      },
      16,
      20,
    );
    foot(mesh, i, A, T, K, kf, feet[i].drop ?? -0.05);
    // arm
    const S = j.sh[i],
      E = j.elbow[i],
      W = j.hand[i],
      ud = norm(sub(E, S)),
      fd = norm(sub(W, E)),
      bend = mul(j.ef[i], -1),
      uf = across(bend, ud),
      side = mul(ss, k),
      away = across(add(side, mul(d, 0.6)), ud);
    let us = cross(ud, uf);
    if (dot(us, side) < 0) us = mul(us, -1);
    const th0 = Math.atan2(dot(away, us), dot(away, uf));
    limb(
      mesh,
      { name: 'upper' + i, a: 'skin', b: 'shirt' },
      S,
      E,
      uf,
      us,
      0.05,
      0.037,
      (x, th, o) => {
        const up = spindles(UPPER_M, my, x, th, 0, o) + spindles(DELT_M, my, x, th, th0, o);
        o.c = SLEEVE - x;
        return R_UPPER(clamp(x, 0, 0.29)) + up + CLOTH * clamp((SLEEVE - x) / 0.008, 0, 1);
      },
      25,
      20,
    );
    limb(
      mesh,
      { name: 'fore' + i, a: 'skin', b: 'skin' },
      E,
      W,
      across(bend, fd),
      us,
      0.037,
      0.026,
      (x) => R_FORE(clamp(x, 0, 0.26)),
      13,
      14,
    );
    // the slope from the neck to the shoulder
    limb(
      mesh,
      { name: 'yoke' + i, a: 'shirt', b: 'shirt' },
      at(j.neck, d, -0.018),
      at(S, d, -0.012),
      f,
      d,
      0.045,
      0.045,
      (x) => 0.046 + x * 0.01,
      10,
      14,
    );
    hand(mesh, i, W, fd, across(bend, fd), us, f, d);
  }
  headOf(mesh, j);
}

function hand(mesh, i, W, fd, palm, side, f, d) {
  // on the floor the hand lies flat, fingers forward
  let along = fd,
    thin = palm;
  if (W[1] < 0.1 && fd[1] < -0.5) {
    const to = add(d, mul(f, 0.5));
    along = norm([to[0], 0, to[2]]);
    thin = [0, 1, 0];
  }
  const wide = norm(cross(along, thin));
  ball(
    mesh,
    { name: 'hand' + i, a: 'skin', b: 'skin' },
    at(W, along, 0.035),
    [along, wide, thin],
    [0.055, 0.036, 0.022],
    null,
    8,
    10,
  );
}

/* A shoe from the ankle A towards the toe T: up is where the shin comes from, the front when the toes point down. */
function foot(mesh, i, A, T, K, kf, drop) {
  const a0 = add(A, [0, 0.7 * drop, 0]),
    fw = norm(sub(T, a0)),
    sd = norm(sub(A, K)),
    up = across(add(mul(sd, -1), across(kf, sd)), fw),
    side = cross(fw, up),
    L = len(sub(T, a0));
  const N = 14,
    M = 16;
  const top = curve([
      [-0.055, 0.03],
      [-0.04, 0.062],
      [0, 0.075],
      [0.045, 0.06],
      [0.1, 0.03],
      [L, 0.012],
      [L + 0.036, 0],
    ]),
    wide = curve([
      [-0.055, 0.018],
      [-0.035, 0.034],
      [0.03, 0.037],
      [0.11, 0.046],
      [L, 0.036],
      [L + 0.036, 0.01],
    ]);
  mesh.loft({ name: 'foot' + i, a: 'shoe', b: 'sole' }, N, M, (n, k, o) => {
    const x = -0.055 + ((L + 0.091) * n) / N,
      tip = n == 0 || n == N ? 0 : 1,
      w = (k / M) * 2 * PI,
      y = Math.sin(w),
      h = y > 0 ? y * (top(x) + 0.012) - 0.012 : Math.max(y * 1.4, -1) * 0.026 - 0.012;
    o.p = at(at(at(a0, fw, x), side, tip * Math.cos(w) * wide(x)), up, tip ? h : -0.02);
    o.c = -0.024 - h;
  });
}

function headOf(mesh, j) {
  const u = j.hd,
    face = across(j.f, u),
    side = cross(face, u);
  limb(
    mesh,
    { name: 'neck', a: 'skin', b: 'skin' },
    at(j.neck, u, -0.01),
    at(j.neck, u, 0.13),
    face,
    side,
    0.03,
    0.03,
    (x) => 0.046 - 0.02 * clamp(x, 0, 0.05),
    9,
    14,
  );
  const c = at(j.head, u, -0.01);
  // hair above a line that runs from the forehead down to the neck
  ball(
    mesh,
    { name: 'head', a: 'skin', b: 'hair' },
    c,
    [u, face, side],
    null,
    (q, o) => {
      const line = q[0] * 0.62 - q[1] * 0.78 - 0.05 + 0.12 * Math.abs(q[2]) * (q[1] > 0 ? 1 : 0),
        jaw = q[0] < 0 ? 1 - 0.2 * q[0] * q[0] : 1,
        r = 1 + 0.07 * clamp(line * 8, 0, 1);
      o.c = line;
      return [0.118 * r, 0.093 * r * jaw * (q[0] < 0 && q[1] > 0 ? 1.04 : 1), 0.077 * r * jaw];
    },
    18,
    26,
  );
  ball(
    mesh,
    { name: 'nose', a: 'skin', b: 'skin' },
    at(at(c, face, 0.09), u, -0.018),
    [u, face, side],
    [0.02, 0.016, 0.011],
    null,
    6,
    8,
  );
  for (const k of [-1, 1])
    ball(
      mesh,
      { name: 'ear', a: 'skin', b: 'skin' },
      at(at(c, side, k * 0.077), u, -0.012),
      [u, face, side],
      [0.024, 0.014, 0.009],
      null,
      8,
      10,
    );
}

/* ---- things ---- */

export function rod(mesh, part, a, b, r, m = 14) {
  const d = norm(sub(b, a)),
    x = across(Math.abs(d[1]) > 0.9 ? [1, 0, 0] : [0, 1, 0], d),
    y = cross(d, x),
    R = [0, r, r, 0],
    P = [a, a, b, b],
    heart = mul(add(a, b), 0.5);
  // sharp edges: the barrel and the two ends each have their own points
  for (const [i0, i1] of [
    [0, 1],
    [1, 2],
    [2, 3],
  ])
    mesh.loft(
      part,
      1,
      m,
      (i, k, o) => {
        const e = i ? i1 : i0,
          w = (k / m) * 2 * PI;
        o.p = at(at(P[e], x, R[e] * Math.cos(w)), y, R[e] * Math.sin(w));
      },
      heart,
    );
}
export function block(mesh, [a, b]) {
  const c = (x, y, z) => [x ? b[0] : a[0], y ? b[1] : a[1], z ? b[2] : a[2]];
  mesh.flat({ name: 'box', a: 'box1', b: 'box1' }, [[c(0, 1, 0), c(1, 1, 0), c(1, 1, 1), c(0, 1, 1)]]);
  mesh.flat(
    { name: 'box', a: 'box2', b: 'box2' },
    [0, 1].map((z) => [c(0, 0, z), c(1, 0, z), c(1, 1, z), c(0, 1, z)]),
  );
  mesh.flat(
    { name: 'box', a: 'box3', b: 'box3' },
    [0, 1].map((x) => [c(x, 0, 0), c(x, 0, 1), c(x, 1, 1), c(x, 1, 0)]),
  );
}

/* ---- the picture ---- */

export class Picture {
  /* The mesh seen through `eye` (a point to [x, y, depth, …] in pixels, nearer is more), w by h pixels. turn: a direction to the
     camera's right, up and towards the viewer. */
  render(mesh, eye, turn, w, h, colours) {
    if (!this.z || this.z.length < w * h) {
      this.z = new Float32Array(w * h);
      this.id = new Uint8Array(w * h);
      this.px = new Uint32Array(w * h);
      this.lit = new Uint8Array(w * h);
    }
    this.w = w;
    this.h = h;
    const { z: Z, id: ID, px: PX, lit: LIT } = this,
      { nv, nt, p, n: N, q, tri, part } = mesh;
    Z.fill(-1e9, 0, w * h);
    PX.fill(0, 0, w * h);
    ID.fill(255, 0, w * h);
    LIT.fill(0, 0, w * h);
    if (!this.s || this.s.length < nv * 4) this.s = new Float32Array(mesh.max * 4);
    const s = this.s,
      SUN = norm([-0.42, 0.66, 0.62]);
    let x0 = w,
      x1 = 0,
      y0 = h,
      y1 = 0;
    for (let v = 0; v < nv; v++) {
      const e = eye([p[v * 3], p[v * 3 + 1], p[v * 3 + 2]]),
        n = turn([N[v * 3], N[v * 3 + 1], N[v * 3 + 2]]);
      s[v * 4] = e[0];
      s[v * 4 + 1] = e[1];
      s[v * 4 + 2] = e[2];
      // light from the upper left, a little from everywhere, less where the surface turns away from the eye
      const sun = Math.max(0, dot(n, SUN)),
        edge = 1 - clamp(n[2], 0, 1);
      s[v * 4 + 3] = 0.66 + 0.46 * sun - 0.2 * edge * edge * edge;
    }
    const pal = mesh.parts.map((k) => [k.a, k.b].map((c) => colours[c])),
      hot = colours.hot;
    for (let t = 0; t < nt; t++) {
      const a = tri[t * 3],
        b = tri[t * 3 + 1],
        c = tri[t * 3 + 2],
        ax = s[a * 4],
        ay = s[a * 4 + 1],
        bx = s[b * 4],
        by = s[b * 4 + 1],
        cx = s[c * 4],
        cy = s[c * 4 + 1],
        area = (bx - ax) * (cy - ay) - (by - ay) * (cx - ax),
        id = part[t],
        flat = mesh.parts[id].flat;
      if (area == 0 || (area > 0 && !flat)) continue; // turned away
      const X0 = Math.max(0, Math.ceil(Math.min(ax, bx, cx) - 0.5)),
        X1 = Math.min(w - 1, Math.floor(Math.max(ax, bx, cx) - 0.5)),
        Y0 = Math.max(0, Math.ceil(Math.min(ay, by, cy) - 0.5)),
        Y1 = Math.min(h - 1, Math.floor(Math.max(ay, by, cy) - 0.5));
      if (X0 > X1 || Y0 > Y1) continue;
      if (X0 < x0) x0 = X0;
      if (X1 > x1) x1 = X1;
      if (Y0 < y0) y0 = Y0;
      if (Y1 > y1) y1 = Y1;
      const inv = 1 / area,
        dbx = (cy - ay) * inv,
        dcx = -(by - ay) * inv,
        [ca, cb] = pal[id],
        A = a * 4,
        B = b * 4,
        C = c * 4,
        qa = a * 3,
        qb = b * 3,
        qc = c * 3;
      for (let y = Y0; y <= Y1; y++) {
        const py = y + 0.5 - ay,
          b0 = ((X0 + 0.5 - ax) * (cy - ay) - py * (cx - ax)) * inv,
          c0 = ((bx - ax) * py - (by - ay) * (X0 + 0.5 - ax)) * inv,
          da = -dbx - dcx;
        // the pixels of this row where none of the three weights is below 0
        let from = 0,
          to = X1 - X0;
        const EPS = 1e-4;
        if (dbx > 0) from = Math.max(from, (-EPS - b0) / dbx);
        else if (dbx < 0) to = Math.min(to, (-EPS - b0) / dbx);
        else if (b0 < -EPS) continue;
        if (dcx > 0) from = Math.max(from, (-EPS - c0) / dcx);
        else if (dcx < 0) to = Math.min(to, (-EPS - c0) / dcx);
        else if (c0 < -EPS) continue;
        const a0 = 1 - b0 - c0;
        if (da > 0) from = Math.max(from, (-EPS - a0) / da);
        else if (da < 0) to = Math.min(to, (-EPS - a0) / da);
        else if (a0 < -EPS) continue;
        from = Math.ceil(from);
        for (let i = from, o = y * w + X0 + from; i <= to; i++, o++) {
          const wb = b0 + dbx * i,
            wc = c0 + dcx * i,
            wa = 1 - wb - wc;
          const z = wa * s[A + 2] + wb * s[B + 2] + wc * s[C + 2];
          if (z <= Z[o]) continue;
          Z[o] = z;
          ID[o] = id;
          let l = wa * s[A + 3] + wb * s[B + 3] + wc * s[C + 3];
          const cover = wa * q[qa] + wb * q[qb] + wc * q[qc],
            m = wa * q[qa + 1] + wb * q[qb + 1] + wc * q[qc + 1];
          let k = cover > 0 ? cb : ca;
          if (ca != cb && cover > 0 && cover < 0.007 && !flat) l *= 0.86; // the hem
          let r = k[0],
            g = k[1],
            u = k[2];
          LIT[o] = m > 0 ? 1 : 0;
          if (m > 0) {
            const f = wa * q[qa + 2] + wb * q[qb + 2] + wc * q[qc + 2],
              e = Math.min(1, m * 7), // soft at the edge
              line = 0.5 + 0.5 * Math.cos(f * 2 * PI),
              full = (0.8 + 0.24 * Math.min(1, m * 1.5)) * (1 - 0.2 * line * line * line * Math.min(1, m * 4));
            r += (hot[0] * full - r) * e;
            g += (hot[1] * full + 26 * m * (1 - line) - g) * e;
            u += (hot[2] * full + 20 * m * (1 - line) - u) * e;
          }
          if (l > 1) {
            const e = (l - 1) * 1.6;
            r += (255 - r) * e;
            g += (255 - g) * e;
            u += (255 - u) * e;
            l = 1;
          }
          PX[o] = 0xff000000 | (Math.min(255, u * l) << 16) | (Math.min(255, g * l) << 8) | Math.min(255, r * l);
        }
      }
    }
    this.box = [x0, y0, x1, y1]; // the pixels in use, all others are empty
    this.edges();
    return this;
  }
  /* A thin shade where something nearer ends, so that a leg stands out from the one behind it. */
  edges() {
    const { w, h, z: Z, px: PX } = this,
      [x0, y0, x1, y1] = this.box,
      far = Math.max(1, Math.round(h / 330)),
      from = Math.max(far, x0),
      to = Math.min(w - 1 - far, x1);
    for (let y = Math.max(far, y0); y <= Math.min(h - 1 - far, y1); y++)
      for (let x = from, o = y * w + from; x <= to; x++, o++) {
        if (!PX[o]) continue;
        const z = Z[o],
          gap = Math.max(Z[o - far], Z[o + far], Z[o - far * w], Z[o + far * w]) - z;
        if (gap < 0.03) continue;
        const k = 1 - 0.34 * Math.min(1, (gap - 0.03) / 0.05),
          c = PX[o];
        PX[o] = 0xff000000 | ((((c >> 16) & 255) * k) << 16) | ((((c >> 8) & 255) * k) << 8) | ((c & 255) * k);
      }
  }
}
