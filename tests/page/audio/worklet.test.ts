import assert from 'node:assert/strict';
import {test} from 'node:test';

/** The browser gives these to every worklet. */
const processors: Record<string, new (options?: object) => {process(inputs: Float32Array[][], outputs: Float32Array[][]): boolean; port: Port}> = {};
class Port {
  sent: ArrayBuffer[] = [];
  onmessage: ((event: {data: unknown}) => void) | null = null;
  postMessage(data: ArrayBuffer): void {
    this.sent.push(data);
  }
}
Object.assign(globalThis, {
  sampleRate: 24_000,
  AudioWorkletProcessor: class {
    port = new Port();
  },
  registerProcessor: (name: string, processor: never) => {
    processors[name] = processor;
  },
});
await import('../../../web/src/audio/worklet.js');

const block = (value: number) => new Float32Array(128).fill(value);

test('the microphone is sent in pieces of 40 ms', () => {
  const ear = new processors.ear(), heard: number[] = [];
  for (let i = 0; i < 15; i++) {
    const output = [block(0)];
    ear.process([[block(i === 14 ? 2 : 0.5)]], [output]);
    heard.push(output[0][0]);
  }
  assert.equal(ear.port.sent.length, 2);
  const [first, second] = ear.port.sent.map(piece => new Int16Array(piece));
  assert.equal(first.length, 960);
  assert.equal(first[0], 16_383);
  assert.equal(second[959], 32_767, 'too loud is as loud as possible');
  assert.equal(heard[0], 0.5, 'the avatar hears it as well');
});

test('without a microphone the ear just waits', () => {
  assert.equal(new processors.ear().process([[]], [[block(0)]]), true);
});

test('the voice begins when enough sound is there, and it can be stopped', () => {
  const mouth = new processors.mouth({processorOptions: {cushion: 240}});
  const loudest = () => {
    const output = [block(0)];
    mouth.process([], [output]);
    return Math.max(...output[0].map(Math.abs));
  };
  const piece = () => mouth.port.onmessage!({data: new Int16Array(2400).fill(16_000).buffer});
  piece();
  assert.equal(loudest(), 0, '100 ms are not enough');
  piece();
  piece();
  let peak = 0;
  for (let i = 0; i < 10; i++) peak = Math.max(peak, loudest());
  assert.ok(peak > 0.4);
  mouth.port.onmessage!({data: 'silence'});
  for (let i = 0; i < 5; i++) loudest();
  assert.equal(loudest(), 0);
});
