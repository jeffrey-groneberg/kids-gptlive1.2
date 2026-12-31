import {forWords} from './liquids.ts';
import type {Box, Ground, Mark, Scene} from './Scene';

const SVG = 'http://www.w3.org/2000/svg';
/** Below this height of the letters nobody can read a text from three metres. */
const SMALLEST_TEXT = 0.062;
/** Words can become smaller step by step until there is room for them. */
const SMALLER = [1, 0.85, 0.72, 0.6, 0.5];
/** Something is written on a thing only if it does not need more of its width or height. */
const FITS_ON = 0.86;
/** From this share on the words are meant to be on the things. */
const MOSTLY = 0.6;
/** Covering other words is that bad. No free place in the farthest corner costs as much. */
const COVERS_WORDS = 5;
/** More lists than that have no room next to each other. */
const MOST_LISTS = 2;
/** Words that leave fade out. Then the element is removed. */
const FADES = 300;
/** Looking for free space is expensive, so it is done only so often. */
const LOOK_AGAIN = 0.2;
/** The room between the things and the words at the side, and between these words. */
const ASIDE = 0.07;
const BETWEEN = 0.035;
/** Words at the side glide so fast to their places. */
const GLIDES = 5;

/** The room of the display in the measure of the scene, and how many points of the page are 1. */
export interface Room {
  width: number;
  height: number;
  unit: number;
}

/** Something that is in the way. Only things have "isLight", and something flows along a way. */
type Taken = Box & Partial<Ground> & {isWay?: boolean};

interface Words {
  element: HTMLElement;
  /** Half the width and half the height, as large as the director wants it. */
  fullWidth: number;
  fullHeight: number;
  fontSize: number;
  /** For words with several lines, in points of the page. */
  widest: number;
  /** The same as it is now. */
  width: number;
  height: number;
  unit: number;
  /** Where it is, and how far it had to move away from where it should be. */
  x: number;
  y: number;
  awayX: number;
  awayY: number;
  looked: number;
  /** A name with a line that has found room close to what it means. */
  near: boolean;
  /** There is no room at all. It waits until something else has left. */
  hidden: boolean;
}

/** Points that are spread over the words. */
const POINTS = [-0.7, 0, 0.7].flatMap(down => Array.from({length: 13}, (_, i) => [(i - 6) / 6.5, down]));
const share = <T>(all: T[], is: (one: T) => boolean) => all.filter(is).length / all.length;

/** Up to so many names stand close to what they mean. More of them are easier to read in columns. */
const MOST_NEAR = 4;
const MOST_AWAY = 1.05;
const CLOSE = [0.12, 0.18, 0.26, 0.36, 0.48, 0.62, 0.8].flatMap(distance => Array.from({length: 16}, (_, i) =>
  [Math.cos((i * Math.PI) / 8) * distance, Math.sin((i * Math.PI) / 8) * distance, distance]));

/** All directions in several distances: the places at which a text can be if its own place is taken. */
const ELSEWHERE = [0.1, 0.2, 0.32, 0.46, 0.62, 0.8, 1.0].flatMap(distance => Array.from({length: 12}, (_, i) =>
  [Math.cos((i * Math.PI) / 6) * distance, Math.sin((i * Math.PI) / 6) * distance, distance]));

/**
 * The words and arrows of a scene. They are ordinary HTML over the liquid, so they stay sharp on every display. The
 * elements are moved many times per second, which is why React is not used here.
 *
 * Nobody can know in advance how large a text will be. So every text looks for free space by itself, as close as
 * possible to the place where it should be.
 */
export class SceneMarks {
  private readonly words = new Map<string, Words>();
  private readonly lines = new Map<string, SVGElement>();
  private readonly lists = new Map<string, HTMLElement>();
  /** Which lists share the space at the moment. */
  private arranged = '';
  private readonly arrows: SVGSVGElement;
  private room: Room = {width: 1, height: 1, unit: 1};
  private time = 0;
  /** The rims of the lenses. No words lie on them. */
  private rings: {x: number; y: number; size: number}[] = [];
  private readonly container: HTMLElement;

  constructor(container: HTMLElement) {
    this.container = container;
    this.arrows = document.createElementNS(SVG, 'svg');
    container.append(this.arrows);
  }

  clear(): void {
    if (this.words.size + this.lines.size + this.lists.size > 0) this.keepOnly(new Set());
  }

  draw(scene: Scene, room: Room, seconds: number): void {
    this.time += seconds;
    if (room.unit !== this.room.unit) this.clear();
    this.room = room;
    const all = scene.marks(), lists = all.filter(mark => mark.kind === 'items').slice(-MOST_LISTS);
    const marks = all.filter(mark => mark.kind !== 'items' || lists.includes(mark)), taken: Taken[] = [...scene.grounds(), ...scene.ways().map(box => ({...box, isWay: true}))];
    this.rings = scene.rings();
    this.keepOnly(new Set(marks.map(mark => mark.id)));
    this.arrange(lists, taken);
    this.pointers(marks.filter(mark => mark.kind === 'pointer'), taken, seconds, scene.hasColumns);
    for (const mark of marks) if (mark.kind === 'lens') this.magnified(mark);
    for (const mark of marks) if (mark.kind === 'text') this.text(mark, taken, seconds);
    for (const mark of marks) if (mark.kind === 'arrow') this.arrow(mark, taken, seconds);
    for (const mark of marks) if (mark.kind === 'label') this.label(mark, taken, seconds);
  }

  private keepOnly(ids: Set<string>): void {
    for (const [id, {element}] of this.words) {
      if (ids.has(id)) continue;
      this.words.delete(id);
      this.leave(element);
    }
    for (const elements of [this.lines, this.lists] as Map<string, HTMLElement | SVGElement>[]) {
      for (const [id, element] of elements) {
        if (ids.has(id)) continue;
        elements.delete(id);
        this.leave(element);
      }
    }
  }

  private leave(element: HTMLElement | SVGElement): void {
    element.style.transition = `opacity ${FADES}ms`;
    element.style.opacity = '0';
    setTimeout(() => element.remove(), FADES);
  }

  /** Makes the element when it is needed for the first time, and measures it only once, because measuring is slow. */
  private wordsFor(mark: Mark, className: string, size: number): Words {
    let words = this.words.get(mark.id);
    if (words) return words;
    const {unit, width} = this.room;
    const element = document.createElement('p');
    element.className = className;
    element.textContent = mark.text;
    element.style.color = forWords(mark.color);
    element.style.fontSize = `${size * unit}px`;
    this.container.append(element);
    // Long texts become smaller until they fit. If that is not enough, they get a second line.
    const tooWide = element.offsetWidth / (unit * width * 1.94);
    if (tooWide > 1) {
      element.style.fontSize = `${Math.max(SMALLEST_TEXT * 1.3, size / tooWide) * unit}px`;
      element.style.maxWidth = `${unit * width * 1.94}px`;
    }
    const fullWidth = element.offsetWidth / unit / 2, fullHeight = element.offsetHeight / unit / 2;
    words = {element, fullWidth, fullHeight, fontSize: parseFloat(element.style.fontSize), widest: parseFloat(element.style.maxWidth) || 0,
      width: fullWidth, height: fullHeight, unit, x: NaN,
      y: NaN, awayX: 0, awayY: 0, looked: -1, near: false, hidden: false};
    this.words.set(mark.id, words);
    return words;
  }

  private resize(words: Words, part: number): void {
    words.width = words.fullWidth * part;
    words.height = words.fullHeight * part;
    words.element.style.fontSize = `${words.fontSize * part}px`;
    if (words.widest) words.element.style.maxWidth = `${words.widest * part}px`;
  }

  /** How bad a place is: it counts how much would be covered. Words over words are the worst, because nobody can read them. */
  private cost(x: number, y: number, {width, height}: Words, taken: Taken[]): number {
    let cost = 0;
    for (const ring of this.rings) {
      const dx = Math.abs(x - ring.x), dy = Math.abs(y - ring.y);
      if (Math.hypot(Math.max(dx - width, 0), Math.max(dy - height, 0)) < ring.size && Math.hypot(dx + width, dy + height) > ring.size * 0.84) cost += 0.7;
    }
    for (const box of taken) {
      const across = Math.min(x + width, box.right) - Math.max(x - width, box.left);
      const down = Math.min(y + height, box.top) - Math.max(y - height, box.bottom);
      if (across > 0 && down > 0) cost += (box.isWay || box.isLight !== undefined ? 0.4 : COVERS_WORDS) + (across * down) / (4 * width * height);
    }
    return cost;
  }

  /** The thing at this place on which the words fit. Then they are written on it, as on a sign. */
  private groundFor(x: number, y: number, words: Words, taken: Taken[]): Taken | undefined {
    return taken.findLast(box => box.isLight !== undefined && x > box.left && x < box.right && y > box.bottom && y < box.top
      && words.width * 2 <= (box.right - box.left) * FITS_ON && words.height * 2 <= (box.top - box.bottom) * FITS_ON);
  }

  /** What lies directly under the words, at many points of them: is it light? Undefined is the wall. */
  private under(x: number, y: number, {width, height}: Words, taken: Taken[]): (boolean | undefined)[] {
    return POINTS.map(([across, down]) => {
      const px = x + across * width, py = y + down * height;
      return taken.findLast(box => box.isLight !== undefined && px > box.left && px < box.right && py > box.bottom && py < box.top)?.isLight;
    });
  }

  private between(value: number, least: number, most: number): number {
    return Math.max(least, Math.min(most, value));
  }

  private inside(value: number, half: number, limit: number): number {
    return half >= limit ? 0 : Math.max(half - limit, Math.min(limit - half, value));
  }

  /** @param places where the words can be, the best one first */
  private place(words: Words, places: number[][], shown: number, taken: Taken[], seconds: number): void {
    const {width, height, unit} = this.room;
    if (shown === 0) {
      // Whoever comes back later looks for a place again.
      words.element.style.opacity = '0';
      words.x = words.y = NaN;
      words.awayX = words.awayY = 0;
      words.looked = -1;
      return;
    }
    if (this.time - words.looked > LOOK_AGAIN || words.looked < 0) {
      words.looked = this.time;
      const [wantedX, wantedY] = places[0];
      const before = [words.awayX, words.awayY];
      words.hidden = true;
      for (const part of SMALLER) {
        if (words.fontSize * part < SMALLEST_TEXT * 0.8 * unit) break;
        this.resize(words, part);
        const ground = this.groundFor(wantedX, wantedY, words, taken);
        // Numbers over a row of boxes are also written on things.
        const isOnThings = ground || share(this.under(wantedX, wantedY, words, taken), isLight => isLight !== undefined) > MOSTLY;
        const others = isOnThings ? taken.filter(box => box.isLight === undefined) : taken;
        let best = Infinity;
        for (const [px, py] of isOnThings ? [places[0]] : places) {
          const x = ground ? this.between(px, ground.left + words.width, ground.right - words.width) : this.inside(px, words.width, width);
          const y = ground ? this.between(py, ground.bottom + words.height, ground.top - words.height) : this.inside(py, words.height, height);
          const away = Math.hypot(x - wantedX, y - wantedY);
          // Two places that are equally good: it stays where it is.
          const restless = Math.hypot(x - wantedX - before[0], y - wantedY - before[1]) > 0.02 ? 0.04 : 0;
          const cost = this.cost(x, y, words, others) + away * 0.7 + restless;
          if (cost < best) [best, words.awayX, words.awayY] = [cost, x - wantedX, y - wantedY];
        }
        words.hidden = best >= COVERS_WORDS;
        if (!words.hidden) break;
      }
      const under = this.under(wantedX + words.awayX, wantedY + words.awayY, words, taken);
      words.element.classList.toggle('is-on-light', share(under, isLight => isLight === true) > 0.85);
    }
    if (words.hidden) {
      words.element.style.opacity = '0';
      return;
    }
    const goalX = this.inside(places[0][0] + words.awayX, words.width, width), goalY = this.inside(places[0][1] + words.awayY, words.height, height);
    const speed = Number.isNaN(words.x) || shown < 0.1 ? 1 : Math.min(1, seconds * 12);
    words.x = Number.isNaN(words.x) ? goalX : words.x + (goalX - words.x) * speed;
    words.y = Number.isNaN(words.y) ? goalY : words.y + (goalY - words.y) * speed;
    words.element.style.transform = `translate(-50%, -50%) translate(${(words.x * unit).toFixed(1)}px, ${(-words.y * unit).toFixed(1)}px) scale(${(0.8 + 0.2 * shown).toFixed(3)})`;
    words.element.style.opacity = shown.toFixed(3);
    if (shown > 0.3) {
      taken.push({left: goalX - words.width, right: goalX + words.width, top: goalY + words.height, bottom: goalY - words.height});
    }
  }

  private text(mark: Mark, taken: Taken[], seconds: number): void {
    const words = this.wordsFor(mark, 'scene-text', mark.size * 1.15);
    this.place(words, [[mark.x, mark.y], ...ELSEWHERE.map(([dx, dy]) => [mark.x + dx, mark.y + dy])], mark.shown, taken, seconds);
  }

  private label(mark: Mark, taken: Taken[], seconds: number): void {
    const words = this.wordsFor(mark, 'scene-label', mark.size), {box} = mark, gap = 0.03;
    if (!box) return;
    const {width, height} = words;
    const below = box.bottom - height - gap, above = box.top + height + gap, right = box.right + width + gap, left = box.left - width - gap;
    this.place(words, [[mark.x, below], [mark.x, above], [right, mark.y], [left, mark.y], [right, below], [left, below], [right, above], [left, above],
      ...ELSEWHERE.map(([dx, dy]) => [mark.x + dx, below + dy])], mark.shown, taken, seconds);
  }

  /**
   * The names of parts and layers. They stand in two columns beside the things, or in rows above and below them, and a line leads from each of them to exactly what it means. All of them have their places from the
   * beginning, so nothing jumps when the next one appears.
   */
  private pointers(marks: Mark[], taken: Taken[], seconds: number, hasColumns: boolean): void {
    if (marks.length <= MOST_NEAR && marks.every(({isLayer}) => !isLayer)) marks = marks.filter(mark => !this.isNear(mark, taken, seconds));
    if (marks.length === 0) return;
    const things = taken.filter(({isLight}) => isLight !== undefined);
    const area = things.length === 0 ? {left: 0, right: 0, top: 0, bottom: 0} : {left: Math.min(...things.map(({left}) => left)),
      right: Math.max(...things.map(({right}) => right)), top: Math.max(...things.map(({top}) => top)), bottom: Math.min(...things.map(({bottom}) => bottom))};
    const all = marks.map(mark => ({mark, words: this.wordsFor(mark, 'scene-label scene-pointer', mark.size), goalX: 0, goalY: 0}));
    // Whoever means something on the left stands on the left. The left column is filled first.
    const sorted = [...all].sort(hasColumns ? (a, b) => a.mark.x - b.mark.x : (a, b) => a.mark.y - b.mark.y), first = Math.ceil(all.length / 2);
    for (const side of [-1, 1]) {
      const own = side < 0 ? sorted.slice(0, first) : sorted.slice(first);
      if (own.length === 0) continue;
      if (hasColumns) this.column(own, side, area);
      else this.rows(own, side, area);
    }
    for (const {mark, words, goalX, goalY} of all) this.point(mark, words, goalX, goalY, taken, seconds, hasColumns);
  }

  /** Brings a name to its place, and draws its line. */
  private point(mark: Mark, words: Words, goalX: number, goalY: number, taken: Taken[], seconds: number, hasColumns: boolean): void {
    {
      const {unit} = this.room, shown = mark.shown;
      const part = Number.isNaN(words.x) || shown < 0.05 ? 1 : Math.min(1, seconds * GLIDES);
      words.x = Number.isNaN(words.x) ? goalX : words.x + (goalX - words.x) * part;
      words.y = Number.isNaN(words.y) ? goalY : words.y + (goalY - words.y) * part;
      words.element.style.transform = `translate(-50%, -50%) translate(${(words.x * unit).toFixed(1)}px, ${(-words.y * unit).toFixed(1)}px) scale(${(0.85 + 0.15 * shown).toFixed(3)})`;
      words.element.style.opacity = shown.toFixed(3);
      this.leader(mark, words, hasColumns);
      if (shown > 0.3) taken.push({left: words.x - words.width, right: words.x + words.width, top: words.y + words.height, bottom: words.y - words.height});
    }
  }

  /** Looks for room close to what the name means. If there is none, it stands at the side with the others. */
  private isNear(mark: Mark, taken: Taken[], seconds: number): boolean {
    const words = this.wordsFor(mark, 'scene-label scene-pointer', mark.size), {width, height} = this.room;
    if (this.time - words.looked > LOOK_AGAIN || words.looked < 0) {
      const before = words.near ? [words.awayX, words.awayY] : null;
      words.looked = this.time;
      words.near = false;
      let best = MOST_AWAY;
      for (const [dx, dy, distance] of CLOSE) {
        const away = [dx + Math.sign(Math.round(dx * 20)) * words.width, dy + Math.sign(Math.round(dy * 20)) * words.height], x = mark.x + away[0], y = mark.y + away[1];
        if (Math.abs(x) + words.width > width || Math.abs(y) + words.height > height) continue;
        const room = {...words, width: words.width + 0.015, height: words.height + 0.01};
        const cost = this.cost(x, y, room, taken) * 4 + distance - (before && Math.hypot(before[0] - away[0], before[1] - away[1]) < 0.03 ? 0.12 : 0);
        if (cost < best) [best, words.awayX, words.awayY, words.near] = [cost, ...away, true] as [number, number, number, boolean];
      }
    }
    if (words.near) this.point(mark, words, mark.x + words.awayX, mark.y + words.awayY, taken, seconds, false);
    return words.near;
  }

  /** A small circle around the place that is magnified, and two lines from there to the lens. */
  private magnified(mark: Mark): void {
    const {unit} = this.room, end = mark.end!, small = 0.055, dx = mark.x - end.x, dy = mark.y - end.y, distance = Math.hypot(dx, dy);
    let line = this.lines.get(mark.id);
    if (!line) {
      line = document.createElementNS(SVG, 'path');
      line.setAttribute('class', 'scene-lens');
      this.arrows.append(line);
      this.lines.set(mark.id, line);
    }
    if (distance <= mark.size + small) {
      line.style.opacity = '0';
      return;
    }
    // The outer tangents of both circles.
    const toward = Math.atan2(dy, dx), open = Math.acos((small - mark.size) / distance);
    const on = (x: number, y: number, radius: number, angle: number) => `${((x + Math.cos(angle) * radius) * unit).toFixed(1)} ${(-(y + Math.sin(angle) * radius) * unit).toFixed(1)}`;
    const r = (small * unit).toFixed(1), left = (end.x - small) * unit, middle = -end.y * unit;
    line.setAttribute('d', `M${left.toFixed(1)} ${middle.toFixed(1)}a${r} ${r} 0 1 0 ${(small * 2 * unit).toFixed(1)} 0a${r} ${r} 0 1 0 ${(-small * 2 * unit).toFixed(1)} 0`
      + [open, -open].map(angle => `M${on(end.x, end.y, small, toward + angle)}L${on(mark.x, mark.y, mark.size, toward + angle)}`).join(''));
    line.style.strokeWidth = `${0.011 * unit}px`;
    line.style.opacity = (mark.shown * 0.85).toFixed(2);
  }

  /** One column of words. They are as close as possible to the height of what they mean, but never touch. */
  private column(own: {mark: Mark; words: Words; goalX: number; goalY: number}[], side: number, area: Box): void {
    const {width, height, unit} = this.room, edge = side < 0 ? area.left - ASIDE : area.right + ASIDE;
    const room = Math.max(0.4, (width - ASIDE / 2) - Math.abs(edge) * (Math.sign(edge) === side ? 1 : 0));
    for (const {words} of own) {
      if (words.width * 2 <= room || words.widest === room) continue;
      // Long names get a second line.
      words.widest = room;
      words.element.style.maxWidth = `${room * unit}px`;
      words.width = words.element.offsetWidth / unit / 2;
      words.height = words.element.offsetHeight / unit / 2;
    }
    own.sort((a, b) => b.mark.y - a.mark.y);
    own.forEach(one => {
      one.goalY = one.mark.y;
      one.goalX = this.inside(edge + side * one.words.width, one.words.width, width);
    });
    for (let round = 0; round < 12; round++) {
      for (let i = 1; i < own.length; i++) {
        const above = own[i - 1], below = own[i], missing = above.words.height + below.words.height + BETWEEN - (above.goalY - below.goalY);
        if (missing <= 0) continue;
        above.goalY += missing / 2;
        below.goalY -= missing / 2;
      }
      own.forEach(one => { one.goalY = this.inside(one.goalY, one.words.height, height); });
    }
  }

  /** Rows above or below the things, with one or two names in each. */
  private rows(own: {mark: Mark; words: Words; goalX: number; goalY: number}[], side: number, area: Box): void {
    const {width, height} = this.room;
    own.sort((a, b) => a.mark.x - b.mark.x);
    const isNarrow = own.every(({words}) => words.width * 2 < width - BETWEEN), each = isNarrow ? 2 : 1;
    let y = side < 0 ? area.bottom - ASIDE * 1.4 : area.top + ASIDE * 1.4;
    for (let i = 0; i < own.length; i += each) {
      const row = own.slice(i, i + each), high = Math.max(...row.map(({words}) => words.height));
      row.forEach((one, k) => {
        one.goalX = row.length === 1 ? this.inside(one.mark.x, one.words.width, width) : (k === 0 ? -1 : 1) * (width - ASIDE / 2 - one.words.width);
        one.goalY = this.inside(y + side * high, one.words.height, height);
      });
      y += side * (2 * high + BETWEEN);
    }
  }

  /** The line from the words to what they mean. It is white with a dark edge, so it can be seen on the wall and on porcelain. */
  private leader(mark: Mark, words: Words, hasColumns: boolean): void {
    const {unit} = this.room;
    let line = this.lines.get(mark.id);
    if (!line) {
      line = document.createElementNS(SVG, 'g');
      line.setAttribute('class', 'scene-leader');
      for (const name of ['path', 'path', 'circle']) line.append(document.createElementNS(SVG, name));
      line.lastElementChild!.setAttribute('r', `${0.015 * unit}`);
      this.arrows.append(line);
      this.lines.set(mark.id, line);
    }
    const right = mark.x > words.x, up = mark.y > words.y, gap = 0.025, stub = 0.05;
    const from = words.near ? this.edgeOf(words, mark, gap) : hasColumns ? {x: words.x + (right ? 1 : -1) * (words.width + gap), y: words.y} : {x: this.between(mark.x, words.x - words.width * 0.8, words.x + words.width * 0.8),
      y: words.y + (up ? 1 : -1) * (words.height + gap * 0.5)};
    const bend = hasColumns ? {x: from.x + (right ? stub : -stub), y: from.y} : from;
    // The line grows from the words to its end.
    const x = bend.x + (mark.x - bend.x) * mark.shown, y = bend.y + (mark.y - bend.y) * mark.shown;
    const path = `M${(from.x * unit).toFixed(1)} ${(-from.y * unit).toFixed(1)}L${(bend.x * unit).toFixed(1)} ${(-bend.y * unit).toFixed(1)}L${(x * unit).toFixed(1)} ${(-y * unit).toFixed(1)}`;
    const [edge, middle, end] = line.children as unknown as SVGElement[];
    edge.setAttribute('d', path);
    middle.setAttribute('d', path);
    edge.style.strokeWidth = `${0.018 * unit}px`;
    middle.style.strokeWidth = `${0.008 * unit}px`;
    end.setAttribute('cx', (x * unit).toFixed(1));
    end.setAttribute('cy', (-y * unit).toFixed(1));
    end.style.strokeWidth = `${0.006 * unit}px`;
    line.style.opacity = mark.shown.toFixed(2);
  }

  /** Where a line to this point leaves the words. */
  private edgeOf({x, y, width, height}: Words, to: {x: number; y: number}, gap: number): {x: number; y: number} {
    const px = this.between(to.x, x - width * 0.9, x + width * 0.9), py = this.between(to.y, y - height * 0.6, y + height * 0.6);
    const far = Math.hypot(to.x - px, to.y - py) || 1;
    return {x: px + (px === to.x ? 0 : Math.sign(to.x - px) * width * 0.1) + ((to.x - px) / far) * gap, y: py + ((to.y - py) / far) * gap + (py === to.y ? 0 : Math.sign(to.y - py) * height * 0.3)};
  }

  private arrow(mark: Mark, taken: Taken[], seconds: number): void {
    const {unit} = this.room;
    let line = this.lines.get(mark.id);
    if (!line) {
      line = document.createElementNS(SVG, 'path');
      line.setAttribute('class', 'scene-arrow');
      line.style.stroke = forWords(mark.color);
      this.arrows.append(line);
      this.lines.set(mark.id, line);
    }
    const end = mark.end!, dx = end.x - mark.x, dy = end.y - mark.y, points = mark.way ?? [mark, end];
    // The arrow grows from its start to its end.
    const passed: {x: number; y: number}[] = [points[0]];
    let left = points.slice(1).reduce((sum, one, i) => sum + Math.hypot(one.x - points[i].x, one.y - points[i].y), 0) * mark.shown;
    const length = left;
    for (let i = 1; i < points.length && left > 1e-4; i++) {
      const [from, to] = [points[i - 1], points[i]], step = Math.hypot(to.x - from.x, to.y - from.y) || 1e-6, part = Math.min(1, left / step);
      passed.push({x: from.x + (to.x - from.x) * part, y: from.y + (to.y - from.y) * part});
      left -= step;
    }
    const {x, y} = passed[passed.length - 1], before = passed[Math.max(0, passed.length - 2)], last = Math.hypot(x - before.x, y - before.y) || 1e-6;
    const ux = (x - before.x) / last, uy = (y - before.y) / last, tip = Math.min(0.075, length * 0.35);
    const point = (px: number, py: number) => `${(px * unit).toFixed(1)} ${(-py * unit).toFixed(1)}`;
    line.setAttribute('d', `${passed.map((one, i) => `${i === 0 ? 'M' : 'L'}${point(one.x, one.y)}`).join('')}M${point(x - (ux + uy * 0.7) * tip, y - (uy - ux * 0.7) * tip)}L${point(x, y)}L${
      point(x - (ux - uy * 0.7) * tip, y - (uy + ux * 0.7) * tip)}`);
    line.style.strokeWidth = `${0.017 * unit}px`;
    line.style.opacity = Math.min(1, mark.shown * 3).toFixed(2);
    if (!mark.text) return;
    const words = this.wordsFor(mark, 'scene-label', mark.size);
    // The words stay beside the arrow, if possible on its upper side.
    const side = ux >= 0 ? 1 : -1, away = 0.035 + Math.abs(uy) * words.width + Math.abs(ux) * words.height;
    const at = (part: number, sign: number) => [mark.x + dx * part - uy * side * away * sign, mark.y + dy * part + ux * side * away * sign];
    this.place(words, [at(0.5, 1), at(0.5, -1), at(0.3, 1), at(0.7, 1), at(0.3, -1), at(0.7, -1),
      ...ELSEWHERE.map(([x, y]) => [mark.x + dx / 2 + x, mark.y + dy / 2 + y])], mark.shown, taken, seconds);
  }

  /** All visible lists share the space, so that two teams can be compared. Everything is as large as possible. */
  private arrange(marks: Mark[], taken: Taken[]): void {
    if (marks.length === 0) {
      this.arranged = '';
      return;
    }
    const {unit, width, height} = this.room, lists = marks.map(mark => this.lists.get(mark.id) ?? this.list(mark));
    const arranged = marks.map(mark => mark.id).join('|');
    if (arranged !== this.arranged) {
      this.arranged = arranged;
      const wide = (width * 1.92 * unit) / lists.length;
      lists.forEach((list, i) => {
        list.style.width = `${wide - (lists.length > 1 ? 0.05 * unit : 0)}px`;
        list.style.transform = `translate(-50%, ${-marks[i].y * unit}px) translateX(${(i - (lists.length - 1) / 2) * wide}px)`;
        const lines = list.querySelector('ol')!, long = marks[i].items!.length > 6;
        lines.classList.toggle('is-long', lists.length === 1 && long);
        lines.classList.toggle('is-tight', lists.length > 1 && long);
      });
      let size = 0.124;
      do lists.forEach(list => { list.style.fontSize = `${size * unit}px`; });
      while ((size -= 0.004) > SMALLEST_TEXT * 0.75 && lists.some((list, i) => list.offsetHeight > (marks[i].y + height) * unit));
    }
    lists.forEach((list, i) => { list.style.opacity = marks[i].shown.toFixed(3); });
    taken.push({left: -width, right: width, top: marks[0].y, bottom: -height});
  }

  private list(mark: Mark): HTMLElement {
    const list = document.createElement('section');
    list.className = 'scene-items';
    if (mark.text) {
      const title = document.createElement('h2');
      title.textContent = mark.text;
      list.append(title);
    }
    const lines = document.createElement('ol');
    lines.classList.toggle('is-numbered', !!mark.numbered);
    mark.items!.forEach((text, i) => {
      const item = document.createElement('li');
      item.textContent = text;
      item.style.animationDelay = `${0.12 * i}s`;
      lines.append(item);
    });
    list.append(lines);
    this.container.append(list);
    this.lists.set(mark.id, list);
    return list;
  }
}
