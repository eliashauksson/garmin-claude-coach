/* The stretches as moves for figure.js (docs/figures.md). The ids are those of coach.stretching/stretches, the mistakes' ids
   those of coach.stretch-texts. The working side is 1, the right one; `sides` mirrors every second round. */
import { MOVES, mix, sin, cos } from './figure.js';

const foot = (at, toe = [1, 0, 0], pole = [1, 0, 0], drop) => ({ at, toe, pole, ...(drop != null && { drop }) }),
  hand = (to, pole = [-1, -0.3, 0]) => ({ to, pole });
const down = (dx = 0, out = 1.12) => ({
  to: (sh) => [sh[0] + dx, sh[1] - Math.sqrt(0.547 ** 2 - dx * dx), sh[2] * out],
  pole: [-1, 0, 0],
});
const WALL = [
  [0.62, 0, -0.5],
  [0.7, 1.62, 0.5],
];
const wall = (px, py, lean, back, bend) => ({
  pelvis: [px, py, 0],
  lean,
  box: WALL,
  feet: [foot([0.26, 0.09, -0.1]), foot([back, 0.09, 0.1], [1, 0, 0], [1, 0, bend])],
  hands: [-1, 1].map((k) => hand([0.585, 1.27, k * 0.2], [-0.2, -1, k * 0.5])),
});
// lying on the left side, head to the right of the picture, facing the viewer
const onSide = (p) => ({ pelvis: [0, 0.19, 0], dir: [1, 0.02, 0], front: [0, 0, 1], mat: 1, ...p });
const onBack = (p) => ({ pelvis: [0.1, 0.11, 0], dir: [-1, 0, 0], front: [0, 1, 0], mat: 1, ...p });
const fours = (p) => ({
  pelvis: [-0.25, 0.5, 0],
  dir: [0.995, 0.1, 0],
  front: [0.1, -0.995, 0],
  mat: 1,
  feet: [-1, 1].map((k) => foot([-0.68, 0.06, k * 0.1], [-1, 0, 0], [1, -1, 0], 0)),
  hands: [-1, 1].map((k) => hand([0.27, 0.04, k * 0.2], [-1, 0, k * 0.3])),
  ...p,
});
const kneel = (pelvis, lean, front, back) => ({
  pelvis,
  lean,
  mat: 1,
  feet: [foot([0.33, 0.09, -0.12], [1, 0, 0], [1, 1, -0.1]), foot([-0.5, 0.07, 0.12], [-1, -0.05, 0], [1, -0.6, 0], 0)],
  hands: [hand(front, [-1, 0.2, -0.6]), hand(back, [-1, 0.2, 0.6])],
});
const tucked = kneel([0.12, 0.44, 0], -6, [0.45, 0.56, -0.13], [0.15, 0.46, 0.2]);
Object.assign(MOVES, {
  calf_straight: {
    yaw: -36,
    beat: [2, 8, 1.6, 0.6],
    hold: 1,
    sides: 1,
    mus: ['calf1'],
    also: ['soleus1'],
    bad: ['heel'],
    from: wall(-0.1, 0.88, 4, -0.36, 0.05),
    to: wall(0.02, 0.856, 14, -0.36, 0.05),
    wrong: {
      heel: {
        ...wall(0.06, 0.875, 12, -0.36, 0.05),
        feet: [foot([0.26, 0.09, -0.1]), foot([-0.36, 0.17, 0.1], [1, -0.75, 0], [1, 0, 0.05], -0.04)],
        mark: ['ankle', 1],
      },
    },
  },
  calf_bent: {
    yaw: -36,
    beat: [2, 8, 1.6, 0.6],
    hold: 1,
    sides: 1,
    mus: ['soleus1'],
    also: ['calf1'],
    bad: ['cave'],
    from: wall(-0.06, 0.88, 4, -0.2, 0.05),
    to: wall(0.03, 0.74, 10, -0.2, 0.05),
    wrong: { cave: { ...wall(0.03, 0.74, 10, -0.2, -0.7), mark: ['knee', 1] } },
  },
  hip_flexor: {
    yaw: 40,
    beat: [2.2, 8, 1.6, 0.6],
    hold: 1,
    sides: 1,
    mus: ['hipfront1'],
    also: ['quad1'],
    bad: ['arch'],
    from: kneel([-0.1, 0.5, 0], 4, [0.32, 0.56, -0.13], [0.02, 0.53, 0.2]),
    to: tucked,
    wrong: { arch: { ...tucked, pelvis: [0.14, 0.43, 0], lean: -14, round: -0.1, mark: ['waist'] } },
  },
  quad_stand: {
    yaw: 28,
    beat: [2.2, 8, 1.6, 0.6],
    hold: 1,
    sides: 1,
    mus: ['quad1'],
    also: ['hipfront1'],
    bad: ['knee', 'arch'],
    pose: (u, m) => ({
      pelvis: [mix(0, 0.02, u), 0.93, 0],
      lean: m == 'arch' ? mix(2, 14, u) : 2,
      round: m == 'arch' ? -0.09 * u : 0,
      box: WALL,
      feet: [
        foot([0, 0.09, -0.09]),
        foot(
          [mix(-0.02, -0.16, u), mix(0.13, 0.86, u), mix(0.1, m == 'knee' ? 0.22 : 0.13, u)],
          [mix(1, -0.5, u), mix(-0.1, 0.75, u), 0],
          [m == 'knee' ? 0.9 : 0.12, -1, m == 'knee' ? 0.7 : 0],
          -0.03,
        ),
      ],
      hands: [
        hand([0.585, 1.2, -0.2], [-0.2, -1, -0.4]),
        hand([mix(0.02, -0.17, u), mix(0.86, 0.88, u), mix(0.24, 0.16, u)], [-1, 0.1, 0.3]),
      ],
      mark: m == 'knee' ? ['knee', 1] : m == 'arch' ? ['waist'] : null,
    }),
  },
  ankle_front: {
    yaw: -24,
    beat: [2.2, 8, 2, 0.6],
    hold: 1,
    mus: ['shin'],
    also: ['quad'],
    bad: [],
    pose: (u) => ({
      // the hips turn about the knees
      pelvis: [0.01 - 0.42 * sin(mix(8, 54, u)), 0.07 + 0.42 * cos(mix(8, 54, u)), 0],
      lean: mix(4, 2, u),
      mat: 1,
      feet: [-1, 1].map((k) => foot([-0.42, 0.06, k * 0.09], [-1, 0, 0], [1, -0.2, 0], 0)),
      hands: [-1, 1].map((k) => hand([mix(0.1, -0.02, u), mix(0.45, 0.2, u), k * 0.15], [-1, 0, k * 0.5])),
    }),
  },
  hamstring_strap: {
    yaw: 35,
    beat: [2.6, 8, 2, 0.6],
    hold: 1,
    sides: 1,
    mus: ['ham1'],
    also: ['calf1'],
    bad: ['hips'],
    pose: (u, m) => {
      const hip = m == 'hips' ? 0.09 * u : 0,
        a = mix(12, m == 'hips' ? 88 : 72, u),
        at = [0.1 + 0.85 * cos(a), 0.11 + hip + 0.85 * sin(a), 0.1];
      return onBack({
        pelvis: [0.1, 0.11 + hip, 0],
        dir: [-cos(hip * 110), -sin(hip * 110), 0],
        front: [-sin(hip * 110), cos(hip * 110), 0],
        mark: hip ? ['pelvis'] : null,
        feet: [
          foot([0.95, 0.09, -0.1], [0.25, 1, 0], [0, 1, 0], 0),
          foot(at, [-sin(a) + 0.35 * cos(a), cos(a) + 0.35 * sin(a), 0], [-sin(a), cos(a), 0], 0),
        ],
        hands: [-1, 1].map((k) => hand([mix(-0.02, -0.08, u), mix(0.36, 0.5, u), k * 0.09], [-0.3, -1, k * 0.8])),
        lines: [
          ['hand0', 'toe1'],
          ['hand1', 'toe1'],
        ],
      });
    },
  },
  figure_four: {
    yaw: 22,
    beat: [2.4, 8, 2, 0.6],
    hold: 1,
    sides: 1,
    mus: ['glute1'],
    also: ['hipside1'],
    bad: [],
    pose: (u) =>
      onBack({
        feet: [
          foot([mix(0.52, 0.5, u), mix(0.09, 0.5, u), -0.09], [1, mix(0, 0.4, u), 0], [-0.2, 1, 0], mix(-0.05, 0, u)),
          foot([mix(0.31, 0.2, u), mix(0.49, 0.56, u), -0.13], [0.1, 0.5, -1], [0.25, 0.25, 1], 0),
        ],
        hands: [
          hand([mix(0, 0.16, u), mix(0.12, 0.4, u), -0.2], [-0.3, -0.3, -1]),
          hand([mix(0, 0.16, u), mix(0.12, 0.4, u), mix(0.25, 0, u)], [-0.3, -0.3, 1]),
        ],
      }),
  },
  adductor_rock: {
    yaw: 52,
    beat: [1.8, 0.8, 1.6, 0.4],
    sides: 1,
    mus: ['inner1'],
    also: ['ham1'],
    bad: ['round'],
    pose: (u, m) => {
      const a = mix(0, 34, u),
        x = -0.25 - 0.43 * sin(a),
        y = 0.07 + 0.43 * cos(a);
      return fours({
        round: m ? 0.13 * u : 0,
        mark: m ? ['waist'] : null,
        pelvis: [x, y, 0],
        dir: [0.995, mix(0.1, 0.17, u), 0],
        front: [mix(0.1, 0.17, u), -0.985, 0],
        feet: [foot([-0.68, 0.06, -0.1], [-1, 0, 0], [1, -1, 0], 0), foot([-0.25, 0.09, 0.82], [1, 0, 0], [0, 1, 0])],
      });
    },
  },
  child_reach: {
    yaw: 38,
    beat: [2.2, 8, 2, 0.6],
    hold: 1,
    sides: 1,
    mus: ['side1'],
    also: ['back'],
    bad: [],
    pose: (u) => {
      const t = mix(0, -24, u);
      return {
        pelvis: [-0.36, 0.27, 0],
        mat: 1,
        dir: [cos(t) * 0.985, -0.17, sin(t) * 0.985],
        front: [-0.17 * cos(t), -0.985, -0.17 * sin(t)],
        round: 0.03,
        nod: 0.1,
        feet: [-1, 1].map((k) => foot([-0.42 + k * 0.04 * u, 0.06, k * 0.1], [-1, 0, 0], [1, 0.2, k * 0.25], 0)),
        hands: [-1, 1].map((k) => hand([mix(0.66, 0.54, u), 0.04, mix(k * 0.16, k * 0.13 - 0.36, u)], [0, 0.3, k])),
      };
    },
  },
  open_book: {
    yaw: 14,
    beat: [2.4, 1.6, 2.2, 0.5],
    sides: 1,
    mus: ['chest1'],
    also: ['back1'],
    bad: [],
    pose: (u) => {
      const a = mix(0, 165, u);
      return onSide({
        twist: mix(0, 62, u),
        feet: [
          foot([-0.36, 0.08, 0.36], [-0.2, 0, 1], [0.3, 0.1, 1], 0),
          foot([-0.36, 0.24, 0.36], [-0.2, 0, 1], [0.3, 0, 1], 0),
        ],
        hands: [
          hand([0.5, 0.05, 0.54], [1, 0.4, 0]),
          hand([0.47, 0.24 + 0.5 * sin(a) * 0.95, 0.52 * cos(a)], [0.3, 1, 0]),
        ],
      });
    },
  },
  chest_door: {
    yaw: 70,
    beat: [2.2, 8, 1.8, 0.6],
    hold: 1,
    sides: 1,
    mus: ['chest1'],
    also: ['delt1', 'biceps1'],
    bad: [],
    pose: (u) => ({
      pelvis: [mix(-0.12, 0.1, u), 0.9, 0],
      lean: 3,
      twist: mix(0, 24, u),
      boxes: [
        [
          [0.02, 0, 0.42],
          [0.12, 1.95, 0.56],
        ],
      ],
      feet: [foot([mix(-0.14, -0.14, u), 0.09, -0.1]), foot([mix(-0.1, 0.3, u), 0.09, 0.1])],
      hands: [down(), hand([-0.02, 1.62, 0.44], [-0.1, -1, 0.35])],
    }),
  },
  shoulder_cross: {
    yaw: 40,
    beat: [1.8, 8, 1.6, 0.6],
    hold: 1,
    sides: 1,
    mus: ['cuff1'],
    also: ['midback1'],
    bad: ['turn'],
    pose: (u, m) => ({
      pelvis: [0, 0.94, 0],
      lean: 1,
      twist: m ? -32 * u : 0,
      mark: m ? ['neck'] : null,
      feet: [-1, 1].map((k) => foot([0, 0.09, k * 0.11], [1, 0, k * 0.15])),
      hands: [
        hand([mix(0.05, 0.25, u), mix(0.9, 1.4, u), mix(-0.24, 0.02, u)], [0.4, -1, -0.6]),
        hand([mix(0.12, 0.24, u), mix(0.86, 1.37, u), mix(0.24, -0.3, u)], [1, -0.2, 0.5]),
      ],
    }),
  },
  cat_cow: {
    yaw: -8,
    beat: [2.2, 0.6, 2.2, 0.6],
    mus: ['lowback', 'back'],
    also: ['core'],
    bad: [],
    from: fours({ round: -0.07, nod: -0.35 }),
    to: fours({ round: 0.11, nod: 0.35 }),
  },
  ankle_rock: {
    yaw: -14,
    beat: [1.4, 0.6, 1.4, 0.4],
    sides: 1,
    mus: ['soleus1'],
    also: ['calf1'],
    bad: ['heel'],
    pose: (u, m) => ({
      mark: m ? ['ankle', 1] : null,
      pelvis: [mix(-0.06, 0.12, u), mix(0.495, 0.46, u), 0],
      lean: mix(4, 10, u),
      mat: 1,
      box: [
        [0.62, 0, -0.45],
        [0.7, 1.1, 0.45],
      ],
      feet: [
        foot([-0.48, 0.07, -0.12], [-1, 0, 0], [1, -0.6, 0], 0),
        foot(
          [mix(0.3, m ? 0.34 : 0.3, u), mix(0.09, m ? 0.16 : 0.09, u), 0.12],
          [1, m ? -0.7 * u : 0, 0],
          [1, 1, 0],
          m ? -0.04 : undefined,
        ),
      ],
      hands: [-1, 1].map((k) => hand([0.585, 0.92, k * 0.2], [-0.2, -1, k * 0.5])),
    }),
  },
  lunge_turn: {
    yaw: 18,
    beat: [2.2, 1.4, 2, 0.5],
    sides: 1,
    mus: ['hipfront1', 'back'],
    also: ['quad1', 'lowback'],
    bad: [],
    pose: (u) => {
      const a = mix(-85, 82, u);
      return {
        pelvis: [-0.12, 0.4, 0],
        lean: 72,
        twist: mix(0, -58, u),
        mat: 1,
        nod: 0.1,
        feet: [
          foot([0.34, 0.09, -0.2], [1, 0, 0], [1, 1, -0.1]),
          foot([-0.79, 0.07, 0.12], [-1, -0.05, 0], [1, -1, 0], 0),
        ],
        hands: [
          {
            to: (sh) => [sh[0] + 0.1 * (1 - u), sh[1] + 0.52 * sin(a), sh[2] - 0.53 * cos(a) * 0.95],
            pole: [-1, 0, -0.3],
          },
          hand([0.42, 0.04, 0.12], [-1, 0, 0.5]),
        ],
      };
    },
  },
});
