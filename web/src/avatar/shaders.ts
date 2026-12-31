import {SMOOTH} from './smooth';
import {PAINT} from './Crowd';
import {RING} from './Waiting';

/**
 * The avatar is drawn in three steps, all on the graphics chip:
 *
 * 1. WAVES  – a small water surface. Voices and fingers push it, and the waves travel by themselves.
 * 2. FIELD  – mixes two shapes, adds drops and waves. Result: distance to the outline and height of the surface.
 * 3. LIGHT  – turns the height into white, wet porcelain with shadow and reflections. The wall is plain CSS.
 */

export const VERTEX = `#version 300 es
in vec2 corner;
out vec2 uv;
void main() {
  uv = corner * 0.5 + 0.5;
  gl_Position = vec4(corner, 0.0, 1.0);
}`;

export const MOST_DROPS = 7;
export const MOST_PUSHES = 8;
export const MOST_LAMPS = 3;

const COMMON = `#version 300 es
precision highp float;
precision highp sampler2D;
in vec2 uv;
out vec4 result;
// Half of the width and of the height of the visible part. The body itself fits between -1 and 1.
uniform vec2 reach;
`;

export const WAVES = COMMON + `
uniform sampler2D waves;          // r: height now, g: height one step ago
uniform sampler2D field;
uniform vec2 texel;
uniform vec4 pushes[${MOST_PUSHES}]; // x, y, radius, strength
uniform float rim;                // the voice of the person, pushing from the outline inward
uniform float damping;

void main() {
  vec2 now = texture(waves, uv).rg;
  float around = texture(waves, uv + vec2(texel.x, 0.0)).r + texture(waves, uv - vec2(texel.x, 0.0)).r
               + texture(waves, uv + vec2(0.0, texel.y)).r + texture(waves, uv - vec2(0.0, texel.y)).r;
  float next = (now.r * 2.0 - now.g + (around - 4.0 * now.r) * 0.22) * damping;
  // Thick like cream: small ripples calm down much faster than large swells.
  next = mix(next, around * 0.25, 0.10);

  vec2 p = (uv * 2.0 - 1.0) * reach;
  for (int i = 0; i < ${MOST_PUSHES}; i++) {
    vec2 d = p - pushes[i].xy;
    next += pushes[i].w * exp(-dot(d, d) / (pushes[i].z * pushes[i].z));
  }
  float outline = texture(field, uv).r;
  next += rim * exp(-pow((outline + 0.13) / 0.075, 2.0));
  // There is no water outside of the body.
  next *= 1.0 - 0.25 * smoothstep(0.0, 0.08, outline);
  result = vec4(clamp(next, -0.22, 0.22), now.r, 0.0, 1.0);
}`;

export const FIELD = COMMON + `
// Red: distance to the outline. Green and blue: height in rough and in fine steps. 16 bit numbers alone are too
// coarse for smooth reflections; the sum of both parts is not.
uniform sampler2D shapeA;
uniform sampler2D shapeB;
uniform sampler2D waves;
uniform float morph;              // 0: shape A, 1: shape B
uniform float time;
uniform float wobble;
uniform float waveSize;
uniform vec4 pose;                // squash x, squash y, lean, turn
uniform vec2 place;               // the middle of the body
uniform vec4 ring;                // radius, number of drops, size of the drops, turn
uniform vec3 drops[${MOST_DROPS}]; // x, y, radius
uniform sampler2D crowd;          // the surface of the other things of a scene, see Crowd.ts
uniform sampler2D crowdOutline;
uniform float crowded;            // 1 if there is a scene
uniform float dissolved;          // 1 if the avatar itself has gone into the scene
uniform float melts;              // 1 if the avatar flows together with what it touches

float melt(float a, float b, float k) {
  float h = max(k - abs(a - b), 0.0) / k;
  return min(a, b) - h * h * k * 0.25;
}

${SMOOTH}

vec2 shape(sampler2D map, vec2 p) {
  vec2 at = vec2(p.x, -p.y) * 0.5 + 0.5;
  vec2 inside = clamp(at, 0.004, 0.996);
  vec3 s = smoothSample(map, inside);
  // Beyond the edge of the map the distance keeps growing.
  return vec2(s.r + length(at - inside) * 2.0, s.g + s.b);
}

void main() {
  vec2 p = (uv * 2.0 - 1.0) * reach;
  float wave = smoothSample(waves, uv).r;

  // Pose: lean and squash around the foot of the body.
  vec2 q = p - place;
  q.x -= pose.z * (q.y + 0.8);
  float c = cos(pose.w), s = sin(pose.w);
  q = mat2(c, s, -s, c) * q;
  q /= pose.xy;

  // Liquid never stands still.
  float busy = 4.0 * morph * (1.0 - morph);
  vec2 stir = vec2(sin(q.y * 3.1 + time * 1.3) + 0.5 * sin(q.y * 6.3 - time * 2.1),
                   cos(q.x * 2.7 - time * 1.1) + 0.5 * sin(q.x * 5.9 + time * 1.7));
  q += stir * (0.012 * wobble + 0.075 * busy);

  vec2 a = shape(shapeA, q), b = shape(shapeB, q);
  float drop = length(q * vec2(1.0, 0.94)) - 0.56;
  float leave = smoothstep(0.0, 0.6, morph), arrive = smoothstep(0.38, 1.0, morph);
  vec2 body = mix(mix(a, vec2(clamp(drop, -0.5, 0.5), sqrt(clamp(1.0 - dot(q, q) * 2.4, 0.0, 1.0))), leave * (1.0 - arrive)), b, arrive);

  float d = body.x * min(pose.x, pose.y);
  float height = body.y * min(1.0, min(pose.x, pose.y));
  float share = 0.0;
  d += dissolved * 1.2;
  if (crowded > 0.5) {
    vec4 bodies = texture(crowd, uv);
    float own = exp(-34.0 * clamp(d, -0.20, 0.30));
    float cover = max(mix(smoothstep(0.004, -0.006, d), own / (own + 8.0), melts), 0.002 * min(own, 1.0)) * (1.0 - bodies.a);
    float all = max(bodies.a + cover, 1e-6);
    d = -log(max(texture(crowdOutline, uv).r + own, 2e-5)) / 34.0;
    height = (bodies.r + height * cover) / all;
    share = bodies.a / all;
  }
  for (int i = 0; i < ${MOST_DROPS}; i++) {
    if (drops[i].z > 0.001) {
      d = melt(d, length(p - drops[i].xy) - drops[i].z, min(0.16, drops[i].z * 1.6));
    }
  }
  // The ring that shows how far the work is. Every point only looks at the two nearest drops.
  if (ring.y > 0.0) {
    float turn = fract(atan(p.x, p.y) / 6.2831853 - ring.w + 1.0) * ${RING}.0;
    for (int i = 0; i < 2; i++) {
      float number = i == 0 ? floor(turn) : mod(floor(turn) + (fract(turn) < 0.5 ? ${RING - 1}.0 : 1.0), ${RING}.0);
      float grown = clamp(ring.y - number, 0.0, 1.0);
      float angle = ((number + 0.5) / ${RING}.0 + ring.w) * 6.2831853;
      if (grown > 0.0) d = melt(d, length(p - vec2(sin(angle), cos(angle)) * ring.x) - ring.z * grown * (2.2 - 1.2 * grown), 0.12);
    }
  }
  // Waves also move the outline, so every shape shows the voice.
  d -= wave * waveSize * 0.42;

  // The height map already bends down to the wall at the outline. While two shapes are mixed it does not fit exactly,
  // so then the outline itself rounds the edge.
  float x = clamp(-d / 0.12, 0.0, 1.0);
  float edge = sqrt(1.0 - (1.0 - x) * (1.0 - x));
  float surface = edge * (0.035 + 0.09 * busy) + height * 0.60 * smoothstep(0.0, 0.03 + 0.12 * busy, -d) + wave * waveSize * 0.5 * x;
  float rough = floor(surface * 32.0) / 32.0;
  result = vec4(d, rough, surface - rough, share);
}`;

/** The room that every wet surface mirrors, and the way from light to a screen color. It needs the uniform "wall". */
export const ROOM = `
vec3 toScreen(vec3 c) {
  c = max(c, 0.0);
  return mix(c * 12.92, 1.055 * pow(c, vec3(1.0 / 2.4)) - 0.055, step(0.0031308, c));
}
float grain(vec2 p) { return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453); }
float box(vec2 p, vec2 size, float soft) {
  vec2 q = abs(p) - size;
  return 1.0 - smoothstep(-soft, soft, max(q.x, q.y));
}

// What the wet surface mirrors: a wall in its own color, a bright window at the upper left, a soft lamp at the right.
vec3 room(vec3 r) {
  vec3 c = mix(wall * 0.55, wall * 1.5 + 0.10, smoothstep(-0.7, 0.9, r.y));
  vec2 w = r.xy - vec2(-0.50, 0.56);
  w = mat2(0.96, 0.28, -0.28, 0.96) * w;
  float window = box(w, vec2(0.20, 0.17), 0.035) * (1.0 - 0.75 * box(w, vec2(0.012, 0.3), 0.012)) * (1.0 - 0.75 * box(w - vec2(0.0, 0.01), vec2(0.3, 0.010), 0.012));
  float lamp = box(r.xy - vec2(0.74, -0.10), vec2(0.045, 0.34), 0.06);
  return c + vec3(1.0, 0.985, 0.95) * window * 2.6 + vec3(0.85, 0.93, 1.0) * lamp * 0.55;
}
`;

export const LIGHT = COMMON + `
uniform sampler2D field;
uniform sampler2D detailA;
uniform sampler2D detailB;
uniform sampler2D picture;
uniform float unit;               // size of one canvas point
uniform vec3 wall;                // color of the wall, linear
uniform vec4 pose;
uniform float detailOfA;
uniform float detailOfB;
uniform float pictureShown;
uniform vec2 pictureSize;         // width and height, the larger one is 1
uniform float paint;              // strength of the colors while a picture is being painted
uniform vec3 blots[${RING}];      // x, y, radius of the blots of color
uniform vec2 place;
uniform vec4 ring;
uniform float scan;               // height of the light that reads a photo, 9 if there is none
uniform float glow;               // the voice makes the body a little brighter
uniform float time;
uniform vec2 fieldTexel;
uniform vec3 ownGlaze;            // color of the avatar itself
uniform sampler2D crowd;
uniform sampler2D glazes;
uniform sampler2D made;           // clear and glow of the other things
uniform float crowded;
// The avatar itself can consist of several layers.
uniform vec2 ownMade;
uniform sampler2D colorsA;
uniform sampler2D colorsB;
uniform sampler2D numbersB;
uniform float colorsOfA;          // how much of its colors can be seen
uniform float colorsOfB;
uniform vec4 looks[16];
uniform vec4 ownFilling;          // color of the liquid in it, and its height. 9 if there is none
uniform vec4 lamps[${MOST_LAMPS}];      // x, y, size, strength
uniform vec3 lampColors[${MOST_LAMPS}];
${PAINT}

${ROOM}
vec3 pot(int i) {
  i = i % 6;
  return i == 0 ? vec3(0.86, 0.045, 0.10) : i == 1 ? vec3(1.0, 0.60, 0.035) : i == 2 ? vec3(0.035, 0.24, 0.78)
       : i == 3 ? vec3(0.055, 0.50, 0.19) : i == 4 ? vec3(0.95, 0.20, 0.42) : vec3(0.32, 0.10, 0.66);
}
vec2 at(vec2 p) { return p / (2.0 * reach) + 0.5; }
float outline(vec2 p) {
  vec2 st = at(p), inside = clamp(st, 0.002, 0.998);
  return texture(field, inside).r + length((st - inside) * 2.0 * reach);
}
void main() {
  vec2 p = (uv * 2.0 - 1.0) * reach;
  float d = outline(p);
  float covered = smoothstep(unit, -unit, d);
  vec3 color = vec3(0.0);
  float opaque = covered;

  if (covered < 1.0) {
    // The shadow on the wall: a wide soft one and a narrow dark one where the body touches the wall.
    float far = smoothstep(0.30, -0.22, outline(p - vec2(0.11, -0.20)));
    float near = smoothstep(0.075, -0.05, outline(p - vec2(0.03, -0.055)));
    float shadow = 1.0 - (1.0 - 0.40 * far) * (1.0 - 0.38 * near);
    vec2 toEdge = smoothstep(reach, reach - 0.12, abs(p));
    shadow *= toEdge.x * toEdge.y;
    vec3 halo = vec3(0.0);
    if (crowded > 0.5) {
      vec4 c = texture(glazes, at(p));
      halo = c.rgb;
    } else if (ownMade.y > 0.0) {
      halo = ownGlaze * ownMade.y * 0.55 * exp(-max(d, 0.0) * 9.0) * smoothstep(0.42, 0.10, d);
    }
    // Light lies on the wall, so there is less shadow.
    float strongest = max(halo.r, max(halo.g, halo.b)), bright = clamp(strongest * 1.6, 0.0, 1.0);
    opaque = mix(max(shadow * (1.0 - bright), bright * 0.75), 1.0, covered);
    // It becomes weaker, but it keeps its color.
    color = toScreen(halo / max(strongest, 1e-4)) * pow(strongest, 0.75) * (1.0 - covered) * toEdge.x * toEdge.y;
  }
  if (covered > 0.0) {
    vec2 st = at(p);
    vec2 e = fieldTexel * 1.25;
    vec2 rise = texture(field, st + vec2(e.x, 0.0)).gb - texture(field, st - vec2(e.x, 0.0)).gb;
    float dx = rise.x + rise.y;
    rise = texture(field, st + vec2(0.0, e.y)).gb - texture(field, st - vec2(0.0, e.y)).gb;
    float dy = rise.x + rise.y;
    vec2 slope = vec2(dx, dy) / (2.0 * e * 2.0 * reach);

    // Eyes and folds of the sculptures. They appear when the liquid has settled.
    vec2 q = p - place;
    q.x -= pose.z * (q.y + 0.8);
    float tc = cos(pose.w), ts = sin(pose.w);
    q = mat2(tc, ts, -ts, tc) * q;
    q /= pose.xy;
    vec2 ds = vec2(q.x, -q.y) * 0.5 + 0.5;
    float fold = 0.0;
    if (detailOfA + detailOfB > 0.01 && max(abs(q.x), abs(q.y)) < 0.99) {
      const float t = 1.0 / 512.0;
      vec3 a = vec3(texture(detailA, ds).r, texture(detailA, ds + vec2(t, 0.0)).r, texture(detailA, ds + vec2(0.0, t)).r);
      vec3 b = vec3(texture(detailB, ds).r, texture(detailB, ds + vec2(t, 0.0)).r, texture(detailB, ds + vec2(0.0, t)).r);
      vec3 m = (a - 0.5) * detailOfA + (b - 0.5) * detailOfB;
      vec2 folds = vec2(m.y - m.x, -(m.z - m.x)) * 7.0 / max(pose.x, 0.3);
      slope += mat2(tc, -ts, ts, tc) * folds;
      fold = m.x;
    }

    vec3 glaze = ownGlaze;
    vec2 look = ownMade;
    if (colorsOfA > 0.01) {
      vec4 c = texture(colorsA, ds);
      glaze = mix(glaze, c.rgb, c.a * colorsOfA);
    }
    if (colorsOfB > 0.01) {
      vec3 c = ownGlaze;
      vec2 m = ownMade;
      painted(colorsB, numbersB, clamp(ds, 0.004, 0.996), c, m);
      glaze = mix(glaze, c, colorsOfB);
      look = mix(look, m, colorsOfB);
    }
    if (ownFilling.a < 8.0) {
      float high = q.y, surfaceAt = ownFilling.a + 0.014 * sin(q.x * 9.0 + time * 2.3) + 0.008 * sin(q.x * 17.0 - time * 3.1);
      float filled = smoothstep(surfaceAt + 0.012, surfaceAt - 0.012, high), edge = exp(-pow((high - surfaceAt) / 0.028, 2.0));
      glaze = mix(glaze, mix(ownFilling.rgb, vec3(1.0), 0.35 * edge), filled);
      look.x = mix(look.x, 0.0, filled);
    }
    float behind = 0.0;
    if (crowded > 0.5) {
      float share = texture(field, st).a;
      vec4 c = texture(glazes, st);
      glaze = mix(glaze, c.rgb / max(c.a, 1e-5), share);
      vec4 other = texture(made, st);
      look = mix(look, other.rg / max(other.a, 1e-5), share);
      vec4 m = texture(crowd, st), mx = texture(crowd, st + vec2(e.x, 0.0)), my = texture(crowd, st + vec2(0.0, e.y));
      float f = m.g / max(m.a, 1e-5);
      slope += vec2(mx.g / max(mx.a, 1e-5) - f, my.g / max(my.a, 1e-5) - f) * 5.0 * share * step(0.9, min(m.a, min(mx.a, my.a)));
      fold = mix(fold, f - 0.5, share);
      behind = clamp(m.b, 0.0, 1.0);
    }

    vec3 n = normalize(vec3(-slope * 1.35, 1.0));
    vec3 light = normalize(vec3(-0.46, 0.64, 0.62));
    float facing = dot(n, light);
    float lit = smoothstep(-0.45, 1.0, facing);

    vec3 white = vec3(0.955, 0.962, 0.97);
    vec3 sky = mix(vec3(0.68), wall * 0.8 + 0.50, 0.40);
    vec3 bounce = wall * 1.05 + 0.24;
    vec3 around = mix(bounce, sky, smoothstep(-0.95, 0.75, n.y)) * 0.62, direct = vec3(1.0, 0.985, 0.955) * lit * 0.60;
    // A lamp in the scene is brighter than the room. The side that looks away from it is dark.
    vec3 lamp = vec3(0.0);
    float night = 0.0;
    for (int i = 0; i < ${MOST_LAMPS}; i++) {
      if (lamps[i].w <= 0.0) continue;
      vec2 way = lamps[i].xy - p;
      float far = length(way);
      float reached = smoothstep(-0.10, 0.75, dot(n, normalize(vec3(way, 0.10 + 0.12 * far))));
      lamp += lamps[i].w * mix(lampColors[i], vec3(1.0), 0.62) * reached * 1.25 / (1.0 + far * 0.35);
      night = max(night, lamps[i].w * step(lamps[i].z * 1.04, far));
    }
    vec3 body = white * (around * (1.0 - 0.84 * night) + direct * (1.0 - 0.94 * night) + lamp * night);
    // Milk lets some light through where it is thin.
    float thin = 1.0 - smoothstep(0.0, 0.20, -d);
    body = mix(body, body * (wall * 0.9 + 0.62), thin * 0.45);
    body *= 1.0 + min(fold, 0.0) * 0.85 + max(fold, 0.0) * 0.10;
    body *= 1.0 + glow * 0.10;
    body *= glaze * mix(1.0, 1.12, step(glaze.g, 0.99));
    // A solid thing throws a shadow on what lies behind it.
    body *= 1.0 - 0.55 * behind;

    if (paint > 0.01) {
      vec3 ink = vec3(1.0);
      // The colors do not lie still: they are stirred slowly and run into each other.
      vec2 w = q + 0.075 * vec2(sin(q.y * 6.0 + time * 0.9) + 0.6 * sin(q.y * 13.0 - time * 0.7),
                                cos(q.x * 5.5 - time * 0.8) + 0.6 * sin(q.x * 11.0 + time * 0.6));
      for (int i = 0; i < ${RING}; i++) {
        if (blots[i].z == 0.0) break;
        ink = mix(ink, pot(i), smoothstep(blots[i].z, blots[i].z * 0.86, length(w - blots[i].xy)));
      }
      // The drops of the ring are the pots of paint.
      float turn = fract(atan(p.x, p.y) / 6.2831853 - ring.w + 1.0) * ${RING}.0;
      float angle = ((floor(turn) + 0.5) / ${RING}.0 + ring.w) * 6.2831853;
      if (length(p - vec2(sin(angle), cos(angle)) * ring.x) < ring.z * 1.5) ink = pot(int(turn));
      body = mix(body, body * ink * 1.12, paint);
    }

    if (pictureShown > 0.001) {
      vec2 ps = vec2(q.x, -q.y) / (0.80 * pictureSize) * 0.5 + 0.5;
      float cloud = 0.5 + 0.25 * sin(p.x * 7.0 + 1.3 * sin(p.y * 5.0 + time * 0.4)) + 0.25 * sin(p.y * 8.0 - 1.7 * sin(p.x * 4.0));
      float shown = smoothstep(cloud - 0.12, cloud + 0.12, pictureShown * 1.35 - 0.16 - 0.10 * length(q));
      shown *= smoothstep(-0.035, -0.060, d) * step(abs(q.x), 0.80 * pictureSize.x) * step(abs(q.y), 0.80 * pictureSize.y);
      vec3 painted = pow(texture(picture, ps).rgb, vec3(2.2));
      body = mix(body, painted * (0.90 + 0.16 * lit), shown);
      n = normalize(mix(n, vec3(0.0, 0.0, 1.0), shown * 0.85));
    }

    float beam = exp(-pow((q.y - scan) / 0.13, 2.0));
    body += body * beam * 0.55 + beam * 0.10;

    vec3 mirrored = reflect(vec3(0.0, 0.0, -1.0), n);
    float fresnel = 0.035 + 0.70 * pow(1.0 - clamp(n.z, 0.0, 1.0), 4.0);
    vec3 shine = room(mirrored);
    // In the dark there is less to mirror.
    shine *= 1.0 - 0.6 * night;
    body += (shine - body * 0.4) * fresnel + max(shine - 1.0, 0.0) * 0.34;
    // Whatever glows does not need any light, but it keeps its form.
    float ember = clamp(look.y, 0.0, 1.4);
    body = mix(body, glaze * (1.02 + 0.30 * n.z) + 0.10 * n.z, min(1.0, ember) * 0.86) + glaze * max(0.0, ember - 1.0) * 0.6;
    // Through a clear liquid the wall can be seen, except at its edges.
    float through = clamp((look.x - 0.42) / 0.4, 0.0, 1.0) * (1.0 - clamp(fresnel * 1.5 + max(shine.g - 1.0, 0.0), 0.0, 0.92));
    opaque = mix(opaque, opaque * 0.34, through * covered);
    body *= mix(1.0, 0.34, through);
    color += (toScreen(body) + (grain(uv * 1000.0 + fract(time)) - 0.5) / 220.0) * covered;
  }
  // The browser puts this over the wall. Shadow is black with little opacity.
  result = vec4(min(color, vec3(opaque)), opaque);
}`;
