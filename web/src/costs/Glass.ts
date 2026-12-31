import {ROOM} from '../avatar/shaders';
import {LiquidCanvas} from './LiquidCanvas';
import {COLUMNS, Surface} from './Surface';

const MOST_LAYERS = 5;
const MOST_DROPS = 18;
const MOST_RINGS = 4;
/** The inside of the glass, and the height of its opening. The outside has the radius 1. */
const INNER = 0.945;
const OPENING = 0.80;
/** When it is full, the liquid stands so high. */
const FULL = 0.60;
/** Everything is seen a little from above. */
const TILT = 0.17;
const GRAVITY = 11;
const START = 1.12;
const HANGS = 0.10;
/** Pouring takes about so many seconds, no matter how much it is. */
const POURING = 1.55;
/** Half of the visible area, and its middle. There has to be room for the drops above the glass. */
const REACH = 1.24;
const MIDDLE = 0.12;

const FRAGMENT = `#version 300 es
precision highp float;
in vec2 uv;
out vec4 result;
uniform vec3 wall;
uniform float time;
uniform vec2 reach;
uniform float unit;
uniform float waves[${COLUMNS}];
uniform vec4 layers[${MOST_LAYERS}];   // color, and the height of its upper side
uniform int count;
uniform vec4 drops[${MOST_DROPS}];     // x, y, radius, how long it is drawn out
uniform vec3 dropColors[${MOST_DROPS}];
uniform vec4 rings[${MOST_RINGS}];     // x, age, strength
uniform float marks;                   // the lines on the glass that show a quarter, a half, three quarters
uniform vec3 levels;                   // their heights
${ROOM}

float waveAt(float x) {
  // Four neighbors with soft weights, or every column could be seen.
  float at = clamp((x + 1.0) * 0.5, 0.0, 1.0) * ${COLUMNS - 1}.0, f = fract(at), g = 1.0 - f;
  int i = int(at), last = ${COLUMNS - 1};
  return (waves[max(i - 1, 0)] * g * g * g + waves[i] * (4.0 - 6.0 * f * f + 3.0 * f * f * f) + waves[min(i + 1, last)] * (1.0 + 3.0 * f + 3.0 * f * f - 3.0 * f * f * f)
    + waves[min(i + 2, last)] * f * f * f) / 6.0;
}
/** How far the edge of a level circle comes forward here, as a part of its width. */
float round_(float x, float half_) { return sqrt(max(0.0, 1.0 - (x * x) / (half_ * half_))); }
float halfAt(float y) { return sqrt(max(0.0004, ${INNER * INNER} - y * y)); }

/** White porcelain light, as on the avatar. */
vec3 lit(vec3 glaze, vec3 n) {
  float direct = smoothstep(-0.45, 1.0, dot(n, normalize(vec3(-0.46, 0.64, 0.62))));
  vec3 sky = mix(vec3(0.68), wall * 0.8 + 0.50, 0.40), bounce = wall * 1.05 + 0.24;
  return glaze * (mix(bounce, sky, smoothstep(-0.95, 0.75, n.y)) * 0.62 + vec3(1.0, 0.985, 0.955) * direct * 0.60);
}
vec3 wet(vec3 body, vec3 n, float strength) {
  float fresnel = 0.035 + 0.70 * pow(1.0 - clamp(n.z, 0.0, 1.0), 4.0);
  vec3 shine = room(reflect(vec3(0.0, 0.0, -1.0), n));
  return body + ((shine - body * 0.4) * fresnel + max(shine - 1.0, 0.0) * 0.34) * strength;
}

void main() {
  vec2 p = (uv * 2.0 - 1.0) * reach + vec2(0.0, ${MIDDLE});
  vec3 color = vec3(0.0);
  float opaque = 0.0;
  float far = length(p), mouth = sqrt(1.0 - ${OPENING * OPENING}), lip = mouth * ${TILT};
  float front = ${OPENING} - lip * round_(p.x, mouth), back = ${OPENING} + lip * round_(p.x, mouth);

  // The shadow on the wall behind it.
  vec2 s = p - vec2(0.13, -0.20);
  vec2 toEdge = smoothstep(vec2(0.0), vec2(0.12), min(uv, 1.0 - uv));
  float shadow = 0.42 * smoothstep(1.16, 0.80, length(s)) * smoothstep(1.0, 0.55, s.y) * toEdge.x * toEdge.y;
  opaque = shadow;

  float glass = smoothstep(unit, -unit, far - 1.0) * smoothstep(-unit, unit, (abs(p.x) < mouth ? back : ${OPENING}) - p.y);
  // Behind the liquid there is the far side of the glass.
  vec3 far_ = wall * 0.55 + 0.018 + 0.05 * smoothstep(0.5, 1.0, far);
  color = mix(color, far_ * 0.42, glass);
  opaque = mix(opaque, 0.42, glass);

  float top = count > 0 ? layers[count - 1].a : -1.0, inside = smoothstep(unit, -unit, far - ${INNER});
  if (count > 0 && top > -${INNER} + 0.004) {
    float wide = halfAt(top), deep = wide * ${TILT}, wave = waveAt(p.x / wide * 0.98) + 0.006 * sin(p.x * 7.0 + time * 1.7) + 0.004 * sin(p.x * 15.0 - time * 2.3);
    float bow = round_(p.x, wide), near = top - deep * bow + wave, rear = top + deep * bow + wave * 0.55;

    // Through the glass: the layers, one above the other.
    vec3 glaze = layers[0].rgb;
    for (int i = 1; i < ${MOST_LAYERS}; i++) {
      if (i >= count) break;
      float y = layers[i - 1].a, w = halfAt(y), thick = layers[i].a - y;
      float border = y - w * ${TILT} * round_(p.x, w) + wave * 0.45 + 0.010 * sin(p.x * 6.0 + time * 0.9 + float(i) * 1.9) + 0.006 * sin(p.x * 13.0 - time * 1.3 + float(i));
      glaze = mix(glaze, layers[i].rgb, smoothstep(-0.016, 0.016, p.y - border) * smoothstep(0.0, 0.01, thick));
    }
    vec3 n = normalize(vec3(p / ${INNER}, sqrt(max(0.02, 1.0 - dot(p, p) / ${INNER * INNER}))));
    // Light goes through the liquid, so it is much brighter than a stone would be, and it glows under its surface.
    vec3 body = lit(glaze, normalize(vec3(n.x * 0.62, n.y * 0.40 + 0.16, n.z)));
    body *= 0.97 + 0.12 * smoothstep(-0.9, 0.5, p.y) + 0.22 * exp(-pow((near - p.y) / 0.10, 2.0));
    body *= 1.0 - 0.34 * smoothstep(0.55, 1.0, far / ${INNER}) * smoothstep(-0.2, 0.9, dot(p, vec2(0.72, -0.70)));
    // Slow bright veils, as in milk that was just poured into something.
    float veil = sin(p.x * 5.0 + 2.2 * sin(p.y * 4.0 - time * 0.45) + time * 0.35) * sin(p.y * 6.5 + 1.7 * sin(p.x * 3.5 + time * 0.40));
    body *= 1.0 + 0.075 * veil;
    // Small bubbles rise and burst at the surface.
    for (int i = 0; i < 9; i++) {
      float number = float(i), way = fract(time * (0.07 + 0.013 * mod(number * 3.0, 5.0)) + number * 0.377), y = mix(-0.92, near - 0.01, way);
      vec2 q = p - vec2((fract(number * 0.618) * 1.5 - 0.75) * halfAt(y) + 0.018 * sin(time * 2.0 + number * 2.1), y);
      float size = (0.011 + 0.011 * fract(number * 0.371)) * smoothstep(0.0, 0.12, way), r = length(q) / max(size, 0.001);
      body += (smoothstep(1.25, 0.95, r) * smoothstep(0.55, 1.0, r) * 0.24 + smoothstep(0.42, 0.1, length(q / max(size, 0.001) - vec2(-0.35, 0.4))) * 0.7) * smoothstep(0.0, 0.05, top + 0.9);
    }
    float below = inside * smoothstep(unit, -unit, p.y - near);
    color = mix(color, body, below);
    opaque = mix(opaque, 1.0, below);

    // The surface itself. Rings run over it from where something has fallen in.
    float above = inside * smoothstep(-unit, unit, p.y - near) * smoothstep(unit, -unit, p.y - rear) * step(abs(p.x), wide);
    if (above > 0.0) {
      vec2 flat_ = vec2(p.x, (p.y - top - wave * 0.8) / ${TILT});
      vec2 slope = vec2((waveAt(p.x / wide + 0.03) - waveAt(p.x / wide - 0.03)) * 9.0, 0.0) + 0.05 * vec2(sin(flat_.x * 6.0 + flat_.y * 4.0 + time * 1.4), cos(flat_.y * 5.0 - time * 1.1));
      for (int i = 0; i < ${MOST_RINGS}; i++) {
        if (rings[i].z <= 0.0) continue;
        vec2 way = flat_ - vec2(rings[i].x, 0.0);
        float r = length(way), age = rings[i].y, front_ = age * 1.5;
        slope += way / max(r, 0.02) * sin((r - front_) * 26.0) * exp(-pow((r - front_) / 0.20, 2.0)) * rings[i].z * exp(-age * 2.4);
      }
      vec3 up = normalize(vec3(-slope.x * 0.9, 0.86 - 0.3 * slope.y, 0.50));
      vec3 pale = mix(layers[count - 1].rgb, vec3(1.0), 0.20);
      float away = clamp((p.y - near) / max(rear - near, 0.01), 0.0, 1.0);
      vec3 surface = lit(pale, up) * (1.13 - 0.24 * away);
      // The window is mirrored in it, long and trembling.
      vec2 pane = (vec2(p.x + 0.30 * wide, away - 0.52) + slope * vec2(0.16, 0.30)) / vec2(0.30 * wide, 0.26);
      float mirror = box(pane, vec2(1.0), 0.16) * (1.0 - 0.7 * box(pane, vec2(0.05, 2.0), 0.05)) * (1.0 - 0.7 * box(pane, vec2(2.0, 0.07), 0.06));
      surface += vec3(1.0, 0.99, 0.96) * (mirror * 0.36 + 0.26 * smoothstep(0.10, 0.45, dot(slope, vec2(-0.6, 0.8))));
      color = mix(color, surface, above);
      opaque = mix(opaque, 1.0, above);
    }
    // Where it touches the glass, the liquid climbs up a little and shines.
    float edge = inside * exp(-pow((p.y - near) / 0.013, 2.0)) * step(abs(p.x), wide);
    color += vec3(1.0) * edge * 0.42;
  }

  // Everything that is in the air. Drops flow together with each other, and with the surface when they reach it.
  float d = 9.0, weight = 0.0;
  vec3 tint = vec3(0.0);
  vec2 lean = vec2(0.0);
  for (int i = 0; i < ${MOST_DROPS}; i++) {
    vec4 drop = drops[i];
    if (drop.z <= 0.0) continue;
    vec2 q = p - drop.xy;
    // Round below, and above it gets thin like a thread.
    float long_ = drop.z * (1.0 + 1.9 * drop.w), t = clamp(q.y / long_, 0.0, 1.0), thin = mix(sqrt(1.0 - t * t), pow(1.0 - t, 1.6) + 0.55 * t * (1.0 - t), min(1.0, drop.w * 1.6));
    float own = q.y < 0.0 ? length(q) - drop.z : q.y > long_ ? length(q - vec2(0.0, long_)) : (abs(q.x) - drop.z * thin) * mix(1.0, 0.8, t);
    q.x /= max(0.12, thin);
    q.y = q.y > 0.0 ? drop.z * t * 0.75 : q.y;
    float k = 0.06, h = clamp(0.5 + 0.5 * (d - own) / k, 0.0, 1.0);
    d = mix(d, own, h) - k * h * (1.0 - h);
    float w = exp(-max(own, -0.02) * 40.0);
    tint += dropColors[i] * w;
    lean += q / drop.z * w;
    weight += w;
  }
  float seen = smoothstep(unit, -unit, d);
  if (count > 0) {
    float ground = p.y - top - waveAt(p.x) + 0.012, k = 0.07, h = clamp(0.5 + 0.5 * (ground - d) / k, 0.0, 1.0);
    float joined = mix(ground, d, h) - k * h * (1.0 - h);
    // Near the surface a neck is formed, and below it nothing can be seen any more.
    seen = max(seen, smoothstep(unit, -unit, joined) * smoothstep(0.07, 0.03, d)) * smoothstep(-0.03, 0.01, ground);
  }
  if (seen > 0.0 && weight > 0.0) {
    vec2 flat_ = clamp(lean / weight, -0.98, 0.98);
    vec3 n = normalize(vec3(flat_, sqrt(max(0.05, 1.0 - dot(flat_, flat_)))));
    vec3 drop = wet(lit(tint / weight, n), n, 1.0);
    color = mix(color, drop, seen);
    opaque = mix(opaque, 1.0, seen);
  }

  // The near side of the glass with its reflections.
  float nearGlass = smoothstep(unit, -unit, far - 1.0) * smoothstep(-unit, unit, (abs(p.x) < mouth ? front : ${OPENING}) - p.y);
  if (nearGlass > 0.0) {
    vec3 n = vec3(p, sqrt(max(0.0, 1.0 - far * far)));
    vec3 shine = room(reflect(vec3(0.0, 0.0, -1.0), n));
    float fresnel = 0.03 + 0.55 * pow(1.0 - n.z, 4.0), light = max(shine.g - 1.0, 0.0);
    // The wall of the glass is bright where it looks at the window, and once more on the other side, where the light leaves it.
    vec2 way = p / max(far, 0.001);
    float toWindow = pow(max(0.0, dot(way, normalize(vec2(-0.62, 0.78)))), 3.0), leaves = pow(max(0.0, dot(way, normalize(vec2(0.66, -0.75)))), 4.0);
    float inWall = smoothstep(${INNER - 0.012}, ${INNER + 0.004}, far), thread_ = exp(-pow((far - 0.988) / 0.010, 2.0)), inner = exp(-pow((far - ${INNER}) / 0.009, 2.0));
    float bright = thread_ * (0.20 + 0.85 * toWindow + 0.65 * leaves) + inner * (0.07 + 0.30 * toWindow + 0.42 * leaves) + inWall * (0.035 + 0.10 * leaves);
    float gleam = 0.16 * leaves * smoothstep(0.72, 0.93, far) * smoothstep(${INNER}, 0.90, far);
    color += (shine * fresnel * 0.55 + vec3(1.0, 0.99, 0.97) * (light * 0.40 + bright + gleam)) * nearGlass;
    opaque = max(opaque, min(1.0, opaque + (fresnel * 0.5 + light * 0.5 + bright + gleam) * nearGlass));
    for (int i = 0; i < 3; i++) {
      float y = levels[i], w = halfAt(y), curve = y - w * ${TILT} * round_(p.x, w), long_ = i == 1 ? 0.30 : 0.20;
      float line = smoothstep(0.010 + unit, 0.010 - unit, abs(p.y - curve)) * smoothstep(w * (0.86 - long_), w * (0.86 - long_) + 0.02, p.x) * smoothstep(w * 0.86, w * 0.86 - 0.02, p.x);
      color = mix(color, vec3(0.80, 0.86, 0.97), line * 0.62 * marks);
      opaque = max(opaque, line * 0.62 * marks);
    }
  }
  // The rim of the opening is a thick round thread of glass.
  vec2 rim = vec2(p.x / mouth, (p.y - ${OPENING}) / lip);
  float thread = abs(length(rim) - 1.0) * length(vec2(p.x, p.y - ${OPENING})) / max(length(rim), 0.001);
  float ring = smoothstep(0.024 + unit, 0.024 - unit, thread) * (p.y > ${OPENING} ? 1.0 - seen : 1.0);
  if (ring > 0.0) {
    float across = clamp(thread / 0.024, 0.0, 1.0);
    vec3 body = wall * 0.5 + vec3(0.12, 0.15, 0.22) * (1.0 - across * across) + vec3(1.0) * (pow(max(0.0, 1.0 - abs(rim.x + 0.50) * 2.2), 2.0) * 1.1 + pow(max(0.0, 1.0 - abs(rim.x - 0.72) * 4.0), 2.0) * 0.5) * (1.0 - across);
    float strong = 0.52 + 0.40 * clamp(body.g * 1.4, 0.0, 1.0);
    color = mix(color, body, ring * strong);
    opaque = max(opaque, ring * strong);
  }
  vec3 screen = toScreen(color / max(opaque, 1e-3)) * opaque;
  result = vec4(min(screen + (grain(uv * 900.0 + fract(time)) - 0.5) / 230.0 * opaque, vec3(opaque)), opaque);
}`;

/** The part of the inside that is below this height, seen from the front. */
const areaBelow = (y: number) => {
  const h = Math.max(-INNER, Math.min(INNER, y));
  return h * Math.sqrt(INNER * INNER - h * h) + INNER * INNER * (Math.asin(h / INNER) + Math.PI / 2);
};
const WHOLE = areaBelow(FULL);

/** @returns the height for a part between 0 and 1. In the round glass, the same amount is flatter in the middle than at the bottom */
export function levelOf(part: number): number {
  let low = -INNER, high = FULL;
  const wanted = Math.max(0, Math.min(1, part)) * WHOLE;
  for (let i = 0; i < 22; i++) {
    const y = (low + high) / 2;
    if (areaBelow(y) < wanted) low = y;
    else high = y;
  }
  return low;
}

interface Drop {
  layer: number;
  x: number;
  y: number;
  speedX: number;
  speedY: number;
  radius: number;
  /** What it adds to its layer. Splashes add nothing. */
  part: number;
  waits: number;
  /** It hangs above the glass and grows, until it is heavy enough. */
  hangs: number;
}

/** A round glass into which the costs of a day fall, one color for each purpose. */
export class Glass extends LiquidCanvas {
  private readonly surface = new Surface();
  /** How much of the glass each layer fills: what is there, what will be there, and what is still on its way. */
  private readonly now = new Float32Array(MOST_LAYERS);
  private readonly goal = new Float32Array(MOST_LAYERS);
  private wanted: number[] = [];
  private drops: Drop[] = [];
  private rings: {x: number; age: number; strength: number}[] = [];
  private hasMarks = 0;
  private readonly marks = [0.25, 0.5, 0.75].map(levelOf);
  showsLimit = false;

  /**
   * @param colors   as light, from the lowest layer to the highest one
   * @param onFilled is told all the time how much of the glass is filled
   * @param onLanded is told which layer has just got a drop
   */
  constructor(canvas: HTMLCanvasElement, private readonly colors: [number, number, number][], private readonly onFilled: (part: number) => void,
    private readonly onLanded: (layer: number) => void) {
    super(canvas, FRAGMENT);
  }

  /** @param parts for each layer the part of the full glass. If they are more than 1 together, the glass is simply full */
  fill(parts: number[]): void {
    const sum = Math.max(1, parts.reduce((all, part) => all + part, 0)), next = parts.map(part => part / sum);
    const isFirst = this.wanted.length === 0, before = this.wanted;
    this.wanted = next;
    if (this.isCalm) {
      this.now.set(next);
      this.goal.set(next);
      return;
    }
    // Drops for an older wish would be too much.
    this.drops = this.drops.filter(({part}) => part === 0);
    if (!isFirst && next.some((part, i) => part < before[i] - 1e-6)) {
      // Another day: the liquid finds its new level by itself, and the glass gets a push.
      this.goal.set(next);
      this.surface.tilt(next.reduce((all, part) => all + part, 0) > before.reduce((all, part) => all + part, 0) ? 1.1 : -1.1);
      return;
    }
    const missing = next.map((part, i) => Math.max(0, part - this.goal[i])), all = missing.reduce((total, part) => total + part, 0);
    if (all < 1e-5) return;
    const pieces = missing.flatMap((part, layer) => {
      const count = part <= 1e-5 ? 0 : isFirst ? Math.max(1, Math.min(6, Math.round((part / all) * 11))) : 1;
      return Array.from({length: count}, () => ({layer, part: part / count}));
    });
    pieces.forEach(({layer, part}, i) => this.drops.push({layer, part, x: 0.035 * Math.sin(i * 2.4), y: START, speedX: 0, speedY: 0,
      radius: Math.max(0.055, Math.min(0.15, Math.sqrt(part) * 0.46)), waits: pieces.length < 2 ? 0 : (i / (pieces.length - 1)) * POURING, hangs: 0}));
  }

  /** Somebody touches the glass. x goes from -1 to 1. */
  touch(x: number): void {
    if (this.isCalm) return;
    this.surface.tilt(-Math.sign(x || 1) * 1.3);
    this.surface.push(x, -1.6, 0.2);
    this.rings.push({x: x * 0.6, age: 0, strength: 0.7});
  }

  private get filled(): number {
    return this.now.reduce((all, part) => all + part, 0);
  }

  protected move(seconds: number): void {
    const {gl, program} = this;
    let sum = 0;
    for (let i = 0; i < MOST_LAYERS; i++) this.now[i] += (this.goal[i] - this.now[i]) * Math.min(1, seconds * 8);
    const level = levelOf(this.filled), wide = Math.sqrt(Math.max(0.0004, INNER * INNER - level * level));
    this.fall(seconds, level, wide);
    this.surface.move(seconds);
    this.rings = this.rings.filter(ring => (ring.age += seconds) < 1.9).slice(-MOST_RINGS);
    this.hasMarks += ((this.showsLimit ? 1 : 0) - this.hasMarks) * Math.min(1, seconds * 4 + (this.isCalm ? 1 : 0));
    this.onFilled(this.filled);

    const layers = new Float32Array(MOST_LAYERS * 4), used = this.colors.map((color, i) => ({color, part: this.now[i]})).filter(({part}) => part > 0.0004);
    used.forEach(({color, part}, i) => layers.set([...color, levelOf(sum += part)], i * 4));
    const drops = new Float32Array(MOST_DROPS * 4), tints = new Float32Array(MOST_DROPS * 3), rings = new Float32Array(MOST_RINGS * 4);
    this.drops.filter(({waits}) => waits <= 0).slice(0, MOST_DROPS).forEach((drop, i) => {
      const grown = Math.min(1, drop.hangs / HANGS), fast = Math.min(1, Math.abs(drop.speedY) * 0.24);
      drops.set([drop.x, drop.y, drop.radius * (0.3 + 0.7 * grown) * (1 - 0.14 * fast), drop.part > 0 ? 0.12 + 0.88 * fast : fast * 0.3], i * 4);
      tints.set(this.colors[drop.layer], i * 3);
    });
    this.rings.forEach(({x, age, strength}, i) => rings.set([x, age, strength, 0], i * 4));
    const across = REACH * Math.max(1, this.width / this.height), down = REACH * Math.max(1, this.height / this.width);
    gl.uniform2f(program.at('reach'), across, down);
    program.number('unit', (1.3 * across) / this.width);
    gl.uniform1fv(program.at('waves'), this.surface.heights);
    gl.uniform4fv(program.at('layers'), layers);
    gl.uniform1i(program.at('count'), used.length);
    gl.uniform4fv(program.at('drops'), drops);
    gl.uniform3fv(program.at('dropColors'), tints);
    gl.uniform4fv(program.at('rings'), rings);
    program.number('marks', this.hasMarks);
    gl.uniform3f(program.at('levels'), this.marks[0], this.marks[1], this.marks[2]);
  }

  private fall(seconds: number, level: number, wide: number): void {
    const splashes: Drop[] = [];
    this.drops = this.drops.filter(drop => {
      drop.waits -= seconds;
      if (drop.waits > 0) return true;
      drop.hangs += seconds;
      if (drop.part > 0 && drop.hangs < HANGS) return true;
      drop.speedY -= GRAVITY * seconds;
      drop.x += drop.speedX * seconds;
      drop.y += drop.speedY * seconds;
      const ground = Math.max(-INNER + drop.radius * 0.5, level + this.surface.at(drop.x / wide));
      if (drop.speedY > 0 || drop.y > ground) return true;
      if (drop.part > 0) {
        this.goal[drop.layer] += drop.part;
        this.onLanded(drop.layer);
        const heavy = drop.radius / 0.15;
        this.surface.push(drop.x / wide, -1.55 * heavy, 0.17 + 0.07 * heavy);
        this.rings.push({x: drop.x, age: 0, strength: 0.55 + 0.6 * heavy});
        for (let i = 0; i < 4; i++) {
          const side = (i - 1.5) / 1.5;
          splashes.push({layer: drop.layer, part: 0, x: drop.x + side * 0.05, y: ground + 0.02, speedX: side * (0.45 + 0.25 * Math.random()), speedY: (1.25 + 0.7 * Math.random() - 0.3 * Math.abs(side)) * (0.6 + 0.4 * heavy),
            radius: (0.022 + 0.018 * Math.random()) * (0.7 + 0.5 * heavy), waits: 0, hangs: 1});
        }
      } else this.surface.push(drop.x / wide, -0.45, 0.06);
      return false;
    });
    this.drops.push(...splashes);
  }
}
