import type {Behavior} from './elements.ts';

/** How a thing moves by itself at one moment. */
export interface Movement {
  x: number;
  y: number;
  /** Degrees. */
  turn: number;
  size: number;
}

const noise = (time: number) => Math.sin(time * 9.1) * 0.5 + Math.sin(time * 17.3 + 1.7) * 0.3 + Math.sin(time * 31.7 + 0.4) * 0.2;
const soft = (part: number) => {
  const inside = Math.max(0, Math.min(1, part));
  return inside * inside * (3 - 2 * inside);
};

/**
 * @param seconds since the thing appeared
 * @param size    half of its longer side
 * @param number  every copy moves a little differently, as living things do
 */
export function movement(does: Behavior | null, seconds: number, size: number, number: number): Movement {
  const result: Movement = {x: 0, y: 0, turn: 0, size: 1};
  if (!does) return result;
  const time = seconds * does.speed, shifted = time + number * 1.37;
  for (const kind of does.kinds) {
    switch (kind) {
      case 'spin':
        result.turn -= time * 50;
        break;
      case 'float':
        result.x += Math.sin(shifted * 0.8) * 0.018;
        result.y += Math.sin(shifted * 1.25) * 0.035;
        result.turn += Math.sin(shifted * 0.9 + 1) * 2.5;
        break;
      case 'bounce':
        result.y += Math.abs(Math.sin(shifted * 3)) * Math.min(0.2, size * 0.6);
        break;
      case 'jump': {
        const part = (shifted % 1.7) / 0.7;
        if (part < 1) result.y += 4 * part * (1 - part) * Math.min(0.3, size * 0.9);
        break;
      }
      case 'walk':
        result.x += Math.sin(shifted * 0.55) * 0.12;
        result.y += Math.abs(Math.sin(shifted * 4.2)) * size * 0.07;
        result.turn += Math.sin(shifted * 4.2) * 3;
        break;
      case 'swim':
        result.x += Math.sin(shifted * 0.6) * 0.09;
        result.y += Math.sin(shifted * 1.2) * 0.03;
        result.turn += Math.sin(shifted * 1.9) * 3.5;
        break;
      case 'swing':
        result.turn += Math.sin(shifted * 2.1) * 13;
        result.x += Math.sin(shifted * 2.1) * size * 0.12;
        break;
      case 'shake':
        result.x += Math.sin(shifted * 43) * Math.min(0.014, size * 0.06);
        result.turn += Math.sin(shifted * 37) * 1.6;
        break;
      case 'nod':
        result.turn += Math.sin(shifted * 2.4) * 6;
        break;
      case 'pulse': {
        // Twice in a row and then a pause, like a heart.
        const beat = (time * 1.15) % 1;
        result.size *= 1 + 0.10 * Math.exp(-(((beat - 0.12) / 0.07) ** 2)) + 0.06 * Math.exp(-(((beat - 0.36) / 0.08) ** 2));
        break;
      }
      case 'grow':
        result.size *= 0.2 + 0.8 * soft(time / 6);
        break;
      case 'shrink':
        result.size *= 1 - 0.65 * soft(time / 6);
        break;
      case 'rise':
        result.y -= 0.7 * (1 - soft(time / 5));
        break;
      case 'fall': {
        const part = Math.min(1, time / 1.6);
        result.y += 0.8 * (1 - part * part);
        break;
      }
      case 'flicker':
        result.size *= 1 + 0.045 * noise(shifted);
        break;
    }
  }
  return result;
}
