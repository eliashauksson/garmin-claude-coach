// Every pose of the moving figures, with every mistake, and what is drawn of it: prints what is wrong and the ids, as JSON, for
// coach.figures-test.
import {
  MOVES,
  STAND,
  V,
  Mesh,
  Picture,
  scene,
  turned,
  skeleton,
  poseOf,
  THIGH,
  SHIN,
  UPPER,
  FORE,
} from '../resources/public/figures/figure.js';
import { AREAS } from '../resources/public/figures/body.js';
import '../resources/public/figures/strength.js';
import '../resources/public/figures/stretches.js';

const far = (a, b) => Math.hypot(...a.map((v, i) => v - b[i]));
const problems = [];
for (const [id, M] of Object.entries(MOVES))
  for (const m of [null, ...M.bad])
    for (const round of [0, 1])
      for (let u = 0; u <= 1; u += 0.1) {
        const p = poseOf(M, u, m, round),
          j = skeleton(p);
        const says = (what) => problems.push(`${id} ${m ?? 'right'} at ${u.toFixed(1)}: ${what}`);
        for (const i of [0, 1]) {
          const limbs = [
            [j.hip, j.knee, THIGH],
            [j.knee, j.ankle, SHIN],
            [j.sh, j.elbow, UPPER],
            [j.elbow, j.hand, FORE],
          ];
          for (const [a, b, l] of limbs)
            if (!(Math.abs(far(a[i], b[i]) - l) < 0.002)) says(`limb ${i} has another length`);
          if (far(j.ankle[i], p.feet[i].at) > 0.07)
            says(`foot ${i} is ${far(j.ankle[i], p.feet[i].at).toFixed(2)} m off its place`);
          const to = p.hands[i].to,
            hand = typeof to == 'function' ? to(j.sh[i]) : to;
          if (far(j.hand[i], hand) > 0.13) says(`hand ${i} is ${far(j.hand[i], hand).toFixed(2)} m off its place`);
          for (const [name, joint, low] of [
            ['ankle', j.ankle, 0.03],
            ['knee', j.knee, 0.04],
            ['hand', j.hand, 0.015],
            ['toe', j.toe, 0],
            ['elbow', j.elbow, 0.01],
          ])
            if (joint[i][1] < low) says(`${name} ${i} is in the floor (${joint[i][1].toFixed(3)})`);
        }
        if (j.head[1] < 0.05) says(`head is in the floor (${j.head[1].toFixed(3)})`);
        if (j.pelvis[1] < 0.09) says('pelvis is in the floor');
      }

/* What is drawn. Each colour has one channel of its own, which light can't change into another's. */
const SIZE = 160,
  PER_M = 72,
  ONLY = { muscle: [200, 0, 0], bone: [0, 0, 200], hot: [0, 200, 0], help: [0, 200, 0] },
  colours = new Proxy(ONLY, { get: (o, k) => o[k] ?? [90, 90, 90] }),
  mesh = new Mesh(),
  picture = new Picture();
const draw = (M, p, j, round, yaw) => {
  const turn = turned(yaw),
    c = turn(V.mul(V.add(j.pelvis, j.neck), 0.5));
  scene(mesh, M, p, j, round);
  picture.render(
    mesh,
    (a) => {
      const q = turn(a);
      return [SIZE / 2 + (q[0] - c[0]) * PER_M, SIZE / 2 - (q[1] - c[1]) * PER_M, q[2]];
    },
    turn,
    SIZE,
    SIZE,
    colours,
  );
  // the way back: the point in space that a pixel shows, or that lies at another depth behind it
  const [ex, ey, ez] = [
      [1, 0, 0],
      [0, 1, 0],
      [0, 0, 1],
    ].map(turn),
    axis = [0, 1, 2].map((i) => [ex[i], ey[i], ez[i]]);
  return (x, y, depth) =>
    V.add(
      V.add(V.mul(axis[0], (x + 0.5 - SIZE / 2) / PER_M + c[0]), V.mul(axis[1], (SIZE / 2 - y - 0.5) / PER_M + c[1])),
      V.mul(axis[2], depth),
    );
};
/* The depth of the nearest surface on the line of sight, from the triangles in space: the second definition of what is in front. */
const nearest = (from, dir) => {
  let best = Infinity;
  const at = (v) => mesh.p.subarray(v * 3, v * 3 + 3);
  for (let t = 0; t < mesh.nt; t++) {
    const a = at(mesh.tri[t * 3]),
      b = at(mesh.tri[t * 3 + 1]),
      c = at(mesh.tri[t * 3 + 2]),
      e1 = V.sub(b, a),
      e2 = V.sub(c, a),
      h = V.cross(dir, e2),
      det = V.dot(e1, h);
    if (Math.abs(det) < 1e-12) continue;
    const s = V.sub(from, a),
      u = V.dot(s, h) / det;
    if (u < 0 || u > 1) continue;
    const q = V.cross(s, e1),
      v = V.dot(dir, q) / det;
    if (v < 0 || u + v > 1) continue;
    best = Math.min(best, V.dot(e2, q) / det);
  }
  return best;
};
for (const [id, M] of Object.entries(MOVES))
  for (const [u, turn] of [
    [0, 0],
    [0.5, 70],
    [1, 0],
    [1, 180],
  ]) {
    const p = poseOf(M, u, null, 0),
      j = skeleton(p),
      point = draw(M, p, j, 0, M.yaw + turn),
      ahead = V.norm(V.sub(point(0, 0, 0), point(0, 0, 1))),
      says = (what) => problems.push(`${id} at ${u}, turned by ${turn}: ${what}`);
    let wrong = 0,
      n = 0;
    for (let o = 0; o < SIZE * SIZE; o++) {
      if (picture.id[o] == 255) continue;
      const x = o % SIZE,
        y = (o - x) / SIZE;
      if (n++ % 311 == 0 && nearest(point(x, y, 5), ahead) < 5 - picture.z[o] - 0.004) wrong++;
    }
    if (n < 500) says(`only ${n} pixels are drawn`);
    if (wrong) says(`${wrong} points show something that lies behind`);
  }

/* Where the muscles are, on the standing body: from which side they are seen, and that a 1 is the right side only. */
const FRONT = 'quad core belly waist chest hipfront biceps shin inner side delt'.split(' '),
  BACK = 'ham glute calf soleus outershin back lowback midback hipside triceps cuff'.split(' '),
  ASIDE = 'inner side waist delt hipside outershin'.split(' '); // seen from both
const body = skeleton(STAND),
  seen = (mus, yaw, also = []) => {
    const point = draw({ mus, also }, STAND, body, 0, yaw),
      found = [];
    picture.lit.forEach(
      (l, o) => o < SIZE * SIZE && l && found.push(point(o % SIZE, Math.floor(o / SIZE), picture.z[o])),
    );
    return found;
  };
// all muscles are there, white: on most of the body when none works, and those that work are red, no others
for (const yaw of [90, -90]) {
  seen([], yaw);
  const count = { muscle: 0, bone: 0, hot: 0 };
  picture.id.forEach((id, o) => {
    if (o >= SIZE * SIZE || id == 255 || !mesh.parts[id].skin) return;
    const c = picture.px[o],
      rgb = [c & 255, (c >> 8) & 255, (c >> 16) & 255];
    count[['muscle', 'hot', 'bone'][rgb.indexOf(Math.max(...rgb))]]++;
  });
  if (count.hot || count.muscle < 3 * count.bone)
    problems.push(`from ${yaw}, with no muscle at work: ${JSON.stringify(count)}`);
}
for (const [names, yaw] of [
  [FRONT, 90],
  [BACK, -90],
])
  for (const name of names) {
    const here = seen([name], yaw).length,
      there = seen([name], -yaw).length;
    if (here < 8 || (there > here / 2 && !ASIDE.includes(name)))
      problems.push(`${name}: ${here} pixels on its side of the body, ${there} on the other`);
    const right = seen([name + '1'], yaw);
    if (!right.length || right.some((a) => a[2] < -0.01)) problems.push(`${name}1 isn't on the right side alone`);
  }
if ([...FRONT, ...BACK].sort().join() != Object.keys(AREAS).sort().join()) problems.push('an area is not checked');
// main muscles are 1, those that help 2, and one that is both is a main one
for (const [mus, also, want] of [
  [['quad'], [], [1]],
  [[], ['quad'], [2]],
  [['quad'], ['quad'], [1]],
  [['belly'], ['core'], [1, 2]],
]) {
  seen(mus, 90, also);
  const found = [...new Set(picture.lit.subarray(0, SIZE * SIZE))].filter(Boolean).sort();
  if (found.join() != want.join()) problems.push(`main ${mus}, helping ${also}: colours ${found}`);
}
for (const [id, M] of Object.entries(MOVES)) {
  // the words under the figure name both
  if (!M.mus.length || !M.also?.length) problems.push(`${id}: no main or no helping muscle`);
  for (const k of [...M.mus, ...M.also])
    if (!(k.replace(/1$/, '') in AREAS)) problems.push(`${id}: no muscle is called ${k}`);
  for (const k of M.also) if (M.mus.includes(k)) problems.push(`${id}: ${k} is a main muscle and a helping one`);
}
console.log(JSON.stringify({ problems, moves: Object.fromEntries(Object.entries(MOVES).map(([k, M]) => [k, M.bad])) }));
