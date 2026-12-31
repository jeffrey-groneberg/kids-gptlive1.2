import type {Point} from './layout.ts';

/** A way through several points. Its corners are round, because a liquid never turns on the spot. */
export interface Path {
  length: number;
  /** @param part from 0 (start) to 1 (end) */
  at: (part: number) => Point;
  /** Short straight pieces, for drawing. */
  points: Point[];
}

/** Of the shorter side of a corner, so much is round. */
const ROUND = 0.32;
const LARGEST_ROUND = 0.16;
const STEPS = 6;

export function path(corners: Point[]): Path {
  const points: Point[] = [corners[0]];
  for (let i = 1; i < corners.length - 1; i++) {
    const [before, corner, after] = [corners[i - 1], corners[i], corners[i + 1]];
    const first = Math.hypot(corner.x - before.x, corner.y - before.y) || 1e-6, second = Math.hypot(after.x - corner.x, after.y - corner.y) || 1e-6;
    const round = Math.min(LARGEST_ROUND, first * ROUND, second * ROUND);
    const from = {x: corner.x + ((before.x - corner.x) / first) * round, y: corner.y + ((before.y - corner.y) / first) * round};
    const to = {x: corner.x + ((after.x - corner.x) / second) * round, y: corner.y + ((after.y - corner.y) / second) * round};
    for (let k = 0; k <= STEPS; k++) {
      const t = k / STEPS, a = (1 - t) * (1 - t), b = 2 * t * (1 - t), c = t * t;
      points.push({x: from.x * a + corner.x * b + to.x * c, y: from.y * a + corner.y * b + to.y * c});
    }
  }
  if (corners.length > 1) points.push(corners[corners.length - 1]);
  const reached = [0];
  for (let i = 1; i < points.length; i++) reached.push(reached[i - 1] + Math.hypot(points[i].x - points[i - 1].x, points[i].y - points[i - 1].y));
  const length = reached[reached.length - 1];
  return {length, points, at: part => {
    const goal = Math.max(0, Math.min(1, part)) * length;
    let i = 1;
    while (i < points.length - 1 && reached[i] < goal) i++;
    if (points.length < 2) return points[0];
    const step = reached[i] - reached[i - 1], share = step < 1e-9 ? 0 : (goal - reached[i - 1]) / step;
    return {x: points[i - 1].x + (points[i].x - points[i - 1].x) * share, y: points[i - 1].y + (points[i].y - points[i - 1].y) * share};
  }};
}
