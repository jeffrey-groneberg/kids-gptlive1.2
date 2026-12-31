import {movement} from './behavior.ts';
import type {Calculation} from './calculation.ts';
import type {Behavior, Layout, Place as Target, Spot, Where} from './elements.ts';
import {around, arranged, type Box, NOWHERE, type Point, sideBySide} from './layout.ts';

/** The form of a thing fills only this part of its picture, see Relief.java. */
export const FILL = 0.86;
/** The page puts things so close together that they belong together, but do not touch. */
const GAP = 0.05;
/** Orbits are seen a little from above. */
const TILT = 0.42;
/** How often a scene is looked at to find out how much room its things need. */
const LOOKS = 9;
/** The largest of all things with a real length has this size. */
const LARGEST_REAL = 0.62;
/** What is much smaller than the others is still a visible point. */
const SMALLEST = 0.012;
const USED = 0.93;
const IN_A_LENS = {width: 1, height: 1};
/** So much of a lens is inside of its rim. */
const INNER = 0.84;
const LENS = 'lens ';
const ROOM = 'room ';
const GROWN = 'grown ';
/** So late everything has arrived that was on its way. */
const MUCH_LATER = 90;
/** Here something is beside the other thing, and not on it or in it. */
const BESIDE = new Set<string | null>(['above', 'below', 'left of', 'right of', 'around']);

/** Everything that has to be known about a thing to find its place. */
export interface Actor {
  name: string;
  at: Target | null;
  x: Calculation | null;
  y: Calculation | null;
  size: Calculation | null;
  real: number | null;
  turn: Calculation;
  copies: number;
  layout: Layout | null;
  each: boolean;
  does: Behavior | null;
  /** How far its form reaches from the middle of its picture. */
  reach: {right: number; left: number; top: number; bottom: number};
  spots: Spot[];
  /** When it appeared, in the time of the scene. */
  since: number;
  /** The name of the lens in which it is seen. */
  lens: string | null;
  /** How high it jumps, compared with its size. */
  rise?: number;
  /** Its joint: the name of one of its points. */
  pivot?: string | null;
}

/** Where the page has put something. In a lens, everything is as large as possible. */
export interface Shift extends Point {
  zoom?: number;
  /** How much every copy needs on each side of it for what belongs to it: three balls below each child are wider than a child. */
  room?: Room;
  /** The area that something would cover without this room. Around it, the space is stretched by "room". */
  from?: Box;
}

export type Room = Record<'left' | 'right' | 'top' | 'bottom', number>;

export interface Crew {
  name: string;
  members: string[];
  x: Calculation;
  y: Calculation;
  turn: Calculation;
  size: Calculation;
  layout: Layout | null;
  does: Behavior | null;
  since: number;
}

export interface Place {
  x: number;
  y: number;
  /** Half of the longer side. */
  size: number;
  /** Degrees, counterclockwise. */
  turn: number;
  /** Its area without the small movements, so that what is attached to it stays calm. */
  box: Box;
  /** On an orbit: is it behind the thing in the middle, or in front of it? */
  depth: number;
}

const key = (name: string) => name.toLowerCase();
const DIRECTIONS = new Set<string>(['above', 'below', 'left of', 'right of', 'on', 'in', 'in front of', 'behind', 'around'] satisfies Where[]);
export const isDirection = (where: string | null): where is Where => where !== null && DIRECTIONS.has(where);

/** Is this one certain point? Then a joint is exactly there. */
const isExact = (target: Target | null) => target !== null && (target.where === 'in' || !isDirection(target.where));

/** A named point of a form. Every form has four ends. They are a little inside, where the axis of a joint would be. */
export function pointOf({reach, spots}: Pick<Actor, 'reach' | 'spots'>, name: string): Point | undefined {
  const inset = Math.min(0.15, Math.min(reach.right + reach.left, reach.top + reach.bottom) / 2 / FILL);
  switch (key(name)) {
    case 'left end': return {x: inset - reach.left / FILL, y: 0};
    case 'right end': return {x: reach.right / FILL - inset, y: 0};
    case 'top end': return {x: 0, y: reach.top / FILL - inset};
    case 'bottom end': return {x: 0, y: inset - reach.bottom / FILL};
    default: return spots.find(spot => key(spot.name) === key(name));
  }
}

/** The area of a form at a place. */
export function boxOf(reach: Actor['reach'], {x, y, size, turn}: Pick<Place, 'x' | 'y' | 'size' | 'turn'>): Box {
  const angle = (turn * Math.PI) / 180, c = (Math.cos(angle) * size) / FILL, s = (Math.sin(angle) * size) / FILL;
  return around([[reach.right, reach.top], [reach.right, -reach.bottom], [-reach.left, reach.top], [-reach.left, -reach.bottom]].map(([px, py]) =>
    ({left: x + px * c - py * s, right: x + px * c - py * s, top: y + px * s + py * c, bottom: y + px * s + py * c})));
}

const widened = (box: Box, room: Room | undefined): Box => room ? {left: box.left - room.left, right: box.right + room.right, top: box.top + room.top, bottom: box.bottom - room.bottom} : box;
/** How far something at this place moves when the space between "low" and "high" gets longer on both sides. */
const stretch = (value: number, low: number, high: number, down: number, up: number) =>
  value <= low ? -down : value >= high ? up : -down + ((down + up) * (value - low)) / (high - low);
/** Where something is when it has arrived. What never comes to rest is counted from its middle. */
const rest = (motion: Calculation | null, i: number, n: number) => {
  const [before, end] = [MUCH_LATER - 0.3, MUCH_LATER].map(time => motion?.(time, i, n, time) ?? 0);
  return Math.abs(end - before) < 1e-6 ? end : 0;
};
const moved = (box: Box, x: number, y: number): Box => ({left: box.left + x, right: box.right + x, top: box.top + y, bottom: box.bottom + y});
const middle = (box: Box): Point => ({x: (box.left + box.right) / 2, y: (box.top + box.bottom) / 2});
const pointBox = ({x, y}: Point): Box => ({left: x, right: x, top: y, bottom: y});

/** A point of a form, wherever the form is now. */
export function spotOf(place: Pick<Place, 'x' | 'y' | 'size' | 'turn'>, spot: Point): Point {
  const angle = (place.turn * Math.PI) / 180, c = Math.cos(angle) * place.size, s = Math.sin(angle) * place.size;
  return {x: place.x + spot.x * c - spot.y * s, y: place.y + spot.x * s + spot.y * c};
}

/**
 * Finds the places of all things at one moment. The director does not write numbers but how things belong together: above,
 * around, four on each plate. So things are solved one after the other, and before each one the thing to which it belongs.
 */
export class Placement {
  private readonly places = new Map<Actor, Place[]>();
  private readonly solving = new Set<Actor>();
  private readonly scale: number;
  /** The director has written numbers for a place. Then a missing one is 0, and the page moves nothing aside. */
  private readonly isWritten: boolean;
  private readonly actors: Actor[];
  private readonly crews: Crew[];
  private readonly stage: {width: number; height: number};
  private readonly time: number;
  private readonly shifts: ReadonlyMap<string, Shift>;
  /** Every lens is a small stage of its own. */
  private readonly lenses = new Map<string, Placement>();
  private readonly grown: [string, Shift][];

  /** @param shifts where the page has put the things that have no place of their own, see {@link arrange} */
  constructor(actors: Actor[], crews: Crew[], stage: {width: number; height: number}, time: number, shifts: ReadonlyMap<string, Shift>) {
    this.actors = actors;
    this.crews = crews;
    this.stage = stage;
    this.time = time;
    this.shifts = shifts;
    const own = actors.filter(actor => !actor.lens);
    this.isWritten = own.some(({x, y, at}) => !at && (x !== null || y !== null));
    this.grown = this.isWritten ? [...shifts].filter(([, {from}]) => from) : [];
    this.scale = (2 * LARGEST_REAL) / Math.max(1e-9, ...own.map(({real}) => real ?? 0));
    for (const actor of actors) {
      if (!actor.lens || this.lenses.has(key(actor.lens)) || !this.find(actor.lens)) continue;
      this.lenses.set(key(actor.lens), new Placement(Placement.inside(actors, actor.lens), [], IN_A_LENS, time, shifts));
    }
    actors.forEach(actor => this.of(actor));
    crews.forEach(crew => this.moveTogether(crew));
  }

  /** @returns one place for each copy */
  of(actor: Actor): Place[] {
    const known = this.places.get(actor);
    if (known) return known;
    this.solving.add(actor);
    const result = this.throughLens(actor) ?? this.solve(actor);
    this.solving.delete(actor);
    this.places.set(actor, result);
    return result;
  }

  /** The things in a lens. There they are the whole world. */
  private static inside(actors: Actor[], lens: string): Actor[] {
    return actors.filter(actor => actor.lens && key(actor.lens) === key(lens)).map(actor => ({...actor, lens: null}));
  }

  /** Where a place in a lens is on the stage. */
  private through(name: string): {seen: (point: Point) => Point; k: number} | null {
    const frame = this.find(name);
    if (!frame || this.solving.has(frame)) return null;
    const [window] = this.of(frame), {x, y, zoom = 1} = this.shifts.get(LENS + key(name)) ?? {x: 0, y: 0}, k = window.size * INNER * zoom;
    return {seen: point => ({x: window.x + (point.x + x) * k, y: window.y + (point.y + y) * k}), k};
  }

  private throughLens(actor: Actor): Place[] | null {
    const lens = actor.lens ? this.lenses.get(key(actor.lens)) : undefined, through = lens && this.find(actor.lens) !== actor ? this.through(actor.lens!) : null;
    if (!lens || !through) return null;
    const {seen, k} = through;
    return lens.of(lens.find(actor.name)!).map(place => {
      const corner = seen({x: place.box.left, y: place.box.bottom}), other = seen({x: place.box.right, y: place.box.top});
      return {...place, ...seen(place), size: place.size * k, box: {left: corner.x, bottom: corner.y, right: other.x, top: other.y}};
    });
  }

  find(name: string | null): Actor | undefined {
    return name === null ? undefined : this.actors.find(actor => key(actor.name) === key(name));
  }

  /**
   * The areas of what a name means: of every copy of a thing, of a whole group, or the point of a part.
   *
   * @param lens for a point without a name: the lens in which it is
   */
  areas(target: Target, lens: string | null = null): Box[] {
    if (target.of === null) return [pointBox((lens === null ? null : this.through(lens))?.seen(target) ?? this.stretched(target))];
    const actor = this.find(target.of);
    if (actor) {
      if (this.solving.has(actor)) return [];
      const places = this.of(actor);
      if (target.where === null || isDirection(target.where)) return places.map(place => place.box);
      const spot = pointOf(actor, target.where);
      return places.map(place => spot ? pointBox(spotOf(place, spot)) : place.box);
    }
    const crew = this.crews.find(({name}) => key(name) === key(target.of!));
    if (crew) {
      const members = this.actors.filter(one => crew.members.some(member => key(member) === key(one.name)) && !this.solving.has(one));
      return members.length === 0 ? [] : [around(members.flatMap(member => this.of(member).map(place => place.box)))];
    }
    for (const owner of this.actors) {
      const spot = owner.spots.find(({name}) => key(name) === key(target.of!));
      if (spot && !this.solving.has(owner)) return this.of(owner).map(place => pointBox(spotOf(place, spot)));
    }
    return [];
  }

  /** The same areas together with everything that belongs to each copy. Who wants to be beside them has to stay away from all of it. */
  areasBeside(target: Target): Box[] {
    const areas = this.areas(target), owner = BESIDE.has(target.where) ? this.find(target.of) : undefined;
    return owner ? areas.map(area => widened(area, this.roomOf(owner))) : areas;
  }

  /**
   * The director writes places for a scene in which three balls fit below a child. If they do not, the children move apart, and everything
   * around them moves on by the same length. So what was written below them is still below them.
   */
  stretched({x, y}: Point, except?: Actor): Point {
    const all = this.grown.filter(([name]) => !except || name !== GROWN + key(except.name));
    return {x: all.reduce((sum, [, {from, room}]) => sum + stretch(x, from!.left, from!.right, room!.left, room!.right), x),
      y: all.reduce((sum, [, {from, room}]) => sum + stretch(y, from!.bottom, from!.top, room!.bottom, room!.top), y)};
  }

  /**
   * How the space around a thing is stretched, so that there is room for what belongs to it.
   *
   * @param now the area that it covers with this room
   */
  private growth(owner: Actor, room: Room, now: Box): Shift {
    const own = around(this.of(owner).map(({box}) => box)), from = widened(own, room), by = {left: from.left - now.left, right: now.right - from.right, top: now.top - from.top, bottom: from.bottom - now.bottom};
    // The director has kept the others away from the thing itself, but could not know how much room the rest needs.
    for (const actor of this.actors) {
      const first = this.firstOf(actor), box = around(this.of(actor).map(({box}) => box));
      if (first === owner) continue;
      // What stands on a table moves with the table.
      const {x, y} = middle(around(this.of(first).map(({box}) => box))), isAcross = box.left < from.right && box.right > from.left, isAlong = box.bottom < from.top && box.top > from.bottom;
      if (!isAcross || !isAlong) continue;
      if (box.bottom >= own.top - GAP) [by.top, from.top] = [Math.max(by.top, now.top - box.bottom + GAP), Math.min(from.top, y)];
      else if (box.top <= own.bottom + GAP) [by.bottom, from.bottom] = [Math.max(by.bottom, box.top - now.bottom + GAP), Math.max(from.bottom, y)];
      else if (box.left >= own.right - GAP) [by.right, from.right] = [Math.max(by.right, now.right - box.left + GAP), Math.min(from.right, x)];
      else if (box.right <= own.left + GAP) [by.left, from.left] = [Math.max(by.left, box.right - now.left + GAP), Math.max(from.left, x)];
    }
    return {x: 0, y: 0, from, room: {left: Math.max(0, by.left), right: Math.max(0, by.right), top: Math.max(0, by.top), bottom: Math.max(0, by.bottom)}};
  }

  /** The strawberry is on a plate, and the plate is on the table. So the table comes first. */
  private firstOf(actor: Actor, depth = 0): Actor {
    const of = actor.at?.of, owner = of ? this.find(of) ?? this.actors.find(({spots}) => spots.some(({name}) => key(name) === key(of))) : undefined;
    return owner && owner !== actor && depth < 8 ? this.firstOf(owner, depth + 1) : actor;
  }

  private roomOf(actor: Actor): Room | undefined {
    return this.shifts.get(ROOM + key(actor.name))?.room;
  }

  /** What every copy of this thing has for itself, for example the strawberries on each plate. */
  private belongings(owner: Actor): Actor[] {
    return this.actors.filter(({each, at, does}) => each && at?.of && !does?.kinds.includes('orbit')
      && (this.find(at.of) ?? this.actors.find(({spots}) => spots.some(({name}) => key(name) === key(at.of!)))) === owner);
  }

  /** Finds out how much room every copy of this thing needs, and before that the same for what belongs to it. */
  private measure(owner: Actor, rooms: Map<string, Shift>, depth = 0): void {
    const all = depth > 8 ? [] : this.belongings(owner).filter(one => one !== owner);
    if (all.length === 0) return;
    const place = {x: 0, y: 0, size: this.sizeOf(owner, 0, owner.copies), turn: owner.turn(0, 0, owner.copies, 0)}, own = boxOf(owner.reach, place);
    let whole = own;
    all.forEach(one => this.measure(one, rooms, depth + 1));
    for (const one of all) {
      const spot = key(one.at!.of!) !== key(owner.name) ? pointOf(owner, one.at!.of!) : isDirection(one.at!.where) || one.at!.where === null ? undefined : pointOf(owner, one.at!.where);
      const points = this.blockAt(one, spot ? pointBox(spotOf(place, spot)) : own, one.at, one.layout !== null || (!one.x && !one.y), one.copies, 0);
      whole = around([whole, ...points.map(({x, y}, i) => widened(boxOf(one.reach, {x: x + rest(one.x, i, one.copies), y: y + rest(one.y, i, one.copies), size: this.sizeOf(one, i, one.copies),
        turn: one.turn(0, i, one.copies, 0)}), this.roomOf(one)))]);
    }
    const known = rooms.get(ROOM + key(owner.name))?.room ?? {left: 0, right: 0, top: 0, bottom: 0};
    rooms.set(ROOM + key(owner.name), {x: 0, y: 0, room: {left: Math.max(known.left, own.left - whole.left), right: Math.max(known.right, whole.right - own.right),
      top: Math.max(known.top, whole.top - own.top), bottom: Math.max(known.bottom, own.bottom - whole.bottom)}});
  }

  private seconds(actor: {since: number}): number {
    return Math.max(0, this.time - actor.since);
  }

  private sizeOf(actor: Actor, i: number, n: number): number {
    if (actor.size) {
      const size = Math.max(0, Math.min(1.1, actor.size(this.time, i, n, this.seconds(actor))));
      // Nobody sees a tiny grain from three metres. But what becomes nothing may do so.
      return Math.max(size, Math.min(this.stage === IN_A_LENS ? 0.06 : 0.03, size * 2));
    }
    // A real length is the length of what can be seen, not of the picture.
    const {right, left, top, bottom} = actor.reach;
    return Math.max(SMALLEST, (((actor.real ?? 0) * this.scale) / Math.max(0.1, right + left, top + bottom)) * FILL);
  }

  private solve(actor: Actor): Place[] {
    const {time} = this, seconds = this.seconds(actor), {does, at} = actor;
    const orbits = does?.kinds.includes('orbit') ?? false, isFree = !at && !actor.x && !actor.y;
    // Who only says "orbit" is as far away as necessary.
    const target: Target | null = at ?? (orbits && isFree ? this.centerOf(actor) : null);
    const areas = !target ? [] : actor.each ? this.areas(target) : this.areasBeside(target);
    const parents = areas.length === 0 ? [null] : actor.each ? areas : [around(areas)];
    const total = actor.copies * parents.length, result: Place[] = [];
    const isArranged = actor.layout !== null || (!actor.x && !actor.y);
    parents.forEach((parent, number) => {
      const spots = this.blockAt(actor, parent, target, isArranged, total, number * actor.copies);
      spots.forEach((spot, k) => {
        const i = number * actor.copies + k, size = this.sizeOf(actor, i, total);
        const written = {x: actor.x?.(time, i, total, seconds) ?? 0, y: actor.y?.(time, i, total, seconds) ?? 0}, {x: dx, y: dy} = parent ? written : this.stretched(written, actor);
        const steady = {x: spot.x + dx, y: spot.y + dy, size, turn: actor.turn(time, i, total, seconds)};
        const own = movement(does, seconds, size, i);
        if (does?.kinds.includes('roll')) own.turn -= (((dx - (actor.x?.(actor.since, i, total, 0) ?? 0)) / Math.max(0.03, size)) * 180) / Math.PI;
        const place: Place = {x: steady.x + own.x, y: steady.y + own.y + (actor.rise ?? 0) * size, size: size * own.size, turn: steady.turn + own.turn,
          box: NOWHERE, depth: 0};
        if (actor.pivot) this.onJoint(actor, place, parent && isExact(target) ? {x: middle(parent).x + dx, y: middle(parent).y + dy} : !target ? {x: dx, y: dy} : null, steady, actor.turn(0, i, total, 0));
        if (orbits) this.orbit(actor, place, i, total);
        // A wheel that turns does not push its neighbors away.
        place.box = boxOf(actor.reach, {x: place.x, y: place.y, size, turn: actor.pivot ? place.turn : actor.turn(0, i, total, 0)});
        result.push(place);
      });
    });
    return result;
  }

  /**
   * Its joint stays where it is, and everything else turns around it.
   *
   * @param joint  where the joint is, or null if the director has only said where the thing is as a whole
   * @param steady where it would be without a joint
   * @param rest   how it is turned in the beginning
   */
  private onJoint({pivot, reach, spots}: Actor, place: Place, joint: Point | null, steady: Point, rest: number): void {
    const spot = pointOf({reach, spots}, pivot!);
    if (!spot) return;
    const fixed = joint ?? spotOf({...steady, size: place.size, turn: rest}, spot), now = spotOf({x: 0, y: 0, size: place.size, turn: place.turn}, spot);
    place.x = fixed.x - now.x;
    place.y = fixed.y - now.y;
  }

  /** The middle of an orbit. */
  private centerOf(actor: Actor): Target | null {
    const around = actor.does?.around ?? actor.at?.of ?? this.actors.find(other => other !== actor && !other.does?.kinds.includes('orbit'))?.name ?? null;
    return around === null ? null : {where: 'in', of: around, x: 0, y: 0};
  }

  private orbit(actor: Actor, place: Place, i: number, n: number): void {
    const center = this.centerOf(actor), areas = center ? this.areas(center) : [];
    if (areas.length === 0) return;
    const box = around(areas), {x, y} = middle(box), inner = Math.max(box.right - box.left, box.top - box.bottom) / 2;
    const others = this.actors.filter(other => other.does?.kinds.includes('orbit') && other.does.around !== null
      && key(other.does.around) === key(actor.does?.around ?? ''));
    const number = Math.max(0, others.indexOf(actor));
    const before = others.slice(0, number).reduce((sum, other) => sum + 2 * this.sizeOf(other, 0, 1) + GAP, 0);
    let radius = Math.hypot(place.x - x, place.y - y);
    if (radius < 0.06) radius = inner * 1.12 + place.size + GAP + before;
    // What is farther away needs more time, as real planets do.
    const angle = this.seconds(actor) * 0.75 * (actor.does?.speed ?? 1) / (1 + number * 0.4) + (2 * Math.PI * i) / n + number * 2.1 - 0.5;
    place.x = x + Math.cos(angle) * radius;
    place.y = y - Math.sin(angle) * radius * TILT;
    place.depth = Math.sin(angle) || 0.01;
    place.size *= 1 + 0.12 * place.depth;
  }

  /** The areas of all copies around 0/0, and their places. */
  private block(actor: Actor, layout: Layout | null, n: number, first: number, count: number, room: {width: number; height: number}, least: number):
      {places: Point[]; box: Box} {
    const boxes = Array.from({length: count}, (_, k) => boxOf(actor.reach, {x: 0, y: 0, size: this.sizeOf(actor, first + k, n), turn: actor.turn(0, first + k, n, 0)}));
    const largest = around(boxes), shift = middle(largest), cell = widened(largest, this.roomOf(actor));
    const wide = cell.right - cell.left, high = cell.top - cell.bottom;
    // The director expects a row where it has written one, so then it does not become two rows.
    const enough = this.isWritten && cell !== largest ? {width: (room.width * wide) / (largest.right - largest.left), height: (room.height * high) / (largest.top - largest.bottom)} : room;
    // In a pile things lie on each other. That is only possible if nothing else belongs to them.
    const points = layout && count > 1 ? arranged(layout === 'pile' && cell !== largest ? 'grid' : layout, count, wide, high, enough, least)
      : Array.from({length: count}, (_, i) => layout === 'circle' && i === 0 && count === 1 ? {x: 0, y: least} : {x: 0, y: 0});
    // The middle of the form is not always the middle of its picture.
    const places = points.map(({x, y}) => ({x: x - shift.x, y: y - shift.y}));
    return {places, box: around(places.map(({x, y}, k) => moved(boxes[k], x, y)))};
  }

  /** What belongs to the same thing in the same way, for example two things that are both on the table. */
  private siblings(actor: Actor): Actor[] {
    const {at} = actor;
    // Who is moved away with numbers has already been separated from the others by the director.
    const isMoved = ({each, x, y, copies}: Actor) => each && Math.abs(rest(x, 0, copies)) + Math.abs(rest(y, 0, copies)) > 1e-6;
    return !at?.of || isMoved(actor) ? [actor] : this.actors.filter(other => other.at?.of && other.at.where === at.where && key(other.at.of) === key(at.of!)
      && other.each === actor.each && !isMoved(other));
  }

  private blockAt(actor: Actor, parent: Box | null, target: Target | null, isArranged: boolean, n: number, first: number): Point[] {
    const {copies} = actor, whole = {width: this.stage.width * 2 * USED, height: this.stage.height * 2 * USED};
    if (!parent || !target) {
      const {places} = this.block(actor, isArranged ? actor.layout ?? 'row' : null, n, first, copies, whole, 0);
      const shift = this.shifts.get(key(actor.name)) ?? {x: 0, y: 0};
      // A place that is written down means the middle of the picture.
      return places.map(({x, y}) => this.isWritten ? (isArranged && (actor.layout || actor.copies > 1) ? {x, y} : {x: 0, y: 0}) : {x: x + shift.x, y: y + shift.y});
    }
    const center = middle(parent), wide = parent.right - parent.left, high = parent.top - parent.bottom, isPoint = wide < 1e-6;
    const where = isDirection(target.where) ? target.where : null;
    const isInside = where === 'on' || where === 'in' || where === 'in front of';
    const room = isInside && !isPoint ? {width: wide, height: high} : whole;
    const usual: Layout = where === 'around' ? 'circle' : where === 'in' ? 'scattered' : where === 'left of' || where === 'right of' ? 'column' : 'row';
    const layoutOf = (one: Actor) => one.layout ?? (one.x || one.y ? null : usual);
    const blockOf = (one: Actor) => {
      const size = this.sizeOf(one, 0, one.copies);
      const {places, box} = this.block(one, layoutOf(one), (n / copies) * one.copies, (first / copies) * one.copies, one.copies, room,
        where === 'around' ? Math.max(wide, high) / 2 + size + GAP : 0);
      return {places, box: BESIDE.has(where) ? widened(box, this.roomOf(one)) : box};
    };
    const all = this.siblings(actor), mine = blockOf(actor);
    const before = all.slice(0, Math.max(0, all.indexOf(actor))).map(other => blockOf(other).box);
    const sum = (boxes: Box[], side: 'x' | 'y') => boxes.reduce((total, box) => total + (side === 'x' ? box.right - box.left : box.top - box.bottom) + GAP, 0);
    // Side by side, together in the middle of the thing on which they are.
    const row = isInside && all.length > 1 ? sum(before, 'x') + (mine.box.right - mine.box.left) / 2 - (sum(all.map(one => blockOf(one).box), 'x') - GAP) / 2 : 0;
    const gap = GAP + 0.04 * Math.max(mine.box.right - mine.box.left, mine.box.top - mine.box.bottom);
    const from = middle(mine.box);
    let x = center.x - from.x, y = center.y - from.y;
    switch (where) {
      case 'above': y = parent.top + gap + sum(before, 'y') - mine.box.bottom; break;
      case 'below': y = parent.bottom - gap - sum(before, 'y') - mine.box.top; break;
      case 'left of': x = parent.left - gap - sum(before, 'x') - mine.box.right; break;
      case 'right of': x = parent.right + gap + sum(before, 'x') - mine.box.left; break;
      case 'on':
        x += row;
        y = parent.top - mine.box.bottom - Math.min(0.05, (mine.box.top - mine.box.bottom) * 0.08);
        break;
      case 'in': x += row; break;
      case 'in front of':
        x += row;
        y = parent.bottom - mine.box.bottom - (isPoint ? 0 : 0.03);
        break;
      case 'behind':
        // At least a half of it looks out.
        x += wide * 0.3;
        y = parent.top - from.y;
        break;
      case 'around':
        x = center.x;
        y = center.y;
        break;
    }
    return mine.places.map(place => ({x: place.x + x, y: place.y + y}));
  }

  /** Does it move with this group? Also what stands on the roof of the car does. */
  private belongs(actor: Actor, crew: Crew, depth = 0): boolean {
    if (crew.members.some(member => key(member) === key(actor.name))) return true;
    const of = actor.at?.of ?? (actor.does?.kinds.includes('orbit') ? this.centerOf(actor)?.of : null) ?? null;
    if (of === null || depth > 8) return false;
    if (key(of) === key(crew.name)) return true;
    const owner = this.find(of) ?? this.actors.find(({spots}) => spots.some(({name}) => key(name) === key(of)));
    return owner !== undefined && owner !== actor && this.belongs(owner, crew, depth + 1);
  }

  private moveTogether(crew: Crew): void {
    const seconds = this.seconds(crew), {time} = this;
    const places = this.actors.filter(actor => this.belongs(actor, crew)).flatMap(actor => this.places.get(actor) ?? []);
    if (places.length === 0) return;
    const x = places.reduce((sum, place) => sum + place.x, 0) / places.length, y = places.reduce((sum, place) => sum + place.y, 0) / places.length;
    const largest = Math.max(...places.map(({size}) => size)), own = movement(crew.does, seconds, largest, 0);
    const size = Math.max(0, crew.size(time, 0, 1, seconds)) * own.size, turn = crew.turn(time, 0, 1, seconds) + own.turn;
    const angle = (turn * Math.PI) / 180, c = Math.cos(angle) * size, s = Math.sin(angle) * size;
    const dx = crew.x(time, 0, 1, seconds) + own.x, dy = crew.y(time, 0, 1, seconds) + own.y;
    for (const place of places) {
      const fromX = place.x - x, fromY = place.y - y, middleX = (place.box.left + place.box.right) / 2 - place.x, middleY = (place.box.top + place.box.bottom) / 2 - place.y;
      const halfX = ((place.box.right - place.box.left) / 2) * size, halfY = ((place.box.top - place.box.bottom) / 2) * size;
      place.x = x + fromX * c - fromY * s + dx;
      place.y = y + fromX * s + fromY * c + dy;
      place.size *= size;
      place.turn += turn;
      place.box = {left: place.x + middleX * size - halfX, right: place.x + middleX * size + halfX, top: place.y + middleY * size + halfY,
        bottom: place.y + middleY * size - halfY};
    }
  }

  /** The thing without a place of its own to which this one belongs, or null if the director has chosen the place. */
  private rootOf(actor: Actor, depth = 0): Actor | null {
    const target = actor.at ?? (!actor.x && !actor.y && actor.does?.kinds.includes('orbit') ? this.centerOf(actor) : null);
    if (!target) return this.isWritten ? null : actor;
    if (target.of === null || depth > 8) return null;
    const crew = this.crews.find(({name}) => key(name) === key(target.of!));
    const owner = this.find(target.of) ?? (crew && this.find(crew.members[0])) ?? this.actors.find(({spots}) => spots.some(({name}) => key(name) === key(target.of!)));
    // It points to nothing. So it stands for itself.
    return owner && owner !== actor ? this.rootOf(owner, depth + 1) : actor;
  }

  /**
   * Puts everything without a place side by side. Things that belong together stay together, and it is known beforehand how
   * much room they need for their movements.
   *
   * @param length how many seconds are looked at
   * @param extra  how much more room a thing needs below, for its label
   * @param later  the same things as they will be later, so that nothing has to move aside when the balls are given to the children
   */
  static arrange(actors: Actor[], crews: Crew[], stage: {width: number; height: number}, length: number, extra: (actor: Actor) => number, later: Actor[][] = []): Map<string, Shift> {
    const shifts = new Map<string, Shift>(), boxes = new Map<Actor | null, Box>();
    for (const all of [actors, ...later]) {
      const own = all.filter(({lens}) => !lens);
      if (!own.some(({each}) => each)) continue;
      for (let k = 0; k < LOOKS; k++) {
        const looked = new Placement(own, [], stage, (length * k) / (LOOKS - 1), shifts);
        own.forEach(actor => looked.measure(actor, shifts));
      }
    }
    const [before, after] = [new Map<string, Shift>(), shifts].map(known => new Placement(actors.filter(({lens}) => !lens), [], stage, length, known));
    if (after.isWritten) for (const [name, {room}] of [...shifts].filter(([name]) => name.startsWith(ROOM))) {
      const owner = after.find(name.slice(ROOM.length));
      if (owner && !owner.at) shifts.set(GROWN + key(owner.name), before.growth(owner, room!, widened(around(after.of(owner).map(({box}) => box)), room)));
    }
    for (const lens of new Set(actors.flatMap(({lens}) => lens && actors.some(({name}) => key(name) === key(lens)) ? key(lens) : []))) {
      const inside = Placement.inside(actors, lens);
      for (const [name, shift] of Placement.arrange(inside, [], IN_A_LENS, length, () => 0, later.map(all => Placement.inside(all, lens)))) shifts.set(name, shift);
      const all = around(Array.from({length: LOOKS}, (_, k) => new Placement(inside, [], IN_A_LENS, (length * k) / (LOOKS - 1), shifts))
        .flatMap(looked => inside.flatMap(actor => looked.of(actor).map(({box}) => box))));
      if (!(all.right > all.left)) continue;
      const far = Math.max(...[[all.left, all.top], [all.right, all.top], [all.left, all.bottom], [all.right, all.bottom]].map(([px, py]) =>
        Math.hypot(px - (all.left + all.right) / 2, py - (all.top + all.bottom) / 2)));
      // Everything is as large as the round window allows.
      // Written places are never moved, or a drop that flies out would push everything else aside.
      const reach = Math.max(-all.left, all.right, all.top, -all.bottom), isWritten = inside.some(({x, y, at}) => !at && (x || y));
      shifts.set(LENS + lens, isWritten ? {x: 0, y: 0, zoom: Math.max(1, Math.min(2.2, 0.9 / reach))} : {x: -(all.left + all.right) / 2, y: -(all.top + all.bottom) / 2, zoom: Math.min(2.6, 0.95 / far)});
    }
    const steady = crews.map(crew => ({...crew, x: () => 0, y: () => 0}));
    for (let k = 0; k < LOOKS; k++) {
      const looked = new Placement(actors, steady, stage, (length * k) / (LOOKS - 1), shifts);
      for (const actor of actors) {
        if (actor.lens) continue;
        const root = looked.rootOf(actor), box = around(looked.of(actor).map(place => boxOf(actor.reach, {...place, turn: actor.turn(0, 0, 1, 0)})));
        if (!(box.right > box.left)) continue;
        box.bottom -= extra(actor);
        boxes.set(root, around([boxes.get(root) ?? NOWHERE, box]));
      }
    }
    interface Block {
      roots: (Actor | null)[];
      box: Box;
    }
    // The order of the script is the order from left to right.
    let blocks: Block[] = [...boxes].sort(([a], [b]) => (a ? actors.indexOf(a) : -1) - (b ? actors.indexOf(b) : -1)).map(([root, box]) => ({roots: [root], box}));
    const move = (block: Block, x: number, y: number) => {
      block.box = moved(block.box, x, y);
      for (const root of block.roots) {
        if (!root) continue;
        const old = shifts.get(key(root.name)) ?? {x: 0, y: 0};
        shifts.set(key(root.name), {x: old.x + x, y: old.y + y});
      }
    };
    const room = {width: stage.width * 2 * USED, height: stage.height * 2 * USED};
    for (const crew of crews) {
      const own = blocks.filter(block => block.roots.every(root => root && crew.members.some(member => key(member) === key(root.name))));
      if (own.length < 2) continue;
      const wide = Math.max(...own.map(({box}) => box.right - box.left)), high = Math.max(...own.map(({box}) => box.top - box.bottom));
      const narrow = {row: {width: 1e6, height: 1}, column: {width: 1, height: 1e6}};
      const moves = crew.layout === 'row' || crew.layout === 'column' ? sideBySide(own.map(({box}) => box), narrow[crew.layout])
        : crew.layout && crew.layout !== 'grid' ? arranged(crew.layout, own.length, wide, high, room).map((point, i) => {
          const from = middle(own[i].box);
          return {x: point.x - from.x, y: point.y - from.y};
        }) : sideBySide(own.map(({box}) => box), room);
      own.forEach((block, i) => move(block, moves[i].x, moves[i].y));
      blocks = [...blocks.filter(block => !own.includes(block)), {roots: own.flatMap(({roots}) => roots), box: around(own.map(({box}) => box))}];
    }
    if (blocks.some(({roots}) => roots[0] !== null)) {
      const moves = sideBySide(blocks.map(({box}) => box), room), fixed = blocks.findIndex(({roots}) => roots[0] === null);
      const from = fixed >= 0 ? moves[fixed] : {x: 0, y: 0};
      blocks.forEach((block, i) => move(block, moves[i].x - from.x, moves[i].y - from.y));
    }
    return shifts;
  }
}
