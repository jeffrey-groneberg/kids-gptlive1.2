import type {Language} from '../api';
import {pointsOf, type Puppet, roomFor} from '../avatar/Puppets';
import type {Shape} from '../avatar/shapes';
import type {Figure} from '../avatar/skeleton';
import {type Calculation, calculation, go} from './calculation';
import {type Cue, Cues} from './Cues';
import type {GroupElement, Layout, LensElement, LinkElement, Paint, Place as Target, SceneElement, Spot, StreamElement, TextElement, ThingElement, Timing} from './elements';
import {around, arranged, type Box, NOWHERE, type Point} from './layout';
import {isLight, type Look, lookOf} from './liquids';
import {path, type Path} from './path';
import {type Actor, boxOf, type Crew, FILL, isDirection, type Place as Found, Placement, pointOf, type Shift, spotOf} from './Placement';

export type {SceneElement} from './elements';
export type {Box} from './layout';

/** Where something is on the stage. */
interface Seen {
  x: number;
  y: number;
  size: number;
  turn: number;
}

/** Everything that a form with several parts or layers needs: for each number from 0 to 15 shown, clear and glow. */
export type Looks = Float32Array;

/** A long round body: a rod, a tube or a muscle. "x/y" is its middle and "turn" its direction. */
export interface Limb {
  /** Half of its length, without the round ends. */
  half: number;
  radius: number;
  /** How much thicker it is in the middle. */
  bulge: number;
  /** How far its middle hangs down. */
  sag: number;
}

/** Liquid in a clear vessel. */
export interface Filling {
  color: [number, number, number];
  /** From 0 to 1. */
  level: number;
}

/** A liquid body at one moment. */
export interface Body extends Seen {
  limb?: Limb;
  filling?: Filling | null;
  shape: Shape;
  look: Look;
  /** For forms with parts and layers. */
  looks: Looks | null;
  /** 1 if it flows together with what it touches, 0 if it is solid. */
  melt: number;
  /** This is the avatar itself, which is drawn elsewhere. Here it only covers what lies behind it. */
  isSelf?: boolean;
}

/** Something that lights up the others. */
export interface Lamp {
  x: number;
  y: number;
  size: number;
  strength: number;
  color: [number, number, number];
}

/** The area of a thing. Something can be written on it. */
export interface Ground extends Box {
  isLight: boolean;
}

/** Something to read, or an arrow, at one moment. "shown" is 0 when it is invisible and 1 when it is complete. */
export interface Mark {
  id: string;
  /** "pointer" is written at the side, with a line to the point that it means. */
  kind: 'label' | 'pointer' | 'text' | 'arrow' | 'items' | 'lens';
  text: string;
  items?: string[];
  numbered?: boolean;
  x: number;
  y: number;
  size: number;
  color: string | null;
  shown: number;
  /** For labels: the area of the thing, so that the label can stay beside it. */
  box?: Box;
  /** For arrows, and for the place that a lens magnifies. */
  end?: Point;
  /** For arrows: all points of the way. */
  way?: Point[];
  /** It names a layer of something that is cut open. */
  isLayer?: boolean;
}

/** What happens in the room. The whole scene shows it, as the body of the avatar does when it is alone. */
export interface Attention {
  /** How loud the person is who has the floor, from 0 to 1. */
  voice: number;
  listening: boolean;
  /** Something was said, and nobody knows yet what it means for the scene. */
  thinking: boolean;
}

/** Where the camera is: place on the stage = place in the script * zoom + x/y. */
interface View {
  zoom: number;
  x: number;
  y: number;
}

/** How a thing is at a certain time. A caterpillar that becomes a butterfly has two of them. */
interface State extends Actor, Cue {
  address: string;
  figure: Figure | null;
  shape: Shape | null;
  look: Look;
  paint: Paint;
  label: string | null;
  melt: boolean;
  shines: boolean;
  /** A sculptor is still working on the real form. */
  rough: boolean;
  way: ThingElement['way'];
  filling: {level: Calculation; color: string | null} | null;
}

interface Layer extends Cue {
  name: string;
}

interface Thing {
  name: string;
  states: State[];
  now: State | null;
  /** The window of a lens. */
  isLens: boolean;
  /** It is a person, whatever it does and feels. */
  puppet: Puppet | null;
  /** How it gets from its last place to the present one. */
  way: ThingElement['way'];
  /** It was cut open. */
  opened: {shape: Shape; spots: Spot[]; layers: Layer[]; since: number} | null;
  /** The form that it had before the last change, while it melts into the new one. */
  old: {shape: Shape; look: Look; looks: Looks | null} | null;
  /** How far each copy was moved so that it does not cover another one. */
  moved: Point[];
  /** Where the copies were before this scene, or before the last change. From there they move to their new places. */
  before: Seen[] | null;
  changed: number;
  /** When it became visible. A form that has to be loaded can be late. */
  arrived: number;
}

type WithCue<T> = T & {cue: Cue};
/** Something that goes from one place to another. */
type Moving = Pick<StreamElement, 'from' | 'to' | 'via' | 'lens'>;
type Element<K extends SceneElement['kind']> = Extract<SceneElement, {kind: K}>;

const APPEARS = 0.55;
const LEAVES = 0.35;
/** A thing takes so long to change into its next state, or into the thing with the same name in the next scene. */
const CHANGES = 0.9;
/** With these, a thing is only complete after so many seconds. */
const TAKES_TIME: Record<string, number> = {fall: 1.6, rise: 5, grow: 6, shrink: 6};
/** Everybody can see a state for at least so many seconds. */
const LASTS = 1.5;
/** Things that are so close to each other touch. */
const TOUCH = 0.02;
/** It takes at least so many seconds to pour something. */
const POURS = 5;
/** Behind the glass of a lens it is a little darker than on the wall, so that everything stands out. */
const GLASS: Paint = {color: '#25335f', liquid: null};
/** As long as the scene is still being invented, its clock is slow. Otherwise the last things would miss their time. */
const SLOW = 0.3;
const FLOWING = 4;
/** Between copies there is at least so much room. Then everybody can count them. */
const APART = 0.05;
/** Copies that cover each other more than this are meant to do so, for example rays that begin in the same point. */
const MEANT = 0.75;
/** The avatar flows into the next thing if that one begins about now. */
const ABOUT_NOW = 0.6;
/** A list covers the stage from here to the bottom. */
export const LIST_TOP = 0.35;
/** The camera comes at most so much closer by itself. A small thing should still look small. */
const CLOSEST = 1.8;
const FARTHEST = 0.3;
/** The scene fills this part of the stage. */
const USED = 0.93;
/** What reaches farther than this over the edge leaves the stage on purpose. */
const LEAVES_THE_STAGE = 0.3;
/** Without an end, a scene is watched for so long to find out how much room it needs. */
const WATCHED = 14;
const MOMENTS = 24;
/** If everything stands still for so many seconds before the scene begins again, the camera shows the result. */
const LONG_REST = 3;
/** A nod goes through the scene like a wave. */
const NOD = 0.55;
/** A layer lights up for so many seconds when the assistant names it. */
const LIGHTS_UP = 1.6;
/** How wide a letter is compared with its height, and how high the words at the side are. */
const LETTER = 0.56;
export const POINTER_SIZE = 0.078;
/** The words at the side never need more than this part of the stage. */
const MOST_FOR_WORDS = 0.42;

const middle = (numbers: number[]) => numbers.reduce((sum, number) => sum + number, 0) / numbers.length;
const key = (name: string) => name.toLowerCase();
const spotsOf = (points: Record<string, Point>): Spot[] => Object.entries(points).map(([name, {x, y}]) => ({name, number: 0, liquid: null, x, y}));

/** Words keep their size when the camera comes closer. So it is known how far they reach from a point of the scene. */
type Words = Point & Record<'left' | 'right' | 'up' | 'down', number> & {calm: boolean};

/** Does it stay where it is? What belongs to another thing only leaves it on purpose if it moves far away. */
const isCalm = (motion: Crew['x'] | null, time: number, at: Target | null) => !motion || Math.abs(motion(time, 0, 1, time) - (at ? 0 : motion(0, 0, 1, 0))) < (at ? LEAVES_THE_STAGE : 1e-6);

/** One scene. It knows what is where at every moment, but it does not draw. */
export class Scene {
  /** Where the avatar is. Things come out of it and flow back into it. */
  home = {x: 0, y: 0};
  private readonly things: Thing[] = [];
  private readonly crews: (Crew & {cue: Cue})[] = [];
  private readonly streams: WithCue<{element: StreamElement; shape: Shape | null}>[] = [];
  private readonly labels: WithCue<Element<'label'>>[] = [];
  private readonly links: WithCue<{element: LinkElement; rest: number | null}>[] = [];
  private readonly lenses: LensElement[] = [];
  private readonly arrows: WithCue<Element<'arrow'>>[] = [];
  private readonly texts: WithCue<{element: TextElement; x: Crew['x'] | null; y: Crew['x'] | null; size: Crew['x']}>[] = [];
  private readonly lists: WithCue<Element<'items'>>[] = [];
  private readonly cameras: WithCue<Element<'camera'>>[] = [];
  private readonly cues: Cues;
  private placement: Placement;
  /** Where the page has put the things, and where they glide to. */
  private readonly shifts = new Map<string, Shift>();
  private arranged = new Map<string, Shift>();
  private self: Thing | null = null;
  private length: number | null = null;
  private jumps = false;
  private complete = false;
  /** Seconds in the scene, and seconds since it began. The first can be slower. */
  private clock = 0;
  private age = 0;
  private ending = 0;
  private ended = false;
  private listening = 0;
  private voice = 0;
  private thinking = 0;
  private nodded = Infinity;
  private readonly view: View = {zoom: 1, x: 0, y: 0};
  /** Where the camera is while something moves, and when everything has come to rest. */
  private way: View = this.view;
  private result: (View & {from: number}) | null = null;
  private framed = true;
  /** The words at the side stand in two columns, or in rows above and below. */
  private columns = true;

  /**
   * @param bead   the small drops that flow along an arrow
   * @param window the glass and the rim of a lens
   * @param people makes the persons
   * @param before the last scene. Things with the same name come from there.
   * @param stage  half the width and half the height
   * @param language of the talk, to recognize its words
   * @param said   what the assistant has already said about it
   */
  constructor(private readonly load: (address: string) => Promise<Shape>, private readonly bead: Shape,
    private readonly window: {glass: Shape; rim: Shape}, private readonly people: {make(figure: Figure): Puppet},
    private readonly before: Scene | null, private readonly stage: {width: number; height: number}, language: Language, said = '') {
    this.cues = new Cues(language, said);
    this.way = {...this.view};
    this.placement = new Placement([], [], stage, 0, this.shifts);
  }

  // ---- Elements arrive

  add(element: SceneElement): void {
    switch (element.kind) {
      case 'thing': this.addThing(element); break;
      case 'opened': this.open(element); break;
      case 'group': this.addGroup(element); break;
      case 'stream': {
        const stream = {element, shape: null as Shape | null, cue: this.cue(element.timing)};
        this.streams.push(stream);
        void this.load(element.address).then(shape => { stream.shape = shape; }, () => undefined);
        break;
      }
      case 'link': this.links.push({element, rest: null, cue: this.cue(element.timing)}); break;
      case 'lens': this.addLens(element); break;
      case 'label': this.labels.push({...element, cue: this.cue(element.timing)}); break;
      case 'arrow': this.arrows.push({...element, cue: this.cue(element.timing)}); break;
      case 'items': this.lists.push({...element, cue: this.cue(element.timing)}); break;
      case 'camera': this.cameras.push({...element, cue: this.cue(element.timing)}); break;
      case 'text':
        this.texts.push({element, x: element.x && calculation(element.x.steps), y: element.y && calculation(element.y.steps),
          size: calculation(element.size.steps), cue: this.cue(element.timing)});
        break;
      case 'length': this.length = element.seconds;
    }
    this.framed = false;
  }

  private cue(timing: Timing): Cue {
    const cue: Cue = {timing, begun: null, happened: this.cause(timing.once)};
    this.cues.add(cue);
    return cue;
  }

  /**
   * What has to happen before something appears. A name means what was written with this name until now: "once the letter has
   * arrived" is about its last place and not about the one that comes after that.
   */
  private cause(once: string[]): (() => boolean) | undefined {
    if (once.length === 0) return undefined;
    const complete = once.map(name => this.completion(name));
    if (once.length === 1) return complete[0];
    const places = () => once.map(name => this.placement.areas({where: null, of: name, x: 0, y: 0}));
    return () => {
      const [first, second] = places();
      return complete.every((_, i) => this.isThere(once[i])) && first.some(a => second.some(b =>
        Math.max(b.left - a.right, a.left - b.right) < TOUCH && Math.max(b.bottom - a.top, a.bottom - b.top) < TOUCH));
    };
  }

  private isThere(name: string): boolean {
    const thing = this.find(name) ?? this.ownerOf(name);
    return !!thing?.now && this.isPresent(thing.now) && this.clock - Math.max(thing.now.begun!, thing.arrived) > APPEARS;
  }

  private ownerOf(name: string): Thing | undefined {
    return this.things.find(({now, opened}) => [...opened?.spots ?? [], ...now?.spots ?? []].some(spot => key(spot.name) === key(name)));
  }

  private completion(name: string): () => boolean {
    const same = <T extends {name: string}>(one: T) => key(one.name) === key(name), since = (cue: Cue, seconds: number) => cue.begun !== null && this.clock - cue.begun > seconds;
    const stream = this.streams.findLast(({element}) => same(element));
    if (stream) return () => stream.cue.begun !== null && (stream.element.pours > 0 ? this.poured(stream).arrived >= 1 : since(stream.cue, this.travel(stream.element)));
    const link = this.links.findLast(({element}) => same(element));
    if (link) return () => since(link.cue, APPEARS + 0.2);
    const crew = this.crews.findLast(same);
    if (crew) return () => since(crew.cue, APPEARS + 0.2);
    const thing = this.find(name), state = thing?.states.at(-1);
    if (thing && state) {
      const own = Math.max(APPEARS, thing.states.length > 1 ? state.way.seconds : 0, ...(state.does?.kinds ?? []).map(kind => (TAKES_TIME[kind] ?? 0) / (state.does?.speed ?? 1)));
      return () => state.begun !== null && this.clock - Math.max(state.begun, thing.arrived) > own + 0.15;
    }
    // A layer or a part, and whatever is written later.
    return () => {
      const layer = this.things.flatMap(({opened}) => opened?.layers ?? []).find(same);
      return layer ? layer.timing.words.length + layer.timing.once.length === 0 || since(layer, APPEARS) : this.isThere(name);
    };
  }

  /** The window is a thing like all others, but the page draws it. */
  private addLens(element: LensElement): void {
    this.lenses.push(element);
    const state: State = {name: element.name, address: 'lens', figure: null, at: element.at, real: null, copies: 1, layout: null, each: false, does: null, paint: GLASS, label: element.label,
      melt: false, shines: false, rough: false, timing: element.timing, spots: [], x: element.x && calculation(element.x.steps), y: element.y && calculation(element.y.steps),
      size: calculation(element.size.steps), turn: () => 0, look: lookOf(GLASS), shape: this.window.glass, reach: this.window.glass.reach, since: element.timing.after ?? 0, begun: null,
      lens: null, way: {via: [], seconds: 1}, filling: null, happened: this.cause(element.timing.once)};
    this.cues.add(state);
    this.things.push({name: element.name, states: [state], now: null, isLens: true, puppet: null, way: state.way, opened: null, old: null, moved: [], before: null, changed: this.age, arrived: this.clock});
    this.rearrange();
  }

  private addGroup(element: GroupElement): void {
    const cue = this.cue(element.timing);
    this.crews.push({name: element.name, members: element.members, x: calculation(element.x.steps), y: calculation(element.y.steps),
      turn: calculation(element.turn.steps), size: calculation(element.size.steps), layout: element.layout, does: element.does, since: 0, cue});
    this.rearrange();
  }

  private addThing(element: ThingElement): void {
    const {name, address, at, real, copies, layout, each, does, paint, label, melt, shines, rough, timing, spots, way, filling, lens, figure, pivot} = element;
    let thing = this.find(name);
    // The finished sculpture takes the place of the rough one.
    const old = thing?.states.find(state => state.rough && !rough && state.timing.words.join() === timing.words.join());
    const state: State = {name, address, figure, at, real, copies, layout, each, does, paint, label, melt, shines, rough, timing, spots,
      x: element.x && calculation(element.x.steps), y: element.y && calculation(element.y.steps), size: element.size && calculation(element.size.steps),
      turn: calculation(element.turn.steps), look: lookOf(paint), shape: null, reach: {right: FILL, left: FILL, top: FILL, bottom: FILL},
      since: old?.since ?? timing.after ?? 0, begun: old?.begun ?? null, lens, pivot, way, happened: old?.happened ?? this.cause(timing.once),
      filling: filling && {level: calculation(filling.level.steps), color: filling.color}};
    // A vessel is clear, otherwise nobody would see what is in it.
    if (filling) state.look = {...lookOf({color: paint.color ?? '#d8ecff', liquid: 'clear'}), clear: 0.72};
    if (!old) this.cues.add(state);
    const isNew = !thing;
    if (!thing) {
      thing = {name, states: [], now: null, isLens: false, puppet: null, way, opened: null, old: null, moved: [], before: null, changed: 0, arrived: 0};
      this.things.push(thing);
    }
    const known = thing;
    if (!old) known.states.push(state);
    const arrives = (shape: Shape, reach = shape.reach) => {
      state.shape = shape;
      state.reach = reach;
      if (old) known.states.splice(known.states.indexOf(old), 1, state);
      if (isNew) {
        known.arrived = this.clock;
        known.changed = this.age;
        if ((timing.after ?? 0) < ABOUT_NOW && timing.words.length === 0) known.before = this.before?.handOver(name) ?? null;
      }
      this.rearrange();
    };
    if (figure) {
      known.puppet ??= this.before?.find(name)?.puppet ?? this.people.make(figure);
      state.spots = spotsOf(pointsOf(figure));
      arrives(known.puppet.shape, roomFor(figure));
      return;
    }
    void this.load(address).then(shape => arrives(shape), () => {
      // Without its form it can never be seen. The rest of the scene does not wait for it.
      known.states.splice(known.states.indexOf(state), 1);
      if (known.states.length === 0 && this.things.includes(known)) this.things.splice(this.things.indexOf(known), 1);
      this.rearrange();
    });
    this.rearrange();
  }

  private open(element: Element<'opened'>): void {
    const layers = element.layers.map(({name, timing}): Layer => ({name, timing, begun: null, happened: this.cause(timing.once)}));
    layers.forEach(layer => this.cues.add(layer));
    void this.load(element.address).then(shape => {
      const thing = this.find(element.thing);
      if (!thing) return;
      if (thing.now?.shape) this.change(thing);
      thing.opened = {shape, spots: element.spots, layers, since: this.age};
      this.rearrange();
    }, () => undefined);
  }

  /** The next scene also has this thing, so it goes on there. */
  private handOver(name: string): Seen[] | null {
    const thing = this.find(name);
    if (!thing?.now || !this.isPresent(thing.now) || this.ending >= 1) return null;
    const places = this.places(thing);
    this.things.splice(this.things.indexOf(thing), 1);
    return places;
  }

  private find(name: string | null): Thing | undefined {
    return name === null ? undefined : this.things.find(thing => key(thing.name) === key(name));
  }

  /** Something is new, so everything that has no place of its own is arranged again. */
  private rearrange(): void {
    const actors = this.actors(state => state !== null);
    this.arranged = Placement.arrange(actors, this.crews, this.stage, this.length ?? WATCHED, actor => this.roomForLabel(actor), this.versions());
    for (const [name, {x, y, zoom, room, from}] of this.arranged) {
      const thing = this.find(name.replace(/^(lens|room|grown) /, '')) ?? this.find(name), isSeen = thing?.now && this.presenceOf(thing.now) >= 0.1, known = this.shifts.get(name);
      // What can already be seen glides to its new place.
      if (known && isSeen) known.from = from;
      else this.shifts.set(name, {x, y, zoom, from, room: room && (isSeen ? {left: 0, right: 0, top: 0, bottom: 0} : {...room})});
    }
    this.framed = false;
  }

  /** The whole scene with the first state of each thing, with the second one, and so on. */
  private versions(): State[][] {
    return Array.from({length: Math.max(1, ...this.things.map(({states}) => states.length))}, (_, k) =>
      this.things.flatMap(({states}) => states[Math.min(k, states.length - 1)] ?? []));
  }

  private roomForLabel(actor: Actor): number {
    return (actor as State).label ? 0.11 : 0;
  }

  /** @returns for each thing how it is now, or how it will be when nothing of it can be seen yet */
  private actors(isWanted: (state: State | null, thing: Thing) => boolean = () => true): State[] {
    return this.things.flatMap(thing => {
      const state = thing.now ?? thing.states[0] ?? null;
      if (!state || !isWanted(state, thing)) return [];
      return [thing.opened ? {...state, shape: thing.opened.shape, reach: thing.opened.shape.reach, spots: [...thing.opened.spots, ...state.spots]} : state];
    });
  }

  /** No more elements will come. */
  finish(): void {
    this.complete = true;
    this.framed = false;
    // Who waits for words cannot know when the scene is over.
    if (this.hasCues) this.length = null;
    const end = this.length;
    if (end === null) return;
    // Some movements end where they began. If not, everything disappears shortly before the scene begins again.
    this.jumps = this.things.some(({states: [thing]}) => thing && Array.from({length: thing.copies}, (_, i) => i).some(i =>
      Math.hypot(...[thing.x, thing.y, thing.size].map(motion => motion ? motion(0, i, thing.copies, 0) - motion(end, i, thing.copies, end) : 0)) > 0.04));
  }

  private get hasCues(): boolean {
    return [...this.things.flatMap(({states, opened}) => [...states, ...opened?.layers ?? []]), ...[this.crews, this.streams, this.links, this.labels, this.arrows, this.texts,
      this.lists, this.cameras].flat().map(({cue}) => cue)].some(({timing}) => timing.words.length + timing.once.length > 0);
  }

  // ---- The voice

  /** @param delay seconds until these words can be heard */
  hearWords(text: string, delay: number): void {
    this.cues.hear(text, delay);
  }

  voiceEnds(delay: number): void {
    this.cues.end(delay);
  }

  /** Everything flows back into the avatar. */
  end(): void {
    this.ended = true;
  }

  // ---- What the avatar has to know

  get isOver(): boolean {
    return this.ended && this.ending >= 1;
  }

  /** Only words can be seen, and they need the lower part of the stage. */
  get isList(): boolean {
    return !this.ended && this.lists.length > 0;
  }

  /** The avatar is the only thing. */
  get isAlone(): boolean {
    return this.streams.length === 0 && this.things.length <= 1 && (this.things[0]?.states[0]?.copies ?? 1) === 1;
  }

  /** Nothing can be seen right now or in a moment. Then the avatar itself comes back, so the stage is never empty. */
  get isEmpty(): boolean {
    if (this.ended) return true;
    const isThere = ({cue}: {cue: Cue}) => this.isPresent(cue) || this.isPresent(cue, ABOUT_NOW);
    return !this.lists.some(isThere) && !this.texts.some(isThere) && !this.things.some(thing => thing.now?.shape
      && (this.isPresent(thing.now) || this.isPresent(thing.now, ABOUT_NOW))
      && this.places(thing).some(({x, y, size}) => size > 0.02 && Math.abs(x) - size < this.stage.width && Math.abs(y) - size < this.stage.height));
  }

  get shapes(): Shape[] {
    return [...this.things.flatMap(({states, opened, old}) => [...states.map(({shape}) => shape), opened?.shape, old?.shape]), ...this.streams.map(({shape}) => shape)]
      .filter(shape => !!shape) as Shape[];
  }

  private isPresent({timing, begun}: Cue, soon = 0): boolean {
    const time = this.length === null ? this.clock + soon : (this.clock + soon) % this.length;
    return begun !== null && time >= begun && (timing.until === null || time < timing.until);
  }

  /**
   * The thing that is the avatar itself right now: the first single one. When its time is over, the avatar flows into
   * the next single thing that begins then.
   */
  get main(): (Body & {name: string; rough: boolean}) | null {
    if (this.ended) return null;
    if (!this.self?.now || !this.isPresent(this.self.now)) {
      this.self = this.things.find(({now, arrived, isLens}) => !isLens && !now?.lens && now?.copies === 1 && !now.each && now.shape && this.isPresent(now)
        && this.time - Math.max(now.begun!, arrived) < ABOUT_NOW) ?? null;
    }
    const thing = this.self;
    if (!thing?.now) return null;
    const [place] = this.places(thing);
    return {...place, size: place.size / FILL, shape: this.shapeOf(thing)!, look: thing.now.look, looks: this.looksOf(thing), filling: this.fillingOf(thing),
      melt: thing.now.melt ? 1 : 0, name: thing.name, rough: thing.now.rough};
  }

  get lamps(): Lamp[] {
    return this.things.filter(({now}) => now?.shines && now.shape && this.presenceOf(now) > 0.02).flatMap(thing => this.places(thing).slice(0, 1)
      .map(({x, y, size}) => ({x, y, size, strength: this.presenceOf(thing.now!), color: thing.now!.look.color})));
  }

  // ---- Time

  private get time(): number {
    return this.length === null ? this.clock : this.clock % this.length;
  }

  move(seconds: number, {voice, listening, thinking}: Attention): void {
    this.age += seconds;
    this.nodded += seconds;
    this.listening += (Number(listening) - this.listening) * Math.min(1, seconds * 5);
    this.thinking += (Number(thinking && !listening) - this.thinking) * Math.min(1, seconds * 3.5);
    this.voice += (voice - this.voice) * Math.min(1, seconds * 14);
    // Who listens or thinks does not go on with the old explanation.
    const pace = 1 - 0.95 * Math.max(this.listening, this.thinking);
    this.clock += seconds * pace * (this.complete || this.clock > 3 ? 1 : SLOW);
    this.cues.move(seconds * pace, this.clock, this.complete);
    if (this.ended) this.ending += seconds / 0.45;
    this.things.forEach(thing => this.goOn(thing));
    for (const thing of this.things) if (thing.puppet) this.live(thing, thing.puppet, seconds * pace);
    this.crews.forEach(crew => { crew.since = crew.cue.begun ?? this.clock; });
    if (this.complete && !this.framed && this.things.every(({states}) => states.every(({shape}) => shape))) this.frame();
    for (const [name, {x, y, zoom = 1, room}] of this.arranged) {
      const now = this.shifts.get(name)!, part = Math.min(1, seconds * 3.5);
      now.x += (x - now.x) * part;
      now.y += (y - now.y) * part;
      now.zoom = (now.zoom ?? 1) + (zoom - (now.zoom ?? 1)) * part;
      if (room && now.room) for (const side of ['left', 'right', 'top', 'bottom'] as const) now.room[side] += (room[side] - now.room[side]) * part;
    }
    this.placement = new Placement(this.actors(), this.crews, this.stage, this.time, this.shifts);
    this.keepApart(seconds);
    const goal = this.look();
    for (const side of ['zoom', 'x', 'y'] as const) this.view[side] += (goal[side] - this.view[side]) * Math.min(1, seconds * 1.8);
  }

  /**
   * A thing can have several states, and it only goes forward: when the assistant has already spoken of the butterfly, it does
   * not become a pupa again because that word comes later or never.
   */
  private goOn(thing: Thing): void {
    const {time} = this;
    let next: State | null = null;
    for (const state of thing.states) {
      if (state.begun !== null) state.since = Math.max(state.begun, 0);
      if (!state.shape || state.begun === null || time < state.begun) continue;
      // When a change is over, the thing is again as it was before. But what has become nothing stays away.
      const {until} = state.timing, isOver = until !== null && time >= until && next !== null;
      if (!isOver || !state.size || state.size(until!, 0, state.copies, until! - state.since) < 0.02) next = state;
    }
    if (!next || next === thing.now) return;
    const from = thing.now ? thing.states.indexOf(thing.now) : -1, to = thing.states.indexOf(next);
    if (from >= 0 && to > from && next.timing.words.length + next.timing.once.length > 0) {
      // Several changes at once are shown one after the other, or nobody would understand them.
      if (this.age - thing.changed < LASTS) return;
      next = thing.states.slice(from + 1).find(({shape, begun}) => shape && begun !== null && time >= begun)!;
    }
    if (thing.now && !thing.now.rough) this.change(thing);
    // What was cut open was the old form.
    if (thing.now && thing.now.address !== next.address) thing.opened = null;
    thing.now = next;
    thing.way = next.way;
    if (next.figure) thing.puppet?.becomes(next.figure);
    this.rearrange();
    this.framed = false;
  }

  /** Is this thing where that one is, also over others in between? */
  private hangsOn(thing: Thing | undefined, other: Thing, depth = 0): boolean {
    const of = thing?.now?.at?.of ?? null, owner = this.find(of) ?? (of === null ? undefined : this.ownerOf(of));
    return !!owner && depth < 6 && (owner === other || this.hangsOn(owner, other, depth + 1));
  }

  /** A person moves by itself. If it looks at something, its hands also know where that is. */
  private live(thing: Thing, puppet: Puppet, seconds: number): void {
    const [place] = this.found(thing), other = puppet.interest === null ? undefined : this.find(puppet.interest);
    let target: Point | null = null;
    // What it carries follows the hand, not the other way around.
    if (place && puppet.interest !== null && other !== thing && !this.hangsOn(other, thing)) {
      const areas = this.placement.areas({where: other?.puppet ? 'Auge' : null, of: puppet.interest, x: 0, y: 0});
      if (areas.length > 0) target = {x: (middle([areas[0].left, areas[0].right]) - place.x) / place.size, y: (middle([areas[0].top, areas[0].bottom]) - place.y) / place.size};
    }
    puppet.move(seconds, target);
    if (!thing.now) return;
    thing.now.spots = spotsOf(puppet.points);
    thing.now.rise = puppet.rise;
  }

  /** From here on the thing flows from its old place and form into the new ones. */
  private change(thing: Thing): void {
    const shape = this.shapeOf(thing);
    if (!shape || !thing.now) return;
    thing.before = this.isPresent(thing.now) ? this.places(thing) : null;
    thing.old = {shape, look: thing.now.look, looks: this.looksOf(thing)};
    thing.changed = this.age;
  }

  /** The scene has understood something. */
  nod(): void {
    this.nodded = 0;
  }

  /** From 0 (invisible) to 1. */
  private presence({timing, begun}: Cue, arrived = 0): number {
    if (begun === null) return 0;
    const {time} = this, first = this.length === null || this.clock < this.length;
    const from = first ? Math.max(begun, arrived) : begun;
    let shown = first || this.jumps || begun > 0 ? go(0, 1, from, from + APPEARS, time) : 1;
    if (timing.until !== null) shown *= go(1, 0, timing.until - LEAVES, timing.until, time);
    if (this.length !== null && this.jumps) shown *= go(1, 0, this.length - LEAVES, this.length, time);
    return shown * (1 - Math.min(1, this.ending));
  }

  /** What is in a lens can only be seen together with it. */
  private lensOver(name: string | null): number {
    const lens = this.find(name)?.now;
    return name === null || !this.lenses.some(one => key(one.name) === key(name)) ? 1 : lens ? this.presence(lens) : 0;
  }

  private lensOf(targets: Target[]): string | null {
    return targets.map(({of}) => (this.find(of) ?? (of === null ? undefined : this.ownerOf(of)))?.now?.lens ?? null).find(name => name !== null) ?? null;
  }

  /** The lens in which everything about it is, so its points without a name are places in this lens. */
  private homeOf({from, to, via, lens}: Moving): string | null {
    if (lens !== null) return lens;
    const named = [from, to, ...via].filter(({of}) => of !== null), first = this.lensOf(named.slice(0, 1));
    return first !== null && named.every(target => this.lensOf([target]) === first) ? first : null;
  }

  private streamPresence({element, cue}: Scene['streams'][number]): number {
    return this.presence(cue) * this.lensOver(element.lens ?? this.lensOf([element.from, element.to]));
  }

  private presenceOf(state: State): number {
    const thing = this.find(state.name)!, shown = this.presence(state, thing.arrived) * this.lensOver(state.lens);
    // It was already there before.
    return thing.before && this.age - thing.changed < this.takes(thing) + 0.1 ? Math.max(shown, 1 - Math.min(1, this.ending)) : shown;
  }

  /** Seconds that a thing needs to its present state. */
  private takes({way}: Thing): number {
    return way.via.length === 0 && way.seconds === 1 ? CHANGES : Math.max(0.3, way.seconds);
  }

  // ---- What flows

  /** "left of" a thing is a point next to it. Without a direction its middle is meant. */
  private beginning({left, right, top, bottom}: Box, where: string | null): Point {
    const x = (left + right) / 2, y = (top + bottom) / 2, gap = 0.06 * this.view.zoom;
    switch (where) {
      case 'left of': return {x: left - gap, y};
      case 'right of': return {x: right + gap, y};
      case 'above': return {x, y: top + gap};
      case 'below': return {x, y: bottom - gap};
      default: return {x, y};
    }
  }

  private wayOf(element: Moving): Path | null {
    const {from, to, via} = element, lens = this.homeOf(element);
    const corners = [from, ...via, to].map(target => {
      const areas = this.placement.areas(target, lens);
      return areas.length === 0 ? null : this.beginning(this.seenBox(around(areas)), target.where);
    });
    return corners.some(corner => !corner) ? null : path(corners as Point[]);
  }

  /** Seconds from the start to the end. Long ways take longer, but a short one is not over at once. */
  private travel(element: StreamElement): number {
    return Math.max(0.9, (this.wayOf(element)?.length ?? 1) / this.view.zoom * 1.9) / element.speed;
  }

  /** How much has left, and how much has arrived, each from 0 to 1. */
  private poured({element, cue}: Scene['streams'][number]): {left: number; arrived: number} {
    if (cue.begun === null || element.pours === 0) return {left: 0, arrived: 0};
    const since = this.clock - cue.begun, takes = this.pouring(element);
    const part = (seconds: number) => Math.max(0, Math.min(1, seconds / takes));
    return {left: part(since), arrived: part(since - this.travel(element))};
  }

  /** Is this thing itself meant, and not only a point of it? Only then it becomes more or less. */
  private means({where, of}: Target, thing: Thing): boolean {
    return of !== null && key(of) === key(thing.name) && (where === null || isDirection(where));
  }

  /** What was poured in and out until now. A small thing gives less than a large one can take. */
  private traded(thing: Thing): {more: number; less: number} {
    let more = 0, less = 0;
    const areaOf = (one: Thing | undefined) => one ? this.found(one).reduce((sum, {size}) => sum + size * size, 0) || 1e-4 : 1e-4;
    for (const stream of this.streams) {
      const {from, to, pours} = stream.element;
      if (pours === 0) continue;
      const {left, arrived} = this.poured(stream);
      if (this.means(to, thing)) more += pours * (1 - arrived);
      if (this.means(from, thing)) less += Math.min(1, (pours * areaOf(this.find(to.of))) / areaOf(thing)) * left;
    }
    return {more, less};
  }

  private fillingOf(thing: Thing): Filling | null {
    const {now} = thing;
    if (!now?.filling) return null;
    const written = now.filling.level(this.time, 0, 1, Math.max(0, this.time - now.since)), {less} = this.traded(thing);
    const more = this.streams.reduce((sum, stream) => this.means(stream.element.to, thing) ? sum + stream.element.pours * this.poured(stream).arrived : sum, 0);
    const color = now.filling.color ?? this.streams.find(({element}) => this.means(element.to, thing) || this.means(element.from, thing))?.element.paint.color ?? '#3f9bd9';
    return {level: Math.max(0, Math.min(1, (written + more) * (1 - less))), color: lookOf({color, liquid: null}).color};
  }

  /** Without a vessel, the thing itself becomes larger or smaller. Its area is what counts. */
  private growth(thing: Thing): number {
    if (thing.now?.filling || this.streams.every(({element}) => element.pours === 0)) return 1;
    const {more, less} = this.traded(thing);
    return Math.sqrt(Math.max(0, 1 - more) * Math.max(0, 1 - less));
  }

  // ---- Places

  /** Where the script wants the copies to be. */
  private found(thing: Thing): Found[] {
    const actor = this.placement.find(thing.name);
    return actor ? this.placement.of(actor) : [];
  }

  /**
   * Language models are not good at arithmetic with places: two of twelve drops can land on each other, and then a
   * child counts eleven. Drops of the same kind push each other aside, as real ones would.
   */
  private keepApart(seconds: number): void {
    const drops = this.things.filter(({now}) => now && now.copies > 1 && now.x && !now.layout && !now.melt && now.shape && this.isPresent(now))
      .flatMap(thing => this.found(thing).map((place, i) => {
        const moved = thing.moved[i] ??= {x: 0, y: 0}, box = boxOf(thing.now!.reach, place);
        return {thing, moved, ...place, wide: (box.right - box.left) / 2, high: (box.top - box.bottom) / 2};
      }));
    for (let round = drops.length > 40 ? 2 : 0; round < 3; round++) {
      for (let i = 0; i < drops.length; i++) {
        for (let k = i + 1; k < drops.length; k++) {
          const a = drops[i], b = drops[k];
          if (a.thing.now!.address !== b.thing.now!.address) continue;
          // Every form is treated as an ellipse around it.
          const wide = a.wide + b.wide + APART, high = a.high + b.high + APART;
          if (Math.hypot((b.x - a.x) / wide, (b.y - a.y) / high) < MEANT) continue;
          const dx = b.x + b.moved.x - a.x - a.moved.x, dy = b.y + b.moved.y - a.y - a.moved.y;
          const distance = Math.hypot(dx / wide, dy / high);
          if (distance >= 1 || distance < 0.1) continue;
          const part = (Math.min(1, seconds * 9) * (1 / distance - 1)) / 2;
          a.moved.x -= dx * part;
          a.moved.y -= dy * part;
          b.moved.x += dx * part;
          b.moved.y += dy * part;
        }
      }
    }
    // Without a neighbor they go back to where they belong.
    for (const {moved} of drops) {
      moved.x *= 1 - Math.min(1, seconds * 0.4);
      moved.y *= 1 - Math.min(1, seconds * 0.4);
    }
  }

  /** From the script to the stage. */
  private seen<T extends Point>(point: T): Point {
    const {zoom, x, y} = this.view;
    return {x: point.x * zoom + x, y: point.y * zoom + y};
  }

  private seenBox(box: Box): Box {
    const a = this.seen({x: box.left, y: box.bottom}), b = this.seen({x: box.right, y: box.top});
    return {left: a.x, bottom: a.y, right: b.x, top: b.y};
  }

  /** The whole scene moves with the voice of the person, nods when it has understood, and draws together to think. */
  private alive(place: Seen): Seen {
    const phase = place.x * 2.3 + place.y * 1.7, away = this.nodded - Math.hypot(place.x, place.y) * 0.18;
    const nod = away > 0 && away < NOD ? Math.sin((away / NOD) * Math.PI) : 0, sway = this.listening * Math.min(1, this.voice * 2.2);
    const near = 1 - 0.07 * this.thinking;
    return {
      x: place.x * near + 0.014 * this.thinking * Math.sin(this.age * 2.6 + phase),
      y: place.y * near + 0.026 * sway * Math.sin(this.age * 8 + phase) - 0.055 * nod,
      size: place.size * (1 + 0.05 * sway * Math.cos(this.age * 8 + phase) - 0.07 * nod - 0.05 * this.thinking),
      turn: place.turn + 3.5 * sway * Math.sin(this.age * 5.3 + phase),
    };
  }

  /** Where the copies really are. */
  private places(thing: Thing): Seen[] {
    const way = thing.before ? go(0, 1, 0, this.takes(thing), this.age - thing.changed) : 1, grown = this.growth(thing);
    const via = way < 1 ? thing.way.via.map(target => this.placement.areas(target)).filter(areas => areas.length > 0).map(areas => {
      const box = this.seenBox(around(areas));
      return {x: (box.left + box.right) / 2, y: (box.top + box.bottom) / 2};
    }) : [];
    return this.found(thing).map((found, i) => {
      const moved = thing.moved[i] ?? {x: 0, y: 0}, place: Seen = {...this.seen({x: found.x + moved.x, y: found.y + moved.y}), size: found.size * this.view.zoom * grown,
        turn: found.turn};
      // Nothing covers a list.
      if (this.isList) place.y = Math.max(place.y, LIST_TOP + 0.05 + ((thing.now?.reach.bottom ?? FILL) * place.size) / FILL);
      if (way === 1 || !thing.before?.length) return this.alive(place);
      const old = thing.before[i % thing.before.length];
      const there = via.length > 0 ? path([old, ...via, place]).at(way) : {x: old.x + (place.x - old.x) * way, y: old.y + (place.y - old.y) * way};
      return this.alive({...there, size: old.size + (place.size - old.size) * way,
        turn: old.turn + (place.turn - old.turn) * way});
    });
  }

  private shapeOf({opened, now}: Thing): Shape | null {
    return opened?.shape ?? now?.shape ?? null;
  }

  /** How the parts and layers of a form look now. A layer is pale until the assistant names it, and then it lights up. */
  private looksOf(thing: Thing): Looks | null {
    const {opened, now} = thing;
    if (!now || !this.shapeOf(thing)?.colors) return null;
    const result = new Float32Array(16 * 4), usual = now.look;
    for (let number = 0; number < 16; number++) result.set([1, usual.clear, usual.glow, 0], number * 4);
    for (const {name, number, liquid} of opened?.spots ?? now.spots) {
      if (number === 0 || number > 15) continue;
      const own = lookOf({color: null, liquid}), layer = opened?.layers.find(one => key(one.name) === key(name));
      let shown = 1, bright = 0;
      if (layer && layer.timing.words.length > 0) {
        const since = layer.begun === null ? -1 : this.clock - layer.begun;
        shown = since < 0 ? 0 : go(0, 1, 0, 0.5, since);
        bright = since < 0 || since > LIGHTS_UP ? 0 : Math.sin((since / LIGHTS_UP) * Math.PI) * 0.75;
      }
      result.set([shown, own.clear, Math.min(1.4, own.glow * (0.25 + 0.75 * shown) + bright), 0], number * 4);
    }
    return result;
  }

  // ---- What is drawn

  /** All things in their order from back to front. */
  bodies(): Body[] {
    const result: {body: Body; rank: number}[] = [], ranks = new Map(this.things.map((thing, i) => [thing, i]));
    // Later things lie in front, but whoever is behind something or on it knows better.
    const rankOf = (thing: Thing, depth: number, visited = 0): number => {
      const {now} = thing, of = this.find(now?.lens ?? now?.at?.of ?? (depth === 0 ? null : now?.does?.around ?? null)) ?? (depth === 0 ? undefined : this.things.find(one => one !== thing));
      if (!of || of === thing || visited > 6) return ranks.get(thing)!;
      const other = rankOf(of, 0, visited + 1);
      if (now?.lens) return other + 0.05 + ranks.get(thing)! * 0.001;
      if (now?.at?.where === 'behind' || depth < 0) return other - 0.4;
      if (depth > 0 || (now?.at && ['on', 'in', 'in front of'].includes(now.at.where ?? '')) || !isDirection(now?.at?.where ?? null)) return Math.max(ranks.get(thing)!, other + 0.2);
      return ranks.get(thing)!;
    };
    for (const thing of this.things) {
      const {now} = thing, shape = this.shapeOf(thing);
      if (!now || !shape) continue;
      const found = this.found(thing);
      if (thing === this.self) {
        const main = this.main;
        if (main) result.push({body: {...main, isSelf: true}, rank: rankOf(thing, found[0]?.depth ?? 0)});
        continue;
      }
      const shown = this.presenceOf(now), looks = this.looksOf(thing);
      if (shown < 0.01) continue;
      // The first things come out of the avatar, and in the end everything flows back into it.
      const way = this.ended || (!thing.before && now.begun! < 0.5 && this.age < 3) ? shown : 1;
      // The old form shrinks into the new one, like a drop that is swallowed.
      const change = thing.old ? Math.min(1, (this.age - thing.changed) / CHANGES) : 1, filling = this.fillingOf(thing);
      if (change >= 1) thing.old = null;
      this.places(thing).forEach((place, i) => {
        if (place.size < 0.004) return;
        const body: Body = {shape, x: this.home.x + (place.x - this.home.x) * way, y: this.home.y + (place.y - this.home.y) * way,
          // It grows a little too far and then settles, like a drop.
          size: (place.size / FILL) * shown * (1 + 1.2 * Math.sin(shown * Math.PI) * (1 - shown)), turn: place.turn, look: now.look, looks, filling,
          // What appears or leaves is still liquid.
          melt: now.melt ? 1 : 1 - Math.min(1, Math.max(0, shown * 4 - 3))};
        const rank = rankOf(thing, found[i]?.depth ?? 0);
        if (thing.old && thing.old.shape !== shape) {
          result.push({body: {...body, ...thing.old, size: body.size * go(1, 0.15, 0, 0.7, change), melt: 1}, rank: rank - 0.01});
          body.size *= go(0.15, 1, 0.2, 1, change);
          body.melt = Math.max(body.melt, 1 - change ** 3);
        }
        result.push({body, rank});
        // The rim lies over everything that is in the lens.
        if (thing.isLens) result.push({body: {...body, shape: this.window.rim, look: lookOf({color: null, liquid: null}), looks: null}, rank: rank + 0.18});
      });
    }
    const rankAt = (target: Target) => {
      const thing = target.of === null ? undefined : this.find(target.of) ?? this.ownerOf(target.of);
      return thing ? rankOf(thing, 0) : null;
    };
    for (const stream of this.streams) {
      const {from, to, via, pipe} = stream.element, ends = [from, to].map(rankAt).filter(rank => rank !== null);
      // It comes out from behind the things, but a tube and what goes to a certain point can be seen.
      const isExact = [from, to].some(({where, of}) => of !== null && ((where !== null && !isDirection(where)) || !this.find(of)));
      const window = this.find(stream.element.lens ?? this.lensOf([from, to]));
      const rank = window ? Math.max(rankOf(window, 0) + 0.04, Math.min(...ends) - 0.0005)
        : pipe || isExact || via.length > 0 || ends.length === 0 ? Math.max(-1, ...ends) + 0.12 : Math.min(...ends) - 0.3;
      result.push(...this.tube(stream).map(body => ({body, rank})), ...this.drops(stream).map(body => ({body, rank: rank + 0.01})));
    }
    for (const link of this.links) {
      const body = this.hold(link), ends = [link.element.from, link.element.to].map(rankAt).filter(rank => rank !== null);
      if (body) result.push({body, rank: Math.max(-1, ...ends) + 0.1});
    }
    for (const arrow of this.arrows) {
      const line = arrow.flow ? this.line(arrow) : null, shown = line ? this.presence(arrow.cue) : 0;
      if (!line || shown < 0.05) continue;
      const look = lookOf({color: arrow.color, liquid: null});
      for (let i = 0; i < FLOWING; i++) {
        const part = (this.age * 0.35 + i / FLOWING) % 1;
        result.push({rank: 1000, body: {shape: this.bead, ...line.way.at(part),
          size: 0.034 * shown * Math.sqrt(Math.sin(part * Math.PI)), turn: 0, look, looks: null, melt: 1}});
      }
    }
    // The order of equal ranks stays the same.
    return result.sort((a, b) => a.rank - b.rank).map(({body}) => body);
  }

  /** A round body from one point to another. */
  private limb(a: Point, b: Point, limb: Omit<Limb, 'half'>, look: Look, melt = 0): Body {
    const dx = b.x - a.x, dy = b.y - a.y, half = Math.hypot(dx, dy) / 2;
    return {shape: this.bead, x: (a.x + b.x) / 2, y: (a.y + b.y) / 2, size: half + limb.radius, turn: (Math.atan2(dy, dx) * 180) / Math.PI, look, looks: null, melt, limb: {...limb, half}};
  }

  /** A rod, a rope or a muscle between two points. */
  private hold(link: Scene['links'][number]): Body | null {
    const {element, cue} = link, lens = this.homeOf({...element, via: []}), shown = this.presence(cue) * this.lensOver(lens ?? this.lensOf([element.from, element.to]));
    const ends = [element.from, element.to].map(target => this.pointAt(target, lens));
    if (shown < 0.02 || !ends[0] || !ends[1]) return null;
    const [a, b] = ends as Point[], length = Math.max(0.02, Math.hypot(b.x - a.x, b.y - a.y)), {zoom} = this.view;
    link.rest = Math.max(link.rest ?? 0, length / zoom);
    // A muscle always has the same volume, so it is thick when it is short.
    const short = Math.min(2.2, Math.sqrt((link.rest * zoom) / length)), end = {x: a.x + (b.x - a.x) * shown, y: a.y + (b.y - a.y) * shown};
    const radius = element.size * zoom * Math.min(1, shown * 2);
    return this.limb(a, end, element.type === 'muscle' ? {radius: radius * 0.55, bulge: 1.5 * short ** 2, sag: 0} : {radius, bulge: 0, sag: element.type === 'rope' ? length * 0.12 : 0},
      lookOf(element.paint), 0);
  }

  /** The clear tube around the way of a stream. */
  private tube({element, cue}: Scene['streams'][number]): Body[] {
    const shown = this.streamPresence({element, cue} as Scene['streams'][number]), way = element.pipe && shown > 0.02 ? this.wayOf(element) : null;
    if (!way) return [];
    const look = {...lookOf({color: '#cfe6ff', liquid: 'clear'}), clear: 0.85}, radius = Math.max(0.02, element.size * this.view.zoom * 1.7 + element.width * 0.5 * this.view.zoom) * shown;
    return way.points.slice(1).map((point, i) => this.limb(way.points[i], point, {radius, bulge: 0, sag: 0}, look, 1));
  }

  private drops(stream: Scene['streams'][number]): Body[] {
    const {element, shape, cue} = stream, shown = this.streamPresence(stream), way = shape && shown > 0.02 ? this.wayOf(element) : null;
    if (!shape || !way || way.length < 0.02) return [];
    const {zoom} = this.view, look = lookOf(element.paint), takes = this.travel(element), {left} = this.poured(stream), since = this.clock - cue.begun!;
    const ends = [element.from, element.to].map(target => {
      const areas = target.where === null || target.where === 'in' || target.where === 'on' ? this.placement.areas(target) : [], box = areas.length ? this.seenBox(around(areas)) : {left: 0, right: 0, top: 0, bottom: 0};
      return {wide: (box.right - box.left) * 0.32, high: (box.top - box.bottom) * 0.2};
    });
    const isStraight = element.via.length === 0 && !element.pipe;
    return Array.from({length: element.amount}, (_, i): Body | null => {
      // The first drops leave at the beginning, and when everything was poured no new ones come.
      const start = (i / element.amount) * takes, run = Math.floor((since - start) / takes), part = ((since - start) % takes) / takes;
      if (since < start || (element.pours > 0 && left >= 1 && since - part * takes > this.pouring(element))) return null;
      const number = i * 7.13 + run * 3.7, side = Math.sin(number * 12.9898), along = Math.sin(number * 4.1414), point = way.at(part), next = way.at(Math.min(1, part + 0.02)), last = way.at(Math.max(0, part - 0.02));
      const far = Math.hypot(next.x - last.x, next.y - last.y) || 1, nx = -(next.y - last.y) / far, ny = (next.x - last.x) / far;
      const wave = side * 0.5 * element.width * zoom * (isStraight ? Math.sin(part * Math.PI) : 1) + (isStraight ? 0.012 * Math.sin(part * 9 + number) : 0);
      // They begin and end somewhere on the things, not all in their middle.
      const spread = isStraight ? {x: along * (ends[0].wide * (1 - part) + ends[1].wide * part), y: Math.cos(number) * (ends[0].high * (1 - part) + ends[1].high * part)} : {x: 0, y: 0};
      return {shape, x: point.x + nx * wave + spread.x, y: point.y + ny * wave + spread.y, size: ((element.size * zoom) / FILL) * Math.min(1, shown * 1.5)
        * Math.min(1, Math.sin(part * Math.PI) * 2.6) * (0.8 + 0.4 * ((number * 0.37) % 1)), turn: 0, look, looks: null, melt: Math.max(0, 1 - Math.sin(part * Math.PI) * 6)};
    }).filter((body): body is Body => body !== null && body.size > 0.003);
  }

  private pouring(element: StreamElement): number {
    return Math.max(POURS * Math.sqrt(element.pours), 1.5) / element.speed;
  }

  /** The areas that are covered by things, from back to front. */
  grounds(): Ground[] {
    return this.things.filter(({now}) => now?.shape && this.presenceOf(now) > 0.3).flatMap(thing => this.places(thing).map(place =>
      ({...boxOf(this.shapeOf(thing)!.reach, place), isLight: !this.shapeOf(thing)!.colors && isLight(thing.now!.paint.color)})));
  }

  /** A name for something that is not there yet comes together with it. */
  private ownerShown({of}: Target): number {
    const owner = this.find(of) ?? (of === null ? undefined : this.ownerOf(of));
    return owner?.now ? this.presenceOf(owner.now) : 1;
  }

  /** The rims of all lenses. */
  rings(): {x: number; y: number; size: number}[] {
    return this.things.filter(({isLens, now}) => isLens && now && this.presenceOf(now) > 0.3).flatMap(thing => this.places(thing));
  }

  /** Where something flows or holds, so that no words cover it. */
  ways(): Box[] {
    const areas = (points: Point[], wide: number) => points.slice(1).map((to, i) => {
      const from = points[i];
      return {left: Math.min(from.x, to.x) - wide, right: Math.max(from.x, to.x) + wide, top: Math.max(from.y, to.y) + wide, bottom: Math.min(from.y, to.y) - wide};
    });
    return [...this.streams.filter(({cue}) => this.presence(cue) > 0.3).flatMap(({element}) =>
      areas(this.wayOf(element)?.points ?? [], (element.size * 1.6 + element.width * 0.4) * this.view.zoom)),
    ...this.links.filter(({cue}) => this.presence(cue) > 0.3).flatMap(({element}) => {
      const [a, b] = [element.from, element.to].map(target => this.pointAt(target, this.homeOf({...element, via: []}))), many = 6;
      return a && b ? areas(Array.from({length: many + 1}, (_, i) => ({x: a.x + ((b.x - a.x) * i) / many, y: a.y + ((b.y - a.y) * i) / many})), element.size * this.view.zoom) : [];
    })];
  }

  private isLayer({where, of}: Target): boolean {
    return this.things.some(({name, opened}) => opened && (key(name) === key(of ?? '') || [...opened.spots, ...opened.layers].some(one => [key(of ?? ''), key(where ?? '')].includes(key(one.name)))));
  }

  // ---- Words

  marks(): Mark[] {
    const result: Mark[] = [];
    for (const thing of this.things) {
      const {now} = thing;
      if (!now?.label || !now.shape) continue;
      const places = this.places(thing);
      if (places.length === 0) continue;
      result.push({id: `label ${thing.name} ${now.label}`, kind: 'label', text: now.label, x: middle(places.map(place => place.x)),
        y: middle(places.map(place => place.y)), size: 0.08, color: null, shown: this.presenceOf(now), box: around(places.map(place => boxOf(now.reach, place)))});
    }
    for (const text of this.texts) result.push(...this.words(text));
    for (const label of this.labels) {
      const point = this.pointAt(label.of);
      if (point) {
        result.push({id: `pointer ${label.text}`, kind: 'pointer', text: label.text, ...point, isLayer: this.isLayer(label.of), size: POINTER_SIZE, color: label.color,
          shown: Math.min(this.presence(label.cue), this.ownerShown(label.of))});
      }
    }
    for (const stream of this.streams) {
      const {element} = stream, point = element.label ? this.wayOf(element)?.at(0.5) : undefined;
      if (point) result.push({id: `pointer stream ${element.name}`, kind: 'pointer', text: element.label!, ...point, size: POINTER_SIZE, color: null, shown: this.streamPresence(stream)});
    }
    for (const arrow of this.arrows) {
      const line = this.line(arrow);
      if (line) {
        result.push({id: `arrow ${JSON.stringify([arrow.start, arrow.end, arrow.label])}`, kind: 'arrow', text: arrow.label ?? '', x: line.x, y: line.y, end: line.end, way: line.way.points,
          size: 0.075, color: arrow.color, shown: this.presence(arrow.cue)});
      }
    }
    for (const {name, of} of this.lenses) {
      const thing = this.find(name), end = of && this.pointAt(of), window = thing?.now && this.places(thing)[0];
      if (end && window) {
        result.push({id: `lens ${name}`, kind: 'lens', text: '', x: window.x, y: window.y, end, size: window.size, color: null, shown: this.presenceOf(thing.now!)});
      }
    }
    for (const {element, cue} of this.links) {
      const ends = element.label ? [element.from, element.to].map(target => this.pointAt(target, this.homeOf({...element, via: []}))) : [];
      if (ends[0] && ends[1]) {
        const x = (ends[0].x + ends[1].x) / 2, y = (ends[0].y + ends[1].y) / 2, wide = Math.abs(ends[0].x - ends[1].x) / 2 + 0.05, high = Math.abs(ends[0].y - ends[1].y) / 2 + 0.05;
        result.push({id: `label link ${element.name}`, kind: 'label', text: element.label!, x, y, size: 0.08, color: null, shown: this.presence(cue),
          box: {left: x - wide, right: x + wide, top: y + high, bottom: y - high}});
      }
    }
    for (const list of this.lists) {
      const shown = this.presence(list.cue);
      if (shown > 0) {
        result.push({id: `items ${list.title} ${list.items.join()}`, kind: 'items', text: list.title ?? '', items: list.items,
          numbered: list.numbered, x: 0, y: LIST_TOP, size: 0, color: null, shown});
      }
    }
    return result;
  }

  private words({element, x, y, size, cue}: Scene['texts'][number]): Mark[] {
    const {time} = this, {texts, at} = element, n = texts.length, seconds = Math.max(0, time - (cue.begun ?? time)), shown = this.presence(cue);
    const high = (i: number) => Math.max(0.07, Math.min(0.45, size(time, i, n, seconds)));
    const areas = at ? this.placement.areasBeside(at).map(box => this.seenBox(box)) : [];
    const widest = Math.max(...texts.map((text, i) => text.length * LETTER * high(i))) + (n > 1 ? 0.06 : 0), highest = Math.max(...texts.map((_, i) => high(i))) * 1.3;
    const isFree = areas.length === 0 && !x && !y;
    let places: Point[] = texts.map(() => ({x: 0, y: 0}));
    if (areas.length === n && n > 1) {
      // A number on every box.
      places = areas.map(box => this.beside(box, at!.where, widest, highest));
    } else {
      if (n > 1 && (element.layout || (!x && !y))) {
        places = arranged((element.layout ?? 'row') as Layout, n, widest, highest, {width: this.stage.width * 1.9, height: this.stage.height * 1.9});
      }
      const block = around(places.map(point => ({left: point.x - widest / 2, right: point.x + widest / 2, top: point.y + highest / 2, bottom: point.y - highest / 2})));
      // Without a place it stands above everything, like a headline.
      const from = areas.length > 0 ? this.beside(around(areas), at!.where, block.right - block.left, block.top - block.bottom)
        : isFree ? {x: 0, y: this.stage.height - (block.top - block.bottom) / 2 - this.headlinesBefore(element)} : null;
      if (from) places = places.map(point => ({x: point.x + from.x, y: point.y + from.y}));
    }
    return texts.map((text, i) => {
      const dx = x?.(time, i, n, seconds) ?? 0, dy = y?.(time, i, n, seconds) ?? 0;
      const place = areas.length > 0 || isFree ? {x: places[i].x + dx * this.view.zoom, y: places[i].y + dy * this.view.zoom}
        : (point => ({x: point.x + places[i].x, y: point.y + places[i].y}))(this.seen(this.placement.stretched({x: dx, y: dy})));
      return {id: `text ${text} ${this.texts.findIndex(one => one.element === element)} ${i}`, kind: 'text', text, ...place, size: high(i), color: element.color, shown};
    });
  }

  private headlinesBefore(element: TextElement): number {
    const before = this.texts.slice(0, this.texts.findIndex(one => one.element === element)).filter(one => !one.x && !one.y && !one.element.at && this.presence(one.cue) > 0.3);
    return before.reduce((sum, one) => sum + one.size(0, 0, 1, 0) * 1.35, 0.02);
  }

  /** @returns the middle of something that is so wide and so high */
  private beside(box: Box, where: string | null, wide: number, high: number): Point {
    const x = (box.left + box.right) / 2, y = (box.top + box.bottom) / 2, gap = 0.03;
    switch (where) {
      case 'above': case 'behind': return {x, y: box.top + high / 2 + gap};
      case 'below': case 'around': return {x, y: box.bottom - high / 2 - gap};
      case 'left of': return {x: box.left - wide / 2 - gap, y};
      case 'right of': return {x: box.right + wide / 2 + gap, y};
      default: return {x, y};
    }
  }

  /** The point that a label means. */
  private pointAt(target: Target, lens: string | null = null): Point | null {
    const thing = this.find(target.of), place = thing?.now && this.places(thing)[0];
    // Parts and named points move with the thing, also while it is being changed.
    const owner = place ? thing : this.things.find(({now, opened}) => target.of !== null && [...opened?.spots ?? [], ...now?.spots ?? []].some(({name}) => key(name) === key(target.of!)));
    if (owner?.now) {
      const now = this.places(owner)[0], spots = [...owner.opened?.spots ?? [], ...owner.now.spots];
      const spot = pointOf({reach: this.shapeOf(owner)?.reach ?? owner.now.reach, spots}, place ? target.where ?? '' : target.of!);
      if (spot) return now ? spotOf(now, spot) : null;
    }
    const areas = this.placement.areas(target, lens);
    if (areas.length === 0) return null;
    const box = this.seenBox(areas[0]), x = (box.left + box.right) / 2, y = (box.top + box.bottom) / 2, inside = 0.3;
    switch (target.where) {
      case 'left of': return {x: x - (box.right - box.left) * inside, y};
      case 'right of': return {x: x + (box.right - box.left) * inside, y};
      case 'above': case 'on': return {x, y: y + (box.top - box.bottom) * inside};
      case 'below': return {x, y: y - (box.top - box.bottom) * inside};
      default: return {x, y};
    }
  }

  /** From the edge of one thing to the edge of another. */
  private line({start, end, via, lens: written}: {start: Target; end: Target; via: Target[]; lens: string | null}): (Point & {end: Point; way: Path}) | null {
    const lens = this.homeOf({from: start, to: end, via, lens: written}), boxes = [start, end].map(target => {
      const areas = this.placement.areas(target, lens);
      if (areas.length === 0) return null;
      const box = this.seenBox(areas.length > 1 && (target.where === null || isDirection(target.where)) ? around(areas) : areas[0]);
      if (!['left of', 'right of', 'above', 'below'].includes(target.where ?? '')) return box;
      const {x, y} = this.beginning(box, target.where);
      return {left: x, right: x, top: y, bottom: y};
    });
    const [a, b] = boxes, center = (box: Box) => ({x: (box.left + box.right) / 2, y: (box.top + box.bottom) / 2});
    if (!a || !b) return null;
    const corners = via.map(target => this.placement.areas(target, lens)).filter(areas => areas.length > 0).map(areas => center(this.seenBox(around(areas))));
    // How far a thing reaches in the direction of the arrow. Most things are rounder than their box.
    const leave = (box: Box, toward: Point) => {
      const from = center(box), distance = Math.hypot(toward.x - from.x, toward.y - from.y), dx = (toward.x - from.x) / distance, dy = (toward.y - from.y) / distance;
      const edge = 0.94 * Math.min((box.right - box.left) / 2 / Math.max(Math.abs(dx), 1e-3), (box.top - box.bottom) / 2 / Math.max(Math.abs(dy), 1e-3)) + 0.02;
      return distance < 0.05 || edge > distance ? null : {x: from.x + dx * edge, y: from.y + dy * edge};
    };
    const first = leave(a, corners[0] ?? center(b)), last = leave(b, corners.at(-1) ?? center(a));
    if (!first || !last) return null;
    const way = path([first, ...corners, last]), [from, to] = [center(a), center(b)];
    // Two things that overlap have no room for an arrow between them.
    if (way.length < 0.06 || (corners.length === 0 && (last.x - first.x) * (to.x - from.x) + (last.y - first.y) * (to.y - from.y) <= 0)) return null;
    return {...first, end: last, way};
  }

  // ---- The camera

  /** Where the camera should look now. */
  private look(): View {
    const usual = this.result && this.time >= this.result.from ? this.result : this.way;
    let last: Scene['cameras'][number] | null = null;
    for (const camera of this.cameras) if (camera.cue.begun !== null && this.isPresent(camera.cue) && (!last || camera.cue.begun >= last.cue.begun!)) last = camera;
    if (!last?.of) return usual;
    const areas = this.placement.areas(last.of);
    if (areas.length === 0) return usual;
    const box = around(areas), zoom = usual.zoom * last.zoom;
    return {zoom, x: (-(box.left + box.right) / 2) * zoom, y: (-(box.top + box.bottom) / 2) * zoom};
  }

  /**
   * Language models often use only a part of the stage. As soon as the whole scene is known, the camera moves so that it
   * fills the stage, while all proportions stay the same. As long as something moves, the camera shows the whole way and
   * stands still, because otherwise nobody would see the movement. When everything has come to rest, it shows what is left.
   */
  private frame(): void {
    this.framed = true;
    if (this.lists.length > 0) return;
    const end = this.length ?? WATCHED, moments = Array.from({length: MOMENTS + 1}, (_, i) => this.contents((end * i) / MOMENTS));
    const last = moments[MOMENTS];
    let calm = MOMENTS;
    while (calm > 0 && Scene.isSame(moments[calm - 1], last)) calm--;
    this.columns = this.lookAt(moments, true).zoom > this.lookAt(moments, false).zoom;
    this.way = this.lookAt(moments);
    // Some things never come to rest, or only for a moment before the scene begins again.
    const rests = (end * calm) / MOMENTS;
    this.result = calm < MOMENTS && (this.length === null || end - rests > LONG_REST) ? {...this.lookAt([last]), from: rests} : null;
  }

  /** The area of everything at one moment, and the words, which keep their size when the camera comes closer. */
  private contents(time: number): {box: Box; steady: Box; words: Words[]} {
    // What waits for a word counts as if it were already there, because then the camera does not have to move.
    const isThere = ({timing}: Cue) => timing.words.length + timing.once.length > 0 || (time >= (timing.after ?? 0) && (timing.until === null || time < timing.until));
    const boxes: Box[] = [], steady: Box[] = [];
    for (const actors of this.versions()) {
      const placement = new Placement(actors, this.crews, this.stage, time, this.arranged);
      for (const actor of actors) {
        if (!isThere(actor)) continue;
        for (const place of placement.of(actor)) {
          const box = boxOf(actor.reach, {...place, turn: actor.turn(time, 0, 1, time)});
          boxes.push(actor.label ? {...box, bottom: box.bottom - 0.1} : box);
          // Only what moves can leave the stage on purpose, and only on the sides to which it moves.
          const [x, y] = [actor.x, actor.y].map(motion => isCalm(motion, time, actor.at)), {left, right, top, bottom} = boxes.at(-1)!;
          steady.push({...NOWHERE, ...(x && {left, right}), ...(y && {top, bottom})});
        }
      }
    }
    // A pipe is a thing, too, so its corners have to be seen.
    const last = new Placement(this.things.flatMap(({states}) => states.at(-1) ?? []), this.crews, this.stage, time, this.arranged);
    for (const {element, cue} of this.streams) {
      if (!element.pipe || !isThere(cue) || this.homeOf(element) !== null) continue;
      for (const box of [element.from, ...element.via, element.to].flatMap(target => last.areas(target))) {
        const wide = element.size * 1.7 + 0.03, corner = {left: box.left - wide, right: box.right + wide, top: box.top + wide, bottom: box.bottom - wide};
        boxes.push(corner);
        steady.push(corner);
      }
    }
    return {box: around(boxes), steady: around(steady), words: this.texts.filter(({cue}) => isThere(cue)).flatMap(({element, x, y, size}) => {
      const {texts, at} = element, n = texts.length, areas = at ? last.areasBeside(at) : [];
      if (at ? areas.length === 0 || (n > 1 && areas.length !== n) : !x && !y) return [];
      return texts.map((text, i) => {
        const wide = Math.min(this.stage.width * USED, size(time, i, n, time) * text.length * 0.33), high = size(time, i, n, time) * 0.7, dx = x?.(time, i, n, time) ?? 0, dy = y?.(time, i, n, time) ?? 0;
        const calm = isCalm(x, time, at) && isCalm(y, time, at);
        if (!at) return {...last.stretched({x: dx, y: dy}), left: wide, right: wide, up: high, down: high, calm};
        // Long words above or below something get a second line, and they move inwards at the edge. So only their height counts.
        const lines = n === 1 && size(time, i, n, time) * text.length * LETTER > this.stage.width * 1.3 ? 2 : 1;
        const box = n > 1 ? areas[i] : around(areas), middle = {x: (box.left + box.right) / 2 + dx, y: (box.top + box.bottom) / 2 + dy};
        switch (at.where) {
          case 'above': case 'behind': return {x: middle.x, y: box.top + dy, left: 0, right: 0, up: 2 * high * lines, down: 0, calm};
          case 'below': case 'around': return {x: middle.x, y: box.bottom + dy, left: 0, right: 0, up: 0, down: 2 * high * lines, calm};
          case 'left of': return {x: box.left + dx, y: middle.y, left: 2 * wide, right: 0, up: high, down: high, calm};
          case 'right of': return {x: box.right + dx, y: middle.y, left: 0, right: 2 * wide, up: high, down: high, calm};
          default: return {...middle, left: wide, right: wide, up: high, down: high, calm};
        }
      });
    })};
  }

  private static isSame(a: ReturnType<Scene['contents']>, b: ReturnType<Scene['contents']>): boolean {
    return a.words.length === b.words.length && (['left', 'right', 'top', 'bottom'] as const).every(side =>
      a.box[side] === b.box[side] || Math.abs(a.box[side] - b.box[side]) < 0.02);
  }

  /** The part of the stage that is free for things. Headlines need the top, and words with lines need the sides. */
  private free(columns: boolean): Box {
    const {width, height} = this.stage, free = {left: -width, right: width, top: height, bottom: -height};
    const headlines = this.texts.filter(({element, x, y}) => !element.at && !x && !y);
    if (headlines.length > 0) free.top -= Math.min(height * 0.5, Math.max(...headlines.map(({size}) => size(0, 0, 1, 0))) * 1.4 + 0.04);
    if (this.labels.length > 0) {
      const widest = Math.max(...this.labels.map(({text}) => text.length)) * LETTER * POINTER_SIZE + 0.16;
      if (columns) {
        free.left += Math.min(width * MOST_FOR_WORDS, widest);
        if (this.labels.length > 1) free.right -= Math.min(width * MOST_FOR_WORDS, widest);
      } else {
        const lines = Math.ceil(this.labels.length / 2) * POINTER_SIZE * 1.5 + 0.14;
        free.bottom += lines;
        if (this.labels.length > 1) free.top -= lines;
      }
    }
    return free;
  }

  /** The names of parts stand where they take away the least room: beside a high scene, and above and below a wide one. */
  get hasColumns(): boolean {
    return this.columns;
  }

  private lookAt(moments: ReturnType<Scene['contents']>[], columns = this.columns): View {
    const {width, height} = this.stage, free = this.free(columns), wide = free.right - free.left, high = free.top - free.bottom;
    let view: View = {zoom: 1, x: 0, y: 0};
    const edge = (value: number, limit: number) => value > limit + LEAVES_THE_STAGE && value < limit * 2.5 && this.placesAreWritten ? limit : value;
    const side = (value: number, limit: number) => Math.sign(value) * edge(Math.abs(value), limit);
    // The words need less room the closer the camera is, so the best place is found step by step.
    for (let round = 0; round < 4; round++) {
      const areaOf = ({x, y, left, right, up, down}: Words) => ({left: x - left / view.zoom, right: x + right / view.zoom, top: y + up / view.zoom, bottom: y - down / view.zoom});
      const box = around(moments.flatMap(({box, words}) => [box, ...words.map(areaOf)]));
      const steady = around(moments.flatMap(one => [one.steady, ...one.words.filter(({calm}) => calm).map(areaOf)]));
      if (!(box.right > box.left)) return view;
      const left = Math.min(side(box.left, width), steady.left), right = Math.max(side(box.right, width), steady.right);
      const top = Math.max(side(box.top, height), steady.top), bottom = Math.min(side(box.bottom, height), steady.bottom);
      const zoom = Math.max(FARTHEST, Math.min(CLOSEST, (wide * USED) / (right - left), (high * USED) / (top - bottom)));
      view = {zoom, x: (free.left + free.right) / 2 - ((left + right) / 2) * zoom, y: (free.top + free.bottom) / 2 - ((top + bottom) / 2) * zoom};
    }
    return view;
  }

  /** Only who writes numbers can send something off the stage on purpose. */
  private get placesAreWritten(): boolean {
    return this.things.some(({states}) => states.some(({x, y, at}) => !at && (x || y)));
  }
}
