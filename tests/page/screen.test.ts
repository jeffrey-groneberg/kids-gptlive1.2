// The real page in a real browser, but without the app: this test plays the server. So it needs no Azure and is always the same.
// It takes Microsoft Edge. BROWSER=chrome takes Chrome.
import assert from 'node:assert/strict';
import fs from 'node:fs';
import http from 'node:http';
import type {AddressInfo} from 'node:net';
import {after, before, test, type TestContext} from 'node:test';
import {type Browser, chromium} from 'playwright-core';

const TYPES: Record<string, string> = {html: 'text/html', js: 'text/javascript', css: 'text/css', svg: 'image/svg+xml', woff2: 'font/woff2', webmanifest: 'application/manifest+json'};
const NAMES = {DE: 'Alle zusammen', EN: 'Everybody'};
type Language = keyof typeof NAMES;
const family = (language: Language) => ({language, assistantName: 'Blubb', profiles: [{id: 'everybody', name: NAMES[language], color: 'NIGHT', ageGroup: 'SMALL_KID', needsPin: false}], pinChosen: false, parentAreaOpen: false});
const DISPLAYS = {'display on the wall': [1080, 1920], laptop: [1366, 768], tablet: [820, 1180], phone: [390, 844]} as const;

const says = (speaker: 'PERSON' | 'ASSISTANT', text: string) => [{type: 'words', speaker, text, finished: false}];
/** One after the other, as in a conversation. */
const moments = ({question, search, link, answer, note}: Record<'question' | 'search' | 'link' | 'answer' | 'note', string>): [string, object[]][] => [
  ['a long question', says('PERSON', question)],
  ['thinking', [{type: 'begin', activity: 'THINKING', about: null, seconds: 8}]],
  ['searching for something long', [{type: 'begin', activity: 'SEARCHING', about: search, seconds: 12}]],
  ['a link with a long title', [{type: 'finish', activity: 'SEARCHING'}, {type: 'page', link: {address: 'https://example.com', title: link}}]],
  ['a long answer', says('ASSISTANT', answer)],
  ['a note', [{type: 'notice', text: note}]],
];
const MOMENTS = {
  DE: moments({
    question: 'Kannst du mir bitte mal ganz genau erklären, warum der Igel im Winter so lange schläft und was er davor alles fressen muss?',
    search: 'Winterschlaf der Igel, ihre Vorbereitung im Herbst und die richtige Hilfe im eigenen Garten',
    link: 'Der natürliche Winterschlaf des Igels und was er dafür braucht – Informationen des Igelzentrums für Kinder und Erwachsene',
    answer: 'Der Igel frisst sich im Herbst ein dickes Fettpolster an. Dann rollt er sich in einem Haufen aus Laub zusammen. Sein Herz schlägt nur noch ganz langsam, damit das Futter bis zum Frühling reicht.',
    note: 'Das ist wichtig. Bitte hol jetzt sofort einen Erwachsenen. Wenn niemand da ist, ruf die 112 an, da hilft dir immer jemand.',
  }),
  EN: moments({
    question: 'Can you please explain to me very precisely why the hedgehog sleeps for such a long time in winter, and what it has to eat before that?',
    search: 'Hibernation of hedgehogs, how they prepare for it in autumn and how to help them in your own garden',
    link: 'The natural hibernation of the hedgehog and what it needs for it – information from the hedgehog center for children and adults',
    answer: 'In autumn, the hedgehog eats until it has a thick layer of fat. Then it curls up in a pile of leaves. Its heart beats only very slowly, so that the food lasts until spring.',
    note: 'This is important. Please get a grown-up right now. If nobody is there, call 112, or 911 in America, where somebody always helps you.',
  }),
};
let speaks: Language = 'DE';

/** The files of the page, and one family without any conversations. */
const server = http.createServer(({url}, response) => {
  if (url!.startsWith('/api/')) return response.setHeader('Content-Type', 'application/json').end(JSON.stringify(url === '/api/family' ? family(speaks) : []));
  const file = new URL(`../../web/dist${url === '/' ? '/index.html' : url}`, import.meta.url);
  if (!fs.existsSync(file)) return response.writeHead(404).end();
  return response.setHeader('Content-Type', TYPES[file.pathname.split('.').pop()!] ?? 'application/octet-stream').end(fs.readFileSync(file));
});
let browser: Browser;
before(async () => {
  await new Promise<void>(ready => server.listen(0, 'localhost', ready));
  browser = await chromium.launch({channel: process.env.BROWSER ?? 'msedge'});
});
after(async () => {
  await browser.close();
  server.close();
});

const address = () => `http://localhost:${(server.address() as AddressInfo).port}`;

async function firstVisit(t: TestContext, onReady?: (send: (event: object) => void) => void) {
  speaks = 'EN';
  const page = await browser.newPage();
  t.after(() => page.close());
  let connections = 0;
  await page.routeWebSocket('**/api/talk*', socket => {
    connections++;
    socket.send(JSON.stringify({type: 'ready', talkId: 'test', photoToken: 'test'}));
    onReady?.(event => socket.send(JSON.stringify(event)));
  });
  await page.goto(address());
  await page.getByText(NAMES.EN).waitFor();
  return {page, connections: () => connections};
}

test('a denied microphone starts no conversation, and the keyboard can try again', async t => {
  const {page, connections} = await firstVisit(t);
  await page.evaluate(() => {
    let denied = true;
    navigator.mediaDevices.getUserMedia = async () => {
      if (denied) {
        denied = false;
        throw new DOMException('Denied', 'NotAllowedError');
      }
      return new AudioContext().createMediaStreamDestination().stream;
    };
  });
  const drop = page.getByRole('button', {name: 'Talk to Blubb'});
  await drop.click();
  await page.getByText('I’m not allowed to use the microphone.', {exact: false}).waitFor();
  assert.equal(connections(), 0);
  await drop.press('Enter');
  await page.getByText('I’m listening.').waitFor();
  assert.equal(connections(), 1);
});

test('an image that fails after Done cannot interrupt the next conversation', async t => {
  const {page} = await firstVisit(t, send => send({type: 'picture', id: 'example', title: 'A butterfly'}));
  const pictures = await page.evaluateHandle(() => {
    navigator.mediaDevices.getUserMedia = async () => new AudioContext().createMediaStreamDestination().stream;
    const pending: (() => void)[] = [];
    HTMLImageElement.prototype.decode = () => new Promise<void>((_, reject) => {
      pending.push(() => reject(new DOMException('No picture', 'EncodingError')));
    });
    return pending;
  });
  const errors: Error[] = [];
  page.on('pageerror', error => errors.push(error));
  await page.locator('.avatar').click();
  await page.waitForFunction(queue => queue.length === 1, pictures);
  await page.getByRole('button', {name: 'Done'}).click();
  await page.locator('.avatar').click();
  await page.waitForFunction(queue => queue.length === 2, pictures);
  await pictures.evaluate(queue => queue[0]());
  await page.evaluate(() => new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve))));
  assert.equal(await page.locator('.words').innerText(), 'I’m listening.');
  await pictures.evaluate(queue => queue[1]());
  await page.getByText('I can’t show that picture right now.', {exact: false}).waitFor();
  assert.deepEqual(errors, []);
});

test('losing the microphone ends the talk and a new talk leaves the camera closed', async t => {
  const {page} = await firstVisit(t);
  const microphone = await page.evaluateHandle(() => {
    const mic = {track: null as MediaStreamTrack | null};
    navigator.mediaDevices.getUserMedia = async constraints => {
      if (constraints?.video) throw new DOMException('No camera', 'NotFoundError');
      const stream = new AudioContext().createMediaStreamDestination().stream;
      mic.track = stream.getAudioTracks()[0];
      return stream;
    };
    return mic;
  });
  await page.locator('.avatar').click();
  await page.getByRole('button', {name: 'Show me something'}).click();
  await page.getByText('I need a camera on this computer.', {exact: false}).waitFor();
  assert.equal(await page.locator('.qr').count(), 0);
  await microphone.evaluate(mic => mic.track!.dispatchEvent(new Event('ended')));
  await page.getByText('I can’t find a microphone.').waitFor();
  await page.locator('.avatar').click();
  await page.getByText('I’m listening.').waitFor();
  assert.equal(await page.getByRole('dialog').count(), 0);
});

for (const [problem, fail] of [['the user cancels', false], ['the worklet fails', true]] as const) {
  test(`the microphone is released and no talk starts if ${problem}`, async t => {
    const {page, connections} = await firstVisit(t);
    const permission = await page.evaluateHandle(fail => {
      const stream = new AudioContext().createMediaStreamDestination().stream;
      const {promise, resolve} = Promise.withResolvers<MediaStream>();
      navigator.mediaDevices.getUserMedia = () => promise;
      if (fail) Worklet.prototype.addModule = async () => { throw new Error('Cannot load audio'); };
      return {allow: () => resolve(stream), track: stream.getAudioTracks()[0]};
    }, fail);

    await page.locator('.avatar').click();
    if (!fail) await page.getByRole('button', {name: 'Done'}).click();
    await permission.evaluate(mic => mic.allow());
    if (fail) await page.getByText('I can’t start the sound.', {exact: false}).waitFor();
    await page.waitForFunction(mic => mic.track.readyState === 'ended', permission);
    assert.equal(connections(), 0);
  });
}

for (const language of ['DE', 'EN'] as const) for (const [name, [width, height]] of Object.entries(DISPLAYS)) {
  test(`everything can be read on a ${name} in ${language}`, async () => {
    speaks = language;
    const page = await browser.newPage({viewport: {width, height}});
    // A microphone that hears nothing.
    await page.addInitScript(() => { navigator.mediaDevices.getUserMedia = async () => new AudioContext().createMediaStreamDestination().stream; });
    const {promise: talk, resolve: begins} = Promise.withResolvers<(event: object) => void>();
    await page.routeWebSocket('**/api/talk*', socket => begins(event => socket.send(JSON.stringify(event))));
    const check = async (moment: string) => assert.deepEqual(await page.evaluate(unreadable), [], `${moment} on a ${name}`);

    await page.goto(address());
    await page.getByText(NAMES[language]).waitFor();
    await check('the beginning');
    await page.locator('.avatar').click();
    const tell = await talk;
    tell({type: 'ready', talkId: 'a-talk', photoToken: 'a-token'});
    await page.getByRole('button', {name: {DE: 'Fertig', EN: 'Done'}[language]}).waitFor();
    for (const [moment, events] of MOMENTS[language]) {
      events.forEach(tell);
      await page.waitForTimeout(600);
      await check(moment);
    }
    await page.close();
  });
}

/** Runs in the page. It knows nothing about topics, only what always has to be true. */
function unreadable(): string[] {
  const result: string[] = [];
  const all = [...document.querySelectorAll<HTMLElement>('header button, .words p, nav button, nav a')].filter(element => element.innerText.trim() || element.ariaLabel)
    .map(element => ({text: (element.innerText.trim() || element.ariaLabel!).slice(0, 40), box: element.getBoundingClientRect(), size: parseFloat(getComputedStyle(element).fontSize)}));
  all.forEach(({text, box, size}, i) => {
    if (box.left < 0 || box.right > innerWidth + 0.5 || box.top < 0 || box.bottom > innerHeight + 0.5) result.push(`"${text}" is cut off`);
    if (size < 12) result.push(`"${text}" is too small`);
    for (const other of all.slice(i + 1)) {
      if (Math.min(box.right, other.box.right) - Math.max(box.left, other.box.left) > 1 && Math.min(box.bottom, other.box.bottom) - Math.max(box.top, other.box.top) > 1) result.push(`"${text}" covers "${other.text}"`);
    }
  });
  return result;
}
