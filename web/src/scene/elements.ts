import type {Figure} from '../avatar/skeleton';
import type {Step} from './calculation';

/** What a scene is made of. The server writes it, see SceneElement.java. */

export interface Motion {
  steps: Step[];
}

export interface Timing {
  /** It appears when the assistant says one of these words. */
  words: string[];
  /** It waits until this one has arrived, or until these two touch. */
  once: string[];
  after: number | null;
  until: number | null;
}

export type Where = 'above' | 'below' | 'left of' | 'right of' | 'on' | 'in' | 'in front of' | 'behind' | 'around';
export type Layout = 'row' | 'column' | 'grid' | 'circle' | 'pile' | 'scattered';

/** "of" is the name of a thing, a layer or a part. Without it, x/y is a point of the stage. "where" can also be the name of a point of "of". */
export interface Place {
  where: string | null;
  of: string | null;
  x: number;
  y: number;
}

/** Of which liquid something is made. Without a color it is white, and without "liquid" it is thick as cream. */
export interface Paint {
  color: string | null;
  liquid: string | null;
}

export interface Behavior {
  kinds: string[];
  around: string | null;
  speed: number;
}

/** A named point of a form. With a number above 0 it is the middle of a part or a layer. The body reaches from -1 to 1. */
export interface Spot {
  name: string;
  number: number;
  liquid: string | null;
  x: number;
  y: number;
}

export interface ThingElement {
  kind: 'thing';
  name: string;
  /** Empty for a person, because the page draws it. */
  address: string;
  figure: Figure | null;
  spots: Spot[];
  at: Place | null;
  /** Null: the page finds a place. */
  x: Motion | null;
  y: Motion | null;
  size: Motion | null;
  /** Its length in reality, if there is no size. */
  real: number | null;
  turn: Motion;
  paint: Paint;
  copies: number;
  layout: Layout | null;
  each: boolean;
  does: Behavior | null;
  shines: boolean;
  label: string | null;
  timing: Timing;
  melt: boolean;
  rough: boolean;
  way: {via: Place[]; seconds: number};
  /** A clear vessel with liquid in it. */
  filling: {level: Motion; color: string | null} | null;
  /** The lens in which it is seen. */
  lens: string | null;
  /** The point that stays at its place while it turns. Null is its middle. */
  pivot: string | null;
}

/** It always reaches from one point to another. */
export interface LinkElement {
  kind: 'link';
  name: string;
  from: Place;
  to: Place;
  type: string;
  size: number;
  paint: Paint;
  label: string | null;
  lens: string | null;
  timing: Timing;
}

export interface LensElement {
  kind: 'lens';
  name: string;
  of: Place | null;
  at: Place | null;
  x: Motion | null;
  y: Motion | null;
  size: Motion;
  label: string | null;
  timing: Timing;
}

export interface GroupElement {
  kind: 'group';
  name: string;
  members: string[];
  x: Motion;
  y: Motion;
  turn: Motion;
  size: Motion;
  layout: Layout | null;
  does: Behavior | null;
  timing: Timing;
}

export interface StreamElement {
  kind: 'stream';
  name: string;
  from: Place;
  to: Place;
  via: Place[];
  address: string;
  size: number;
  amount: number;
  width: number;
  speed: number;
  pipe: boolean;
  /** Which part of "to" becomes full by it. */
  pours: number;
  label: string | null;
  /** The lens in which it happens. Then points without a name are places in this lens. */
  lens: string | null;
  paint: Paint;
  timing: Timing;
}

export interface TextElement {
  kind: 'text';
  texts: string[];
  at: Place | null;
  layout: Layout | null;
  x: Motion | null;
  y: Motion | null;
  size: Motion;
  color: string | null;
  timing: Timing;
}

export type SceneElement =
  | ThingElement
  | GroupElement
  | StreamElement
  | LinkElement
  | LensElement
  | TextElement
  | {kind: 'opened'; thing: string; address: string; spots: Spot[]; layers: {name: string; timing: Timing}[]}
  | {kind: 'label'; text: string; of: Place; color: string | null; timing: Timing}
  | {kind: 'arrow'; start: Place; end: Place; via: Place[]; label: string | null; flow: boolean; color: string | null; lens: string | null; timing: Timing}
  | {kind: 'items'; title: string | null; items: string[]; numbered: boolean; timing: Timing}
  | {kind: 'camera'; of: Place | null; zoom: number; timing: Timing}
  | {kind: 'length'; seconds: number};
