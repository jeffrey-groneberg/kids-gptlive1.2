// Run with: npm test, in the folder tests/page
import assert from 'node:assert/strict';
import {test} from 'node:test';
import {type Cue, Cues} from '../../../web/src/scene/Cues.ts';

const cue = (...words: string[]): Cue => ({timing: {words, once: [], after: null, until: null}, begun: null});
function hearing(said: string, ...cues: Cue[]) {
  const all = new Cues('DE');
  cues.forEach(one => all.add(one));
  said.split(/(?<= )/).forEach(piece => all.hear(piece, 0));
  all.move(0.02, 5, true);
  return cues.map(({begun}) => begun !== null);
}

test('knows other forms of a word and its compounds', () => {
  assert.deepEqual(hearing('Aus den Puppen schlüpfen Schmetterlinge.', cue('Puppe'), cue('Schmetterling'), cue('Raupe')), [true, true, false]);
  assert.deepEqual(hearing('Das ist der Erdmantel.', cue('Mantel')), [true]);
});

test('does not find short words inside of others', () => {
  assert.deepEqual(hearing('Das ist ein Meisenei.', cue('Eis')), [false]);
});

test('distinguishes expressions of several words', () => {
  assert.deepEqual(hearing('Ganz innen ist der innere, feste Kern.', cue('innerer Kern'), cue('äußerer Kern')), [true, false]);
});

test('waits until the words can really be heard', () => {
  const one = cue('Kern'), cues = new Cues('DE');
  cues.add(one);
  cues.hear('der Kern', 1.2);
  cues.move(1, 1, true);
  assert.equal(one.begun, null);
  cues.move(0.3, 1.3, true);
  assert.equal(one.begun, 1.3);
});

test('shows what was said before the scene came', () => {
  const one = cue('Mantel'), cues = new Cues('DE', 'Unter der Kruste liegt der Mantel.');
  cues.add(one);
  cues.move(0.4, 0.4, false);
  assert.equal(one.begun, 0.4);
});

test('shows the rest one after the other when the answer is over, and what belongs together at once', () => {
  const [a, b, label] = [cue('Kruste'), cue('Kern'), cue('Kern')], cues = new Cues('DE');
  [a, b, label].forEach(one => cues.add(one));
  cues.end(0);
  for (let time = 0; time < 1.5; time += 0.1) cues.move(0.1, time, true);
  assert.deepEqual([a, b, label].map(({begun}) => begun !== null), [true, false, false]);
  for (let time = 1.5; time < 3; time += 0.1) cues.move(0.1, time, true);
  assert.notEqual(b.begun, null);
  assert.equal(label.begun, b.begun);
});

test('an effect begins when its cause has happened, and later without it', () => {
  let arrived = false;
  const effect: Cue = {timing: {words: [], once: ['Duft'], after: null, until: null}, begun: null, happened: () => arrived}, cues = new Cues('DE');
  cues.add(effect);
  cues.move(3, 3, true);
  assert.equal(effect.begun, null);
  arrived = true;
  cues.move(0.1, 3.1, true);
  assert.equal(effect.begun, 3.1);
  const never: Cue = {...effect, begun: null, happened: () => false};
  cues.add(never);
  for (let time = 4; time < 12; time += 0.5) cues.move(0.5, time, true);
  assert.notEqual(never.begun, null);
});
