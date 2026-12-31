import type {Point} from '../scene/layout.ts';

/** A person of liquid, as the director describes it. */
export interface Figure {
  who: string;
  mood: string;
  pose: string;
  /** "left", "right", "front", "nowhere" with closed eyes, or the name of a thing. */
  looks: string;
  wears: string | null;
}

/**
 * How the person is at one moment. Everything is a number, so one posture can flow into any other one. Points are x, y and
 * z (toward the viewer), first for the limb on the left of the picture and then for the one on the right.
 */
export interface Posture {
  /** Where the face is turned: to the side and up. */
  face: number[];
  /** How much lower the hips are, how far the upper body leans, how round the belly is, how high it jumps, and 1 if it lies. */
  body: number[];
  elbows: number[];
  hands: number[];
  fingers: number[];
  knees: number[];
  feet: number[];
  /** To which side the feet point. */
  toes: number[];
  /** Half width, half height, how far they are closed, and how much a closed eye is tilted. */
  eyes: number[];
  /** Height at the nose, height outside, thickness. */
  brows: number[];
  /** Height, half width, how much lower its middle is, half width and half height of the opening, and how much of it the upper lip covers. */
  mouth: number[];
  cheeks: number[];
  tears: number[];
}

/** One round part of the body, from one point to another. */
export interface Bone {
  from: [number, number, number];
  to: [number, number, number];
  radius: [number, number];
  /** Height compared with width, for flat round parts, and how it is turned. */
  stretch: number;
  turn: number;
  /** How much thicker it is in the middle. */
  bulge?: number;
  /** Null is the liquid itself. */
  color: number | null;
}

/** Something flat on the face. */
export interface FaceMark extends Bone {
  /** From 0 to 1. */
  shown: number;
  raised: number;
}

export interface Bones {
  /** From back to front. The face lies on the part with the number "head". */
  parts: Bone[];
  head: number;
  marks: FaceMark[];
}

interface Size {
  head: number;
  headY: number;
  hip: number;
  shoulder: number;
}

const FLOOR = -0.9;
/** The foot joint is a little above the floor. */
const ANKLE = FLOOR + 0.05;
/** An arm of liquid can reach a little farther than a real one. */
const ARM = 0.62;
const DARK = 0x2b3040, RED = 0xd9566b, PINK = 0xf7a8bd, TEAR = 0x5aa9f0;
const TAU = Math.PI * 2;

const sizeOf = (who: string): Size => {
  const [head, headY, hip] = who === 'adult' ? [0.26, 0.70, -0.18] : who === 'baby' ? [0.42, 0.36, -0.52] : [0.35, 0.52, -0.36];
  return {head, headY, hip, shoulder: headY - head * 1.1};
};
const clamp = (value: number, least: number, most: number) => Math.max(least, Math.min(most, value));
const smooth = (from: number, to: number, value: number) => {
  const part = clamp((value - from) / (to - from), 0, 1);
  return part * part * (3 - 2 * part);
};
/** Rises from 0 to 1 and falls back again. */
const bump = (from: number, to: number, value: number) => value <= from || value >= to ? 0 : Math.sin(((value - from) / (to - from)) * Math.PI);

export function between(a: Posture, b: Posture, part: number): Posture {
  return Object.fromEntries((Object.keys(a) as (keyof Posture)[]).map(name => [name, a[name].map((value, i) => value + (b[name][i] - value) * part)])) as unknown as Posture;
}

/** What the face shows. */
function feeling(mood: string): Pick<Posture, 'eyes' | 'brows' | 'mouth' | 'cheeks' | 'tears'> {
  const calm = {eyes: [0.125, 0.155, 0, 0], brows: [0.4, 0.4, 0], mouth: [-0.36, 0.17, -0.08, 0, 0, 0], cheeks: [1], tears: [0]};
  switch (mood) {
    case 'happy': return {...calm, mouth: [-0.36, 0.2, -0.08, 0.24, 0.15, 1]};
    case 'sad': return {...calm, brows: [0.44, 0.32, 0.034], mouth: [-0.46, 0.17, 0.1, 0, 0, 0], cheeks: [0], tears: [1]};
    case 'angry': return {...calm, brows: [0.26, 0.42, 0.042], mouth: [-0.42, 0.17, 0.05, 0, 0, 0], cheeks: [0]};
    case 'scared': return {eyes: [0.155, 0.185, 0, 0], brows: [0.46, 0.34, 0.034], mouth: [-0.4, 0.1, 0, 0.15, 0.1, 0], cheeks: [0], tears: [0]};
    case 'surprised': return {eyes: [0.155, 0.185, 0, 0], brows: [0.56, 0.53, 0.034], mouth: [-0.4, 0.1, 0, 0.11, 0.15, 0], cheeks: [0], tears: [0]};
    case 'tired': return {...calm, eyes: [0.125, 0.155, 0.85, 0], mouth: [-0.4, 0.11, 0.02, 0, 0, 0], cheeks: [0]};
    case 'hurt': return {eyes: [0.125, 0.155, 1, 0.09], brows: [0.44, 0.32, 0.034], mouth: [-0.44, 0.17, 0.1, 0, 0, 0], cheeks: [0], tears: [1]};
    default: return calm;
  }
}

/**
 * The person at a certain second.
 *
 * @param target the point at which it looks and for which its hands reach, in the measure of the figure, or null
 */
export function posture({who, mood, pose, looks}: Figure, seconds: number, target: Point | null): Posture {
  const {head, headY, hip, shoulder} = sizeOf(who), t = seconds;
  const side = target ? (target.x < 0 ? -1 : 1) : looks === 'left' ? -1 : 1, front = side > 0 ? 1 : 0;
  const face = target ? [clamp((target.x) * 0.3, -0.3, 0.3), clamp((target.y - headY) * 0.18, -0.14, 0.16)] : [looks === 'front' || looks === 'nowhere' ? 0 : side * 0.15, 0];
  const result: Posture = {
    ...structuredClone(feeling(mood)), face, body: [0, 0, 1 + 0.018 * Math.sin(t * 1.7), 0, 0],
    elbows: [-0.33, shoulder - 0.2, 0, 0.33, shoulder - 0.2, 0], hands: [-0.35, shoulder - 0.4, 0.05, 0.35, shoulder - 0.4, 0.05], fingers: [0, 0],
    knees: [-0.13, (hip + FLOOR) / 2, 0, 0.13, (hip + FLOOR) / 2, 0], feet: [-0.14, ANKLE, 0, 0.14, ANKLE, 0], toes: [0, 0],
  };
  const put = (list: number[], limb: number, x: number, y: number, z: number) => { list[limb * 3] = x; list[limb * 3 + 1] = y; list[limb * 3 + 2] = z; };
  /** The sides are counted outward from the body, so both arms can be described in the same way. */
  const arm = (limb: number, elbowX: number, elbowY: number, elbowZ: number, handX: number, handY: number, handZ: number) => {
    const s = limb === 1 ? 1 : -1;
    put(result.elbows, limb, s * elbowX, shoulder + elbowY, elbowZ);
    put(result.hands, limb, s * handX, shoulder + handY, handZ);
  };
  /** The hand goes to a point, as far as the arm reaches, and the elbow hangs down a little. */
  const reach = (limb: number, point: Point, z: number) => {
    const s = limb === 1 ? 1 : -1, x = s * 0.2, dx = point.x - x, dy = point.y - shoulder, far = Math.max(0.05, Math.hypot(dx, dy)), part = Math.min(1, ARM / far);
    const hx = x + dx * part, hy = shoulder + dy * part, bend = Math.sqrt(Math.max(0.0016, 0.24 ** 2 - ((far * part) / 2) ** 2)) * 0.8;
    put(result.elbows, limb, (x + hx) / 2 + s * bend * 0.4, (shoulder + hy) / 2 - bend, z * 0.6);
    put(result.hands, limb, hx, hy, z);
  };
  const mouth: Point = {x: face[0] * head * 0.6, y: headY - head * 0.42}, ahead = (x: number, y: number): Point => target ?? {x: side * x, y: shoulder + y};
  const opens = (part: number) => {
    const [, , , wide, high, lip] = result.mouth;
    result.mouth.splice(3, 3, wide + (0.19 - wide) * part, high + (0.25 - high) * part, lip * (1 - part));
  };

  switch (pose) {
    case 'walks': case 'runs': {
      const runs = pose === 'runs', swing = runs ? 0.8 : 0.48, bend = runs ? 1.45 : 0.75, base = runs ? 0.3 : 0.06, long = (hip - ANKLE) / 2;
      const phase = (t * TAU) / (runs ? 0.62 : 1.1), legs = [0, 1].map(limb => {
        const own = phase + (limb === front ? 0 : Math.PI), thigh = swing * Math.sin(own), shin = thigh - base - bend * Math.max(0, Math.cos(own));
        const knee = [side * long * Math.sin(thigh), -long * Math.cos(thigh)];
        return {own, knee, foot: [knee[0] + side * long * Math.sin(shin), knee[1] - long * Math.cos(shin)]};
      });
      // One foot is always on the floor, only who runs flies a little.
      const sink = hip + Math.min(...legs.map(({foot}) => foot[1])) - ANKLE, fly = runs ? 0.05 * Math.abs(Math.sin(phase)) : 0;
      result.body = [sink, side * (runs ? 0.2 : 0.05), result.body[2], fly, 0];
      result.face[0] = side * 0.27;
      legs.forEach(({own, knee, foot}, limb) => {
        // Who looks to the right shows the shoulder on the left.
        const s = limb === 1 ? 1 : -1, isNear = limb !== front, near = isNear ? 0.08 : -0.03;
        put(result.knees, limb, s * 0.05 + knee[0], hip - sink + knee[1], near + 0.05);
        put(result.feet, limb, s * 0.05 + foot[0], hip - sink + foot[1], near);
        result.toes[limb] = side;
        const angle = -swing * 0.95 * Math.sin(own), fore = angle + (runs ? 1.45 : 0.45), ex = s * 0.24 + side * 0.2 * Math.sin(angle), hx = ex + side * 0.21 * Math.sin(fore);
        const before = (x: number) => isNear ? 0.06 + 0.24 * (1 - smooth(0.2, 0.4, Math.abs(x))) : -0.06;
        put(result.elbows, limb, ex, shoulder - 0.2 * Math.cos(angle), before(ex));
        put(result.hands, limb, hx, shoulder - 0.2 * Math.cos(angle) - 0.21 * Math.cos(fore), before(hx));
      });
      break;
    }
    case 'jumps': {
      const p = (t / 1.15) % 1, crouch = bump(-0.02, 0.27, p) + 0.8 * bump(0.76, 1, p), air = bump(0.25, 0.78, p), up = smooth(0.12, 0.35, p) * (1 - smooth(0.62, 0.85, p));
      result.body = [0.15 * crouch, 0, 1, 0.34 * air, 0];
      for (const limb of [0, 1]) {
        const s = limb === 1 ? 1 : -1;
        put(result.knees, limb, s * (0.13 + 0.12 * crouch + 0.05 * air), (hip + FLOOR) / 2 - 0.03 * crouch + 0.06 * air, 0.1 * crouch);
        put(result.feet, limb, s * (0.14 + 0.06 * air), ANKLE + 0.1 * air, 0);
        arm(limb, 0.33 + 0.1 * up, -0.2 + 0.24 * up, 0, 0.35 + 0.13 * up, -0.4 + 0.85 * up, 0.05);
      }
      break;
    }
    case 'cheers':
      result.body[3] = 0.05 * Math.abs(Math.sin(t * 5));
      for (const limb of [0, 1]) arm(limb, 0.42, 0.08, 0, 0.46 + 0.07 * Math.sin(t * 10 + limb * 2), 0.46, 0.05);
      break;
    case 'claps':
      for (const limb of [0, 1]) arm(limb, 0.38, -0.2, 0.12, 0.05 + 0.13 * (0.5 + 0.5 * Math.cos(t * 13)), -0.12, 0.36);
      break;
    case 'waves': {
      const angle = 0.35 + 0.42 * Math.sin(t * 7);
      arm(front, 0.43, -0.03, 0.05, 0.43 + 0.4 * Math.sin(angle), -0.03 + 0.4 * Math.cos(angle), 0.1);
      break;
    }
    case 'points':
      reach(front, ahead(0.8 + 0.02 * Math.sin(t * 3), 0.03), 0.12);
      result.fingers[front] = 1;
      break;
    case 'reaches':
      for (const limb of [0, 1]) {
        const goal = ahead(0.75, -0.04), apart = limb === front ? 0.05 : -0.05;
        reach(limb, {x: goal.x, y: goal.y + apart + 0.015 * Math.sin(t * 2.6 + limb)}, limb === front ? 0.22 : 0.34);
      }
      break;
    case 'holds':
      for (const limb of [0, 1]) {
        const s = limb === 1 ? 1 : -1, goal = target ?? {x: 0, y: shoulder - 0.27};
        reach(limb, {x: goal.x + s * 0.11, y: goal.y}, 0.36);
      }
      break;
    case 'pushes': {
      const goal = ahead(0.55, -0.12), press = 0.02 * Math.sin(t * 4);
      result.body[1] = side * 0.22;
      for (const limb of [0, 1]) {
        reach(limb, {x: goal.x + side * press - side * 0.12, y: goal.y + (limb === front ? 0.06 : -0.08)}, limb === front ? 0.14 : 0.3);
        put(result.feet, limb, side * (limb === front ? 0.16 : -0.42), ANKLE, 0);
        put(result.knees, limb, side * (limb === front ? 0.24 : -0.18), (hip + FLOOR) / 2, 0.05);
        result.toes[limb] = side;
      }
      break;
    }
    case 'eats': {
      const p = (t / 2.2) % 1, near = smooth(0.05, 0.3, p) * (1 - smooth(0.42, 0.65, p)), from = target ?? {x: side * 0.34, y: shoulder - 0.3};
      reach(front, {x: from.x + (mouth.x + side * 0.05 - from.x) * near, y: from.y + (mouth.y - 0.05 - from.y) * near}, 0.36);
      opens(Math.max(near * 0.8, p > 0.5 ? 0.35 * Math.abs(Math.sin(t * 9)) : 0));
      break;
    }
    case 'speaks': {
      const loud = Math.abs(Math.sin(t * 8.5) * Math.cos(t * 3.1));
      opens(0.2 + 0.7 * loud);
      arm(front, 0.4, -0.2, 0.14, 0.42 + 0.05 * Math.sin(t * 2.3), -0.08 + 0.05 * Math.sin(t * 3.7), 0.24);
      break;
    }
    case 'breathes': {
      const full = 0.5 - 0.5 * Math.cos((t * TAU) / 3.6), out = Math.max(0, -Math.sin((t * TAU) / 3.6));
      result.body[2] = 1 + 0.3 * full;
      for (const limb of [0, 1]) arm(limb, 0.34 + 0.05 * full, -0.19 + 0.03 * full, 0, 0.37 + 0.06 * full, -0.39 + 0.04 * full, 0.05);
      opens(0.45 * out);
      break;
    }
    case 'yawns': {
      const p = (t / 4.4) % 1, wide = smooth(0, 0.16, p) * (1 - smooth(0.6, 0.78, p));
      const other = 1 - front, sideOf = (limb: number) => (limb === 1 ? 1 : -1);
      reach(front, {x: sideOf(front) * (0.35 - 0.17 * wide), y: shoulder - 0.4 + (mouth.y - 0.03 - shoulder + 0.4) * wide}, 0.05 + 0.33 * wide);
      arm(other, 0.33 + 0.15 * wide, -0.2 + 0.36 * wide, 0, 0.35 + 0.15 * wide, -0.4 + 0.92 * wide, 0.05);
      result.body[2] = 1 + 0.12 * wide;
      result.face[1] = 0.05 * wide;
      opens(wide);
      result.eyes[2] = Math.max(result.eyes[2], wide);
      break;
    }
    case 'covers face':
      put(result.elbows, front, side * 0.44, headY - head * 0.35, 0.3);
      put(result.hands, front, -side * 0.26, headY - head * 0.42, 0.46);
      result.eyes[2] = 1;
      break;
    case 'sits':
      for (const limb of [0, 1]) {
        const s = limb === 1 ? 1 : -1;
        put(result.knees, limb, s * 0.25, hip - 0.06, 0.34);
        put(result.feet, limb, s * 0.25, FLOOR + 0.12, 0.34);
        arm(limb, 0.34, -0.18, 0.1, 0.26, hip + 0.06 - shoulder, 0.36);
      }
      break;
    case 'lies': case 'sleeps':
      result.body[4] = 1;
      if (pose === 'sleeps') {
        result.eyes[2] = 1;
        result.body[2] = 1.06 + 0.09 * Math.sin(t * 1.5);
        opens(0.12 + 0.1 * Math.sin(t * 1.5));
      }
      break;
    default:
  }
  if (looks === 'nowhere') result.eyes[2] = 1;
  // Everybody blinks from time to time.
  const blink = (t + 1.3) % 3.9;
  result.eyes[2] = Math.max(result.eyes[2], bump(0, 0.17, blink));
  return result;
}

const darker = (color: number) => ((Math.round((color >> 16 & 255) * 0.62) << 16) | (Math.round((color >> 8 & 255) * 0.62) << 8) | Math.round((color & 255) * 0.66));

/** Turns everything around the middle, for somebody who lies. */
function laid<T extends Bone>(bone: T, part: number): T {
  if (part < 0.001) return bone;
  const angle = part * Math.PI / 2, c = Math.cos(angle), s = Math.sin(angle);
  const turned = ([x, y, z]: [number, number, number]): [number, number, number] => [x * c - y * s, x * s + y * c, z];
  return {...bone, from: turned(bone.from), to: turned(bone.to), turn: bone.turn + angle};
}

/** All parts of the body, from back to front. */
export function bones({who, wears}: {who: string; wears: number | null}, {face, body, elbows, hands, fingers, knees, feet, toes, eyes, brows, mouth, cheeks, tears}: Posture): Bones {
  const size = sizeOf(who), {head} = size, [sink, lean, belly, , lying] = body, parts: Bone[] = [], marks: FaceMark[] = [];
  const hip = size.hip - sink, shoulder = size.shoulder - sink, headY = size.headY - sink, top = headY - head * 0.8;
  const clothes = wears ?? (who === 'adult' ? 0x4fae86 : who === 'baby' ? 0xffd44b : 0x5b8def);
  // The upper body leans, the legs do not.
  const at = (x: number, y: number, z: number): [number, number, number] => [x + lean * Math.max(0, y - hip), y, z];
  const bone = (from: Bone['from'], to: Bone['to'], radius: [number, number], color: number | null) => { parts.push({from, to, radius, stretch: 1, turn: 0, color}); };
  const disc = (from: Bone['from'], wide: number, high: number, color: number | null) => { parts.push({from, to: from, radius: [wide, wide], stretch: high / wide, turn: 0, color}); };
  const point = (list: number[], limb: number, down = 0): [number, number, number] => [list[limb * 3], list[limb * 3 + 1] - down, list[limb * 3 + 2]];
  // Who sits has the legs in front of the belly.
  const legs = () => [0, 1].forEach(limb => {
    const s = limb === 1 ? 1 : -1, knee = point(knees, limb), foot = point(feet, limb);
    bone(knee, foot, [0.09, 0.083], null);
    bone([s * 0.11, hip, Math.max(0, knee[2] - 0.05)], knee, [0.115, 0.106], darker(clothes));
    disc([foot[0] + toes[limb] * 0.06 + s * 0.02 * (1 - Math.abs(toes[limb])), foot[1] - 0.05, foot[2] + 0.08], 0.11 + 0.04 * Math.abs(toes[limb]), 0.07, null);
  });
  const wide = who === 'adult' ? 0.21 : 0.23, sits = knees[2] > 0.2;
  if (!sits) legs();
  disc([0, hip + 0.02, 0], wide * 0.95, 0.16, darker(clothes));
  parts.push({from: at(0, hip + 0.19, 0), to: at(0, top - 0.06, 0), radius: [wide * belly, 0.135], bulge: 0.028, stretch: 1, turn: 0, color: clothes});
  if (sits) legs();
  // A small curl, like a drop that has just come out of the liquid.
  const curl = clamp(face[0] / 0.15, -1, 1) * head * 0.28;
  bone(at(0, headY + head * 0.8, 0), at(curl, headY + head * 1.18, 0), [head * 0.26, head * 0.05], null);
  for (const s of [-1, 1]) disc(at(s * head * 0.97 - face[0] * head * 0.2, headY - head * 0.05, 0), head * 0.16, head * 0.2, null);
  const number = parts.length, [hx] = at(0, headY, 0);
  disc([hx, headY, 0], head, head * 0.95, null);
  for (const limb of [0, 1]) {
    const from = at((limb === 1 ? 1 : -1) * 0.2, shoulder, 0), elbow = at(...point(elbows, limb, sink)), hand = at(...point(hands, limb, sink));
    const sleeve = from.map((value, i) => value + (elbow[i] - value) * 0.7) as [number, number, number];
    bone(sleeve, elbow, [0.066, 0.067], null);
    bone(elbow, hand, [0.068, 0.058], null);
    bone(from, sleeve, [0.085, 0.082], clothes);
    if (fingers[limb] > 0.01) {
      const dx = hand[0] - elbow[0], dy = hand[1] - elbow[1], far = Math.hypot(dx, dy) || 1, long = 0.17 * fingers[limb];
      bone(hand, [hand[0] + (dx / far) * long, hand[1] + (dy / far) * long, hand[2]], [0.038, 0.03], null);
    }
    disc(hand, 0.088, 0.088, null);
  }

  // ---- The face. From -1 to 1 it goes from ear to ear and from the chin to the hair.
  const mark = (x1: number, y1: number, x2: number, y2: number, thick: number, high: number, color: number | null, shown: number, raised = 0) => {
    if (shown < 0.01 || thick < 0.002) return;
    const on = (x: number, y: number): [number, number, number] => [hx + x * head, headY + y * head * 0.95, 0];
    marks.push({from: on(x1, y1), to: on(x2, y2), radius: [thick * head, thick * head], stretch: high / thick, turn: 0, color, shown, raised: raised * head});
  };
  const spot = (x: number, y: number, wideness: number, height: number, color: number | null, shown: number, raised = 0) =>
    mark(x, y, x, y, wideness * Math.sqrt(Math.max(0.3, 1 - x * x)), height, color, shown, raised);
  const [turn, up] = face, open = 1 - eyes[2], isShut = smooth(0.62, 0.8, eyes[2]);
  for (const s of [-1, 1]) {
    const x = s * 0.4 + turn, y = 0.1 + up;
    spot(x, y, eyes[0], Math.max(0.03, eyes[1] * open), DARK, 1 - isShut, 0.05);
    spot(x + 0.04, y + 0.06 * open, 0.045, 0.05, 0xffffff, open > 0.6 ? 1 : 0, 0.02);
    mark(x - 0.13, y - 0.04 - eyes[3] * s, x + 0.13, y - 0.04 + eyes[3] * s, 0.04, 0.04, DARK, isShut);
    mark(x - s * 0.13, brows[0] + up, x + s * 0.14, brows[1] + up, brows[2], brows[2], DARK, smooth(0, 0.02, brows[2]));
    spot(x + s * 0.15, -0.17 + up, 0.12, 0.08, PINK, cheeks[0] * 0.9);
  }
  spot(turn * 1.35, -0.08 + up, 0.085, 0.075, null, 1, 0.09);
  const [middle, half, lower, wideOpen, highOpen, lip] = mouth, opened = smooth(0.02, 0.07, highOpen), y = middle + up;
  mark(turn - half, y, turn, y + lower, 0.038, 0.038, DARK, 1 - opened);
  mark(turn, y + lower, turn + half, y, 0.038, 0.038, DARK, 1 - opened);
  spot(turn, y, wideOpen, highOpen, RED, opened);
  spot(turn, y + highOpen * 0.75, wideOpen * 1.15, highOpen * 0.62, null, lip * opened);
  spot(turn + 0.46 * (turn < 0 ? -1 : 1), -0.16 + up, 0.065, 0.1, TEAR, tears[0], 0.05);

  return {parts: parts.map(part => laid(part, lying)), head: number, marks: marks.map(one => laid(one, lying))};
}

/** The named points of the body: what labels, links and other things can hold on to. */
export function points({who}: {who: string}, {face, body, elbows, hands, knees, feet, mouth}: Posture): Record<string, Point> {
  const {head, ...size} = sizeOf(who), [sink, lean, , , lying] = body, headY = size.headY - sink, hip = size.hip - sink, front = face[0] < 0 ? 0 : 1, back = 1 - front, s = front === 1 ? 1 : -1;
  const of = (list: number[], limb: number, down = 0): Point => ({x: list[limb * 3], y: list[limb * 3 + 1] - down}), on = (x: number, y: number): Point => ({x: x * head, y: headY + y * head * 0.95});
  const found: Record<string, Point> = {
    head: on(0, 0.55), eye: on(s * 0.4 + face[0], 0.1 + face[1]), nose: on(face[0] * 1.35, -0.08 + face[1]), mouth: on(face[0], mouth[0] + face[1]), ear: on(s * 0.97, -0.05),
    belly: {x: 0, y: hip + 0.18}, arm: of(elbows, front, sink), hand: of(hands, front, sink), 'other hand': of(hands, back, sink), leg: of(knees, front), foot: of(feet, front),
  };
  const angle = lying * Math.PI / 2, c = Math.cos(angle), n = Math.sin(angle);
  return Object.fromEntries(Object.entries(found).map(([name, {x, y}]) => {
    const px = x + lean * Math.max(0, y - hip);
    return [name, {x: px * c - y * n, y: px * n + y * c}];
  }));
}

/** How far the body reaches from its middle. Raised arms count as well. */
export function reachOf({parts}: Bones): {right: number; left: number; top: number; bottom: number} {
  const reach = {right: 0, left: 0, top: 0, bottom: 0};
  for (const {from, to, radius, stretch, turn} of parts) {
    const lies = Math.abs(Math.sin(turn)) > 0.7;
    [from, to].forEach(([x, y], i) => {
      const wide = radius[i] * (lies ? stretch : 1), high = radius[i] * (lies ? 1 : stretch);
      reach.right = Math.max(reach.right, x + wide);
      reach.left = Math.max(reach.left, wide - x);
      reach.top = Math.max(reach.top, y + high);
      reach.bottom = Math.max(reach.bottom, high - y);
    });
  }
  return reach;
}
