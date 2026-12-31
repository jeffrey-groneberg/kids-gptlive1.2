// Run with: npm test, in the folder tests/page
import assert from 'node:assert/strict';
import {test} from 'node:test';
import {path} from '../../../web/src/scene/path.ts';

test('a way goes through its corners and never leaves them far away', () => {
  const way = path([{x: 0, y: 0}, {x: 1, y: 0}, {x: 1, y: 1}]);
  assert.deepEqual([way.at(0), way.at(1)], [{x: 0, y: 0}, {x: 1, y: 1}]);
  assert.ok(way.length > 1.8 && way.length < 2, `a round corner is a little shorter: ${way.length}`);
  const middle = way.at(0.5);
  assert.ok(Math.hypot(middle.x - 1, middle.y) < 0.1);
});

test('the speed is the same everywhere', () => {
  const way = path([{x: 0, y: 0}, {x: 0.3, y: 0}, {x: 0.3, y: 1}, {x: 1, y: 1}]), steps = Array.from({length: 40}, (_, i) => way.at(i / 39));
  const each = steps.slice(1).map((point, i) => Math.hypot(point.x - steps[i].x, point.y - steps[i].y));
  assert.ok(Math.max(...each) < (way.length / 39) * 1.01);
});

test('two points and even one are also a way', () => {
  assert.deepEqual(path([{x: 0, y: 0}, {x: 2, y: 0}]).at(0.25), {x: 0.5, y: 0});
  assert.deepEqual(path([{x: 3, y: 4}]).at(0.7), {x: 3, y: 4});
});
