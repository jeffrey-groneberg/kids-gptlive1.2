// Run with: npm test, in the folder tests/page
import assert from 'node:assert/strict';
import {test} from 'node:test';
import {between, bones, type Figure, points, posture} from '../../../web/src/avatar/skeleton.ts';

const person = (about: Partial<Figure>): Figure => ({who: 'child', mood: 'happy', pose: 'stands', looks: 'right', wears: null, ...about});
const lowest = (figure: Figure, seconds: number) => Math.min(...bones({who: figure.who, wears: null}, posture(figure, seconds, null)).parts.map(({from, to, radius, stretch}) =>
  Math.min(from[1] - radius[0] * stretch, to[1] - radius[1] * stretch)));

test('who walks always has a foot on the floor', () => {
  for (const who of ['child', 'adult', 'baby']) {
    const floor = lowest(person({who}), 0);
    for (let t = 0; t < 1.1; t += 0.05) assert.ok(Math.abs(lowest(person({who, pose: 'walks'}), t) - floor) < 0.03, `${who} at ${t}`);
  }
});

test('hands go to the thing, as far as the arms reach', () => {
  const near = {x: 0.55, y: 0}, far = {x: -3, y: 0};
  const hand = (target: typeof near) => points({who: 'child'}, posture(person({pose: 'points', looks: 'Apfel'}), 0, target)).hand;
  assert.ok(Math.hypot(hand(near).x - near.x, hand(near).y - near.y) < 0.01);
  assert.ok(hand(far).x < -0.7 && hand(far).x > -1);
});

test('one posture flows into another one, and eyes can stay closed', () => {
  const open = posture(person({mood: 'surprised'}), 1, null), closed = posture(person({looks: 'nowhere'}), 1, null);
  assert.equal(closed.eyes[2], 1);
  assert.equal(between(open, closed, 0.5).eyes[2], (open.eyes[2] + 1) / 2);
});
