/* The strength exercises as moves for figure.js. The ids are those of coach.strength/exercises, the mistakes' ids those of
   coach.exercise-texts. pose(u, mistake, round): u goes from 0, the start, to 1, the turning point. */
import { MOVES, V, mix, mix3, sin, cos, ik, TORSO, THIGH, SHIN } from './figure.js';

const hang = (dx = 0) => ({
  to: (sh) => [sh[0] + dx, sh[1] - Math.sqrt(0.547 ** 2 - dx * dx), sh[2] * 1.12],
  pole: [-1, 0, 0],
});
const legsFrom = (s, t) => [0.43 * (sin(s) - sin(t)), 0.09 + 0.43 * (cos(s) + cos(t)), 0];
function squat(u, m, goblet) {
  let heel = m == 'heels' ? 0.075 * u : 0,
    p = legsFrom(mix(3, 30, u), mix(4, 86, u));
  p = [p[0] + heel * 1.1, p[1] + heel, 0];
  let lean = (Math.asin(Math.min(0.95, ((goblet ? -0.06 : 0.03) - p[0]) / TORSO)) * 180) / Math.PI;
  if (m == 'round') lean += 14 * u;
  const out = m == 'cave' ? mix(0.3, -0.62, u) : 0.38,
    feet = [-1, 1].map((k) => ({
      at: [heel * 0.7, 0.09 + heel, k * 0.15],
      toe: [1, heel ? -heel * 5 : 0, k * 0.3],
      pole: [1, 0, k * out],
      drop: heel ? -0.045 : -0.05,
    }));
  const r = { pelvis: p, lean, round: m == 'round' ? 0.11 * u : 0, feet },
    d = [sin(lean), cos(lean), 0],
    f = [cos(lean), -sin(lean), 0],
    neck = V.at(p, d, TORSO);
  if (goblet) {
    const c = V.at(V.at(neck, d, -0.12), f, 0.2);
    r.hands = [-1, 1].map((k) => ({ to: V.at(c, [0, 0, 1], k * 0.05), pole: [0, -1, k * 0.35] }));
    r.props = [{ t: 'db', at: V.at(c, [0, 1, 0], -0.03), ax: [0, 1, 0] }];
  } else {
    const c = V.at(V.at(neck, d, -0.01), f, -0.1);
    r.hands = [-1, 1].map((k) => ({ to: V.at(c, [0, 0, 1], k * 0.36), pole: [-0.5, -1, 0] }));
    r.props = [{ t: 'bar', at: c }];
  }
  r.mark = m == 'cave' ? ['knee', 0, 1] : m == 'heels' ? ['ankle', 0, 1] : m == 'round' ? ['waist'] : null;
  return r;
}
function hinge(u, m, db) {
  let s = mix(2, 8, u),
    t = mix(3, 40, u),
    lean = mix(2, 74, u);
  if (m == 'bend') {
    s = mix(2, 32, u);
    t = mix(3, 72, u);
    lean = mix(2, 42, u);
  }
  const p = legsFrom(s, t),
    d = [sin(lean), cos(lean), 0],
    bx = mix(0.14, 0.13, u) + (m == 'far' ? 0.24 * u : m == 'bend' ? 0.12 * u : 0);
  const feet = [-1, 1].map((k) => ({ at: [0, 0.09, k * 0.11], toe: [1, 0, k * 0.12], pole: [1, 0, k * 0.08] }));
  const to = (k) => (sh) => {
    const dx = bx - sh[0];
    return [bx, sh[1] - Math.sqrt(Math.max(0.05, 0.545 ** 2 - dx * dx)), k * 0.23];
  };
  const r = {
    pelvis: p,
    lean,
    round: m == 'round' ? 0.13 * u : 0,
    nod: 0.15 * u,
    feet,
    hands: [-1, 1].map((k) => ({ to: to(k), pole: [-1, 0, k * 0.2] })),
  };
  const neck = V.at(p, d, TORSO),
    sh = V.at(neck, d, -0.04),
    h = to(1)(sh);
  r.props = db
    ? [-1, 1].map((k) => ({ t: 'db', at: [h[0], h[1], k * 0.23], ax: [0, 0, 1] }))
    : [{ t: 'bar', at: [h[0], h[1], 0] }];
  r.mark = m == 'round' ? ['waist'] : m == 'far' ? ['hand', 0, 1] : m == 'bend' ? ['knee', 0, 1] : null;
  return r;
}
function splitSquat(u, m) {
  const near = m == 'near',
    fx = near ? -0.3 : 0,
    heel = near ? 0.07 * u : 0,
    p = [mix(-0.1, -0.26, u) + (near ? -0.02 : 0), mix(0.9, 0.56, u), 0],
    lean = m == 'lean' ? mix(8, 50, u) : mix(6, 15, u);
  const feet = [
    { at: [-0.84, 0.5, -0.11], toe: [-1, -0.15, 0], pole: [0.25, -1, 0], drop: -0.01 },
    {
      at: [fx + heel * 0.6, 0.09 + heel, 0.11],
      toe: [1, -heel * 5, 0.05],
      pole: [1, 0, m == 'cave' ? mix(0.1, -0.75, u) : 0.12],
      drop: heel ? -0.045 : -0.05,
    },
  ];
  const r = {
    pelvis: p,
    lean,
    feet,
    hands: [hang(), hang()],
    box: [
      [-1.05, 0, -0.45],
      [-0.72, 0.43, 0.45],
    ],
    weights: 1,
  };
  r.mark = m == 'cave' ? ['knee', 1] : m == 'near' ? ['ankle', 1] : m == 'lean' ? ['neck'] : null;
  return r;
}
function calf(u, m) {
  const a = m == 'short' ? mix(4, 20, u) : mix(-22, 46, u),
    ball = [0.05, 0.19],
    k = m == 'knees' ? mix(38, 8, u) : 0;
  const an = [ball[0] - 0.14 * cos(a), ball[1] + 0.14 * sin(a) + 0.045],
    s = k,
    t = k * 0.9,
    p = [an[0] + 0.43 * (sin(s) - sin(t)) + 0.02, an[1] + 0.43 * (cos(s + 1) + cos(t + 1)) - 0.004, 0];
  const feet = [-1, 1].map((q) => ({
    at: [an[0], an[1], q * 0.1],
    toe: [cos(a), -sin(a), q * 0.05],
    pole: [1, 0, 0],
    drop: -0.045,
  }));
  return {
    pelvis: p,
    lean: 2,
    feet,
    hands: [hang(0.02), hang(0.02)],
    box: [
      [-0.02, 0, -0.3],
      [0.42, 0.145, 0.3],
    ],
    weights: 1,
    mark: m == 'short' ? ['ankle', 0, 1] : m == 'knees' ? ['knee', 0, 1] : null,
  };
}
function deadbug(u, m, n) {
  const L = n % 2,
    p = [0.1, 0.11, 0],
    ar = m == 'arch' ? 0.085 * u : 0,
    feet = [0, 1].map((i) => {
      const w = i == L ? u : 0;
      return {
        at: mix3([0.52, 0.56, i ? 0.1 : -0.1], [0.93, 0.19, i ? 0.1 : -0.1], w),
        toe: [mix(0.35, 0.5, w), 1, 0],
        pole: [-1, 1, 0],
        drop: 0,
      };
    });
  const hands = [0, 1].map((i) => {
    const w = i != L ? u : 0;
    return { to: (sh) => [sh[0] - 0.5 * w, sh[1] + mix(0.54, 0.14, w), sh[2]], pole: [0, 0, i ? 1 : -1] };
  });
  return { pelvis: p, dir: [-1, 0, 0], front: [0, 1, 0], round: -ar, feet, hands, mat: 1, mark: ar ? ['waist'] : null };
}
function row(u, m) {
  const lean = m == 'jerk' ? mix(80, 48, u) : 80,
    p = [-0.2, 0.92, 0],
    bench = [
      [-0.72, 0, -0.36],
      [0.62, 0.45, -0.06],
    ];
  const feet = [
    { at: [-0.64, 0.51, -0.14], toe: [-1, -0.1, 0], pole: [1, -1, 0], drop: -0.02 },
    { at: [-0.3, 0.09, 0.24], toe: [1, 0, 0.1], pole: [1, 0, 0.1] },
  ];
  const hands = [
    {
      to: (sh) => [m == 'jerk' ? mix(0.3, 0.2, u) : 0.3, m == 'jerk' ? mix(0.48, 0.74, u) : 0.48, -0.2],
      pole: [-1, 0, -0.2],
    },
    {
      to: (sh) => mix3([sh[0], sh[1] - 0.545, sh[2] + 0.02], [sh[0] - 0.33, sh[1] - 0.12, sh[2] + 0.02], u),
      pole: [-0.5, 1, 0.15],
    },
  ];
  return {
    pelvis: p,
    lean,
    nod: 0.1,
    twist: m == 'twist' ? -42 * u : 0,
    feet,
    hands,
    box: bench,
    weights: 2,
    mark: m == 'twist' ? ['sh', 1] : m == 'jerk' ? ['neck'] : null,
  };
}
function sidePlank(u, m) {
  const v = m == 'sag' ? u * 0.3 : u,
    sc = [0.49, 0.505, 0],
    y = mix(0.16, 0.372, v),
    p = [0.49 - Math.sqrt(0.25 - (sc[1] - y) ** 2), y, m == 'bend' ? -0.2 * u : 0],
    d = V.norm(V.sub(sc, p)),
    f = V.norm(V.sub([0, 0, 1], V.mul(d, d[2]))),
    s = V.cross(f, d);
  const fy = 0.1,
    ax = p[0] - Math.sqrt(Math.max(0.1, 0.855 ** 2 - (y - fy) ** 2 - p[2] ** 2));
  const feet = [0, 1].map((i) => ({ at: [ax, fy + (i ? 0.07 : -0.03), 0], toe: [0, 0, 1], pole: [0, 0, 1], drop: 0 }));
  return {
    pelvis: p,
    dir: d,
    front: f,
    feet,
    hands: [
      { to: (sh) => [sh[0] + 0.01, 0.045, 0.25], pole: [0, -1, -0.6] },
      { to: V.at(V.at(p, s, 0.13), d, 0.03), pole: [0.2, 1, -0.3] },
    ],
    mat: 1,
    mark: m == 'sag' || m == 'bend' ? ['pelvis'] : null,
  };
}

function stepUp(u, m) {
  const p = [mix(-0.23, 0.12, u), mix(0.93, 1.3, u), 0],
    hump = Math.sin(Math.PI * u),
    lean = m == 'lean' ? mix(28, 46, hump) : mix(12, 3, u) + 10 * hump;
  const feet = [
    {
      at: [mix(-0.27, 0.12, u) - 0.05 * hump, mix(0.09, 0.45, u), -0.1],
      toe: [1, -0.25 * hump, 0],
      pole: [1, 0, -0.1],
    },
    { at: [0.13, 0.45, 0.1], toe: [1, 0, 0.05], pole: [1, 0, m == 'cave' ? -0.75 * (1 - u * 0.7) : 0.12] },
  ];
  return {
    pelvis: p,
    lean,
    feet,
    hands: [hang(), hang()],
    box: [
      [-0.02, 0, -0.3],
      [0.45, 0.36, 0.3],
    ],
    weights: 1,
    mark: m == 'cave' ? ['knee', 1] : m == 'lean' ? ['neck'] : null,
    markAt: m == 'cave' ? 1 - u : 1,
  };
}
function pushUp(u, m) {
  const a = [-0.93, 0.15],
    ys = mix(0.575, 0.2, u),
    L = 1.315,
    th = Math.asin((ys - a[1]) / L),
    sh = [a[0] + L * Math.cos(th), ys, 0],
    sag = m == 'sag' ? 0.05 + 0.1 * u : 0,
    p = [a[0] + 0.855 * Math.cos(th), Math.max(a[1] + 0.855 * Math.sin(th) - sag, 0.1), 0];
  const d = V.norm(V.sub(sh, p)),
    f = [d[1], -d[0], 0],
    feet = [-1, 1].map((k) => ({ at: [a[0], a[1], k * 0.09], toe: [0.9, -1, 0], pole: [0, -1, 0], drop: 0 }));
  return {
    pelvis: p,
    dir: d,
    front: f,
    nod: -0.12,
    feet,
    hands: [-1, 1].map((k) => ({
      to: [0.33, 0.04, k * (m == 'flare' ? 0.36 : 0.25)],
      pole: m == 'flare' ? [-0.1, 0.1, k] : [-1, 0.35, k * 0.45],
    })),
    mat: 1,
    mark: sag ? ['pelvis'] : m == 'flare' ? ['elbow', 0, 1] : null,
  };
}
function pullUp(u, m) {
  if (m == 'half') u = 0.3 + 0.35 * u;
  const B = 2.02,
    lean = m == 'swing' ? mix(4, -34, u) : mix(2, -14, u),
    ny = mix(B - 0.52, B - 0.06, u),
    d = [sin(lean), cos(lean), 0],
    n = [-0.03 - 0.07 * u, ny + 0.04, 0],
    p = V.at(n, d, -TORSO);
  return {
    pelvis: p,
    lean,
    nod: 0.05,
    feet: [-1, 1].map((k) => ({
      at: [p[0] - 0.26 + (m == 'swing' ? 0.5 * u : 0), p[1] - 0.68, k * 0.07],
      toe: [-0.1, -1, 0],
      pole: [1, 0, 0],
      drop: 0,
    })),
    hands: [-1, 1].map((k) => ({ to: [0, B - 0.02, k * 0.29], pole: [0.1, -1, k * 0.6] })),
    props: [{ t: 'rail', at: [0, B, 0] }],
    mark: m == 'half' ? ['elbow', 0, 1] : m == 'swing' ? ['pelvis'] : null,
  };
}
function rotateOut(u, m) {
  const a = mix(-52, 48, u),
    el = m == 'elbow' ? 0.2 * u : 0;
  return {
    pelvis: [0, 0.94, 0],
    lean: 2,
    twist: m == 'turn' ? 34 * u : 0,
    feet: [-1, 1].map((k) => ({ at: [0, 0.09, k * 0.12], toe: [1, 0, k * 0.15], pole: [1, 0, 0] })),
    hands: [
      hang(),
      {
        to: (sh) => [sh[0] + 0.26 * cos(a), sh[1] - 0.285 + el * 0.55, sh[2] + 0.02 + 0.26 * sin(a) + el],
        pole: [-cos(a), -1, -sin(a) + el * 6],
      },
    ],
    lines: [['hand1', [0.25, 1.12, -0.62]]],
    post: [0.25, -0.62],
    mark: m == 'elbow' ? ['elbow', 1] : m == 'turn' ? ['neck'] : null,
  };
}

/* Without weight, the arms reach forward for balance. */
function airSquat(u, m) {
  const r = squat(u, m, 1);
  delete r.props;
  return {
    ...r,
    hands: [-1, 1].map((k) => ({
      to: (sh) => [sh[0] + mix(0.1, 0.5, u), sh[1] - mix(0.5, 0.06, u), k * 0.17],
      pole: [-1, -0.4, k * 0.2],
    })),
  };
}
/* The shoulders stay on the bench, the hips go up and down. */
function hipThrust(u, m) {
  const n = [-0.35, 0.5, 0],
    y = mix(0.24, m == 'arch' ? 0.58 : 0.47, u),
    p = [n[0] + Math.sqrt(0.25 - (y - n[1]) ** 2), y, 0],
    d = V.norm(V.sub(n, p)),
    f = [d[1], -d[0], 0],
    x = m == 'far' ? 0.8 : 0.55;
  const b = V.at(p, f, 0.13);
  return {
    pelvis: p,
    dir: d,
    front: f,
    round: m == 'arch' ? -0.09 * u : 0,
    nod: 0.25,
    feet: [-1, 1].map((k) => ({ at: [x, 0.09, k * 0.14], toe: [1, 0, k * 0.2], pole: [0.2, 1, k * 0.1] })),
    hands: [-1, 1].map((k) => ({ to: [b[0] - 0.02, b[1] + 0.02, k * 0.27], pole: [-0.4, 0.2, k] })),
    props: [{ t: 'bar', at: b }],
    box: [
      [-0.72, 0, -0.45],
      [-0.27, 0.41, 0.45],
    ],
    mark: m == 'arch' ? ['waist'] : m == 'far' ? ['ankle', 0, 1] : null,
  };
}
/* One foot on the floor, the other leg in line with the thigh. */
function bridge(u, m) {
  const n = [-0.35, 0.12, 0],
    y = mix(0.12, m == 'arch' ? 0.42 : 0.35, u),
    p = [n[0] + Math.sqrt(0.25 - (y - n[1]) ** 2), y, 0],
    d = V.norm(V.sub(n, p)),
    f = [d[1], -d[0], 0],
    x = m == 'far' ? 0.72 : 0.46;
  return {
    pelvis: p,
    dir: d,
    front: f,
    round: m == 'arch' ? -0.09 * u : 0,
    feet: [
      { at: [p[0] + 0.74, p[1] + mix(0.36, 0.28, u), -0.1], toe: [0.3, 1, 0], pole: [0, 1, 0], drop: 0 },
      { at: [x, 0.09, 0.1], toe: [1, 0, 0.05], pole: [0.2, 1, 0.05] },
    ],
    hands: [-1, 1].map((k) => ({ to: [0.12, 0.045, k * 0.32], pole: [0, 0.4, k] })),
    nod: (m == 'arch' ? 0.9 : 0.4) * u,
    mat: 1,
    mark: m == 'arch' ? ['waist'] : m == 'far' ? ['ankle', 1] : null,
  };
}
/* The left leg steps back, the right one works. */
function lunge(u, m) {
  const hump = Math.sin(Math.PI * u),
    p = [mix(0, -0.3, u), mix(0.94, 0.56, u), 0],
    lean = m == 'lean' ? mix(4, 42, u) : mix(2, 10, u);
  const feet = [
    {
      at: [mix(0, -0.8, u), mix(0.09, 0.16, u) + 0.08 * hump, -0.1],
      toe: [1, mix(0, -0.9, u), 0],
      pole: [mix(1, 0.4, u), mix(0, -1, u), 0],
      drop: mix(-0.05, -0.03, u),
    },
    { at: [0, 0.09, 0.1], toe: [1, 0, 0.05], pole: [1, 0, m == 'cave' ? mix(0.1, -0.75, u) : 0.12] },
  ];
  return {
    pelvis: p,
    lean,
    feet,
    hands: [hang(), hang()],
    weights: 1,
    mark: m == 'cave' ? ['knee', 1] : m == 'lean' ? ['neck'] : null,
  };
}
/* Sitting, the weights on the knees. */
function calfSeat(u, m) {
  const a = m == 'short' ? mix(6, 20, u) : mix(-18, 40, u),
    ball = [0.44, 0.14],
    an = [ball[0] - 0.14 * cos(a), ball[1] + 0.14 * sin(a) + 0.045],
    p = [-0.09, 0.55, 0],
    knee = ik([p[0], p[1], 0], [...an, 0], THIGH, SHIN, [1, 1, 0]).mid;
  return {
    pelvis: p,
    lean: 4,
    feet: [-1, 1].map((k) => ({ at: [...an, k * 0.11], toe: [cos(a), -sin(a), 0], pole: [1, 1, 0], drop: -0.045 })),
    hands: [-1, 1].map((k) => ({ to: [knee[0] - 0.05, knee[1] + 0.13, k * 0.12], pole: [-1, -0.3, k * 0.5] })),
    props: [-1, 1].map((k) => ({ t: 'db', at: [knee[0] - 0.05, knee[1] + 0.11, k * 0.12], ax: [1, 0, 0] })),
    boxes: [
      [
        [-0.36, 0, -0.3],
        [0.06, 0.45, 0.3],
      ],
      [
        [0.38, 0, -0.28],
        [0.7, 0.1, 0.28],
      ],
    ],
    mark: m == 'short' ? ['ankle', 0, 1] : null,
  };
}
/* Lying on the left side, the upper leg goes up. */
function hipSide(u, m) {
  const a = mix(3, 38, u),
    tilt = m == 'roll' ? 0.75 * u : 0,
    z = m == 'front' ? 0.42 * u : -0.04 * u,
    d = V.norm([1, 0.2, 0]),
    f = V.norm([0, tilt, 1]);
  return {
    pelvis: [0, 0.15, 0],
    dir: d,
    front: V.norm(V.sub(f, V.mul(d, V.dot(f, d)))),
    nod: 0.05,
    feet: [
      { at: [-0.5, 0.07, 0.12], toe: [-0.3, 0, 1], pole: [0, 0, 1], drop: 0 },
      {
        at: [-0.02 - 0.83 * cos(a) * Math.sqrt(1 - z * z), 0.25 + 0.83 * sin(a), z],
        toe: [-0.15, tilt * 0.8, 1],
        pole: [0, 0.1, 1],
        drop: 0,
      },
    ],
    hands: [
      { to: [0.78, 0.05, 0.12], pole: [0.4, 0, 1] },
      { to: [0.3, 0.045, 0.3], pole: [-0.2, 1, 0.3] },
    ],
    mat: 1,
    mark: m == 'roll' ? ['hip', 1] : m == 'front' ? ['ankle', 1] : null,
  };
}
/* On hands and knees; every second round the other arm and leg. */
function birdDog(u, m, n) {
  const L = n % 2,
    arch = m == 'arch' ? 0.09 * u : 0;
  return {
    pelvis: [-0.25, 0.5, 0],
    dir: [0.995, 0.1, 0],
    front: [0.1, -0.995, 0],
    round: -arch,
    twist: m == 'twist' ? (L ? -1 : 1) * 34 * u : 0,
    nod: -0.1,
    feet: [0, 1].map((i) => {
      const w = i == L ? u : 0,
        k = i ? 1 : -1;
      return {
        at: mix3([-0.68, 0.06, k * 0.1], [-1.07, m == 'arch' ? 0.72 : 0.54, k * 0.1], w),
        toe: [-1, mix(0, -0.7, w), 0],
        pole: [mix(1, 0, w), -1, 0],
        drop: 0,
      };
    }),
    hands: [0, 1].map((i) => {
      const w = i != L ? u : 0,
        k = i ? 1 : -1;
      return {
        to: (sh) => mix3([sh[0] + 0.02, 0.04, k * 0.2], [sh[0] + 0.52, sh[1] + 0.08, k * 0.2], w),
        pole: [-1, -0.2 * w, k * 0.3],
      };
    }),
    mat: 1,
    mark: m == 'arch' ? ['waist'] : m == 'twist' ? ['pelvis'] : null,
  };
}
/* On the forearms. */
function frontPlank(u, m) {
  const a = [-0.93, 0.15],
    y = mix(0.335, 0.37, u),
    L = 1.315,
    x = a[0] + Math.sqrt(L * L - (y - a[1]) ** 2),
    d0 = V.norm([x - a[0], y - a[1], 0]),
    off = (m == 'sag' ? -0.13 : m == 'pike' ? 0.2 : 0) * u - 0.2 * (1 - u), // from the floor
    q = 0.855,
    p = [a[0] + q * d0[0], Math.max(0.12, a[1] + q * d0[1] + off), 0];
  const d = V.norm(V.sub([x, y, 0], p));
  return {
    pelvis: p,
    dir: d,
    front: [d[1], -d[0], 0],
    nod: -0.12,
    feet: [-1, 1].map((k) => ({
      at: [a[0] + (off > 0 ? off * 0.25 : 0), a[1], k * 0.09],
      toe: [0.9, -1, 0],
      pole: [0, -1, 0],
      drop: 0,
    })),
    hands: [-1, 1].map((k) => ({ to: [0.6, 0.045, k * 0.17], pole: [0, -1, k * 0.1] })),
    mat: 1,
    mark: m ? ['pelvis'] : null,
  };
}
/* The band pulls to the left; the body doesn't follow. */
function pallof(u, m) {
  const t = m == 'turn' ? -38 * u : 0,
    r = mix(0.17, 0.5, u);
  return {
    pelvis: [0, 0.92, 0],
    lean: m == 'lean' ? mix(2, -13, u) : 3,
    twist: t,
    feet: [-1, 1].map((k) => ({ at: [0, 0.09, k * 0.17], toe: [1, 0, k * 0.2], pole: [1, 0, k * 0.1] })),
    hands: [-1, 1].map((k) => ({ to: [0.02 + r * cos(t), 1.2, -r * -sin(t) + k * 0.025], pole: [-0.3, -0.6, k] })),
    lines: [['hand1', [0.2, 1.2, -0.85]]],
    post: [0.2, -0.85],
    mark: m == 'turn' ? ['neck'] : m == 'lean' ? ['waist'] : null,
  };
}
/* Sitting under a cable. */
function pulldown(u, m) {
  const y = mix(1.5, m == 'half' ? 1.36 : 1.12, u),
    lean = m == 'swing' ? mix(-6, -42, u) : mix(-4, -14, u),
    x = m == 'swing' ? mix(0.02, -0.08, u) : 0.06;
  return {
    pelvis: [-0.06, 0.55, 0],
    lean,
    nod: 0.05,
    feet: [-1, 1].map((k) => ({ at: [0.33, 0.09, k * 0.14], toe: [1, 0, k * 0.1], pole: [1, 1, 0] })),
    hands: [-1, 1].map((k) => ({ to: [x, y - 0.02, k * 0.31], pole: [-0.3, -1, k * 0.5] })),
    props: [{ t: 'rail', at: [x, y, 0] }],
    lines: [
      [
        [x, y, 0],
        [0.1, 2.3, 0],
      ],
    ],
    box: [
      [-0.32, 0, -0.26],
      [0.08, 0.45, 0.26],
    ],
    mark: m == 'half' ? ['elbow', 0, 1] : m == 'swing' ? ['waist'] : null,
  };
}
/* Lying on a bench. */
function benchPress(u, m) {
  const up = m == 'lift' ? 0.13 * u : 0,
    p = [0.1, 0.53 + up, 0],
    n = [-0.4, 0.53, 0],
    d = V.norm(V.sub(n, p)),
    f = [d[1], -d[0], 0],
    b = [mix(-0.36, -0.25, u), mix(1.03, 0.69, u), 0];
  return {
    pelvis: p,
    dir: d,
    front: f,
    round: -up * 0.5,
    feet: [-1, 1].map((k) => ({ at: [0.4, 0.09, k * 0.24], toe: [1, 0, k * 0.3], pole: [0.6, 1, k * 0.3] })),
    hands: [-1, 1].map((k) => ({
      to: [b[0], b[1] - 0.02, k * 0.33],
      pole: m == 'flare' ? [-0.25, -0.5, k] : [0.9, -1, k * 0.7],
    })),
    props: [{ t: 'bar', at: b }],
    box: [
      [-0.72, 0, -0.16],
      [0.26, 0.43, 0.16],
    ],
    mark: m == 'flare' ? ['elbow', 0, 1] : m == 'lift' ? ['pelvis'] : null,
  };
}
/* Two dumbbells from the shoulders to above the head. */
function press(u, m) {
  const fw = m == 'front' ? 0.26 * u : 0,
    lean = m == 'arch' ? mix(0, -15, u) : 0;
  return {
    pelvis: [m == 'arch' ? 0.05 * u : 0, 0.94, 0],
    lean,
    round: m == 'arch' ? -0.08 * u : 0,
    feet: [-1, 1].map((k) => ({ at: [0, 0.09, k * 0.13], toe: [1, 0, k * 0.15], pole: [1, 0, 0] })),
    hands: [-1, 1].map((k) => ({
      to: (sh) => [sh[0] + 0.05 + fw, sh[1] + mix(0.02, m == 'front' ? 0.45 : 0.52, u), sh[2] + k * mix(0.09, 0.0, u)],
      pole: [0.35, -1, k * 0.55],
    })),
    weights: 1,
    mark: m == 'arch' ? ['waist'] : m == 'front' ? ['hand', 0, 1] : null,
  };
}

Object.assign(MOVES, {
  squat: {
    pose: (u, m) => squat(u, m),
    yaw: 38,
    beat: [2.2, 0.3, 1.3, 0.7],
    mus: ['quad', 'glute'],
    also: ['inner', 'ham', 'soleus', 'lowback'],
    view: { cave: 72 },
    bad: ['cave', 'round', 'heels'],
  },
  goblet: {
    pose: (u, m) => squat(u, m, 1),
    yaw: 38,
    beat: [2.2, 0.3, 1.3, 0.7],
    mus: ['quad', 'glute'],
    also: ['inner', 'ham', 'soleus', 'lowback', 'core'],
    view: { cave: 72 },
    bad: ['cave', 'round', 'heels'],
  },
  rdl: {
    pose: (u, m) => hinge(u, m),
    yaw: -14,
    beat: [2.4, 0.3, 1.4, 0.6],
    mus: ['ham', 'glute'],
    also: ['lowback', 'back', 'inner'],
    bad: ['round', 'far', 'bend'],
  },
  rdldb: {
    pose: (u, m) => hinge(u, m, 1),
    yaw: -14,
    beat: [2.4, 0.3, 1.4, 0.6],
    mus: ['ham', 'glute'],
    also: ['lowback', 'back', 'inner'],
    bad: ['round', 'far', 'bend'],
  },
  split: {
    pose: splitSquat,
    yaw: 24,
    beat: [2.2, 0.3, 1.3, 0.6],
    mus: ['quad1', 'glute1'],
    also: ['inner1', 'ham1', 'soleus1', 'hipside1'],
    view: { cave: 72 },
    bad: ['cave', 'lean', 'near'],
  },
  stepup: {
    pose: stepUp,
    yaw: 24,
    beat: [1.3, 0.5, 2.2, 0.5],
    mus: ['quad1', 'glute1'],
    also: ['inner1', 'ham1', 'soleus1', 'hipside1'],
    view: { cave: 72 },
    bad: ['cave', 'lean'],
  },
  calf: {
    pose: calf,
    yaw: -28,
    beat: [1, 1, 2.6, 0.5],
    mus: ['calf', 'soleus'],
    also: ['outershin'],
    bad: ['short', 'knees'],
  },
  deadbug: { pose: deadbug, yaw: -24, beat: [2, 0.5, 1.6, 0.4], mus: ['core'], also: ['hipfront'], bad: ['arch'] },
  plank: {
    pose: sidePlank,
    yaw: 0,
    beat: [1.4, 4, 1.4, 0.8],
    mus: ['waist', 'hipside'],
    also: ['belly', 'glute', 'lowback'],
    bad: ['sag', 'bend'],
  },
  row: {
    pose: row,
    yaw: 22,
    beat: [1, 0.5, 1.8, 0.4],
    mus: ['back1'],
    also: ['biceps1', 'cuff1'],
    bad: ['twist', 'jerk'],
  },
  pushup: {
    pose: pushUp,
    yaw: 14,
    beat: [1.8, 0.3, 1.1, 0.5],
    mus: ['chest'],
    also: ['triceps', 'delt', 'core'],
    view: { flare: 88 },
    bad: ['sag', 'flare'],
  },
  pullup: {
    pose: pullUp,
    yaw: -34,
    beat: [1.2, 0.4, 2, 0.6],
    mus: ['back'],
    also: ['biceps', 'cuff'],
    bad: ['half', 'swing'],
  },
  rotate: {
    pose: rotateOut,
    yaw: -60,
    view: { elbow: 72, turn: 72 },
    beat: [1.2, 0.5, 1.8, 0.4],
    mus: ['cuff1'],
    also: ['midback1'],
    bad: ['elbow', 'turn'],
  },
  airsquat: {
    pose: airSquat,
    yaw: 38,
    beat: [2.2, 0.3, 1.3, 0.7],
    mus: ['quad', 'glute'],
    also: ['inner', 'ham', 'soleus', 'lowback'],
    view: { cave: 72 },
    bad: ['cave', 'round', 'heels'],
  },
  hipthrust: {
    pose: hipThrust,
    yaw: 35,
    beat: [1.2, 1, 1.8, 0.5],
    mus: ['glute'],
    also: ['ham', 'inner'],
    bad: ['arch', 'far'],
  },
  bridge: {
    pose: bridge,
    yaw: 20,
    beat: [1.2, 1, 1.8, 0.5],
    mus: ['glute1'],
    also: ['ham1', 'inner1'],
    bad: ['arch', 'far'],
  },
  lunge: {
    pose: lunge,
    yaw: 24,
    beat: [2, 0.3, 1.4, 0.6],
    mus: ['quad1', 'glute1'],
    also: ['inner1', 'ham1', 'soleus1', 'hipside1'],
    view: { cave: 72 },
    bad: ['cave', 'lean'],
  },
  calfseat: {
    pose: calfSeat,
    yaw: -28,
    beat: [1, 1, 2.6, 0.5],
    mus: ['soleus'],
    also: ['calf', 'outershin'],
    bad: ['short'],
  },
  hipside: {
    pose: hipSide,
    yaw: 155,
    beat: [1.4, 0.8, 2, 0.5],
    mus: ['hipside1'],
    also: ['glute1'],
    view: { front: 70, roll: 60 },
    bad: ['roll', 'front'],
  },
  birddog: {
    pose: birdDog,
    yaw: -16,
    beat: [1.8, 1.2, 1.8, 0.4],
    mus: ['lowback', 'glute'],
    also: ['core', 'ham', 'delt'],
    bad: ['arch', 'twist'],
  },
  frontplank: {
    pose: frontPlank,
    yaw: 12,
    beat: [1.4, 4, 1.4, 0.8],
    mus: ['belly'],
    also: ['waist', 'quad'],
    bad: ['sag', 'pike'],
  },
  pallof: {
    pose: pallof,
    yaw: 58,
    beat: [1.2, 1.5, 1.4, 0.5],
    mus: ['waist'],
    also: ['belly', 'glute'],
    bad: ['turn', 'lean'],
  },
  pulldown: {
    pose: pulldown,
    yaw: -34,
    beat: [1.2, 0.5, 2, 0.5],
    mus: ['back'],
    also: ['biceps', 'cuff'],
    bad: ['half', 'swing'],
  },
  bench: {
    pose: benchPress,
    yaw: 32,
    beat: [1.8, 0.3, 1.2, 0.5],
    mus: ['chest'],
    also: ['triceps', 'delt'],
    view: { flare: 100 },
    bad: ['flare', 'lift'],
  },
  press: {
    pose: press,
    yaw: 28,
    beat: [1.2, 0.5, 1.8, 0.5],
    mus: ['delt'],
    also: ['triceps', 'midback'],
    bad: ['arch', 'front'],
  },
});
