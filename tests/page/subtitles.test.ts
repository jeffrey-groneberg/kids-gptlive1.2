// Run with: node --test src
import assert from 'node:assert/strict';
import {test} from 'node:test';
import type {ScreenEvent} from '../../web/src/api.ts';
import {follow, lastSentences, NOTHING, sentenceIsOver, type Subtitles} from '../../web/src/subtitles.ts';

const play = (...events: ScreenEvent[]): Subtitles => events.reduce(follow, NOTHING);
const person = (text: string, finished = false): ScreenEvent => ({type: 'words', speaker: 'PERSON', text, finished});
const blubb = (text: string, finished = false): ScreenEvent => ({type: 'words', speaker: 'ASSISTANT', text, finished});
const begin = (activity: 'THINKING' | 'PAINTING'): ScreenEvent => ({type: 'begin', activity, about: null, seconds: 5});

test('a new question removes the old answer', () => {
  const now = play(person('Warum ist der Himmel blau?'), person('', true), blubb('Wegen der Luft.'), blubb('', true), person('Und das Meer?'));
  assert.deepEqual([now.heard, now.said], ['Und das Meer?', '']);
});

test('the late end of a question does not become a new question', () => {
  const now = play(person('Sag was auf'), blubb('Hello!'), person(' Englisch'));
  assert.deepEqual([now.heard, now.said], ['Sag was auf Englisch', 'Hello!']);
});

test('a pause of the person does not split the sentence', () => {
  const now = play(person('Kannst du mir'), person('', true), person('ein Pferd malen?'));
  assert.equal(now.heard, 'Kannst du mir ein Pferd malen?');
});

test('after a long pause the next sentence stands alone', () => {
  const now = follow(sentenceIsOver(play(person('Stopp!'), person('', true))), person('Mal was in Rot'));
  assert.equal(now.heard, 'Mal was in Rot');
});

test('after an interruption both answers are not mixed', () => {
  const now = play(person('Erzähl was'), blubb('Es war einmal'), person('', true), person('Stopp'), {type: 'silence'}, blubb('', true), blubb('Okay!'));
  assert.deepEqual([now.heard, now.said], ['Stopp', 'Okay!']);
});

test('the work is shown between two sentences until the result is told', () => {
  let now = play(person('Mal was'), begin('THINKING'), blubb('Warte kurz!'), begin('PAINTING'));
  assert.equal(now.said, 'Warte kurz!');
  now = follow(now, blubb('', true));
  assert.deepEqual([now.said, now.work?.activity], ['', 'PAINTING']);
  now = [{type: 'finish', activity: 'THINKING'}, {type: 'finish', activity: 'PAINTING'}].reduce((state, event) => follow(state, event as ScreenEvent), now);
  assert.equal(now.work?.activity, 'PAINTING');
  now = follow(now, blubb('Fertig!'));
  assert.deepEqual([now.said, now.work], ['Fertig!', null]);
});

test('why an answer was stopped is shown until the better answer comes', () => {
  let now = play(person('Erzähl was'), blubb('Es war'), {type: 'silence'}, blubb('', true), {type: 'notice', text: 'Stopp! Zu gruselig.'});
  assert.deepEqual([now.notice, now.said], ['Stopp! Zu gruselig.', '']);
  now = follow(now, blubb('Es war einmal eine Maus.'));
  assert.deepEqual([now.notice, now.said], ['', 'Es war einmal eine Maus.']);
});

test('only the last sentences are shown, without spaces before a comma', () => {
  assert.equal(lastSentences('Mal einen Drachen , der Eis isst .'), 'Mal einen Drachen, der Eis isst.');
  assert.equal(lastSentences('A'.repeat(95) + '. Kurz.'), 'Kurz.');
});
