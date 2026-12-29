// The land and its countries for the animations' globe: resources/public/world.json. Lines are kept once and shared:
//   arcs    each [longitude, latitude, then the steps to the next points ...] in hundredths of a degree
//   land    outlines of the land, each a list of arcs (~i is arc i backwards), seas and lakes inside it too; what is
//           inside an outline lies to its left
//   borders the arcs between two countries
//   names   [latitude, longitude, size, English, German, French]; size: the side of a square as large, in radians
// Source: Natural Earth 1:50 m (public domain). How to run it: docs/development.md, "The animations' globe".
import {readFileSync, writeFileSync} from 'node:fs';
import {createRequire} from 'node:module';
const require = createRequire(process.cwd() + '/');
const {topology} = require('topojson-server');
const {mergeArcs, meshArcs} = require('topojson-client');
const {presimplify, simplify, sphericalTriangleArea} = require('topojson-simplify');
const [, , source, target] = process.argv;
// names too long for a small globe
const short = {CHN: ['China', 'China', 'Chine'], COD: ['DR Congo', 'DR Kongo', 'RD Congo'], USA: ['United States', 'USA', 'États-Unis'],
               COG: ['Congo', 'Kongo', 'Congo'], CAF: ['Central Africa', 'Zentralafrika', 'Centrafrique']};
const rad = Math.PI / 180, unit = 100;
const {features} = JSON.parse(readFileSync(source));
// 2e-7 of the unit sphere are 8 km²: a bend smaller than this goes
const world = simplify(presimplify(topology({countries: {type: 'FeatureCollection', features}}, 1e5),
                                   sphericalTriangleArea), 2e-7);
const {countries} = world.objects;
const land = mergeArcs(world, countries.geometries).arcs.flat();
const borders = meshArcs(world, countries, (a, b) => a !== b).arcs.flat();

// only what is used, with new numbers
const used = new Map(), arcs = [];
const {scale: [kx, ky], translate: [tx, ty]} = world.transform ?? {scale: [1, 1], translate: [0, 0]};
const number = i => {
  const at = i < 0 ? ~i : i;
  if (!used.has(at)) {
    let x = 0, y = 0, before = null;
    const steps = [];
    for (const [dx, dy] of world.arcs[at]) {
      [x, y] = world.transform ? [x + dx, y + dy] : [dx, dy];
      const p = [Math.round((x * kx + tx) * unit), Math.round((y * ky + ty) * unit)];
      if (before && p[0] === before[0] && p[1] === before[1]) continue;
      steps.push(before ? p[0] - before[0] : p[0], before ? p[1] - before[1] : p[1]);
      before = p;
    }
    used.set(at, arcs.push(steps) - 1);
  }
  return i < 0 ? ~used.get(at) : used.get(at);
};
const points = ring => ring.reduce((n, i) => n + world.arcs[i < 0 ? ~i : i].length - 1, 0);
const outlines = land.filter(ring => points(ring) > 3).map(ring => ring.map(number)).map(ring => {
  // twice the signed area on a flat map
  let turn = 0, first, last;
  for (const i of ring) {
    const steps = arcs[i < 0 ? ~i : i], line = [];
    for (let k = 0, x = 0, y = 0; k < steps.length; k += 2) line.push([x += steps[k], y += steps[k + 1]]);
    for (const p of i < 0 ? line.reverse() : line) {
      if (last) turn += last[0] * p[1] - p[0] * last[1];
      first ??= p;
      last = p;
    }
  }
  turn += last[0] * first[1] - first[0] * last[1];
  return turn < 0 ? ring.map(i => ~i).reverse() : ring;
});

// the area of a ring on the unit sphere (Chamberlain and Duquette, 2007)
const area = ring => Math.abs(ring.slice(1).reduce(
  (sum, [x, y], i) => sum + (x - ring[i][0]) * rad * (2 + Math.sin(y * rad) + Math.sin(ring[i][1] * rad)), 0) / 2);
const names = features.map(({properties: p, geometry: {type, coordinates}}) => {
  const size = Math.sqrt((type === 'Polygon' ? [coordinates] : coordinates).reduce(
    (sum, [outer, ...holes]) => sum + area(outer) - holes.reduce((h, ring) => h + area(ring), 0), 0));
  // Swiss spelling
  const words = short[p.ADM0_A3] ?? [p.NAME_EN, p.NAME_DE.replaceAll('ß', 'ss'), p.NAME_FR];
  return [+p.LABEL_Y.toFixed(2), +p.LABEL_X.toFixed(2), +size.toFixed(4), ...words];
}).filter(([, , size]) => size > 0.005).sort((a, b) => b[2] - a[2]);
writeFileSync(target, JSON.stringify({arcs, land: outlines, borders: borders.map(number), names}) + '\n');
console.log(arcs.length, 'arcs,', arcs.reduce((n, a) => n + a.length / 2, 0), 'points,', outlines.length, 'outlines,', names.length, 'names');
