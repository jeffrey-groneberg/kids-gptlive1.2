import type {ScreenColor} from './api';

/** The wall behind the avatar. White text is readable on every color. */
export const COLORS: Record<ScreenColor, [number, number, number]> = {
  NIGHT: [39, 51, 95],
  CHERRY: [176, 32, 62],
  TANGERINE: [190, 64, 12],
  FOREST: [27, 108, 68],
  PETROL: [10, 101, 117],
  BLUE: [31, 84, 200],
  VIOLET: [104, 58, 186],
  BERRY: [150, 33, 122],
};

export const css = (color: ScreenColor) => `rgb(${COLORS[color].join(' ')})`;
