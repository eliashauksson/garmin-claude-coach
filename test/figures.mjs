// Every pose of the moving figures, with every mistake: prints what is wrong with it and the ids, as JSON, for coach.figures-test.
import { MOVES, skeleton, poseOf, THIGH, SHIN, UPPER, FORE } from '../resources/public/figures/figure.js';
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
console.log(JSON.stringify({ problems, moves: Object.fromEntries(Object.entries(MOVES).map(([k, M]) => [k, M.bad])) }));
