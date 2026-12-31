// Run with: npm test, in the folder tests/page
import assert from 'node:assert/strict';
import {test} from 'node:test';
import {calculation} from '../../../web/src/scene/calculation.ts';

test('a formula is calculated from its steps', () => {
  // 2*sin(t)-i%2
  const formula = calculation([2, 't', 'sin', '*', 'i', 2, 'mod', '-']);
  assert.equal(formula(Math.PI / 2, 3, 5), 1);
});

test('go moves softly and then stays', () => {
  // go(1,3,2,4)
  const formula = calculation([1, 3, 2, 4, 't', 'go']);
  assert.deepEqual([formula(0, 0, 1), formula(3, 0, 1), formula(9, 0, 1)], [1, 2, 3]);
});

test('several movements can be added', () => {
  // go(0,1,1,2)+go(0,-1,5,6)
  const formula = calculation([0, 1, 1, 2, 't', 'go', 0, 1, 'neg', 5, 6, 't', 'go', '+']);
  assert.deepEqual([formula(0, 0, 1), formula(3, 0, 1), formula(7, 0, 1)], [0, 1, 0]);
});

test('a comparison is one or zero', () => {
  // 3*(t>2)
  const formula = calculation([3, 't', 2, '>', '*']);
  assert.deepEqual([formula(1, 0, 1), formula(3, 0, 1)], [0, 3]);
});

test('nonsense becomes zero instead of an error', () => {
  assert.equal(calculation([1, 0, '/'])(0, 0, 1), 0);
  assert.equal(calculation([1, 2, 'evil'])(0, 0, 1), 0);
});
