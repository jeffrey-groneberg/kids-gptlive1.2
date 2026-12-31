import type {Paint} from './elements.ts';

/** Everything is liquid. This is what the shaders have to know about it. */
export interface Look {
  /** The color as light, not as a screen color. */
  color: [number, number, number];
  /** How much can be seen through it: 0 is thick as cream, 1 is clear as water. */
  clear: number;
  /** How much it shines by itself, like lava. */
  glow: number;
}

const LIQUIDS: Record<string, {clear: number; glow: number; color: string}> = {
  thick: {clear: 0, glow: 0, color: '#ffffff'},
  clear: {clear: 0.8, glow: 0, color: '#8fd0ff'},
  glowing: {clear: 0, glow: 1, color: '#ffe3a0'},
};

const linear = (channel: number) => channel <= 0.04045 ? channel / 12.92 : ((channel + 0.055) / 1.055) ** 2.4;
const channels = (color: string) => [1, 3, 5].map(at => parseInt(color.slice(at, at + 2), 16) / 255);

/** A thick liquid looks a little paler than the same color on a screen, so its color is a bit deeper. */
const light = (color: string) => channels(color).map(channel => linear(channel) ** 1.08) as [number, number, number];

export function lookOf({color, liquid}: Paint): Look {
  const kind = LIQUIDS[liquid ?? 'thick'] ?? LIQUIDS.thick;
  return {clear: kind.clear, glow: kind.glow, color: light(color ?? kind.color)};
}

/** Is the color so light that dark words are easier to read on it? */
export const isLight = (color: string | null) => {
  if (color === null) return true;
  const [red, green, blue] = channels(color);
  return red * 0.3 + green * 0.59 + blue * 0.11 > 0.6;
};

/** The same color for words on a dark wall. */
export const forWords = (color: string | null) => color === null ? 'white' : `color-mix(in oklab, ${color}, white 48%)`;
