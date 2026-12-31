import {ROOM} from '../avatar/shaders';
import {LiquidCanvas} from './LiquidCanvas';
import {Spring} from './Surface';

export const DAYS = 14;
const MOST_LAYERS = 5;
/** So much of the height is needed by the highest day. The rest is for swinging over it. */
const HIGHEST = 0.84;
/** Days without a talk are a flat puddle. */
const PUDDLE = 0.055;

const FRAGMENT = `#version 300 es
precision highp float;
in vec2 uv;
out vec4 result;
uniform vec3 wall;
uniform float time;
uniform float aspect;                         // width of the picture, if its height is 1
uniform float unit;
uniform vec4 hills[${DAYS}];                  // height, how bright it is, how much it was pressed
uniform float tops[${DAYS * MOST_LAYERS}];    // the upper side of each layer, as a part of the height
uniform vec3 colors[${MOST_LAYERS}];
${ROOM}

const float BELOW = 0.10;
float cell() { return aspect / ${DAYS}.0; }

/** The outline of the liquid: a pool out of which the days rise. */
float outline(vec2 p) {
  float pool = p.y - ${PUDDLE} - 0.006 * sin(p.x * 9.0 + time * 1.3) - 0.004 * sin(p.x * 21.0 - time * 1.9), d = pool, wide = min(cell() * 0.36, 0.17);
  int near = int(floor(p.x / cell()));
  for (int k = -1; k <= 1; k++) {
    int i = near + k;
    if (i < 0 || i >= ${DAYS}) continue;
    float high = hills[i].x, w = wide * (1.0 + 0.22 * hills[i].z), round = min(w, max(high, 0.02) * 0.9);
    vec2 q = abs(vec2(p.x - (float(i) + 0.5) * cell() - 0.010 * sin(time * 1.5 + float(i) * 1.7) * high * p.y, p.y - high * 0.5 + 0.2)) - vec2(w, high * 0.5 + 0.2) + round;
    float own = min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - round, soft = min(0.13, cell() * 0.55), h = clamp(0.5 + 0.5 * (d - own) / soft, 0.0, 1.0);
    d = mix(d, own, h) - soft * h * (1.0 - h);
  }
  return d;
}
float height(vec2 p) {
  // Never rounder than a hill is wide, or there would be a crease in its middle.
  float edge = min(0.115, cell() * 0.34), e = clamp(-outline(p) / edge, 0.0, 1.0);
  return sqrt(1.0 - (1.0 - e) * (1.0 - e)) * edge;
}
vec3 glazeOf(int i, vec2 p) {
  float high = max(hills[i].x, 0.001), part = (p.y + 0.012 * sin(p.x * 22.0 + time * 1.1)) / high, soft = 0.02 / high;
  vec3 glaze = colors[0];
  for (int k = 1; k < ${MOST_LAYERS}; k++) glaze = mix(glaze, colors[k], smoothstep(-soft, soft, part - tops[i * ${MOST_LAYERS} + k - 1]) * step(0.0005, tops[i * ${MOST_LAYERS} + k] - tops[i * ${MOST_LAYERS} + k - 1]));
  // In the pool between the days everything has the color of the lowest layer.
  return mix(colors[0], glaze, smoothstep(0.02, 0.10, p.y) * smoothstep(0.0, 0.03, high));
}

void main() {
  vec2 p = vec2(uv.x * aspect, uv.y * (1.0 + BELOW) - BELOW);
  float d = outline(p), covered = smoothstep(unit, -unit, d);
  float shadow = 0.34 * smoothstep(0.10, -0.10, outline(p - vec2(0.035, -0.055)));
  float opaque = mix(shadow, 1.0, covered);
  vec3 color = vec3(0.0);
  if (covered > 0.0) {
    float e = 0.008;
    vec2 slope = vec2(height(p + vec2(e, 0.0)) - height(p - vec2(e, 0.0)), height(p + vec2(0.0, e)) - height(p - vec2(0.0, e))) / (2.0 * e);
    vec3 n = normalize(vec3(-slope * 1.2, 1.0));
    // Only one day is in the light. Where two days meet, their colors and their light run into each other.
    float x = p.x / cell() - 0.5, at = fract(x);
    int left = clamp(int(floor(x)), 0, ${DAYS - 1}), right = clamp(left + 1, 0, ${DAYS - 1});
    float over = smoothstep(0.34, 0.66, at), bright = mix(hills[left].y, hills[right].y, over);
    vec3 glaze = mix(glazeOf(left, p), glazeOf(right, p), over);
    vec3 sky = mix(vec3(0.68), wall * 0.8 + 0.50, 0.40), bounce = wall * 1.05 + 0.24;
    float direct = smoothstep(-0.45, 1.0, dot(n, normalize(vec3(-0.46, 0.64, 0.62))));
    vec3 body = glaze * (mix(bounce, sky, smoothstep(-0.95, 0.75, n.y)) * 0.62 + vec3(1.0, 0.985, 0.955) * direct * 0.60);
    // They are too small to mirror a whole window, so it is only a soft bright spot.
    float spot = pow(max(0.0, dot(n, normalize(vec3(-0.34, 0.42, 0.84)))), 60.0);
    vec3 shine = mix(wall * 0.55, wall * 1.5 + 0.10, smoothstep(-0.7, 0.9, n.y));
    float fresnel = 0.035 + 0.55 * pow(1.0 - clamp(n.z, 0.0, 1.0), 4.0);
    body = mix(body * (wall * 1.1 + 0.16), body, 0.12 + 0.88 * bright);
    body += ((shine - body * 0.4) * fresnel + vec3(1.0, 0.99, 0.96) * spot * 0.55) * (0.30 + 0.70 * bright);
    color = toScreen(body) * covered;
  }
  // Below, it sinks into the dark.
  float end = smoothstep(-BELOW, 0.03, p.y);
  result = vec4(min(color + (grain(uv * 900.0) - 0.5) / 230.0 * covered, vec3(opaque)), opaque) * end;
}`;

/** The last days as one liquid. Every day rises out of it as high as its costs. */
export class Hills extends LiquidCanvas {
  private readonly heights = Array.from({length: DAYS}, () => new Spring(95, 9.5));
  private readonly lights = new Float32Array(DAYS);
  private readonly presses = Array.from({length: DAYS}, () => new Spring(190, 11));
  private readonly tops = new Float32Array(DAYS * MOST_LAYERS);
  private goals: number[] = [];
  private chosen = DAYS - 1;

  constructor(canvas: HTMLCanvasElement, private readonly colors: [number, number, number][]) {
    super(canvas, FRAGMENT);
  }

  /** @param days for each day the parts of its layers, compared with the highest day */
  show(days: number[][]): void {
    this.goals = days.map(layers => layers.reduce((all, part) => all + part, 0));
    days.forEach((layers, day) => {
      let sum = 0;
      layers.forEach((part, k) => { this.tops[day * MOST_LAYERS + k] = (sum += part) / Math.max(1e-6, this.goals[day]); });
    });
    if (this.isCalm) this.heights.forEach((height, i) => { height.value = height.goal = this.goals[i] * HIGHEST; });
  }

  choose(day: number): void {
    if (this.isCalm || day === this.chosen) {
      this.chosen = day;
      return;
    }
    this.chosen = day;
    // It is pressed down for a moment, and its neighbors feel it.
    for (const [near, strength] of [[0, 1], [-1, -0.45], [1, -0.45]]) {
      const other = this.presses[day + near];
      if (!other) continue;
      other.speed += 7 * strength;
      this.heights[day + near].speed -= 1.5 * strength;
    }
  }

  protected move(seconds: number): void {
    const {gl, program} = this, hills = new Float32Array(DAYS * 4);
    this.heights.forEach((height, i) => {
      // One day after the other, today at the end.
      if (this.time > i * 0.045) height.goal = (this.goals[i] ?? 0) * HIGHEST;
      this.lights[i] += ((i === this.chosen ? 1 : 0) - this.lights[i]) * (this.isCalm ? 1 : Math.min(1, seconds * 9));
      hills.set([Math.max(0, height.move(seconds)), this.lights[i], this.presses[i].move(seconds), 0], i * 4);
    });
    program.number('aspect', this.width / this.height);
    program.number('unit', 1.3 / this.height);
    gl.uniform4fv(program.at('hills'), hills);
    gl.uniform1fv(program.at('tops'), this.tops);
    gl.uniform3fv(program.at('colors'), new Float32Array(this.colors.flat()));
  }
}

/** The height of a value in the picture, from its lower edge, as a part of the whole picture. */
export const heightOf = (part: number) => (part * HIGHEST + 0.10) / 1.10;
