import type {Body} from '../scene/Scene';
import {SMOOTH} from './smooth';

/** So many copies of the same form are drawn at once. */
const AT_ONCE = 24;
/** The larger, the sharper bodies are separated. At 34 they melt together when they almost touch. */
export const SHARPNESS = 34;

/**
 * The liquid at one point of a form that consists of several layers or parts. The avatar and the things of a scene both use it.
 * "looks" is a uniform of both and no parameter: a parameter would be copied for every single point, which takes three times as long.
 */
export const PAINT = `
// A layer is pale until the assistant names it.
const vec3 PALE = vec3(0.86, 0.88, 0.92);
void painted(sampler2D colors, sampler2D numbers, vec2 at, inout vec3 color, inout vec2 made) {
  int number = int(texture(numbers, at).r * 255.0 + 0.5);
  vec4 look = looks[min(number, 15)];
  vec4 own = texture(colors, at);
  vec3 full = own.rgb / max(own.a, 0.01);
  color = mix(color, mix(mix(PALE, full, 0.16), full, look.x), own.a);
  if (number > 0) made = look.yz;
}
`;

const VERTEX = `#version 300 es
in vec2 corner;
uniform vec4 places[${AT_ONCE}];  // x, y, size, turn
uniform vec4 glazes[${AT_ONCE}];  // color, and 1 if it melts
uniform vec2 finishes[${AT_ONCE}]; // clear, glow
uniform vec4 limbs[${AT_ONCE}];    // half length, radius, bulge, sag. The radius is 0 for everything that is not a limb.
uniform vec4 fillings[${AT_ONCE}]; // color of the liquid in it, and its height. 9 if there is none
uniform vec2 reach;
out vec2 local;
flat out float size;
flat out vec4 glaze;
flat out vec2 finish;
flat out vec4 limb;
flat out vec4 filling;
flat out vec2 up;
out vec2 world;
void main() {
  vec4 place = places[gl_InstanceID];
  size = max(place.z, 0.001);
  glaze = glazes[gl_InstanceID];
  finish = finishes[gl_InstanceID];
  limb = limbs[gl_InstanceID];
  filling = fillings[gl_InstanceID];
  // There is room around every body for the shadow and for melting into its neighbors.
  vec2 at = corner * (limb.y > 0.0 ? vec2(limb.x, abs(limb.w)) + limb.y * (1.0 + limb.z) + 0.30 : vec2(size + 0.30));
  world = at;
  local = at / size;
  float c = cos(place.w), s = sin(place.w);
  up = vec2(s, c);
  gl_Position = vec4((mat2(c, s, -s, c) * at + place.xy) / reach, 0.0, 1.0);
}`;

/**
 * Every body adds e^(-distance) to the outline. The logarithm of the sum is the distance to all of them together, with
 * soft transitions. The number of bodies does not matter much, because each one only fills its own small square.
 *
 * The surface is painted in the order of the bodies, so later ones lie in front. How much a body covers is "cover": for a
 * solid one everything up to its edge, for a melting one little at the edge and more toward its middle.
 */
const FRAGMENT = `#version 300 es
precision highp float;
precision highp sampler2D;
in vec2 local;
flat in float size;
flat in vec4 glaze;
flat in vec2 finish;
flat in vec4 limb;
flat in vec4 filling;
flat in vec2 up;
in vec2 world;
uniform float time;
uniform sampler2D form;
uniform sampler2D detail;
uniform float hasDetail;
uniform float isSelf;
uniform sampler2D colors;
uniform sampler2D numbers;
uniform float hasColors;
uniform vec4 looks[16];
${PAINT}
${SMOOTH}
layout(location = 0) out vec4 surface; // height, folds, shadow on what lies behind, cover
layout(location = 1) out vec4 color;   // color, cover. Outside of glowing things their light is added.
layout(location = 2) out vec4 outline; // weight. Its cover is 0, so the weights are added up.
layout(location = 3) out vec4 made;    // clear, glow, nothing, cover
void main() {
  vec2 at = vec2(local.x, -local.y) * 0.5 + 0.5;
  vec2 inside = clamp(at, 0.004, 0.996);
  // On a large body the light would show the points of its small picture.
  vec3 s = size > 0.22 && limb.y == 0.0 ? smoothSample(form, inside) : texture(form, inside).rgb;
  float distance = (s.r + length(at - inside) * 2.0) * size;
  float rise = (s.g + s.b) * min(1.0, size);
  if (limb.y > 0.0) {
    // It hangs in the direction of the floor, no matter how it is turned.
    float along = clamp(world.x / max(limb.x, 1e-4), -1.0, 1.0), middle = 1.0 - along * along;
    float across = world.y + limb.w * middle * sign(up.y + 1e-5), radius = limb.y * (1.0 + limb.z * middle * middle);
    distance = length(vec2(max(abs(world.x) - limb.x, 0.0), across)) - radius;
    rise = sqrt(max(0.0, 1.0 - pow(clamp((distance + radius) / radius, 0.0, 1.0), 2.0))) * radius * 1.15;
  }
  float weight = exp(-${SHARPNESS}.0 * clamp(distance, -0.20, 0.30));
  float cover = max(mix(smoothstep(0.004, -0.006, distance), weight / (weight + 8.0), glaze.a), 0.002 * min(weight, 1.0));
  float fold = hasDetail > 0.5 && at == inside && limb.y == 0.0 ? texture(detail, at).r : 0.5;
  float shadow = exp(-max(distance, 0.0) * 26.0) * (1.0 - cover) * (1.0 - glaze.a) * smoothstep(0.15, 0.08, distance);
  vec3 paint = glaze.rgb;
  vec2 look = finish;
  if (hasColors > 0.5) painted(colors, numbers, inside, paint, look);
  if (filling.a < 8.0) {
    // The liquid stays level when its vessel is tilted, and its surface moves a little.
    float high = dot(local, up), surfaceAt = filling.a + 0.014 * sin(local.x * 9.0 + time * 2.3) + 0.008 * sin(local.x * 17.0 - time * 3.1);
    float filled = smoothstep(surfaceAt + 0.012, surfaceAt - 0.012, high);
    float edge = exp(-pow((high - surfaceAt) / 0.028, 2.0));
    paint = mix(paint, mix(filling.rgb, vec3(1.0), 0.35 * edge), filled);
    look.x = mix(look.x, 0.0, filled);
  }
  // What lies behind something clear can still be seen.
  cover *= 1.0 - 0.55 * look.x;
  // Far from the body its light ends, because there the drawn area ends.
  float halo = finish.y * (1.0 - cover) * exp(-max(distance, 0.0) * 11.0) * smoothstep(0.29, 0.10, distance);
  surface = vec4(rise * cover, fold * cover, shadow * (1.0 - look.x), cover);
  color = vec4(paint * cover + glaze.rgb * halo * 0.55, cover + (1.0 - cover) * halo * 0.55);
  made = vec4(look * cover, 0.0, cover);
  outline = vec4(weight, 0.0, 0.0, 0.0);
  if (isSelf > 0.5) {
    surface.rg = vec2(0.0);
    color.rgb = glaze.rgb * halo * 0.55;
    color.a = cover + (1.0 - cover) * halo * 0.55;
    made.rgb = vec3(0.0);
    outline = vec4(0.0);
  }
}`;

/** The color of the liquid in a vessel, and how high it stands in the measure of its form. 9 if it is not a vessel. */
export function fillingOf({filling, shape}: Pick<Body, 'filling' | 'shape'>): [number, number, number, number] {
  if (!filling) return [0, 0, 0, 9];
  const {top, bottom} = shape.reach;
  return [...filling.color, filling.level < 0.005 ? -2 : -bottom + (top + bottom) * filling.level];
}

/** Draws any number of bodies into two invisible pictures, from which FIELD and LIGHT make one liquid. */
export class Crowd {
  private readonly program: WebGLProgram;
  private readonly places: WebGLUniformLocation;
  private readonly glazes: WebGLUniformLocation;
  private readonly finishes: WebGLUniformLocation;
  private readonly limbs: WebGLUniformLocation;
  private readonly fillings: WebGLUniformLocation;
  private readonly time: WebGLUniformLocation;
  private readonly hasColors: WebGLUniformLocation;
  private readonly looks: WebGLUniformLocation;
  private readonly hasDetail: WebGLUniformLocation;
  private readonly reach: WebGLUniformLocation;
  private readonly isSelf: WebGLUniformLocation;
  private readonly numbers = new Float32Array(AT_ONCE * 4);
  private readonly colors = new Float32Array(AT_ONCE * 4);
  private readonly kinds = new Float32Array(AT_ONCE * 2);
  private readonly long = new Float32Array(AT_ONCE * 4);
  private readonly inside = new Float32Array(AT_ONCE * 4);
  /** Stands in for a missing texture. The one that is drawn on must never be read at the same time, or nothing is drawn. */
  private readonly nothing: WebGLTexture;
  private buffer: WebGLFramebuffer | null = null;
  private width = 0;
  private height = 0;
  surface!: WebGLTexture;
  color!: WebGLTexture;
  outline!: WebGLTexture;
  made!: WebGLTexture;

  constructor(private readonly gl: WebGL2RenderingContext) {
    this.program = gl.createProgram()!;
    for (const [type, source] of [[gl.VERTEX_SHADER, VERTEX], [gl.FRAGMENT_SHADER, FRAGMENT]] as const) {
      const shader = gl.createShader(type)!;
      gl.shaderSource(shader, source);
      gl.compileShader(shader);
      if (!gl.getShaderParameter(shader, gl.COMPILE_STATUS)) throw new Error(gl.getShaderInfoLog(shader) ?? 'shader');
      gl.attachShader(this.program, shader);
    }
    gl.bindAttribLocation(this.program, 0, 'corner');
    gl.linkProgram(this.program);
    if (!gl.getProgramParameter(this.program, gl.LINK_STATUS)) throw new Error(gl.getProgramInfoLog(this.program) ?? 'link');
    this.places = gl.getUniformLocation(this.program, 'places')!;
    this.glazes = gl.getUniformLocation(this.program, 'glazes')!;
    this.finishes = gl.getUniformLocation(this.program, 'finishes')!;
    this.limbs = gl.getUniformLocation(this.program, 'limbs')!;
    this.fillings = gl.getUniformLocation(this.program, 'fillings')!;
    this.time = gl.getUniformLocation(this.program, 'time')!;
    this.hasColors = gl.getUniformLocation(this.program, 'hasColors')!;
    this.looks = gl.getUniformLocation(this.program, 'looks')!;
    this.hasDetail = gl.getUniformLocation(this.program, 'hasDetail')!;
    this.reach = gl.getUniformLocation(this.program, 'reach')!;
    this.isSelf = gl.getUniformLocation(this.program, 'isSelf')!;
    gl.useProgram(this.program);
    ['form', 'detail', 'colors', 'numbers'].forEach((name, unit) => gl.uniform1i(gl.getUniformLocation(this.program, name), unit));
    this.nothing = gl.createTexture()!;
    gl.bindTexture(gl.TEXTURE_2D, this.nothing);
    gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, 1, 1, 0, gl.RGBA, gl.UNSIGNED_BYTE, new Uint8Array(4));
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.NEAREST);
    this.resize(1, 1);
  }

  resize(width: number, height: number): void {
    if (width === this.width && height === this.height) return;
    this.width = width;
    this.height = height;
    const gl = this.gl;
    if (this.buffer) {
      for (const texture of [this.surface, this.color, this.outline, this.made]) gl.deleteTexture(texture);
      gl.deleteFramebuffer(this.buffer);
    }
    this.buffer = gl.createFramebuffer();
    gl.bindFramebuffer(gl.FRAMEBUFFER, this.buffer);
    const attachments = [gl.COLOR_ATTACHMENT0, gl.COLOR_ATTACHMENT1, gl.COLOR_ATTACHMENT2, gl.COLOR_ATTACHMENT3];
    [this.surface, this.color, this.outline, this.made] = attachments.map(attachment => {
      const texture = gl.createTexture()!;
      gl.bindTexture(gl.TEXTURE_2D, texture);
      gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA16F, width, height, 0, gl.RGBA, gl.HALF_FLOAT, null);
      for (const [name, value] of [[gl.TEXTURE_MIN_FILTER, gl.LINEAR], [gl.TEXTURE_MAG_FILTER, gl.LINEAR],
        [gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE], [gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE]] as const) gl.texParameteri(gl.TEXTURE_2D, name, value);
      gl.framebufferTexture2D(gl.FRAMEBUFFER, attachment, gl.TEXTURE_2D, texture, 0);
      return texture;
    });
    gl.drawBuffers(attachments);
  }

  draw(bodies: Body[], reachX: number, reachY: number, time: number): void {
    const gl = this.gl;
    gl.bindFramebuffer(gl.FRAMEBUFFER, this.buffer);
    gl.viewport(0, 0, this.width, this.height);
    gl.clearColor(0, 0, 0, 0);
    gl.clear(gl.COLOR_BUFFER_BIT);
    gl.useProgram(this.program);
    gl.uniform2f(this.reach, reachX, reachY);
    gl.uniform1f(this.time, time);
    gl.enable(gl.BLEND);
    // The order must not change. Copies of the same thing follow each other, so they are still drawn together.
    for (let next = 0; next < bodies.length;) {
      const {shape, looks, isSelf = false} = bodies[next];
      // The avatar makes a hole in what lies behind it, and FIELD fills the hole with it.
      gl.blendFuncSeparate(gl.ONE, gl.ONE_MINUS_SRC_ALPHA, isSelf ? gl.ZERO : gl.ONE, gl.ONE_MINUS_SRC_ALPHA);
      gl.uniform1f(this.isSelf, isSelf ? 1 : 0);
      let count = 0;
      while (next < bodies.length && bodies[next].shape === shape && bodies[next].looks === looks && (bodies[next].isSelf ?? false) === isSelf && count < AT_ONCE) {
        const one = bodies[next++];
        this.numbers.set([one.x, one.y, one.size, (one.turn * Math.PI) / 180], count * 4);
        this.colors.set([...one.look.color, one.melt], count * 4);
        this.kinds.set([one.look.clear, one.look.glow], count * 2);
        this.long.set(one.limb ? [one.limb.half, one.limb.radius, one.limb.bulge, one.limb.sag] : [0, 0, 0, 0], count * 4);
        this.inside.set(fillingOf(one), count * 4);
        count++;
      }
      [shape.body, shape.detail, shape.colors, shape.numbers].forEach((texture, unit) => {
        gl.activeTexture(gl.TEXTURE0 + unit);
        gl.bindTexture(gl.TEXTURE_2D, texture ?? this.nothing);
      });
      gl.uniform1f(this.hasDetail, shape.hasDetail ? 1 : 0);
      gl.uniform1f(this.hasColors, shape.colors && looks ? 1 : 0);
      if (shape.colors && looks) gl.uniform4fv(this.looks, looks);
      gl.uniform2fv(this.finishes, this.kinds);
      gl.uniform4fv(this.limbs, this.long);
      gl.uniform4fv(this.fillings, this.inside);
      gl.uniform4fv(this.places, this.numbers);
      gl.uniform4fv(this.glazes, this.colors);
      gl.drawArraysInstanced(gl.TRIANGLE_STRIP, 0, 4, count);
    }
    gl.disable(gl.BLEND);
  }
}
