# The moving figures

One person, drawn on a canvas from a small 3D skeleton. The drawing is our own: no library, no pictures from others.

- `resources/public/figures/figure.js`: the skeleton, the canvas, the timing, and `MOVES`, the empty list of moves.
- `resources/public/figures/body.js`: the body around the skeleton with its muscles, and how it is drawn.
- `resources/public/figures/strength.js`: the moves of the strength exercises. Another set of moves is another file that adds to `MOVES`.
- `resources/public/figures/stretches.js`: the stretches.
- `resources/public/figures/package.json`: tells Node 18, which the test may run on, that these files are modules. The browser doesn't read it.
- `coach.exercise-texts` and `coach.stretch-texts`: the words for each move. `coach.views.figure` shows both.
- `test/figures.mjs`, called by `coach.figures-test`: no limb changes its length, hands and feet reach their places, nothing is in the floor, what is in front hides what is behind, and all muscles are there and in their place. It checks every move that a file imported there adds.

```js
import { Figure } from '/figures/figure.js';
const f = new Figure(canvas, 'squat');  // a third argument true: it stands still
f.set('squat', 'cave');                 // the move with a mistake
f.look(75);                             // turn; without a number back to the move's own view
f.playing = false;
f.stop();                               // when the canvas goes away
```

The canvas needs a size in CSS and the colours `--fig-*` (`app.css`), as plain colours for each theme. Dragging turns the figure. Where the device asks for less motion, it stands still at the turning point.

## The body

The figure is a muscle figure: no clothes, all muscles white, the main ones of a move red, those that help orange. `person` in `body.js` puts a closed skin around the joints: the trunk along the spine, the limbs along their bones. `Picture` draws it with a depth for every pixel, so nothing that lies behind can show in front, from any side.

- **Muscles** are lists and functions: on a limb each is a spindle (`THIGH_M`, `SHIN_M`, `UPPER_M`, `FORE_M`, `DELT_M`, `NECK_M`): from where to where along the bone, round which angle, how wide. Those of the trunk are in `trunk`. They follow anatomy pictures by eye, not measurements. Where two overlap, the one that is further inside its own shape wins.
- **`Skin`** turns such a list into a small picture that is wound round the part: which muscle is where, and its fibres. It is made once, when the first figure is shown.
- **Borders:** a strong line between two muscles, a faint one between those that belong together (`GROUPS`), as wide in millimetres everywhere.
- **`AREAS`** says which muscles get a colour for an area of a move (`mus`, `also`). Muscles in no area, such as the forearm's, always stay white.
- **The small body** in the corner shows the same muscles from the front and from behind, because in many moves they are turned away. The figure makes room for it. While a mistake is shown nothing is red but the ring.
- A device that takes more than 26 ms for a picture gets a coarser one. A figure is drawn at most about 30 times a second.

## A move

x points forward, y up, z to the figure's right, in metres; the floor is y = 0. Side 0 is left, 1 is right. A move is `MOVES.name = {…}`:

| Field | Meaning |
|---|---|
| `yaw` | From where it is seen, in degrees |
| `beat` | Seconds for the way there, the hold, the way back, the pause |
| `hold` | 1: a held position with light breathing |
| `sides` | 1: every second round mirrored |
| `mus` | The main muscles, in red: areas |
| `also` | Those that help, or are stretched too, in orange |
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

Knees and elbows are worked out from these. Shin and thigh are 0.43 m, the trunk 0.50, the upper arm 0.29, the forearm 0.26. An ankle flat on the floor is at y 0.09. Areas: quad ham glute hipside (the outer hip) hipfront inner calf soleus (the lower calf) outershin shin core belly waist side chest back lowback midback cuff (behind the shoulder) delt biceps triceps; with a 1 behind (`hipfront1`) only the right side.
