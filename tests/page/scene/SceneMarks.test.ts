import assert from 'node:assert/strict';
import {test} from 'node:test';
import type {Mark, Scene} from '../../../web/src/scene/Scene.ts';
import {type Room, SceneMarks} from '../../../web/src/scene/SceneMarks.ts';

/** As much of a browser as the words need: an element knows how large its text is. */
class Element {
  style: Record<string, string> = {};
  textContent = '';
  className = '';
  children: Element[] = [];
  classList = {toggle: () => {}};
  append(...more: Element[]) { this.children.push(...more); }
  remove() {}
  setAttribute() {}
  get lastElementChild() { return this.children.at(-1); }
  private get letter() { return parseFloat(this.style.fontSize) * 0.52; }
  private get widest() { return parseFloat(this.style.maxWidth) || Infinity; }
  get offsetWidth() { return Math.min(this.textContent.length * this.letter, this.widest); }
  get offsetHeight() { return Math.ceil((this.textContent.length * this.letter) / this.widest || 1) * parseFloat(this.style.fontSize) * 1.25; }
}
Object.assign(globalThis, {document: {createElement: () => new Element(), createElementNS: () => new Element()}});

const DISPLAYS: Room[] = [{width: 1.58, height: 0.66, unit: 405}, {width: 1.02, height: 1.3, unit: 520}];
const WORDS = ['Tag', 'Herz', 'Raupe', 'warme Luft', 'Hier ist Nacht', 'Schmetterling', 'die kleine Schwester', '3 + 2 = 5'];

/** The same number always gives the same scene. */
function scene(number: number, {width, height}: Room) {
  let seed = number * 2654435761 >>> 0;
  const random = (from = 0, to = 1) => from + (to - from) * ((seed = (seed * 1664525 + 1013904223) >>> 0) / 2 ** 32), one = <T>(list: T[]) => list[Math.floor(random(0, list.length))];
  const things = Array.from({length: Math.floor(random(1, 4))}, () => {
    const size = random(0.12, 0.4), x = random(size - width, width - size), y = random(size - height, height - size);
    return {x, y, left: x - size, right: x + size, top: y + size, bottom: y - size, isLight: random() > 0.5};
  });
  const mark = (id: string, kind: Mark['kind'], about: Partial<Mark>): Mark => ({id, kind, text: one(WORDS), x: 0, y: 0, size: 0.1, color: null, shown: 1, ...about});
  const marks = [
    ...things.map((box, i) => mark(`label ${i}`, 'label', {x: box.x, y: box.y, box})),
    ...Array.from({length: Math.floor(random(0, 4))}, (_, i) => mark(`pointer ${i}`, 'pointer', {x: random(-width, width) * 0.8, y: random(-height, height) * 0.8})),
    ...Array.from({length: Math.floor(random(0, 2))}, (_, i) => mark(`text ${i}`, 'text', {x: random(-width, width), y: random(-height, height), size: random(0.13, 0.22)})),
  ];
  return {marks: () => marks, grounds: () => things, ways: () => [], rings: () => [], hasColumns: width > height} as unknown as Scene;
}

/** Everything that can be read after a second, in the measure of the scene. */
function read(number: number, room: Room) {
  const page = new Element(), marks = new SceneMarks(page as unknown as HTMLElement), what = scene(number, room);
  for (let i = 0; i < 60; i++) marks.draw(what, room, 1 / 60);
  return page.children.filter(({textContent, style}) => textContent && +style.opacity > 0).map(element => {
    const [, x, y] = element.style.transform.match(/translate\((-?[\d.]+)px, (-?[\d.]+)px\)/)!.map(Number);
    return {text: element.textContent, x: x / room.unit, y: -y / room.unit, width: element.offsetWidth / room.unit / 2, height: element.offsetHeight / room.unit / 2, size: parseFloat(element.style.fontSize) / room.unit};
  });
}

test('words never cover each other, are never cut off and never too small to read', () => {
  let seen = 0;
  for (const room of DISPLAYS) for (let number = 1; number <= 200; number++) {
    const words = read(number, room);
    seen += words.length;
    words.forEach((a, i) => {
      const where = `"${a.text}" in scene ${number} on a ${room.width > room.height ? 'wide' : 'high'} display`;
      assert.ok(Math.abs(a.x) + a.width < room.width + 0.01 && Math.abs(a.y) + a.height < room.height + 0.01, `${where} is cut off`);
      assert.ok(a.size > 0.049, `${where} is too small`);
      for (const b of words.slice(i + 1)) {
        assert.ok(Math.abs(a.x - b.x) > a.width + b.width - 0.01 || Math.abs(a.y - b.y) > a.height + b.height - 0.01, `${where} covers "${b.text}"`);
      }
    });
  }
  assert.ok(seen > 1000, `only ${seen} words could be read`);
});
