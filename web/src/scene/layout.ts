import type {Layout} from './elements.ts';

/** How several equal things are arranged. Everything is measured from the middle of all of them. */

export interface Point {
  x: number;
  y: number;
}

/** Between two things there is at least so much of their size, so that everybody can count them. */
const GAP = 0.22;
/** Closer than this, small things flow together, see SHARPNESS in Crowd.ts. And the camera sometimes goes back a little. */
const LEAST_GAP = 0.06;
/** The golden angle spreads points without any pattern, like the seeds of a sunflower. */
const GOLDEN = Math.PI * (3 - Math.sqrt(5));

/** Rows that are as even as possible: 10 are 5 + 5, and 7 are 4 + 3. */
function rows(count: number, most: number): number[] {
  const lines = Math.ceil(count / Math.max(1, most));
  return Array.from({length: lines}, (_, line) => Math.floor(count / lines) + (line < count % lines ? 1 : 0));
}

function lines(each: number[], stepX: number, stepY: number): Point[] {
  return each.flatMap((count, line) => Array.from({length: count}, (_, i) =>
    ({x: (i - (count - 1) / 2) * stepX, y: ((each.length - 1) / 2 - line) * stepY})));
}

/**
 * @param width the whole width of one of them, and its height
 * @param room  how much space there is for all of them
 * @param least for a circle: how far they have to stay away from its middle
 */
export function arranged(layout: Layout, count: number, width: number, height: number, room: {width: number; height: number}, least = 0): Point[] {
  const gapX = Math.max(width * GAP, LEAST_GAP), gapY = Math.max(height * GAP, LEAST_GAP), stepX = width + gapX, stepY = height + gapY;
  switch (layout) {
    case 'row':
      return lines(rows(count, Math.max(1, Math.floor((room.width + gapX) / stepX))), stepX, stepY);
    case 'column': {
      const columns = rows(count, Math.max(1, Math.floor((room.height + gapY) / stepY)));
      return columns.flatMap((many, column) => Array.from({length: many}, (_, i) =>
        ({x: (column - (columns.length - 1) / 2) * stepX, y: ((many - 1) / 2 - i) * stepY})));
    }
    case 'grid': {
      // As many columns as make the grid look like the room.
      const across = Math.round(Math.sqrt((count * stepY * room.width) / (stepX * room.height)));
      return lines(rows(count, Math.max(1, Math.min(count, across))), stepX, stepY);
    }
    case 'circle': {
      const step = Math.hypot(stepX, stepY) / Math.SQRT2;
      const radius = Math.max(least, count < 2 ? least : step / (2 * Math.sin(Math.PI / count)));
      return Array.from({length: count}, (_, i) =>
        ({x: Math.sin((2 * Math.PI * i) / count) * radius, y: Math.cos((2 * Math.PI * i) / count) * radius}));
    }
    case 'pile': {
      // The lowest row is the longest one.
      let base = 1;
      while ((base * (base + 1)) / 2 < count) base++;
      const each: number[] = [];
      for (let left = count, row = base; left > 0; left -= row, row--) each.unshift(Math.min(left, row));
      return lines(each, width * 1.04, height * 0.9);
    }
    case 'scattered': {
      const step = Math.max(stepX, stepY) * 0.62;
      return Array.from({length: count}, (_, i) =>
        ({x: Math.cos(i * GOLDEN) * Math.sqrt(i + 0.35) * step, y: Math.sin(i * GOLDEN) * Math.sqrt(i + 0.35) * step}));
    }
  }
}

/** The area that something covers. */
export interface Box {
  left: number;
  right: number;
  top: number;
  bottom: number;
}

export const NOWHERE: Box = {left: Infinity, right: -Infinity, top: -Infinity, bottom: Infinity};

export const around = (boxes: Box[]): Box => boxes.reduce((all, box) => ({left: Math.min(all.left, box.left), right: Math.max(all.right, box.right),
  top: Math.max(all.top, box.top), bottom: Math.min(all.bottom, box.bottom)}), NOWHERE);

/**
 * Puts different things side by side, in their order, so that they become as large as possible on this stage.
 *
 * @returns how far each box has to be moved
 */
export function sideBySide(boxes: Box[], room: {width: number; height: number}): Point[] {
  let best: Point[] = [], largest = 0;
  const wide = (box: Box) => box.right - box.left, high = (box: Box) => box.top - box.bottom;
  const gap = 0.08 + 0.1 * Math.max(...boxes.map(box => Math.min(wide(box), high(box))));
  for (let across = 1; across <= boxes.length; across++) {
    const each = rows(boxes.length, across), moves: Point[] = [];
    if (each[0] !== across) continue;
    let next = 0, y = 0, widest = 0;
    for (const count of each) {
      const line = boxes.slice(next, next + count), height = Math.max(...line.map(high));
      const width = line.reduce((sum, box) => sum + wide(box), 0) + gap * (count - 1);
      let x = -width / 2;
      for (const box of line) {
        moves.push({x: x - box.left, y: y - height / 2 - (box.top + box.bottom) / 2});
        x += wide(box) + gap;
      }
      widest = Math.max(widest, width);
      y -= height + gap;
      next += count;
    }
    const tall = -y - gap, scale = Math.min(room.width / widest, room.height / tall);
    if (scale > largest * 1.02) {
      largest = scale;
      best = moves.map(({x, y: down}) => ({x, y: down + tall / 2}));
    }
  }
  return best;
}
