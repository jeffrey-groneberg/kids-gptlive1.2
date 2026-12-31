/** Four soft samples instead of one. Without this the facets of the small textures are visible in the reflections. */
export const SMOOTH = `
vec3 smoothSample(sampler2D map, vec2 at) {
  vec2 size = vec2(textureSize(map, 0));
  vec2 st = at * size - 0.5;
  vec2 i = floor(st), f = st - i;
  vec2 f2 = f * f, f3 = f2 * f;
  vec2 w0 = (1.0 - f) * (1.0 - f) * (1.0 - f) / 6.0;
  vec2 w1 = (4.0 - 6.0 * f2 + 3.0 * f3) / 6.0;
  vec2 w3 = f3 / 6.0;
  vec2 w2 = 1.0 - w0 - w1 - w3;
  vec2 g0 = w0 + w1, g1 = w2 + w3;
  vec2 h0 = (i - 0.5 + w1 / g0) / size, h1 = (i + 1.5 + w3 / g1) / size;
  return (texture(map, vec2(h0.x, h0.y)).rgb * g0.x + texture(map, vec2(h1.x, h0.y)).rgb * g1.x) * g0.y
       + (texture(map, vec2(h0.x, h1.y)).rgb * g0.x + texture(map, vec2(h1.x, h1.y)).rgb * g1.x) * g1.y;
}
`;
