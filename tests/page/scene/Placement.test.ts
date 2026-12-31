// Run with: npm test, in the folder tests/page
import assert from 'node:assert/strict';
import {test} from 'node:test';
import {type Actor, Placement} from '../../../web/src/scene/Placement.ts';
import type {Where} from '../../../web/src/scene/elements.ts';

const STAGE = {width: 1.9, height: 1.1};
const thing = (name: string, about: Partial<Actor> = {}): Actor => ({name, at: null, x: null, y: null, size: () => 0.2, real: null, turn: () => 0, copies: 1, layout: null,
  each: false, does: null, reach: {right: 0.86, left: 0.86, top: 0.86, bottom: 0.86}, spots: [], since: 0, lens: null, ...about});
const at = (where: Where | string, of: string) => ({at: {where, of, x: 0, y: 0}});
function solve(actors: Actor[], crews = [] as ConstructorParameters<typeof Placement>[1], time = 0) {
  const shifts = Placement.arrange(actors, crews, STAGE, 14, () => 0), placement = new Placement(actors, crews, STAGE, time, shifts);
  return (name: string) => placement.of(placement.find(name)!);
}
const near = (a: number, b: number, message?: string) => assert.ok(Math.abs(a - b) < 0.005, message ?? `${a} is not ${b}`);
const overlap = (a: {x: number; y: number; size: number}, b: typeof a) => Math.abs(a.x - b.x) < a.size + b.size - 1e-6 && Math.abs(a.y - b.y) < a.size + b.size - 1e-6;

test('puts things without a place side by side', () => {
  const places = solve(['a', 'b', 'c'].map(name => thing(name)));
  assert.ok(places('a')[0].x < places('b')[0].x);
  assert.ok(places('b')[0].x < places('c')[0].x);
  near(places('b')[0].x, 0);
  assert.equal(overlap(places('a')[0], places('b')[0]), false);
});

test('leaves everything where it is as soon as the director writes numbers', () => {
  const places = solve([thing('Vulkan', {size: () => 0.8}), thing('Kammer', {x: () => 0, y: () => -0.4})]);
  near(places('Vulkan')[0].x, 0);
  near(places('Kammer')[0].x, 0);
});

test('keeps a relation while the other thing moves', () => {
  const sun = thing('Sonne', {x: t => t * 0.1, y: () => 0}), actors = [sun, thing('Vogel', at('above', 'sonne')), thing('Fisch', at('below', 'Vogel'))];
  for (const time of [0, 3]) {
    const places = solve(actors, [], time);
    near(places('Vogel')[0].x, time * 0.1);
    assert.ok(places('Vogel')[0].y > places('Sonne')[0].y + 0.4 - 1e-6);
  }
});

test('puts four strawberries on each of three plates', () => {
  const places = solve([thing('Teller', {copies: 3, size: () => 0.3}), thing('Erdbeere', {copies: 4, each: true, size: () => 0.05, ...at('in', 'Teller')})]);
  const berries = places('Erdbeere');
  assert.equal(berries.length, 12);
  for (const plate of places('Teller')) assert.equal(berries.filter(berry => Math.hypot(berry.x - plate.x, berry.y - plate.y) < 0.3).length, 4);
  berries.forEach((a, i) => berries.slice(i + 1).forEach(b => assert.ok(!overlap(a, b))));
});

test('never lets copies touch, in any layout', () => {
  for (const layout of ['row', 'column', 'grid', 'circle', 'pile', 'scattered'] as const) {
    const places = solve([thing('viele', {copies: 12, layout, size: () => 0.1})])('viele');
    places.forEach((a, i) => places.slice(i + 1).forEach(b => assert.ok(Math.hypot(a.x - b.x, a.y - b.y) > 0.17, layout)));
  }
});

test('draws real lengths to scale', () => {
  const places = solve([thing('Wal', {size: null, real: 27}), thing('Bus', {size: null, real: 12})]);
  near(places('Wal')[0].size / places('Bus')[0].size, 27 / 12);
});

test('puts two things that are both on the table next to each other', () => {
  const places = solve([thing('Tisch', {size: () => 0.6}), thing('Tasse', {size: () => 0.1, ...at('on', 'Tisch')}), thing('Teller', {size: () => 0.1, ...at('on', 'Tisch')})]);
  assert.equal(overlap(places('Tasse')[0], places('Teller')[0]), false);
  near(places('Tasse')[0].y, places('Teller')[0].y);
});

test('lets a moon orbit around a planet that orbits around a star', () => {
  const orbit = (around: string) => ({kinds: ['orbit'], around, speed: 1});
  const actors = [thing('Sonne'), thing('Erde', {size: () => 0.1, does: orbit('Sonne')}), thing('Mond', {size: () => 0.03, does: orbit('Erde')})];
  for (const time of [0, 2, 5]) {
    const places = solve(actors, [], time), [sun, earth, moon] = ['Sonne', 'Erde', 'Mond'].map(name => places(name)[0]);
    assert.ok(Math.hypot(earth.x - sun.x, (earth.y - sun.y) / 0.42) > 0.3);
    assert.ok(Math.hypot(moon.x - earth.x, moon.y - earth.y) < 0.25);
  }
});

test('moves a group with everything that stands on it', () => {
  const crew = {name: 'Auto', members: ['Dach', 'Rad'], x: (t: number) => t, y: () => 0, turn: () => 0, size: () => 1, layout: null, does: null, since: 0};
  const actors = [thing('Dach', {x: () => 0, y: () => 0.2}), thing('Rad', {x: () => 0, y: () => -0.2}), thing('Koffer', at('on', 'Dach')), thing('Baum', {x: () => 1, y: () => 0})];
  const before = solve(actors, [crew], 0), after = solve(actors, [crew], 0.5);
  for (const name of ['Dach', 'Rad', 'Koffer']) near(after(name)[0].x - before(name)[0].x, 0.5, name);
  near(after('Baum')[0].x, before('Baum')[0].x);
});

test('finds a named part, also when the thing has turned', () => {
  const shark = thing('Hai', {turn: () => 90, size: () => 0.5, x: () => 0, y: () => 0, spots: [{name: 'Maul', number: 0, liquid: null, x: 0.8, y: 0}]});
  const {x, y} = solve([shark, thing('Fisch', {size: () => 0.05, ...at('in', 'Maul')})])('Fisch')[0];
  near(x, 0);
  near(y, 0.4);
});

test('survives things that belong to each other in a circle or to nothing', () => {
  const places = solve([thing('a', at('above', 'b')), thing('b', at('above', 'a')), thing('c', at('on', 'nichts'))]);
  for (const name of ['a', 'b', 'c']) assert.ok(Number.isFinite(places(name)[0].x + places(name)[0].y));
});

test('keeps everything inside of its lens and as large as possible', () => {
  const lens = thing('Nah', {size: () => 0.4}), cells = thing('Zelle', {lens: 'Nah', copies: 5, size: () => 0.1}), places = solve([thing('Haut'), lens, cells]);
  const [window] = places('Nah');
  for (const cell of places('Zelle')) assert.ok(Math.hypot(cell.x - window.x, cell.y - window.y) + cell.size * 0.7 < window.size, 'inside');
  const row = places('Zelle'), wide = row[4].x - row[0].x;
  assert.ok(wide > window.size, `the window is used: ${wide}`);
  assert.equal(overlap(places('Haut')[0], window), false);
});

test('a joint stays where it is while everything else turns around it', () => {
  const bar = {reach: {right: 0.86, left: 0.86, top: 0.1, bottom: 0.1}, pivot: 'left end'};
  const upper = thing('Oberarm', {...bar, x: () => 0.1, y: () => 0.3, turn: () => -90}), lower = thing('Unterarm', {...bar, turn: t => t * 90, ...at('right end', 'Oberarm')});
  const ends = [0, 0.5, 1].map(time => solve([upper, lower], [], time)).map(places => ({shoulder: places('Oberarm')[0], elbow: places('Unterarm')[0]}));
  const long = 0.2 * (1 - 0.1 / 0.86);
  for (const [i, {shoulder, elbow}] of ends.entries()) {
    near(shoulder.x, 0.1);
    near(shoulder.y, 0.3 - long);
    const angle = (i * Math.PI) / 4;
    near(elbow.x, 0.1 + Math.cos(angle) * long);
    near(elbow.y, 0.3 - 2 * long + Math.sin(angle) * long);
  }
});

test('what is in a lens fills it, however small it was written', () => {
  const lens = thing('Lupe', {size: () => 0.5, x: () => 0.4}), cell = {lens: 'Lupe', size: () => 0.1};
  const alone = solve([lens, thing('Zelle', cell)])('Zelle')[0];
  near(alone.x, 0.4);
  assert.ok(alone.size > 0.1);
  // A written place stays on its side, also when something else flies out of the lens.
  const beside = solve([lens, thing('Zelle', {...cell, x: () => -0.5}), thing('Tropfen', {...cell, x: t => t})])('Zelle')[0];
  assert.ok(beside.x < 0.25);
});

/** Every pair of things from these lists is apart. */
function areApart(places: (name: string) => ReturnType<ReturnType<typeof solve>>, ...names: string[]) {
  const all = names.flatMap(name => places(name).map(({box}, i) => ({name: `${name} ${i + 1}`, box})));
  all.forEach((a, i) => all.slice(i + 1).forEach(b => assert.ok(a.box.right <= b.box.left || b.box.right <= a.box.left || a.box.top <= b.box.bottom || b.box.top <= a.box.bottom,
    `${a.name} covers ${b.name}`)));
}

test('what everybody gets has room between them, wherever it is and however they are arranged', () => {
  for (const layout of ['row', 'column', 'grid', 'circle', 'pile', 'scattered', null] as const) {
    for (const where of ['above', 'below', 'left of', 'right of', 'around'] as const) {
      const children = thing('Kinder', {copies: 6, layout, reach: {right: 0.4, left: 0.4, top: 0.86, bottom: 0.86}});
      const places = solve([children, thing('Kugeln', {copies: 3, each: true, size: () => 0.09, ...at(where, 'Kinder')})]);
      assert.equal(places('Kugeln').length, 18);
      areApart(places, 'Kinder', 'Kugeln');
    }
  }
});

test('things that everybody gets at the same place, and what these have themselves, do not cover each other', () => {
  const small = {each: true, size: () => 0.06};
  areApart(solve([thing('Teller', {copies: 4, layout: 'grid'}), thing('Apfel', {copies: 3, ...small, ...at('below', 'Teller')}), thing('Birne', {copies: 2, ...small, ...at('below', 'Teller')}),
    thing('Wurm', {copies: 2, ...small, ...at('above', 'Birne')}), thing('Rest', at('below', 'Teller'))]), 'Teller', 'Apfel', 'Birne', 'Wurm', 'Rest');
});

test('makes room from the beginning for what comes later', () => {
  const children = thing('Kinder', {copies: 6, layout: 'grid'}), pile = thing('Kugeln', {copies: 18, layout: 'pile', size: () => 0.08, ...at('below', 'Kinder')});
  const shared = {...pile, copies: 3, layout: null, each: true}, shifts = Placement.arrange([children, pile], [], STAGE, 14, () => 0, [[children, shared]]);
  const [before, after] = [pile, shared].map(balls => new Placement([children, balls], [], STAGE, 0, shifts)).map(placement => placement.of(placement.find('Kinder')!));
  before.forEach((place, i) => near(place.x, after[i].x));
});

test('what was written beside a row or below several rows is still there when everybody gets something', () => {
  const balls = thing('Kugeln', {copies: 3, each: true, size: () => 0.09, ...at('below', 'Kinder')}), narrow = {right: 0.4, left: 0.4, top: 0.86, bottom: 0.86};
  const row = solve([thing('Kinder', {copies: 6, layout: 'row', reach: narrow, y: () => 0.4}), balls, thing('Rest', {y: () => -0.3})]);
  assert.equal(new Set(row('Kinder').map(({y}) => y)).size, 1, 'one row is still one row');
  const grid = solve([thing('Kinder', {copies: 6, layout: 'grid', reach: narrow, y: () => 0.4}), balls, thing('Rest', {y: () => -0.55})]);
  for (const places of [row, grid]) {
    areApart(places, 'Kinder', 'Kugeln', 'Rest');
    assert.ok(places('Rest')[0].y < Math.min(...places('Kugeln').map(({y}) => y)));
  }
});

test('does not move apart what the director has already moved apart', () => {
  const each = {each: true, size: () => 0.06}, actors = [thing('Hund', {copies: 3}), thing('Knochen', {...each, ...at('below', 'Hund')}), thing('Ball', {...each, y: t => (t < 2 ? -0.6 : -0.3), ...at('below', 'Hund')})];
  const places = solve(actors, [], 5), [bone] = places('Knochen'), [ball] = places('Ball');
  near(bone.y - ball.y, 0.3);
});
