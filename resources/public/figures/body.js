/* The body of the moving figures: a closed surface around the skeleton of figure.js with all its muscles on it, as in an anatomy
   picture: white, and red where a move works them. It is drawn with a depth for every pixel, so nothing that lies behind can
   appear in front. Own work, no library.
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

/* The areas a move can name, and the muscles that turn red for each. */
export const AREAS = {
  quad: ['rectus', 'vastus'],
  ham: ['ham'],
  glute: ['glute', 'glutemed'],
  calf: ['gastro'],
  soleus: ['soleus'],
  shin: ['tibialis'],
  inner: ['adductor'],
  hipfront: ['iliopsoas'],
  hipside: ['glutemed', 'tfl'],
  outershin: ['peroneus'],
  core: ['abs', 'oblique'],
  belly: ['abs'],
  waist: ['oblique'],
  side: ['oblique', 'lat'],
  chest: ['pec'],
  back: ['lat', 'trap', 'teres'],
  lowback: ['erector'],
  midback: ['trap'],
  cuff: ['infra', 'reardelt'],
  delt: ['delt', 'reardelt'],
  biceps: ['biceps'],
  triceps: ['triceps'],
};
/* Muscles that belong together: only a faint line between them, as between the parts of one muscle. */
const GROUPS = [
  ['rectus', 'vastus'],
  ['glute', 'glutemed'],
  ['gastro', 'soleus'],
  ['delt', 'reardelt'],
  ['biceps', 'brachialis'],
  ['trap', 'uppertrap'],
  ['infra', 'teres'],
];

/* On a limb a muscle is a spindle: from x0 to x1 along the bone (m), round the angle th (0 is the front, 90 the outer side), half
   as wide as w (degrees), swelling by `up` (m), its fibres slanted by `skew`, its line round the limb by `turn` (degrees). */
const THIGH_M = [
  ['rectus', 0.03, 0.375, 3, 27, 0.009, 0],
  ['vastus', 0.04, 0.415, 50, 34, 0.009, 1.2],
  ['vastus', 0.17, 0.432, -40, 25, 0.011, -1.2],
  ['sartorius', -0.05, 0.43, -38, 10, 0.004, 0, -66],
  ['tfl', -0.06, 0.14, 62, 20, 0.004, 0],
  ['iliopsoas', -0.05, 0.12, -14, 22, 0.004, 0, -8],
  ['adductor', -0.03, 0.29, -72, 27, 0.006, -1.4],
  ['adductor', -0.02, 0.42, -108, 17, 0.004, 0],
  ['glute', -0.08, 0.1, 160, 66, 0, 1.6],
  ['ham', 0.05, 0.43, 146, 32, 0.01, 0.5],
  ['ham', 0.05, 0.43, -150, 32, 0.01, -0.5],
];
const SHIN_M = [
  ['gastro', 0, 0.23, 146, 36, 0.018, 1.2],
  ['gastro', 0, 0.255, -146, 37, 0.02, -1.2],
  ['soleus', 0.09, 0.36, 112, 25, 0.004, 0.6],
  ['soleus', 0.09, 0.36, -116, 26, 0.004, -0.6],
  ['peroneus', 0.02, 0.37, 62, 21, 0.003, 0],
  ['tibialis', 0, 0.39, 10, 32, 0.005, 1.2],
];
const UPPER_M = [
  ['biceps', 0.05, 0.275, 20, 27, 0.011, 0],
  ['biceps', 0.05, 0.275, -21, 27, 0.011, 0],
  ['brachialis', 0.12, 0.29, 68, 22, 0.004, 0],
  ['brachialis', 0.13, 0.29, -68, 20, 0.003, 0],
  ['triceps', 0.02, 0.24, 134, 38, 0.009, 1.2],
  ['triceps', 0.02, 0.235, -136, 38, 0.009, -1.2],
];
const FORE_M = [
  ['forearm', -0.03, 0.17, 42, 32, 0.004, 0],
  ['forearm', -0.01, 0.2, -10, 29, 0.004, 0.6],
  ['forearm', 0, 0.21, -60, 31, 0.004, 0],
  ['forearm', 0, 0.2, 92, 28, 0.004, 0],
  ['forearm', 0, 0.21, 138, 28, 0.003, 0],
  ['forearm', 0.01, 0.2, -118, 32, 0.003, 0],
];
// the shoulder has a cap of its own, whose angle 0 points away from the trunk: its front is below 0
const DELT_M = [
  ['delt', -0.085, 0.145, -58, 34, 0, 1.6],
  ['delt', -0.085, 0.155, 0, 31, 0, 0],
  ['reardelt', -0.085, 0.145, 58, 34, 0, -1.6],
];
const NECK_M = [
  ['neck', -0.02, 0.15, 38, 20, 0.004, 0, 34],
  ['neck', -0.02, 0.15, -38, 20, 0.004, 0, -34],
  ['neck', -0.02, 0.12, 6, 14, 0.002, 0],
  ['uppertrap', -0.02, 0.15, 160, 40, 0.003, 0],
  ['uppertrap', -0.02, 0.15, -160, 40, 0.003, 0],
];
const YOKE_M = [['uppertrap', -0.045, 0.17, 0, 180, 0, 0]];

/* Each muscle's say about a point: put(number, h, f, up). h: how far inside (1 the middle, 0 the edge, below 0 outside); f grows
   by 1 from fibre to fibre. */
const spindles = (list) => (x, th, put) =>
  list.forEach(([, x0, x1, a, w, up, skew, turn = 0], i) => {
    const X = (2 * x - x0 - x1) / (x1 - x0);
    if (Math.abs(X) > 1.3) return;
    const t = wrap(th - (a + turn * X) * deg) / (w * deg);
    put(i, 1 - Math.abs(X) ** 2.6 - t * t, (t / Math.sqrt(Math.max(0.15, 1 - X * X))) * 3 + skew * X * 2, up);
  });

/* On the trunk: s is the height above the hips along the spine, a the angle from the front, b that from the spine. */
const TRUNK = 'abs abs abs abs oblique iliopsoas glutemed pec lat erector trap infra teres'.split(' ');
function trunk(s, th, put) {
  const a = Math.abs(th) / deg,
    b = 180 - a,
    block = (x, w, y, l) => 1 - (Math.abs(x / w) ** 3 + Math.abs(y / l) ** 3);
  [
    [0.035, 0.07],
    [0.137, 0.033],
    [0.203, 0.033],
    [0.268, 0.033],
  ].forEach(([c, l], i) => put(i, block(a - 15.5, 15, s - c, l) * 1.3, (a - 15) / 5, 0.005));
  put(4, (1 - ((a - 66) / 40) ** 2 - ((s - 0.17 - (a - 60) * 0.0006) / 0.165) ** 2) * 1.2, s * 34 + a / 9, 0.004);
  const groin = a - 30 - (0.06 - s) * 160;
  put(5, 1.1 - (groin / 13) ** 2 - ((s + 0.005) / 0.07) ** 2, groin / 5, 0.002);
  put(6, 1.1 - ((a - 112) / 40) ** 2 - ((s - 0.02) / 0.075) ** 2, Math.atan2(s + 0.14, (a - 100) / 420) * 10, 0.003);
  put(
    7,
    (1 - (Math.abs(a - 44) / 43) ** 3 - (Math.abs(s - 0.39 - (a - 40) * 0.0006) / (0.078 - a * 0.0002)) ** 3) * 1.3,
    Math.atan2(s - 0.44, (88 - a) / 420) * 7,
    0.011,
  );
  // the broad back muscle: from the lower spine up and out to the armpit
  const edge = 14 + 84 * clamp((s - 0.07) / 0.25, 0, 1) ** 0.75;
  put(
    8,
    Math.min((s - 0.07) / 0.05, (0.4 - s - Math.max(0, 44 - b) * 0.0026) / 0.03, (edge - b) / 14, (b - 1) / 5),
    Math.atan2(0.45 - s, (104 - b) / 420) * 12,
    0.007,
  );
  put(
    9,
    Math.min((0.17 - s) / 0.03, (s + 0.03) / 0.03, (b - 1.5) / 4, (23 - b - Math.max(0, s - 0.05) * 130) / 5),
    (b - 12) / 4,
    0.005,
  ); // beside the spine
  put(10, Math.min((54 * (1 - Math.max(0, 0.41 - s) / 0.17) - b) / 14, (b - 0.8) / 5), s * 60 - b / 14, 0.004);
  put(
    11,
    (1 - ((b - 57) / 32) ** 2 - ((s - 0.385 - (b - 50) * 0.0007) / 0.052) ** 2) * 1.3,
    Math.atan2(s - 0.43, (92 - b) / 420) * 8,
    0.006,
  );
  put(12, (1 - ((b - 66) / 24) ** 2 - ((s - 0.335 - (b - 60) * 0.0012) / 0.022) ** 2) * 1.1, s * 90, 0.004);
}

/* The muscles of a part as a picture that is wound round it: which muscle is where (0: a tendon or a bone, else its number + 1),
   and how light, with fibres and borders. Made once, when first needed. round: how thick the part is about, its radius in m. */
const STRONG = 0.0042, // half as wide as the line between two groups, in m
  FAINT = 0.0024;
class Skin {
  constructor(names, muscles, x0, x1, W, H, round, twoSided = false) {
    Object.assign(this, { names, W, H, n: names.length, twoSided });
    const id = (this.id = new Uint8Array(W * H)),
      shade = (this.shade = new Uint8Array(W * H)), // 200 is 1
      group = [0, ...names.map((name) => 1 + GROUPS.findIndex((g) => g.includes(name)) || 100 + names.indexOf(name))];
    // the trunk's right half is the mirror of its left
    for (let y = 0; y < H; y++)
      for (let k = 0; k < (twoSided ? W / 2 : W); k++) {
        let best = 0,
          own = 0,
          fibre = 0;
        muscles(x0 + ((x1 - x0) * (y + 0.5)) / H, wrap(((k + 0.5) / W) * 2 * PI), (i, h, f) => {
          if (h > best) {
            best = h;
            own = i + 1;
            fibre = f;
          }
        });
        const line = 0.5 + 0.5 * Math.cos(fibre * 2 * PI),
          light = own ? Math.round(200 * (1 - 0.1 * line ** 3)) : 200;
        id[y * W + k] = own;
        shade[y * W + k] = light;
        if (twoSided) {
          id[y * W + W - 1 - k] = own;
          shade[y * W + W - 1 - k] = light;
        }
      }
    // the borders: as wide in metres everywhere, strong between two groups, faint inside one
    const dy = (x1 - x0) / H,
      dx = (2 * PI * round) / W,
      ry = Math.ceil(STRONG / dy),
      rx = Math.ceil(STRONG / dx),
      near = [];
    for (let b = -ry; b <= ry; b++)
      for (let a = -rx; a <= rx; a++) {
        const far = Math.hypot(a * dx, b * dy);
        if ((a || b) && far < STRONG) near.push([a, b, far]);
      }
    near.sort((a, b) => a[2] - b[2]);
    for (let y = 0; y < H; y++)
      for (let k = 0; k < W; k++) {
        const own = id[y * W + k];
        let strong = 1,
          faint = 1;
        for (const [a, b, far] of near) {
          if (y + b < 0 || y + b >= H) continue;
          const other = id[(y + b) * W + ((k + a + W) % W)],
            // left and right of the middle, the same muscle is two
            twin = twoSided && own && other == own && k < W / 2 != (k + a + W) % W < W / 2;
          if (other == own && !twin) continue;
          if (group[other] != group[own] || twin) {
            strong = far / STRONG;
            break;
          }
          if (faint == 1) faint = Math.min(1, far / FAINT);
        }
        shade[y * W + k] *= Math.min(0.42 + 0.58 * strong ** 1.5, 0.64 + 0.36 * faint);
      }
    if (twoSided)
      for (let y = 0; y < H; y++) for (let k = 0; k < W / 2; k++) if (id[y * W + k]) id[y * W + k] += this.n;
  }
  /* For each number its colour: role(name, side) is 1 for a main muscle, 2 for one that helps, 0 for the others. */
  roles(role, side) {
    const lit = new Uint8Array(2 * this.n + 1);
    this.names.forEach((name, i) => {
      lit[i + 1] = role(name, this.twoSided ? 0 : side);
      lit[i + 1 + this.n] = role(name, 1);
    });
    return lit;
  }
}
const limbSkin = (list, L, ra, rb, W, H, round) =>
  new Skin(
    list.map((m) => m[0]),
    spindles(list),
    -ra,
    L + rb,
    W,
    H,
    round,
  );
let skins = null;
const makeSkins = () => ({
  trunk: new Skin(TRUNK, trunk, -0.09, 0.53, 400, 300, 0.13, true),
  thigh: limbSkin(THIGH_M, 0.43, 0.06, 0.05, 240, 250, 0.075),
  shin: limbSkin(SHIN_M, 0.43, 0.049, 0.032, 160, 240, 0.045),
  upper: limbSkin(UPPER_M, 0.29, 0.05, 0.037, 160, 170, 0.05),
  fore: limbSkin(FORE_M, 0.26, 0.037, 0.026, 128, 140, 0.035),
  delt: limbSkin(DELT_M, 0.12, 0.046, 0.03, 160, 90, 0.055),
  neck: limbSkin(NECK_M, 0.14, 0.03, 0.03, 128, 90, 0.045),
  yoke: limbSkin(YOKE_M, 0.17, 0.045, 0.045, 96, 100, 0.045),
  glute: new Skin(
    ['glute', 'glutemed'],
    (x, th, put) => {
      put(0, 1.15 - (Math.abs(x) / 1.02) ** 2.4 - ((th - 0.15) / 2) ** 2, th * 3.4 + x * 3.2, 0);
      // the one above and beside it, on the outer side of the hip
      put(1, 1.5 - ((x + 0.75) / 0.75) ** 2 - ((th - 1.5) / 0.85) ** 2, Math.atan2(th - 1.4, x - 0.6) * 9, 0);
    },
    -1,
    1,
    192,
    100,
    0.07,
  ),
});
/* How much the muscles swell the body at a point. */
const swell = (muscles, x, th) => {
  let up = 0;
  muscles(x, th, (i, h, f, u) => {
    if (h > 0) up = Math.max(up, u * Math.min(1, h * 1.5));
  });
  return up;
};

/* ---- the surface ---- */

/* Points with what a pixel needs: place, normal, and where on the part's skin it is (round it and along it, both 0 to 1). */
export class Mesh {
  constructor(max = 26000) {
    this.max = max;
    this.p = new Float32Array(max * 3);
    this.n = new Float32Array(max * 3);
    this.q = new Float32Array(max * 2);
    this.tri = new Uint16Array(max * 6);
    this.part = new Uint8Array(max * 2);
    this.clear();
  }
  clear() {
    this.nv = this.nt = 0;
    this.parts = []; // {name, colour} or {name, skin, lit}
  }
  /* A skin over n+1 rings of m+1 points. place(i, k, o) sets o.p, and o.v, the place along the skin. `heart`: a point inside, for a skin that
     isn't closed. */
  loft(part, n, m, place, heart = [0, 0, 0]) {
    const id = this.parts.push(part) - 1,
      v0 = this.nv,
      t0 = this.nt,
      { p, n: N, q } = this,
      o = {};
    for (let i = 0; i <= n; i++)
      for (let k = 0; k <= m; k++) {
        place(i, k, o);
        const v = this.nv++ * 3;
        p[v] = o.p[0];
        p[v + 1] = o.p[1];
        p[v + 2] = o.p[2];
        N[v] = N[v + 1] = N[v + 2] = 0;
        q[(v / 3) * 2] = k / m;
        q[(v / 3) * 2 + 1] = o.v ?? 0;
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

/* What is the same in every pose, the shape of a part, is worked out once. */
const shapes = {};
function kept(name, v, make) {
  const s = (shapes[name] ??= []);
  return (s[v] ??= make());
}

/* A limb from a to b: rings along it, round at both ends. radius(x, angle): its angle is 0 at the front and 90 degrees on the side
   `outer`. part.keep: the radius is the same in every pose. */
function limb(mesh, part, a, b, front, outer, ra, rb, radius, n = 16, m = 18) {
  const L = len(sub(b, a)),
    d = norm(sub(b, a)),
    f = across(front, d),
    o0 = across(outer, d);
  let s = cross(d, f);
  if (dot(s, o0) < 0) s = mul(s, -1);
  const E = 3; // rings of a round end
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
      R = r * (part.keep ? kept(part.keep, i * (m + 1) + k, () => radius(x, angle)) : radius(x, angle)),
      c = Math.cos(th) * R,
      e = Math.sin(th) * R;
    o.p = [
      a[0] + d[0] * x + f[0] * c + s[0] * e,
      a[1] + d[1] * x + f[1] * c + s[1] * e,
      a[2] + d[2] * x + f[2] * c + s[2] * e,
    ];
    o.v = (x + ra) / (L + ra + rb);
  });
}
/* A ball stretched along three directions at right angles. */
function ball(mesh, part, c, ax, r, shape, n = 14, m = 20) {
  mesh.loft(part, n, m, (i, k, o) => {
    const v = (i / n) * PI,
      w = (k / m) * 2 * PI,
      q = [Math.cos(v), Math.sin(v) * Math.cos(w), Math.sin(v) * Math.sin(w)];
    let R = r;
    if (shape) R = shape(q);
    o.p = add(c, add(mul(ax[0], q[0] * R[0]), add(mul(ax[1], q[1] * R[1]), mul(ax[2], q[2] * R[2]))));
  });
}

/* The whole person. j: the joints (skeleton in figure.js); lit(area, i): 1 if this area is a main one on side i, 2 if
   it helps, else 0. */
export function person(mesh, j, lit, feet) {
  skins ??= makeSkins();
  const areas = Object.entries(AREAS),
    role = (muscle, i) => {
      const all = areas.filter(([, all]) => all.includes(muscle)).map(([area]) => lit(area, i));
      return all.includes(1) ? 1 : all.includes(2) ? 2 : 0;
    },
    skinned = (name, skin, i) => ({ name: name + (i ?? ''), skin, lit: skin.roles(role, i) }),
    plain = (name) => ({ name, colour: 'bone' });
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
  mesh.loft(skinned('trunk', skins.trunk), N, 36, (i, k, o) => {
    const { h, c, side, front } = rings[i],
      th = wrap((k / 36) * 2 * PI),
      up = kept('trunk', i * 37 + k, () => swell(trunk, h, th)),
      tip = i == 0 || i == N ? 0 : 1,
      x = Math.sin(th),
      y = Math.cos(th);
    // a groove down the spine, and a chest and back flatter than an ellipse
    const spine = 0.006 * Math.exp(-(((180 - Math.abs(th / deg)) / 9) ** 2)) * clamp(h / 0.1, 0, 1),
      R = tip * (1 + (0.09 * (1 - Math.cos(4 * th))) / 2);
    const w = R * WIDE(h) + up * tip,
      e = R * DEEP(h) + (up - spine) * tip;
    o.p = at(at(c, side, x * w), front, y * e);
    o.v = i / N;
  });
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
      tf = across(kf, td);
    limb(
      mesh,
      { ...skinned('thigh', skins.thigh, i), keep: 'thigh' },
      H,
      K,
      tf,
      out,
      0.06,
      0.05,
      (x, th) =>
        R_THIGH(clamp(x, 0, 0.43)) +
        swell(spindles(THIGH_M), x, th) +
        0.006 * Math.exp(-(((x - 0.43) / 0.035) ** 2) - (th / 0.6) ** 2), // the kneecap
      28,
      26,
    );
    limb(
      mesh,
      { ...skinned('shin', skins.shin, i), keep: 'shin' },
      K,
      A,
      across(kf, sd),
      out,
      0.049,
      0.032,
      (x, th) => R_SHIN(clamp(x, 0, 0.43)) + swell(spindles(SHIN_M), x, th),
      24,
      22,
    );
    // the buttock, from the back of the hip to under the thigh
    const back = norm(add(mul(f, -1), mul(tf, -0.9))),
      g0 = at(at(at(H, f, -0.042), d, 0.035), out, -0.018),
      g1 = at(at(H, td, 0.055), tf, -0.03);
    limb(mesh, skinned('glute', skins.glute, i), g0, g1, back, out, 0.066, 0.062, () => 0.07, 16, 20);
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
      // out to the side while the arm hangs, up when it is lifted sideways, forwards when it is laid across the chest
      away = across(add(add(side, mul(d, 0.6)), mul(f, 1.6 * Math.max(0, -dot(ud, side)))), ud);
    let us = cross(ud, uf);
    if (dot(us, side) < 0) us = mul(us, -1);
    limb(
      mesh,
      { ...skinned('upper', skins.upper, i), keep: 'upper' },
      S,
      E,
      uf,
      us,
      0.05,
      0.037,
      (x, th) => R_UPPER(clamp(x, 0, 0.29)) + swell(spindles(UPPER_M), x, th),
      25,
      20,
    );
    // the shoulder's cap: where its muscle ends it dips under the arm
    let back0 = cross(ud, away);
    if (dot(back0, add(f, mul(d, 0.5))) > 0) back0 = mul(back0, -1);
    limb(
      mesh,
      { ...skinned('delt', skins.delt, i), keep: 'delt' },
      S,
      at(S, ud, 0.12),
      away,
      back0,
      0.046,
      0.03,
      (x, th) => {
        let h = -1;
        spindles(DELT_M)(x, th, (n, v) => (h = Math.max(h, v)));
        return R_UPPER(clamp(x, 0, 0.29)) + clamp(0.03 * h, -0.012, 0.011);
      },
      16,
      22,
    );
    limb(
      mesh,
      { ...skinned('fore', skins.fore, i), keep: 'fore' },
      E,
      W,
      across(bend, fd),
      us,
      0.037,
      0.026,
      (x, th) => R_FORE(clamp(x, 0, 0.26)) + swell(spindles(FORE_M), x, th),
      13,
      14,
    );
    // the slope from the neck to the shoulder
    limb(
      mesh,
      skinned('yoke', skins.yoke, i),
      at(j.neck, d, -0.008),
      at(S, d, -0.018),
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
  headOf(mesh, j, skinned('neck', skins.neck), plain);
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
    { name: 'hand' + i, colour: 'bone' },
    at(W, along, 0.035),
    [along, wide, thin],
    [0.055, 0.036, 0.022],
    null,
    8,
    10,
  );
}

/* A foot from the ankle A towards the toe T: up is where the shin comes from, the front when the toes point down. */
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
  mesh.loft({ name: 'foot' + i, colour: 'bone' }, N, M, (n, k, o) => {
    const x = -0.055 + ((L + 0.091) * n) / N,
      tip = n == 0 || n == N ? 0 : 1,
      w = (k / M) * 2 * PI,
      y = Math.sin(w),
      h = y > 0 ? y * (top(x) + 0.012) - 0.012 : Math.max(y * 1.4, -1) * 0.026 - 0.012;
    o.p = at(at(at(a0, fw, x), side, tip * Math.cos(w) * wide(x)), up, tip ? h : -0.02);
  });
}

function headOf(mesh, j, neck, plain) {
  const u = j.hd,
    face = across(j.f, u),
    side = cross(face, u);
  limb(
    mesh,
    neck,
    at(j.neck, u, -0.01),
    at(j.neck, u, 0.13),
    face,
    side,
    0.03,
    0.03,
    (x, th) => 0.045 - 0.02 * clamp(x, 0, 0.05) + swell(spindles(NECK_M), x, th),
    9,
    14,
  );
  const c = at(j.head, u, -0.01);
  ball(
    mesh,
    plain('head'),
    c,
    [u, face, side],
    null,
    (q) => {
      const jaw = q[0] < 0 ? 1 - 0.2 * q[0] * q[0] : 1;
      return [0.12, 0.096 * jaw * (q[0] < 0 && q[1] > 0 ? 1.04 : 1), 0.079 * jaw];
    },
    18,
    26,
  );
  ball(mesh, plain('nose'), at(at(c, face, 0.086), u, -0.022), [u, face, side], [0.03, 0.017, 0.013], null, 6, 8);
  for (const k of [-1, 1])
    ball(
      mesh,
      plain('ear'),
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
  mesh.flat({ name: 'box', colour: 'box1' }, [[c(0, 1, 0), c(1, 1, 0), c(1, 1, 1), c(0, 1, 1)]]);
  mesh.flat(
    { name: 'box', colour: 'box2' },
    [0, 1].map((z) => [c(0, 0, z), c(1, 0, z), c(1, 1, z), c(0, 1, z)]),
  );
  mesh.flat(
    { name: 'box', colour: 'box3' },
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
    const { hot, help, muscle, bone } = colours,
      looks = mesh.parts.map((k) => (k.skin ? k : { colour: colours[k.colour] }));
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
        { skin, lit, colour } = looks[id],
        A = a * 4,
        B = b * 4,
        C = c * 4,
        qa = a * 2,
        qb = b * 2,
        qc = c * 2;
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
          let k = colour,
            role = 0;
          if (skin) {
            const u = wa * q[qa] + wb * q[qb] + wc * q[qc],
              v = wa * q[qa + 1] + wb * q[qb + 1] + wc * q[qc + 1],
              e = Math.min(skin.H - 1, Math.max(0, (v * skin.H) | 0)) * skin.W + (((u * skin.W) | 0) % skin.W),
              which = skin.id[e];
            role = lit[which];
            k = role == 1 ? hot : role ? help : which ? muscle : bone;
            // the shade from the four points around, so that the lines are smooth
            const fu = u * skin.W - 0.5 + skin.W,
              fv = Math.min(skin.H - 1.001, Math.max(0, v * skin.H - 0.5)),
              iu = fu | 0,
              iv = fv | 0,
              du = fu - iu,
              dv = fv - iv,
              e0 = iv * skin.W + (iu % skin.W),
              e1 = iv * skin.W + ((iu + 1) % skin.W),
              S = skin.shade;
            l *=
              ((S[e0] * (1 - du) + S[e1] * du) * (1 - dv) + (S[e0 + skin.W] * (1 - du) + S[e1 + skin.W] * du) * dv) /
              200;
          }
          LIT[o] = role;
          let r = k[0],
            g = k[1],
            u = k[2];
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
