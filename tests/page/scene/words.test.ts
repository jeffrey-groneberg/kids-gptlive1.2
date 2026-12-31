import assert from 'node:assert/strict';
import {test} from 'node:test';
import {isSaid} from '../../../web/src/scene/words.ts';

test('knows the other forms of an English word', () => {
  for (const [cue, ...said] of [
    ['butterfly', 'butterflies'], ['wing', 'wings'], ['bee', 'bees'], ['tree', 'trees'], ['horse', 'horses'], ['branch', 'branches'], ['glass', 'glasses'], ['eye', 'eyes'],
    ['move', 'moves', 'moved', 'moving'], ['swim', 'swims', 'swimming'], ['roll', 'rolled', 'rolling'], ['hatch', 'hatches', 'hatched', 'hatching'], ['fly', 'flies', 'flying'],
  ]) for (const word of said) assert.ok(isSaid(cue, word, 'EN'), `${cue}: ${word}`);
});

test('does not find an English word inside of others', () => {
  for (const [cue, ...said] of [
    ['wing', 'flowing', 'growing', 'swing'], ['star', 'start', 'started'], ['rain', 'train', 'brain'], ['bee', 'be', 'been', 'beetle'], ['ear', 'earth', 'near'],
    ['water', 'watch'], ['cat', 'catch', 'caterpillar'], ['tail', 'detail'], ['seed', 'see'], ['string', 'strong'],
  ]) for (const word of said) assert.ok(!isSaid(cue, word, 'EN'), `${cue}: ${word}`);
});
