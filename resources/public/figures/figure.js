/* A moving person, drawn on a canvas from a small 3D skeleton: no pictures, no library, own work. The moves are data in
   files beside this one (strength.js), which add themselves to MOVES. How to write one: docs/figures.md.
   x: forward, y: up, z: to the figure's right, in metres; the floor is y = 0. Side 0 is left, 1 is right. */

import { V, Mesh, Picture, person, rod, block } from './body.js';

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
      round: p.round || 0,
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

/* yaw: the best first view. beat: seconds for there, hold, back, hold. mus: the main muscles that work or stretch, also: those that help
   (docs/figures.md names them; with a 1 behind only the working side). bad: the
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
    this.still = still;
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
    let last = performance.now(),
      drawn = 0;
    const tick = (now) => {
      if (this.stopped) return;
      const dt = Math.min(0.05, (now - last) / 1000),
        turn = this.goal - this.yaw;
      last = now;
      if (this.playing) this.t += dt;
      if (this.playing || Math.abs(turn) > 0.2) {
        this.yaw += turn * Math.min(1, dt * 7);
        // 30 pictures a second are enough for these slow moves, and spare a phone's battery
        if (now - drawn > 30) {
          drawn = now;
          this.draw();
        }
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
      return [this.w / 2 - this.aside + X * this.k * k, this.h / 2 + this.below - Y * this.k * k, D, this.k * k];
    };
  }
  frame() {
    // the box around the whole movement, so nothing leaves the picture
    const lo = [9, 0, 9],
      hi = [-9, -9, -9];
    this.reach = [];
    for (const u of [0, 0.5, 1]) {
      const M = MOVES[this.move];
      for (const m of [null, ...M.bad])
        for (const n of M.sides ? [0, 1] : [0]) {
          const p = poseOf(M, u, m, n),
            j = skeleton(p),
            pts = [j.head, j.pelvis, ...j.knee, ...j.toe, ...j.hand, ...j.elbow, ...(p.box || [])];
          this.reach.push(
            ...pts,
            ...j.sh,
            ...j.ankle,
            ...(p.props || [])
              .filter((q) => q.at)
              .flatMap((q) => (q.t == 'bar' ? [-0.6, 0.6] : [0]).map((k) => V.at(q.at, [0, 0, 1], k))),
          );
          if (p.post) this.reach.push([p.post[0], 1.35, p.post[1]]);
          for (const [a, b] of p.boxes || (p.box ? [p.box] : []))
            for (const x of [a[0], b[0]]) for (const z of [a[2], b[2]]) this.reach.push([x, b[1], z]);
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
    const small = !this.still && h >= 200;
    this.place(small);
    const g = cv.getContext('2d'),
      C = palette(cv);
    if (this.still) {
      const key = [this.move, this.mistake, this.yaw, this.t, w, h, r, ...Object.values(C.css)].join();
      if (key == this.seen) return;
      this.seen = key;
    }
    const M = MOVES[this.move],
      { u, n } = phase(this.t, M.beat),
      p = poseOf(M, u, this.mistake, n, this.t),
      j = skeleton(p),
      P = this.cam();
    g.setTransform(r, 0, 0, r, 0, 0);
    g.clearRect(0, 0, w, h);
    g.lineCap = g.lineJoin = 'round';
    if (small && !this.mistake) this.map(g, C, M, n);
    this.ground(g, C, P, p, j);
    scene(mesh, this.mistake ? { ...M, mus: [], also: [] } : M, p, j, n); // a mistake has its ring instead
    paint(g, C, P, this.yaw, w, h, r);
    if (p.mark) {
      const [k, ...is] = p.mark,
        pts = is.length ? is.map((i) => j[k][i]) : [j[k]];
      g.strokeStyle = C.css.bad;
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
  /* How large and where the figure stands: as large as fits, and with the small body in the corner, beside or below that one. */
  place(small) {
    const { w, h, yaw } = this,
      fit = Math.min(w / this.size[0], h / this.size[1]) * 0.97;
    this.aside = this.below = 0;
    this.k = fit;
    if (!small) return;
    const key = [w, h, this.move].join();
    if (this.placed?.key != key) {
      const [left, low] = [w - 2 * this.corner().W - 12, this.corner().H + 10];
      this.yaw = MOVES[this.move].yaw;
      let best = null;
      search: for (let f = 1; f > 0.7; f -= 0.03) {
        this.k = fit * f;
        const X = Math.max(0, (w - this.size[0] * this.k) / 2),
          Y = Math.max(0, (h - this.size[1] * this.k) / 2);
        for (const share of [0, 0.35, 0.7, 1]) {
          this.aside = X * share;
          this.below = Y * Math.min(1, share * 1.3);
          best = { key, k: f, aside: this.aside, below: this.below };
          const P = this.cam();
          if (
            !this.reach.some(
              (a) => ((a = P(a)), a[0] < 0.11 * a[3] || (a[0] + 0.1 * a[3] > left && a[1] - 0.1 * a[3] < low)),
            )
          )
            break search;
        }
      }
      this.placed = best;
      this.yaw = yaw;
    }
    this.k = fit * this.placed.k;
    this.aside = this.placed.aside;
    this.below = this.placed.below;
  }
  corner() {
    const H = Math.min(118, this.h * 0.4);
    return { H, W: H * 0.46 };
  }
  /* The muscles of the move on a small body, from the front and from behind, in the corner: they are often turned away. */
  map(g, C, M, n) {
    const { H, W } = this.corner(),
      r = devicePixelRatio || 1,
      works = M.sides ? n % 2 : 0,
      key = [this.move, works, H, r, C.css.hot, C.css.help, C.css.muscle].join();
    if (this.mapped != key) {
      this.mapped = key;
      this.small ??= document.createElement('canvas');
      this.small.width = Math.round(2 * W * r);
      this.small.height = Math.round(H * r);
      const s = this.small.getContext('2d');
      for (const [i, yaw] of [90, -90].entries()) {
        scene(mesh, M, STAND, skeleton(STAND), works);
        s.setTransform(r, 0, 0, r, i * W * r, 0);
        const k = (H * 0.96) / 1.74,
          to = turned(yaw, 0);
        paint(s, C, (a) => ((a = to(a)), [W / 2 + a[0] * k, H * 0.98 - a[1] * k, a[2]]), yaw, W, H, r, 0);
      }
    }
    g.drawImage(this.small, this.w - 2 * W - 8, 8, 2 * W, H);
  }
  /* The floor, the mat and the shadow on them: everything else stands on these. */
  ground(g, C, P, p, j) {
    const poly = (pts, fill) => {
      g.beginPath();
      pts.map(P).forEach((a, i) => (i ? g.lineTo(a[0], a[1]) : g.moveTo(a[0], a[1])));
      g.closePath();
      g.fillStyle = fill;
      g.fill();
    };
    const R = Math.max(this.size[0] * 0.56, 0.62),
      [cx, , cz] = this.c;
    poly(
      [...Array(48)].map((_, i) => [cx + R * cos(i * 7.5), 0, cz + R * 0.8 * sin(i * 7.5)]),
      C.css.floor,
    );
    if (p.mat)
      poly(
        [
          [cx - 0.98, 0, -0.34],
          [cx + 0.98, 0, -0.34],
          [cx + 0.98, 0, 0.34],
          [cx - 0.98, 0, 0.34],
        ],
        C.css.mat,
      );
    g.strokeStyle = C.css.shadow;
    const shade = [[j.neck, j.pelvis, 0.31]];
    for (const i of [0, 1])
      shade.push(
        [j.hip[i], j.knee[i], 0.15],
        [j.knee[i], j.ankle[i], 0.09],
        [j.ankle[i], j.toe[i], 0.09],
        [j.sh[i], j.elbow[i], 0.1],
        [j.elbow[i], j.hand[i], 0.07],
      );
    shade.push([j.neck, j.head, 0.15]);
    for (const q of p.props || [])
      if (q.t == 'bar') shade.push([V.at(q.at, [0, 0, 1], -0.6), V.at(q.at, [0, 0, 1], 0.6), 0.05]);
    for (const [a, b, width] of shade) {
      const A = P([a[0], 0, a[2]]),
        B = P([b[0], 0, b[2]]);
      g.lineWidth = width * 0.85 * A[3];
      g.beginPath();
      g.moveTo(A[0], A[1] + 1);
      g.lineTo(B[0] + 0.1, B[1] + 1);
      g.stroke();
    }
  }
}

/* Everything solid of a pose, into the mesh: the person with the muscles of the move, weights, benches, bands. n: the round. */
function scene(mesh, M, p, j, n = 0) {
  const works = M.sides && n % 2 ? 0 : 1,
    has = (list, k, i) => list.includes(k) || (i == works && list.includes(k + '1'));
  mesh.clear();
  person(mesh, j, (k, i) => (has(M.mus, k, i) ? 1 : has(M.also ?? [], k, i) ? 2 : 0), p.feet, [works, ...M.mus].join());
  const Z = [0, 0, 1],
    steel = { name: 'steel', colour: 'iron2' },
    iron = { name: 'iron', colour: 'iron' },
    dumbbell = (c, ax) => {
      rod(mesh, steel, V.at(c, ax, -0.09), V.at(c, ax, 0.09), 0.016);
      for (const k of [-1, 1]) rod(mesh, iron, V.at(c, ax, k * 0.06), V.at(c, ax, k * 0.13), 0.052, 20);
    };
  for (const i of [0, 1])
    if (p.weights == 1 || (p.weights == 2 && i))
      dumbbell(V.at(j.hand[i], V.norm(V.sub(j.hand[i], j.elbow[i])), 0.035), [1, 0, 0]);
  for (const q of p.props || []) {
    if (q.t == 'bar') {
      rod(mesh, steel, V.at(q.at, Z, -0.66), V.at(q.at, Z, 0.66), 0.014);
      for (const k of [-1, 1]) {
        rod(mesh, iron, V.at(q.at, Z, k * 0.575), V.at(q.at, Z, k * 0.62), 0.2, 36);
        rod(mesh, steel, V.at(q.at, Z, k * 0.57), V.at(q.at, Z, k * 0.63), 0.06, 20);
      }
    } else if (q.t == 'rail') rod(mesh, steel, V.at(q.at, Z, -0.6), V.at(q.at, Z, 0.6), 0.018);
    else dumbbell(q.at, q.ax);
  }
  // a band, strap or post
  const pt = (x) => (typeof x == 'string' ? j[x.slice(0, -1)][+x.slice(-1)] : x);
  for (const [a, b] of p.lines || []) rod(mesh, { name: 'band', colour: 'band' }, pt(a), pt(b), 0.009, 8);
  if (p.post)
    rod(mesh, { name: 'post', colour: 'box2' }, [p.post[0], 0, p.post[1]], [p.post[0], 1.35, p.post[1]], 0.022);
  for (const b of p.boxes || (p.box ? [p.box] : [])) block(mesh, b);
}

/* One mesh and one picture serve all figures of a page: they are drawn one after the other. */
const mesh = new Mesh(),
  picture = new Picture();
let sheet = null,
  took = 0; // ms for a large picture, on average: a slow device gets a coarser one from then on
const STAND = {
  pelvis: [0, 0.935, 0],
  lean: 0,
  feet: [-1, 1].map((k) => ({ at: [0, 0.09, k * 0.19], toe: [1, 0, k * 0.4], pole: [1, 0, k * 0.2] })),
  hands: [-1, 1].map((k) => ({ to: [0.02, 0.88, k * 0.31], pole: [-1, 0, 0] })),
};
const turned = (yaw, pitch = 9) => {
  const cy = cos(yaw),
    sy = sin(yaw),
    cp = cos(pitch),
    sp = sin(pitch);
  return (a) => {
    const Z = a[0] * sy + a[2] * cy;
    return [a[0] * cy - a[2] * sy, a[1] * cp - Z * sp, a[1] * sp + Z * cp];
  };
};
/* The mesh onto the canvas, worked out finer than its pixels, so that the edges are smooth. */
function paint(g, C, P, yaw, w, h, r, pitch) {
  const began = performance.now(),
    fine = took > 26 ? Math.min(r * 1.5, 2) : h < 200 ? r * 2.5 : r < 1.5 ? r * 2 : 2.6,
    W = Math.round(w * fine),
    H = Math.round(h * fine);
  picture.render(
    mesh,
    (a) => {
      const q = P(a);
      return [q[0] * fine, q[1] * fine, q[2]];
    },
    turned(yaw, pitch),
    W,
    H,
    C.rgb,
  );
  sheet ??= document.createElement('canvas');
  if (sheet.width < W || sheet.height < H) {
    sheet.width = Math.max(sheet.width, W);
    sheet.height = Math.max(sheet.height, H);
  }
  const s = sheet.getContext('2d');
  // only the part in use, and more than that wiped: what an earlier figure left there would show at the edge
  const [x0, y0, x1, y1] = picture.box.map((v, i) => Math.max(0, Math.min(i % 2 ? H : W, v + (i < 2 ? -3 : 4)))),
    [bw, bh] = [x1 - x0, y1 - y0];
  s.clearRect(x0 - 4, y0 - 4, bw + 8, bh + 8);
  g.imageSmoothingQuality = 'high';
  if (bw > 0 && bh > 0) {
    s.putImageData(new ImageData(new Uint8ClampedArray(picture.px.buffer, 0, W * H * 4), W, H), 0, 0, x0, y0, bw, bh);
    g.drawImage(sheet, x0, y0, bw, bh, x0 / fine, y0 / fine, bw / fine, bh / fine);
  }
  if (h >= 200 && took <= 26) took += (performance.now() - began - took) * 0.05;
}

const COLOURS = 'floor mat shadow muscle bone hot help iron iron2 box1 box2 box3 band bad'.split(' ');
/* The colours --fig-* of app.css, as written and as numbers. */
function palette(cv) {
  const css = getComputedStyle(cv),
    C = { css: {}, rgb: {} };
  for (const k of COLOURS) {
    const c = (C.css[k] = css.getPropertyValue('--fig-' + k).trim());
    C.rgb[k] = [1, 3, 5].map((i) => parseInt(c.slice(i, i + 2), 16));
  }
  return C;
}
export {
  STAND,
  V,
  Mesh,
  Picture,
  scene,
  turned,
  mix,
  mix3,
  rad,
  sin,
  cos,
  ik,
  skeleton,
  poseOf,
  phase,
  TORSO,
  THIGH,
  SHIN,
  UPPER,
  FORE,
};
