# The moving figures

One person, drawn on a canvas from a small 3D skeleton. The drawing is our own: no library, no pictures from others.

- `resources/public/figures/figure.js`: the figure itself, and `MOVES`, the empty list of moves.
- `resources/public/figures/strength.js`: the moves of the strength exercises. Another set of moves is another file that adds to `MOVES`.
- `resources/public/figures/stretches.js`: the stretches.
- `coach.exercise-texts` and `coach.stretch-texts`: the words for each move. `coach.views.figure` shows both.
- `test/figures.mjs`, called by `coach.figures-test`: no limb changes its length, hands and feet reach their places, nothing is in the floor. It checks every move that a file imported there adds.

```js
import { Figure } from '/figures/figure.js';
const f = new Figure(canvas, 'squat');  // a third argument true: it stands still
f.set('squat', 'cave');                 // the move with a mistake
f.look(75);                             // turn; without a number back to the move's own view
f.playing = false;
f.stop();                               // when the canvas goes away
```

The canvas needs a size in CSS and the colours `--fig-*` (`app.css`), as plain colours for each theme. Dragging turns the figure. Where the device asks for less motion, it stands still at the turning point.

## A move

x points forward, y up, z to the figure's right, in metres; the floor is y = 0. Side 0 is left, 1 is right. A move is `MOVES.name = {…}`:

| Field | Meaning |
|---|---|
| `yaw` | From where it is seen, in degrees |
| `beat` | Seconds for the way there, the hold, the way back, the pause |
| `hold` | 1: a held position with light breathing |
| `sides` | 1: every second round mirrored |
| `mus` | Areas that light up |
| `bad` | Ids of the mistakes, as in the words |
| `view` | Another `yaw` for a mistake that can't be seen from the usual side |
| `pose` | A function of progress 0 to 1, mistake and round that gives a pose; or `from`, `to` and `wrong: {id: pose}` |

A pose:

| Field | Meaning |
|---|---|
| `pelvis` | A point |
| `lean`, or `dir` and `front` | Degrees; or the way from hip to neck and where the chest faces, both of length 1 |
| `round`, `nod`, `twist` | Rounded back in m (minus is arched), head, turned chest in degrees |
| `feet` | Left and right: `at` ankle, `toe` direction, `pole` where the knee points, `drop` |
| `hands` | Left and right: `to` a point, `pole` where the elbow points |
| `mat`, `box`, `boxes`, `lines` | The mat, benches and steps (two corners), bands (`['hand1', [x, y, z]]`) |
| `mark` | A red ring: `['knee', 0, 1]` |

Knees and elbows are worked out from these. Shin and thigh are 0.43 m, the trunk 0.50, the upper arm 0.29, the forearm 0.26. An ankle flat on the floor is at y 0.09. Areas: quad ham glute calf back core arm chest hipfront inner side cuff shin; with a 1 behind (`hipfront1`) only the right side.
