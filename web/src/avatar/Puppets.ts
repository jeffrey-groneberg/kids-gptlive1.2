import type {Point} from '../scene/layout';
import {FILL} from '../scene/Placement';
import type {Shape} from './shapes';
import {between, type Bone, bones, type Figure, points, type Posture, posture, reachOf} from './skeleton';

const SIZE = 384;
const MOST = 26;
/** From one posture into the next one. */
const CHANGES = 0.5;

const VERTEX = `#version 300 es
in vec2 corner;
out vec2 uv;
void main() {
  uv = corner;
  gl_Position = vec4(corner, 0.0, 1.0);
}`;

/**
 * All parts of a body are round bones that melt into each other. The result looks like every other form, so the avatar can
 * become a person, and light, waves and colors work as usual.
 */
const FRAGMENT = `#version 300 es
precision highp float;
in vec2 uv;
uniform vec4 bones[${MOST}];  // from, to
uniform vec4 flesh[${MOST}];  // radius at both ends, height at both ends
uniform vec4 skins[${MOST}];  // color, and 0 if it is the liquid itself
uniform vec4 forms[${MOST}];  // height compared with width, turn, how much thicker it is in the middle, how softly it melts into what lies behind it
uniform int many;
uniform int head;
uniform vec4 marks[${MOST}];
uniform vec4 inks[${MOST}];
uniform vec4 lines[${MOST}];  // radius, height compared with width, turn, how much it is raised
uniform vec2 shown[${MOST}];  // how much of it can be seen, and 0 if it has the color of the liquid
uniform int most;
layout(location = 0) out vec4 body;   // distance, height in two parts, see write in shapes.ts
layout(location = 1) out vec4 colors;

/** From the nearest point of the line to this point, measured in the form of the bone. The third number is the part of the way. */
vec3 toBone(vec2 p, vec4 bone, float stretch, float turn) {
  vec2 a = p - bone.xy, along = bone.zw - bone.xy;
  float t = dot(along, along) > 1e-7 ? clamp(dot(a, along) / dot(along, along), 0.0, 1.0) : 0.0;
  vec2 q = a - along * t;
  float c = cos(turn), s = sin(turn);
  q = vec2(c * q.x + s * q.y, (c * q.y - s * q.x) / stretch);
  return vec3(q, t);
}

void main() {
  // The first row of a form is its top.
  vec2 p = vec2(uv.x, -uv.y) / ${FILL};
  float d = 9.0, high = -1.0, closest = 9.0;
  // What lies between two parts, where they have melted together, has the color of the nearest one.
  vec4 color = vec4(0.0), rim = vec4(0.0);
  for (int i = 0; i < many; i++) {
    vec3 q = toBone(p, bones[i], forms[i].x, forms[i].y);
    float radius = mix(flesh[i].x, flesh[i].y, q.z) + forms[i].z * 4.0 * q.z * (1.0 - q.z), z = mix(flesh[i].z, flesh[i].w, q.z);
    float one = (length(q.xy) - radius) * min(1.0, forms[i].x);
    float near = max(0.05 - abs(d - one), 0.0) / 0.05;
    d = min(d, one) - near * near * 0.0125;
    vec4 skin = vec4(skins[i].rgb * skins[i].a, skins[i].a);
    if (one < closest) {
      closest = one;
      rim = skin;
    }
    if (one < 0.09) {
      float round = sqrt(max(0.0, radius * radius - dot(q.xy, q.xy))), top = one < 0.0 ? max(z + round, round * 0.6) : max(z, 0.0) - one * 3.0;
      float soft = max(forms[i].w - abs(high - top), 0.0) / forms[i].w;
      if (one < 0.0) color = mix(color, skin, smoothstep(-0.008, 0.008, top - high) * smoothstep(0.0, -0.007, one));
      high = max(high, top) + soft * soft * forms[i].w * 0.25;
    }
    if (i == head && one < 0.0) {
      for (int k = 0; k < most; k++) {
        vec3 m = toBone(p, marks[k], lines[k].y, lines[k].z);
        float edge = (length(m.xy) - lines[k].x) * min(1.0, lines[k].y), there = smoothstep(0.004, -0.004, edge) * shown[k].x;
        if (there <= 0.0) continue;
        color = mix(color, vec4(inks[k].rgb * shown[k].y, shown[k].y), there);
        high += lines[k].w * sqrt(max(0.0, 1.0 - dot(m.xy, m.xy) / (lines[k].x * lines[k].x))) * shown[k].x;
      }
    }
  }
  color = mix(rim, color, smoothstep(0.0, -0.009, closest));
  high = clamp(high * ${FILL}, 0.0, 1.0);
  float rough = floor(high * 32.0) / 32.0;
  body = vec4(clamp(d * ${FILL}, -0.5, 0.5), rough, high - rough, 1.0);
  colors = color;
}`;

function compile(gl: WebGL2RenderingContext): WebGLProgram {
  const program = gl.createProgram()!;
  for (const [type, source] of [[gl.VERTEX_SHADER, VERTEX], [gl.FRAGMENT_SHADER, FRAGMENT]] as const) {
    const shader = gl.createShader(type)!;
    gl.shaderSource(shader, source);
    gl.compileShader(shader);
    if (!gl.getShaderParameter(shader, gl.COMPILE_STATUS)) throw new Error(gl.getShaderInfoLog(shader) ?? 'shader');
    gl.attachShader(program, shader);
  }
  gl.bindAttribLocation(program, 0, 'corner');
  gl.linkProgram(program);
  if (!gl.getProgramParameter(program, gl.LINK_STATUS)) throw new Error(gl.getProgramInfoLog(program) ?? 'link');
  return program;
}

const linear = (channel: number) => ((channel / 255) ** 2.2);
const rgb = (color: number | null): [number, number, number, number] => color === null ? [0, 0, 0, 0]
  : [linear(color >> 16 & 255), linear(color >> 8 & 255), linear(color & 255), 1];

/** The room that a person needs. It stays the same while it moves, so that nothing around it has to move aside. */
export function roomFor(figure: Figure): Shape['reach'] {
  const most = {right: 0, left: 0, top: 0, bottom: 0};
  for (let i = 0; i < 12; i++) {
    const reach = reachOf(bones({who: figure.who, wears: null}, posture(figure, i * 0.23, null)));
    for (const side of ['right', 'left', 'top', 'bottom'] as const) most[side] = Math.max(most[side], reach[side] * FILL);
  }
  return most;
}

export const pointsOf = (figure: Figure): Record<string, Point> => points(figure, posture(figure, 0, null));

/** A person of liquid. Its form is drawn again for every picture, so it really moves. */
export class Puppet {
  readonly shape: Shape;
  private figure: Figure;
  private now: Posture;
  /** Where it comes from while it changes its posture. */
  private before: Posture | null = null;
  private changed = 0;
  private time = 0;
  private wears: number | null;

  constructor(figure: Figure, textures: Pick<Shape, 'body' | 'colors' | 'numbers' | 'detail'>) {
    this.figure = figure;
    this.wears = Puppet.number(figure.wears);
    this.now = posture(figure, 0, null);
    this.shape = {...textures, hasDetail: false, reach: roomFor(figure)};
  }

  private static number(color: string | null): number | null {
    return color === null ? null : parseInt(color.slice(1), 16);
  }

  /** It does or feels something else. */
  becomes(figure: Figure): void {
    if (JSON.stringify(figure) === JSON.stringify(this.figure)) return;
    this.figure = figure;
    this.wears = Puppet.number(figure.wears) ?? this.wears;
    this.before = this.now;
    this.changed = this.time;
    Object.assign(this.shape.reach, roomFor(figure));
  }

  /** What it looks at, if that is a thing. */
  get interest(): string | null {
    return ['left', 'right', 'front', 'nowhere'].includes(this.figure.looks) ? null : this.figure.looks;
  }

  /** @param target what it looks at, in the measure of the figure */
  move(seconds: number, target: Point | null): void {
    this.time += seconds;
    const goal = posture(this.figure, this.time - this.changed, target), part = (this.time - this.changed) / CHANGES;
    if (part >= 1) this.before = null;
    // A little too far and back, as everything here moves.
    const way = part >= 1 ? 1 : 1 - Math.cos(part * Math.PI * 1.35) * Math.exp(-part * 4.2) * (1 - part);
    this.now = this.before ? between(this.before, goal, way) : goal;
  }

  /** How high it jumps, compared with its size. */
  get rise(): number {
    return this.now.body[3];
  }

  get points(): Record<string, Point> {
    return points(this.figure, this.now);
  }

  get bones(): ReturnType<typeof bones> {
    return bones({who: this.figure.who, wears: this.wears}, this.now);
  }
}

/** Makes and draws the people of all scenes. */
export class Puppets {
  private readonly program: WebGLProgram;
  private readonly at: Record<string, WebGLUniformLocation>;
  private readonly buffer: WebGLFramebuffer;
  private readonly all = new Set<Puppet>();
  /** Nothing in a person has a number of its own. */
  private readonly nothing: WebGLTexture;

  constructor(private readonly gl: WebGL2RenderingContext) {
    this.program = compile(gl);
    this.at = Object.fromEntries(['bones', 'flesh', 'skins', 'forms', 'many', 'head', 'marks', 'inks', 'lines', 'shown', 'most'].map(name =>
      [name, gl.getUniformLocation(this.program, name)!]));
    this.buffer = gl.createFramebuffer()!;
    this.nothing = this.texture(gl.R8, gl.RED, gl.UNSIGNED_BYTE, 1, gl.NEAREST);
  }

  private texture(kind: number, format: number, type: number, size: number, filter: number): WebGLTexture {
    const {gl} = this, result = gl.createTexture()!;
    gl.bindTexture(gl.TEXTURE_2D, result);
    gl.texImage2D(gl.TEXTURE_2D, 0, kind, size, size, 0, format, type, null);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, filter);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, filter === gl.NEAREST ? gl.NEAREST : gl.LINEAR);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
    return result;
  }

  make(figure: Figure): Puppet {
    const {gl} = this;
    const puppet = new Puppet(figure, {body: this.texture(gl.RGBA16F, gl.RGBA, gl.HALF_FLOAT, SIZE, gl.LINEAR),
      colors: this.texture(gl.SRGB8_ALPHA8, gl.RGBA, gl.UNSIGNED_BYTE, SIZE, gl.LINEAR_MIPMAP_LINEAR), numbers: this.nothing, detail: this.nothing});
    this.all.add(puppet);
    this.draw(puppet);
    return puppet;
  }

  /** Removes everybody who cannot be seen any more. */
  tidy(visible: Shape[]): void {
    for (const puppet of this.all) {
      if (visible.includes(puppet.shape)) continue;
      this.gl.deleteTexture(puppet.shape.body);
      this.gl.deleteTexture(puppet.shape.colors);
      this.all.delete(puppet);
    }
  }

  drawAll(): void {
    this.all.forEach(puppet => this.draw(puppet));
  }

  private draw(puppet: Puppet): void {
    const {gl, at} = this, {parts, head, marks} = puppet.bones, {body, colors} = puppet.shape;
    gl.useProgram(this.program);
    gl.bindFramebuffer(gl.FRAMEBUFFER, this.buffer);
    [body, colors].forEach((texture, i) => gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.COLOR_ATTACHMENT0 + i, gl.TEXTURE_2D, texture, 0));
    gl.drawBuffers([gl.COLOR_ATTACHMENT0, gl.COLOR_ATTACHMENT1]);
    gl.viewport(0, 0, SIZE, SIZE);
    gl.disable(gl.BLEND);
    const list = <T extends Bone>(all: T[], numbers: (one: T) => number[]) => new Float32Array(all.slice(0, MOST).flatMap(numbers));
    gl.uniform4fv(at.bones, list(parts, ({from, to}) => [from[0], from[1], to[0], to[1]]));
    gl.uniform4fv(at.flesh, list(parts, ({from, to, radius}) => [...radius, from[2], to[2]]));
    gl.uniform4fv(at.skins, list(parts, ({color}) => rgb(color)));
    // Hands and arms stay clear when they are in front of the face.
    gl.uniform4fv(at.forms, new Float32Array(parts.slice(0, MOST).flatMap(({stretch, turn, bulge = 0}, i) => [stretch, turn, bulge, i > head ? 0.018 : 0.05])));
    gl.uniform1i(at.many, Math.min(MOST, parts.length));
    gl.uniform1i(at.head, head);
    gl.uniform4fv(at.marks, list(marks, ({from, to}) => [from[0], from[1], to[0], to[1]]));
    gl.uniform4fv(at.inks, list(marks, ({color}) => rgb(color)));
    gl.uniform4fv(at.lines, list(marks, ({radius, stretch, turn, raised}) => [radius[0], stretch, turn, raised]));
    gl.uniform2fv(at.shown, list(marks, ({shown, color}) => [shown, color === null ? 0 : 1]));
    gl.uniform1i(at.most, Math.min(MOST, marks.length));
    gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
    // The textures are read afterwards, so they must not stay attached.
    gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.COLOR_ATTACHMENT0, gl.TEXTURE_2D, null, 0);
    gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.COLOR_ATTACHMENT1, gl.TEXTURE_2D, null, 0);
    gl.bindFramebuffer(gl.FRAMEBUFFER, null);
    gl.bindTexture(gl.TEXTURE_2D, colors);
    gl.generateMipmap(gl.TEXTURE_2D);
  }
}
