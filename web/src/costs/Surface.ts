/** Where waves are calculated, from the left edge to the right one. */
export const COLUMNS = 64;

/** How stiff the surface is, how fast it wants to be level again, and how soon it is calm. */
const TENSION = 620;
const LEVEL = 20;
const CALM = 2.1;
/** Thick like cream: neighbors move together, so there are no sharp waves. */
const THICK = 0.10;
const STEP = 1 / 120;

/** The surface of a liquid from the side. Every column pulls its neighbors along, so waves travel and come back from the edge. */
export class Surface {
  readonly heights = new Float32Array(COLUMNS);
  private readonly speeds = new Float32Array(COLUMNS);
  private readonly around = new Float32Array(COLUMNS);
  private rest = 0;

  /** Something falls into it, or a finger presses on it. x goes from -1 to 1. */
  push(x: number, strength: number, wide = 0.12): void {
    for (let i = 0; i < COLUMNS; i++) this.speeds[i] += strength * Math.exp(-(((this.placeOf(i) - x) / wide) ** 2));
  }

  /** Somebody bumps into the glass. */
  tilt(strength: number): void {
    for (let i = 0; i < COLUMNS; i++) this.speeds[i] += strength * this.placeOf(i);
  }

  move(seconds: number): void {
    const {heights, speeds, around} = this;
    for (this.rest += seconds; this.rest >= STEP; this.rest -= STEP) {
      let sum = 0;
      for (let i = 0; i < COLUMNS; i++) {
        const left = heights[Math.max(0, i - 1)], right = heights[Math.min(COLUMNS - 1, i + 1)];
        speeds[i] += (TENSION * (left + right - 2 * heights[i]) - LEVEL * heights[i] - CALM * speeds[i]) * STEP;
      }
      around.set(speeds);
      for (let i = 0; i < COLUMNS; i++) speeds[i] += (around[Math.max(0, i - 1)] + around[Math.min(COLUMNS - 1, i + 1)] - 2 * around[i]) * THICK;
      for (let i = 0; i < COLUMNS; i++) sum += heights[i] += speeds[i] * STEP;
      // Waves neither add nor take away any liquid.
      for (let i = 0; i < COLUMNS; i++) heights[i] -= sum / COLUMNS;
    }
  }

  at(x: number): number {
    return this.heights[Math.max(0, Math.min(COLUMNS - 1, Math.round(((x + 1) / 2) * (COLUMNS - 1))))];
  }

  private placeOf(i: number): number {
    return (i / (COLUMNS - 1)) * 2 - 1;
  }
}

/** Something that is pulled to its goal like by a spring, and swings a little over it. */
export class Spring {
  value = 0;
  goal = 0;
  speed = 0;

  constructor(private readonly stiff: number, private readonly damped: number) {
  }

  move(seconds: number): number {
    for (let rest = seconds; rest > 0; rest -= STEP) {
      const step = Math.min(rest, STEP);
      this.speed += ((this.goal - this.value) * this.stiff - this.speed * this.damped) * step;
      this.value += this.speed * step;
    }
    return this.value;
  }
}
