/* A moving person, drawn on a canvas from a small 3D skeleton: no pictures, no library, own work. The moves are data in
   files beside this one (strength.js), which add themselves to MOVES. How to write one: docs/figures.md.
   x: forward, y: up, z: to the figure's right, in metres; the floor is y = 0. Side 0 is left, 1 is right. */

const V = {
  add: (a, b) => [a[0] + b[0], a[1] + b[1], a[2] + b[2]],
  sub: (a, b) => [a[0] - b[0], a[1] - b[1], a[2] - b[2]],
  mul: (a, k) => [a[0] * k, a[1] * k, a[2] * k],
  dot: (a, b) => a[0] * b[0] + a[1] * b[1] + a[2] * b[2],
  len: (a) => Math.hypot(...a),
  cross: (a, b) => [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]],
};
V.norm = (a) => V.mul(a, 1 / (V.len(a) || 1));
V.at = (a, d, k) => V.add(a, V.mul(d, k));
const mix = (a, b, u) => a + (b - a) * u,
  mix3 = (a, b, u) => a.map((x, i) => mix(x, b[i], u)),
  rad = (d) => (d * Math.PI) / 180,
  sin = (d) => Math.sin(rad(d)),
  cos = (d) => Math.cos(rad(d));
const SHIN = 0.43,
  THIGH = 0.43,
  TORSO = 0.5,
  UPPER = 0.29,
  FORE = 0.26,
  HIP = 0.1,
  SHOULDER = 0.19;
function ik(a, b, l1, l2, pole) {
  let d = V.sub(b, a),
    L = Math.min(V.len(d), (l1 + l2) * 0.998);
  d = V.norm(d);
  const m = (l1 * l1 - l2 * l2 + L * L) / (2 * L),
    h = Math.sqrt(Math.max(0, l1 * l1 - m * m));
  const p = V.norm(V.sub(pole, V.mul(d, V.dot(pole, d))));
  return { mid: V.at(V.at(a, d, m), p, h), end: V.at(a, d, L), front: p };
}

/* pelvis, lean or dir/front, two feet {ankle,toe direction,knee pole}, two hands {to,pole} -> all joints. Side 0 is left, 1 is right. */
function skeleton(p) {
  const d = p.dir || [sin(p.lean), cos(p.lean), 0],
    f = p.front || [cos(p.lean), -sin(p.lean), 0],
    s = V.cross(f, d);
  let ss = s;
  if (p.twist) ss = V.norm(V.add(V.mul(s, cos(p.twist)), V.mul(f, -sin(p.twist))));
  const neck = V.at(p.pelvis, d, TORSO),
    waist = V.at(V.at(p.pelvis, d, 0.24), f, -(p.round || 0)),
    j = {
      d,
      f,
      s,
      neck,
      waist,
      pelvis: p.pelvis,
      hip: [],
      knee: [],
      ankle: [],
      toe: [],
      kf: [],
      sh: [],
      elbow: [],
      hand: [],
      ef: [],
    };
  const hd = V.norm(V.at(d, f, (p.round || 0) * 3 + (p.nod || 0)));
  j.head = V.at(neck, hd, 0.2);
  j.hd = hd;
  [-1, 1].forEach((k, i) => {
    const hip = V.at(p.pelvis, s, k * HIP),
      l = ik(hip, p.feet[i].at, THIGH, SHIN, p.feet[i].pole);
    j.hip[i] = hip;
    j.knee[i] = l.mid;
    j.ankle[i] = l.end;
    j.kf[i] = l.front;
    j.toe[i] = V.at(V.at(l.end, V.norm(p.feet[i].toe), 0.17), [0, 1, 0], p.feet[i].drop ?? -0.05);
    const sh = V.at(V.at(neck, d, -0.04), ss, k * SHOULDER);
    j.sh[i] = sh;
    const h = typeof p.hands[i].to == 'function' ? p.hands[i].to(sh) : p.hands[i].to,
      a = ik(sh, h, UPPER, FORE, p.hands[i].pole);
    j.elbow[i] = a.mid;
    j.hand[i] = a.end;
    j.ef[i] = a.front;
  });
  return j;
}

/* A move as data, for stretches: {from, to} are two poses, moved between evenly; hold stays at `to` with light breathing, and every second
   round is mirrored to the other side when `sides` is set. */
function between(a, b, u) {
  if (typeof a == 'number' && typeof b == 'number') return mix(a, b, u);
  if (Array.isArray(a) && Array.isArray(b)) return a.map((x, i) => between(x, b[i], u));
  if (a && b && typeof a == 'object')
    return Object.fromEntries(
      Object.keys({ ...a, ...b }).map((k) => [k, k in a && k in b ? between(a[k], b[k], u) : (a[k] ?? b[k])]),
    );
  return u < 0.5 ? a : b;
}
const zz = (a) => [a[0], a[1], -a[2]];
function mirror(p) {
  const q = { ...p, pelvis: zz(p.pelvis), twist: -(p.twist || 0) };
  if (p.dir) q.dir = zz(p.dir);
  if (p.front) q.front = zz(p.front);
  q.feet = [1, 0].map((i) => ({
    ...p.feet[i],
    at: zz(p.feet[i].at),
    toe: zz(p.feet[i].toe),
    pole: zz(p.feet[i].pole),
  }));
  q.hands = [1, 0].map((i) => ({
    to: typeof p.hands[i].to == 'function' ? (sh) => zz(p.hands[i].to(zz(sh))) : zz(p.hands[i].to),
    pole: zz(p.hands[i].pole),
  }));
  const fb = ([a, b]) => [
    [a[0], a[1], -b[2]],
    [b[0], b[1], -a[2]],
  ];
  if (p.box) q.box = fb(p.box);
  if (p.boxes) q.boxes = p.boxes.map(fb);
  const nm = (x) => (typeof x == 'string' ? x.replace(/[01]$/, (c) => 1 - c) : zz(x));
  if (p.lines) q.lines = p.lines.map((l) => l.map(nm));
  if (p.mark) q.mark = p.mark.map((x) => (typeof x == 'number' ? 1 - x : x));
  return q;
}

/* yaw: the best first view. beat: seconds for there, hold, back, hold. mus: the muscles that work or stretch
   (quad ham glute calf back core arm chest hipfront inner side cuff shin; with a 1 behind only the working side). bad: the
   mistakes that can be shown, view: the best view of one of them. */
export const MOVES = {};
function poseOf(M, u, m, n, t = 0) {
  let p = M.pose ? M.pose(u, m, n) : between(M.from, (m && M.wrong?.[m]) || M.to, u);
  if (M.hold && u == 1) {
    const b = Math.sin(t * 1.7) * 0.004;
    p = { ...p, pelvis: V.add(p.pelvis, [0, b, 0]) };
  }
  return M.sides && n % 2 ? mirror(p) : p;
}

const ease = (x) => x * x * (3 - 2 * x);
function phase(t, b) {
  const T = b[0] + b[1] + b[2] + b[3],
    n = Math.floor(t / T);
  t %= T;
  return {
    n,
    u:
      t < b[0] ? ease(t / b[0]) : t < b[0] + b[1] ? 1 : t < b[0] + b[1] + b[2] ? 1 - ease((t - b[0] - b[1]) / b[2]) : 0,
  };
}

/* `still`: a small picture of the turning point, which neither moves nor turns. */
export class Figure {
  constructor(cv, move, still = false) {
    this.cv = cv;
    this.t = 0;
    this.playing = !still && !matchMedia('(prefers-reduced-motion: reduce)').matches;
    this.set(move);
    const draw = () => this.draw(),
      sizes = new ResizeObserver(draw),
      theme = new MutationObserver(draw);
    sizes.observe(cv);
    theme.observe(document.documentElement, { attributeFilter: ['data-theme'] });
    this.stop = () => {
      this.stopped = true;
      sizes.disconnect();
      theme.disconnect();
    };
    if (still) return;
    let x0 = null,
      yaw0;
    cv.addEventListener('pointerdown', (e) => {
      x0 = e.clientX;
      yaw0 = this.yaw;
      cv.setPointerCapture(e.pointerId);
    });
    cv.addEventListener('pointermove', (e) => {
      if (x0 != null) {
        this.goal = this.yaw = yaw0 + (e.clientX - x0) * 0.6;
        this.draw();
      }
    });
    for (const n of ['pointerup', 'pointercancel']) cv.addEventListener(n, () => (x0 = null));
    let last = performance.now();
    const tick = (now) => {
      if (this.stopped) return;
      const dt = Math.min(0.05, (now - last) / 1000),
        turn = this.goal - this.yaw;
      last = now;
      if (this.playing) this.t += dt;
      if (this.playing || Math.abs(turn) > 0.2) {
        this.yaw += turn * Math.min(1, dt * 7);
        this.draw();
      }
      requestAnimationFrame(tick);
    };
    requestAnimationFrame(tick);
  }
  set(move, mistake = null) {
    const M = MOVES[move];
    if (this.move != move) {
      this.yaw = this.goal = M.yaw;
      this.fit = null;
    }
    this.move = move;
    this.mistake = mistake;
    this.goal = M.view?.[mistake] ?? M.yaw;
    if (!this.playing) this.yaw = this.goal;
    this.t = 0;
    if (!this.playing) this.t = M.beat[0] + 0.01;
    this.draw();
  }
  look(y) {
    const M = MOVES[this.move];
    this.goal = y ?? M.view?.[this.mistake] ?? M.yaw;
    if (!this.playing) {
      this.yaw = this.goal;
      this.draw();
    }
  }
  cam() {
    const y = rad(this.yaw),
      p = rad(9),
      cy = Math.cos(y),
      sy = Math.sin(y),
      cp = Math.cos(p),
      sp = Math.sin(p);
    return (a) => {
      const x = a[0] - this.c[0],
        q = a[1] - this.c[1],
        z = a[2] - this.c[2],
        X = x * cy - z * sy,
        Z = x * sy + z * cy,
        Y = q * cp - Z * sp,
        D = q * sp + Z * cp,
        k = 5 / (5 - D);
      return [this.w / 2 + X * this.k * k, this.h / 2 - Y * this.k * k, D, this.k * k];
    };
  }
  frame() {
    // the box around the whole movement, so nothing leaves the picture
    const lo = [9, 0, 9],
      hi = [-9, -9, -9];
    for (const u of [0, 0.5, 1]) {
      const M = MOVES[this.move];
      for (const m of [null, ...M.bad])
        for (const n of M.sides ? [0, 1] : [0]) {
          const p = poseOf(M, u, m, n),
            j = skeleton(p),
            pts = [j.head, j.pelvis, ...j.knee, ...j.toe, ...j.hand, ...j.elbow, ...(p.box || [])];
          for (const a of pts)
            a.forEach((v, i) => {
              lo[i] = Math.min(lo[i], v);
              hi[i] = Math.max(hi[i], v);
            });
        }
    }
    hi[1] += 0.13;
    this.c = lo.map((v, i) => (v + hi[i]) / 2);
    this.size = [Math.max(hi[0] - lo[0], hi[2] - lo[2], 0.9) + 0.28, hi[1] - lo[1] + 0.22];
    this.fit = 1;
  }
  draw() {
    const cv = this.cv,
      r = devicePixelRatio || 1,
      w = cv.clientWidth,
      h = cv.clientHeight;
    if (!w) return;
    if (cv.width != Math.round(w * r) || cv.height != Math.round(h * r)) {
      cv.width = Math.round(w * r);
      cv.height = Math.round(h * r);
    }
    if (!this.fit) this.frame();
    this.w = w;
    this.h = h;
    this.k = Math.min(w / this.size[0], h / this.size[1]) * 0.97;
    const g = cv.getContext('2d'),
      css = getComputedStyle(cv),
      C = (n) => css.getPropertyValue('--fig-' + n).trim(), // app.css
      M = MOVES[this.move],
      { u, n } = phase(this.t, M.beat),
      p = poseOf(M, u, this.mistake, n, this.t),
      j = skeleton(p),
      W1 = M.sides && n % 2 ? 0 : 1,
      P = this.cam(),
      items = [];
    g.setTransform(r, 0, 0, r, 0, 0);
    g.clearRect(0, 0, w, h);
    g.lineCap = g.lineJoin = 'round';
    const flat = (a) => P([a[0], 0, a[2]]);
    // floor
    const poly = (pts, fill) => {
      g.beginPath();
      pts.forEach((a, i) => (i ? g.lineTo(a[0], a[1]) : g.moveTo(a[0], a[1])));
      g.closePath();
      g.fillStyle = fill;
      g.fill();
    };
    const R = Math.max(this.size[0] * 0.56, 0.62),
      cx = this.c[0],
      cz = this.c[2];
    poly(
      [...Array(48)].map((_, i) => P([cx + R * cos(i * 7.5), 0, cz + R * 0.8 * sin(i * 7.5)])),
      C('floor'),
    );
    if (p.mat)
      poly(
        [
          [cx - 0.98, 0, -0.34],
          [cx + 0.98, 0, -0.34],
          [cx + 0.98, 0, 0.34],
          [cx - 0.98, 0, 0.34],
        ].map(P),
        C('mat'),
      );
    // limbs: tapered, lit from the upper left
    const cap = (a, b, ra, rb, col, o = {}) => {
        items.push({
          z: (P(a)[2] + P(b)[2]) / 2 + (o.lift || 0),
          f: () => {
            const A = P(a),
              B = P(b),
              x = A[3] * ra,
              y = B[3] * rb,
              dx = B[0] - A[0],
              dy = B[1] - A[1],
              L = Math.hypot(dx, dy) || 0.01;
            let nx = -dy / L,
              ny = dx / L;
            if (nx * -0.6 + ny * -0.8 < 0) {
              nx = -nx;
              ny = -ny;
            }
            const mx = (A[0] + B[0]) / 2,
              my = (A[1] + B[1]) / 2,
              q = Math.max(x, y),
              gr = g.createLinearGradient(mx + nx * q, my + ny * q, mx - nx * q, my - ny * q);
            gr.addColorStop(0, `color-mix(in srgb,${col} 84%,white)`);
            gr.addColorStop(0.45, col);
            gr.addColorStop(1, `color-mix(in srgb,${col} 70%,black)`);
            g.fillStyle = gr;
            g.beginPath();
            if (L < Math.abs(x - y) + 0.5) {
              const c = x > y ? A : B;
              g.arc(c[0], c[1], q, 0, 7);
            } else {
              const th = Math.atan2(dy, dx),
                al = Math.acos((x - y) / L);
              g.arc(A[0], A[1], x, th + al, th - al + Math.PI * 2);
              g.arc(B[0], B[1], y, th - al, th + al);
            }
            g.closePath();
            g.fill();
          },
        });
        if (!o.noshade) shade.push([a, b, ra, rb]);
      },
      shade = [];
    const skin = C('skin'),
      shirt = C('shirt'),
      shorts = C('shorts'),
      shoe = C('shoe'),
      hot = C('hot'),
      on = (k, i = 1) => M.mus.includes(k) || (i == W1 && M.mus.includes(k + '1'));
    for (const i of [0, 1]) {
      const H = j.hip[i],
        K = j.knee[i],
        A = j.ankle[i],
        T = j.toe[i],
        f = j.kf[i];
      cap(H, K, 0.082, 0.054, skin);
      cap(H, V.at(H, V.norm(V.sub(K, H)), 0.2), 0.091, 0.08, shorts, { lift: 0.012 });
      cap(K, A, 0.053, 0.034, skin);
      const down = V.norm(V.sub(A, K)),
        cb = V.at(K, down, 0.12),
        back = V.norm(V.sub(f, V.mul(down, V.dot(f, down))));
      cap(V.at(cb, back, -0.018), V.at(V.at(K, down, 0.21), back, -0.012), 0.05, 0.036, on('calf', i) ? hot : skin, {
        lift: on('calf', i) ? 0.05 : 0.004,
      });
      if (on('shin', i))
        cap(V.at(V.at(K, down, 0.2), back, 0.02), V.at(V.at(A, down, -0.02), back, 0.02), 0.036, 0.034, hot, {
          lift: 0.04,
          noshade: 1,
        });
      const heel = V.at(A, V.norm(V.sub(A, T)), 0.045);
      heel[1] = Math.min(heel[1], A[1]) - 0.0;
      const sole = V.sub(T, A),
        hl = V.at(A, V.norm(sole), -0.0);
      cap(V.add(hl, [0, (-0.035 * (p.feet[i].drop ?? -0.05)) / -0.05, 0]), T, 0.05, 0.036, shoe);
      const td = V.norm(V.sub(K, H));
      if (on('quad', i))
        cap(V.at(V.at(H, td, 0.2), f, 0.036), V.at(V.at(H, td, 0.36), f, 0.024), 0.045, 0.034, hot, {
          lift: 0.02,
          noshade: 1,
        });
      if (on('ham', i))
        cap(V.at(V.at(H, td, 0.2), f, -0.036), V.at(V.at(H, td, 0.36), f, -0.022), 0.045, 0.032, hot, {
          lift: 0.02,
          noshade: 1,
        });
      if (on('hipfront', i))
        cap(V.at(V.at(H, j.f, 0.05), j.d, 0.05), V.at(V.at(H, td, 0.13), f, 0.05), 0.05, 0.05, hot, {
          lift: 0.03,
          noshade: 1,
        });
      if (on('inner', i))
        cap(
          V.at(V.at(H, td, 0.12), j.s, i ? -0.045 : 0.045),
          V.at(V.at(H, td, 0.32), j.s, i ? -0.03 : 0.03),
          0.042,
          0.034,
          hot,
          { lift: 0.02, noshade: 1 },
        );
      if (on('glute', i))
        cap(V.at(V.at(H, j.f, -0.06), j.d, 0.03), V.at(V.at(H, j.f, -0.05), j.d, -0.03), 0.062, 0.06, hot, {
          lift: 0.02,
          noshade: 1,
        });
      const S = j.sh[i],
        E = j.elbow[i],
        W = j.hand[i];
      cap(S, E, 0.052, 0.04, skin);
      cap(S, V.at(S, V.norm(V.sub(E, S)), 0.11), 0.062, 0.053, shirt, { lift: 0.012 });
      cap(E, W, 0.04, 0.028, skin);
      cap(W, V.at(W, V.norm(V.sub(W, E)), 0.05), 0.036, 0.03, skin);
      if (on('chest', i))
        cap(
          V.at(V.at(S, j.f, 0.065), j.s, i ? -0.03 : 0.03),
          V.at(V.at(V.at(S, j.f, 0.075), j.s, i ? -0.12 : 0.12), j.d, -0.05),
          0.05,
          0.055,
          hot,
          { lift: 0.06, noshade: 1 },
        );
      if (on('cuff', i))
        cap(
          V.at(V.at(S, j.f, -0.045), j.d, -0.01),
          V.at(V.at(V.at(S, j.f, -0.06), j.s, i ? -0.07 : 0.07), j.d, -0.04),
          0.042,
          0.045,
          hot,
          { lift: 0.06, noshade: 1 },
        );
      if (on('side', i))
        cap(
          V.at(V.at(j.waist, j.s, i ? 0.11 : -0.11), j.d, 0.1),
          V.at(V.at(j.waist, j.s, i ? 0.09 : -0.09), j.d, -0.08),
          0.05,
          0.045,
          hot,
          { lift: 0.03, noshade: 1 },
        );
      if (on('arm', i))
        cap(V.at(S, V.norm(V.sub(E, S)), 0.14), V.at(S, V.norm(V.sub(E, S)), 0.24), 0.047, 0.043, hot, {
          lift: 0.02,
          noshade: 1,
        });
      if (p.weights == 1 || (p.weights == 2 && i))
        (p.props ??= []).push({ t: 'db', at: V.at(W, V.norm(V.sub(W, E)), 0.03), ax: [1, 0, 0] });
    }
    // torso: a soft hull around shoulders, waist and hips
    const chest = V.at(j.neck, j.d, -0.09),
      ribs = V.add(V.mul(V.add(chest, j.waist), 0.5), V.mul(j.f, -(p.round || 0) * 0.45));
    const hull = (rows, col, rr, z) => {
      items.push({
        z,
        f: () => {
          const l = rows.map(([c, s, k]) => P(V.at(c, s, k))),
            q = rows.map(([c, s, k]) => P(V.at(c, s, -k))).reverse(),
            all = [...l, ...q],
            xs = all.map((a) => a[0]),
            x0 = Math.min(...xs) - 20,
            x1 = Math.max(...xs) + 20,
            gr = g.createLinearGradient(x0, 0, x1, 0);
          gr.addColorStop(0, `color-mix(in srgb,${col} 88%,white)`);
          gr.addColorStop(0.5, col);
          gr.addColorStop(1, `color-mix(in srgb,${col} 76%,black)`);
          g.beginPath();
          all.forEach((a, i) => (i ? g.lineTo(a[0], a[1]) : g.moveTo(a[0], a[1])));
          g.closePath();
          g.fillStyle = g.strokeStyle = gr;
          g.lineWidth = rr * 2 * P(rows[0][0])[3];
          g.fill();
          g.stroke();
        },
      });
    };
    const ss = V.norm(V.sub(j.sh[1], j.sh[0])),
      zT = (P(chest)[2] + P(j.pelvis)[2]) / 2;
    hull(
      [
        [V.at(j.pelvis, j.d, 0.05), j.s, 0.055],
        [V.at(j.pelvis, j.d, -0.02), j.s, 0.06],
      ],
      shorts,
      0.098,
      P(j.pelvis)[2] + 0.001,
    );
    hull(
      [
        [chest, ss, 0.105],
        [ribs, V.norm(V.add(ss, j.s)), 0.07],
        [j.waist, j.s, 0.045],
        [V.at(j.pelvis, j.d, 0.08), j.s, 0.055],
      ],
      shirt,
      0.094,
      zT + 0.004,
    );
    shade.push([j.neck, j.pelvis, 0.17, 0.14]);
    if (M.mus.includes('core'))
      cap(V.at(V.at(j.waist, j.f, 0.062), j.d, 0.07), V.at(V.at(j.waist, j.f, 0.06), j.d, -0.09), 0.05, 0.045, hot, {
        lift: 0.05,
        noshade: 1,
      });
    for (const k of [-1, 1])
      if (on('back', k > 0 ? 1 : 0))
        cap(
          V.at(V.at(ribs, j.f, -0.055), j.s, k * 0.075),
          V.at(V.at(j.waist, j.f, -0.055), j.s, k * 0.05),
          0.052,
          0.036,
          hot,
          { lift: 0.05, noshade: 1 },
        );
    // head
    cap(j.neck, V.at(j.neck, j.hd, 0.1), 0.045, 0.043, skin, { lift: -0.005 });
    const face = V.norm(V.sub(j.f, V.mul(j.hd, V.dot(j.f, j.hd))));
    cap(V.at(j.head, j.hd, -0.035), V.at(j.head, j.hd, 0.03), 0.077, 0.09, skin);
    cap(
      V.at(V.at(j.head, j.hd, 0.045), face, -0.018),
      V.at(V.at(j.head, j.hd, -0.01), face, -0.032),
      0.089,
      0.08,
      C('hair'),
      { lift: P(V.at(j.head, face, 0.1))[2] > P(j.head)[2] ? -0.03 : 0.03 },
    );
    cap(V.at(j.head, face, 0.082), V.at(V.at(j.head, face, 0.09), j.hd, -0.02), 0.012, 0.016, skin, { noshade: 1 });
    // weights
    const disc = (c, ax, rad, col, lift = 0) => {
      const a = V.norm(V.cross(ax, Math.abs(ax[1]) > 0.9 ? [1, 0, 0] : [0, 1, 0])),
        b = V.cross(ax, a);
      items.push({
        z: P(c)[2] + lift,
        f: () => {
          poly(
            [...Array(28)].map((_, i) => P(V.at(V.at(c, a, rad * cos(i * 12.86)), b, rad * sin(i * 12.86)))),
            col,
          );
        },
      });
    };
    for (const q of p.props || []) {
      const iron = C('iron'),
        l1 = C('iron2');
      if (q.t == 'bar') {
        const s = [0, 0, 1];
        cap(V.at(q.at, s, -0.62), V.at(q.at, s, 0.62), 0.014, 0.014, l1, { lift: 0.03 });
        for (const k of [-1, 1]) {
          for (let e = 0; e < 5; e++)
            disc(V.at(q.at, s, k * (0.58 + e * 0.009)), s, 0.2, iron, e * 0.0005 * k * Math.sign(cos(this.yaw)));
          disc(V.at(q.at, s, k * (0.58 + (k * cos(this.yaw) > 0 ? 0.04 : -0.002))), s, 0.075, l1, 0.004);
        }
        shade.push([V.at(q.at, s, -0.6), V.at(q.at, s, 0.6), 0.03, 0.03]);
      } else if (q.t == 'rail') cap(V.at(q.at, [0, 0, 1], -0.6), V.at(q.at, [0, 0, 1], 0.6), 0.018, 0.018, l1);
      else {
        cap(V.at(q.at, q.ax, -0.09), V.at(q.at, q.ax, 0.09), 0.016, 0.016, l1, { lift: 0.03 });
        for (const k of [-1, 1])
          cap(V.at(q.at, q.ax, k * 0.075), V.at(q.at, q.ax, k * 0.125), 0.052, 0.052, iron, { lift: 0.031 });
      }
    }
    // a band, strap or post
    const pt = (x) => (typeof x == 'string' ? j[x.slice(0, -1)][+x.slice(-1)] : x);
    for (const [a, b] of p.lines || []) cap(pt(a), pt(b), 0.009, 0.009, C('band'), { lift: 0.02 });
    if (p.post) cap([p.post[0], 0, p.post[1]], [p.post[0], 1.35, p.post[1]], 0.022, 0.022, C('box2'));
    // shadow
    g.fillStyle = g.strokeStyle = C('shadow');
    for (const [a, b, x, y] of shade) {
      const A = flat(a),
        B = flat(b);
      g.lineWidth = (x + y) * 0.85 * A[3];
      g.beginPath();
      g.moveTo(A[0], A[1] + 1);
      g.lineTo(B[0] + 0.1, B[1] + 1);
      g.stroke();
    }
    // bench or step, behind what stands on it
    for (const [a, b] of p.boxes || (p.box ? [p.box] : [])) {
      const c = (x, y, z) => [x ? b[0] : a[0], y ? b[1] : a[1], z ? b[2] : a[2]],
        faces = [
          [[0, 1, 0], [1, 1, 0], [1, 1, 1], [0, 1, 1], 'box1', [0, 1, 0]],
          [[0, 0, 1], [1, 0, 1], [1, 1, 1], [0, 1, 1], 'box2', [0, 0, 1]],
          [[0, 0, 0], [1, 0, 0], [1, 1, 0], [0, 1, 0], 'box2', [0, 0, -1]],
          [[1, 0, 0], [1, 0, 1], [1, 1, 1], [1, 1, 0], 'box3', [1, 0, 0]],
          [[0, 0, 0], [0, 0, 1], [0, 1, 1], [0, 1, 0], 'box3', [-1, 0, 0]],
        ];
      const sy = Math.sin(rad(this.yaw)),
        cy = Math.cos(rad(this.yaw)),
        mid = P(V.mul(V.add(a, b), 0.5))[2];
      for (const F of faces) {
        const nrm = F[5];
        if (nrm[1] || nrm[0] * sy + nrm[2] * cy > 0) {
          const pts = F.slice(0, 4).map((q) => c(...q));
          items.push({ z: mid - 0.12, f: () => poly(pts.map(P), C(F[4])) });
        }
      }
    }
    items.sort((a, b) => a.z - b.z).forEach((i) => i.f());
    if (p.mark) {
      const [k, ...is] = p.mark,
        pts = is.length ? is.map((i) => j[k][i]) : [j[k]];
      g.strokeStyle = C('bad');
      g.lineWidth = 3;
      for (const a of pts) {
        const q = P(a);
        g.globalAlpha = 0.25 + 0.75 * (p.markAt ?? u);
        g.beginPath();
        g.arc(q[0], q[1], 0.125 * q[3], 0, 7);
        g.stroke();
      }
      g.globalAlpha = 1;
    }
  }
}
export { V, mix, mix3, rad, sin, cos, ik, skeleton, poseOf, phase, TORSO, THIGH, SHIN, UPPER, FORE };
