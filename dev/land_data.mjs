// The land as a grid of dots, for the animations' globe: resources/public/land.json, one string for each 2° of
// latitude from -56° to 80°. A row has round(180 · cos(latitude)) dots from 180° W eastwards, a bit each, four to a
// hex digit. Source: Natural Earth 1:110 m (public domain), through the npm package world-atlas. How to run it:
// docs/development.md, "The animations' globe".
import {readFileSync, writeFileSync} from 'node:fs';
import {createRequire} from 'node:module';
const require = createRequire(process.cwd() + '/');
const {geoContains} = await import(require.resolve('d3-geo'));
const {feature} = await import(require.resolve('topojson-client'));
const world = JSON.parse(readFileSync(require.resolve('world-atlas/land-110m.json')));
const land = feature(world, world.objects.land);
const rows = [];
for (let lat = -56; lat <= 80; lat += 2) {
  const n = Math.round(180 * Math.cos(lat * Math.PI / 180));
  let bits = '';
  for (let i = 0; i < n; i++) bits += geoContains(land, [-180 + 360 * i / n, lat]) ? '1' : '0';
  rows.push(bits.match(/.{1,4}/g).map(b => parseInt(b.padEnd(4, '0'), 2).toString(16)).join(''));
}
writeFileSync(process.argv[2], JSON.stringify(rows) + '\n');
