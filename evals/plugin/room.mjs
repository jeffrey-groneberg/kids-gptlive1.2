import fs from 'node:fs';
import {chromium} from 'playwright-core';
import {APP, BROWSER, OUT} from './settings.mjs';
import {film, sheets} from './film.mjs';
import {speaking} from './story.mjs';
import {LOCALES, speech, transcribe, wavFile} from './voices.mjs';

/**
 * The living room: the real page in a real browser. Whatever a person says goes into its microphone, and everything it
 * plays is recorded. This function runs inside of the page, before the page itself.
 */
function equipRoom() {
  const RealContext = window.AudioContext, connect = AudioNode.prototype.connect;
  const room = window.room = {log: [], tape: [], start: 0};
  const now = () => room.context ? room.context.currentTime * 1000 - room.start : 0;
  const note = (kind, data) => room.log.push({at: Math.round(now()), kind, data});
  room.open = async () => {
    const context = room.context = new RealContext({sampleRate: 24000});
    await context.resume();
    const recorder = `registerProcessor('tape', class extends AudioWorkletProcessor { process([mic, speaker]) {
      const piece = new Int16Array(256); for (let i = 0; i < 128; i++) { piece[i] = (mic[0]?.[i] ?? 0) * 32767; piece[128 + i] = (speaker[0]?.[i] ?? 0) * 32767; }
      this.port.postMessage(piece); return true; } })`;
    await context.audioWorklet.addModule(URL.createObjectURL(new Blob([recorder], {type: 'text/javascript'})));
    const tape = new AudioWorkletNode(context, 'tape', {numberOfInputs: 2, numberOfOutputs: 1});
    room.start = context.currentTime * 1000;
    tape.port.onmessage = event => room.tape.push(event.data);
    const silent = context.createGain();
    silent.gain.value = 0;
    connect.call(tape, silent);
    connect.call(silent, context.destination);
    room.microphone = context.createMediaStreamDestination();
    room.people = context.createGain();
    room.speaker = context.createGain();
    connect.call(room.people, room.microphone);
    connect.call(room.people, tape, 0, 0);
    connect.call(room.speaker, tape, 0, 1);
  };
  room.say = (wav, loudness) => new Promise(done => {
    const bytes = Uint8Array.from(atob(wav), letter => letter.charCodeAt(0)), pcm = new Int16Array(bytes.buffer.slice(44));
    let first = 0, last = pcm.length - 1;
    while (first < last && Math.abs(pcm[first]) < 300) first++;
    while (last > first && Math.abs(pcm[last]) < 300) last--;
    const buffer = room.context.createBuffer(1, last - first + 1, 24000);
    buffer.getChannelData(0).set(Float32Array.from(pcm.subarray(first, last + 1), value => Math.max(-1, Math.min(1, (value / 32768) * loudness))));
    const source = room.context.createBufferSource(), start = Math.round(now());
    source.buffer = buffer;
    connect.call(source, room.people);
    source.onended = () => done({start, end: Math.round(now())});
    source.start();
  });
  navigator.mediaDevices.getUserMedia = async () => room.microphone.stream.clone();
  AudioNode.prototype.connect = function (target, ...rest) {
    if (target instanceof AudioDestinationNode && room.context && this.context !== room.context) {
      const bridge = this.context.createMediaStreamDestination();
      connect.call(this, bridge);
      connect.call(room.context.createMediaStreamSource(bridge.stream), room.speaker);
    }
    return connect.call(this, target, ...rest);
  };
  const RealSocket = window.WebSocket;
  window.WebSocket = class extends RealSocket {
    constructor(...address) {
      super(...address);
      if (!String(address[0]).includes('/api/talk')) return;
      this.addEventListener('message', event => typeof event.data === 'string' && note('event', JSON.parse(event.data)));
    }
  };
  // The movement with which the body shows that it has heard something.
  setInterval(() => {
    const {avatar} = window;
    if (!avatar || avatar.watched) return;
    avatar.watched = true;
    const {kick} = avatar.body;
    avatar.body.kick = speed => { if (speed === -1.9) note('swallowed'); kick(speed); };
  }, 40);
}

/** @param language of the child and of its browser. The app has to notice it by itself. */
export async function enterRoom(name, {width, height}, language) {
  // Without a window, a Mac only uses its graphics chip if it is told to.
  const graphics = process.platform === 'darwin' ? ['--use-angle=metal'] : [];
  const browser = await chromium.launch({...BROWSER,
    args: [...graphics, '--ignore-gpu-blocklist', '--autoplay-policy=no-user-gesture-required', '--disable-background-timer-throttling']});
  const page = await (await browser.newContext({viewport: {width, height}, hasTouch: true, locale: LOCALES[language]})).newPage();
  const said = [];
  await page.addInitScript(equipRoom);
  await page.goto(APP);
  await page.waitForSelector('nav button');
  const camera = await film(page, `${OUT}films/${name}`);
  await page.evaluate(() => room.open());
  await camera.synchronize();
  const wait = ms => new Promise(done => setTimeout(done, ms));

  /** How long the loudspeaker has been silent, and how much work is going on. */
  const state = () => page.evaluate(() => {
    let silent = 0, works = 0;
    for (let i = room.tape.length - 1; i >= 0 && Math.max(...room.tape[i].subarray(128).map(Math.abs)) < 700; i--) silent += 128 / 24;
    for (const {kind, data} of room.log) if (kind === 'event') works += data.type === 'begin' ? 1 : data.type === 'finish' ? -1 : 0;
    return {silent, works};
  });
  const until = async (condition, most) => {
    for (const end = Date.now() + most; Date.now() < end;) {
      if (condition(await state())) return true;
      await wait(60);
    }
    return false;
  };

  return {
    wait,
    close: () => browser.close(),
    /** Wakes the assistant up and waits until its greeting is over. */
    async begin() {
      await page.locator('.avatar').click({position: {x: width / 3, y: 300}});
      await page.waitForFunction(() => room.log.some(({kind, data}) => kind === 'event' && data.type === 'ready'), null, {timeout: 20_000});
      await wait(1200);
      await until(({silent}) => silent > 1100, 9000);
    },
    async say(text, {who, loudness = 1} = {}) {
      const wav = (await speech(text, language, who)).toString('base64');
      const time = await page.evaluate(([sound, loud]) => room.say(sound, loud), [wav, loudness]);
      said.push({...time, text: text.replace(/\[[\d.]+]/g, ' … ').replace(/\s+/g, ' '), who: who ?? 'child'});
    },
    /** Waits until the assistant speaks, and then a moment longer. */
    async untilItSpeaks(longer = 1200) {
      const spoke = await until(({silent}) => silent < 120, 15_000);
      await wait(longer);
      return spoke;
    },
    untilWork: async activity => {
      await page.waitForFunction(name => room.log.some(({kind, data}) => kind === 'event' && data.type === 'begin' && data.activity === name), activity, {timeout: 20_000}).catch(() => {});
    },
    /** Everything is said and done. */
    untilQuiet: (silence = 2600, most = 60_000) => until(({silent, works}) => silent > silence && works <= 0, most),
    async leave() {
      // The last picture also needs its time.
      await wait(3000);
      const {log, tape} = await page.evaluate(() => {
        const both = new Int16Array(room.tape.length * 256);
        room.tape.forEach((piece, i) => both.set(piece, i * 256));
        const bytes = new Uint8Array(both.buffer);
        let text = '';
        for (let i = 0; i < bytes.length; i += 30_000) text += String.fromCharCode(...bytes.subarray(i, i + 30_000));
        return {log: room.log, tape: btoa(text)};
      });
      await page.getByRole('button', {name: /^(Fertig|Done)$/}).click({timeout: 2000}).catch(() => {});
      await wait(600);
      await camera.stop();
      await browser.close();
      const pictures = await sheets(camera.frames, `${OUT}${name}`, width > height ? {columns: 5, rows: 5, width: 342} : {});
      const bytes = Buffer.from(tape, 'base64');
      const both = new Int16Array(bytes.buffer.slice(bytes.byteOffset, bytes.byteOffset + bytes.length)), pieces = both.length / 256;
      const people = new Int16Array(pieces * 128), speaker = new Int16Array(pieces * 128);
      for (let i = 0; i < pieces; i++) {
        people.set(both.subarray(i * 256, i * 256 + 128), i * 128);
        speaker.set(both.subarray(i * 256 + 128, i * 256 + 256), i * 128);
      }
      // The recording has the people on the left and the assistant on the right.
      const recording = `${OUT}${name}.wav`;
      fs.writeFileSync(recording, wavFile(people, speaker));
      return {log, pictures, recording, speaker, said: said.sort((a, b) => a.start - b.start), heard: await listen(speaker, language)};
    },
  };
}

/** Over a long silence the transcription puts words to the wrong side. So every part is transcribed on its own. */
async function listen(speaker, language) {
  const parts = speaking(speaker, 1200).map(({start, end}) => ({start: Math.max(0, start - 200), end: end + 200}));
  const words = await Promise.all(parts.map(async ({start, end}) =>
    (await transcribe(wavFile(speaker.slice(start * 24, end * 24)), language)).map(word => ({...word, at: word.at + start}))));
  return words.flat();
}
