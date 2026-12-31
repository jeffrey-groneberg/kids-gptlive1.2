export type Activity = 'THINKING' | 'PAINTING' | 'SEARCHING' | 'LOOKING';

/** What the body has to do for a wait. */
export interface Body {
  push(x: number, y: number, radius: number, strength: number): void;
  kick(speed: number): void;
}

interface Work {
  activity: Activity;
  since: number;
  seconds: number;
}

/** So many drops make a full ring. The shader needs the same number. */
export const RING = 12;
const RADIUS = 0.87;
const CLOSING_SECONDS = 0.42;

/** Where the blots of color fall while a picture is painted. They fill the canvas evenly, like seeds in a sunflower. */
export const BLOTS: [number, number][] = Array.from({length: RING}, (_, i) => {
  const distance = 0.72 * Math.sqrt((i + 0.5) / RING);
  return [Math.cos(i * 2.4 + 0.6) * distance, Math.sin(i * 2.4 + 0.6) * distance];
});

/**
 * Shows that something is happening while people wait. It is made of the same liquid as the body:
 *
 * - Thinking takes a moment: three drops rise at the shoulder, like a thought bubble in a comic.
 * - Longer work has a ring. Drops appear one after the other, so everybody sees how far it is, also without reading.
 *   When the work is finished, the ring falls into the body and the result comes out of it.
 */
export class Waiting {
  /** How many drops of the ring are there. The app plays a quiet sound for each. */
  onDrop: (number: number) => void = () => {};
  /** The full ring has fallen into the body. */
  onSwallow: () => void = () => {};

  private readonly works: Work[] = [];
  private shown = 0;
  private closing = -1;
  private closed: Activity | null = null;
  private thought = 0;
  private color = 0;
  private turn = 0;

  begin(activity: Activity, seconds: number, now: number): void {
    if (!this.works.some(work => work.activity === activity)) this.works.push({activity, seconds, since: now});
  }

  finish(activity: Activity): void {
    const position = this.works.findIndex(work => work.activity === activity);
    if (position < 0) return;
    const before = this.main;
    this.works.splice(position, 1);
    if (before && before !== this.main) this.close(before);
  }

  clear(): void {
    const before = this.main;
    this.works.length = 0;
    if (before) this.close(before);
  }

  private close(work: Work): void {
    this.closing = 0;
    this.closed = work.activity;
    if (this.shown === 0) this.shown = 0.01;
  }

  /** The work that decides how the body looks: the newest one that takes longer than a moment. */
  get main(): Work | null {
    return this.works.findLast(work => work.activity !== 'THINKING') ?? null;
  }

  get active(): boolean {
    return this.works.length > 0;
  }

  /** What the ring stands for, also during the short time in which it falls into the body. */
  get visible(): Activity | null {
    return this.closing >= 0 ? this.closed : this.main?.activity ?? null;
  }

  /** The body makes room for the ring. */
  get size(): number {
    const visible = this.visible;
    if (!visible) return this.thought > 0.5 ? 0.92 : 1;
    return {PAINTING: 0.62, LOOKING: 0.62, SEARCHING: 0.68, THINKING: 1}[visible];
  }

  /** How far the work is. The end is never promised: the last drop only comes when it is really finished. */
  private progress(work: Work, now: number): number {
    const part = (now - work.since) / work.seconds;
    return part < 0.8 ? part * 0.9 : 0.72 + 0.2 * (1 - Math.exp((0.8 - part) * 2.5));
  }

  move(seconds: number, now: number, body: Body): void {
    const main = this.main;
    const thinking = !main && this.works.length > 0 && this.closing < 0;
    this.thought += ((thinking ? 1 : 0) - this.thought) * Math.min(1, seconds * 7);
    this.color += ((this.visible === 'PAINTING' ? 1 : 0) - this.color) * Math.min(1, seconds * (main ? 6 : 1.2));

    if (this.closing >= 0) {
      const full = this.shown >= RING;
      this.shown = Math.min(RING, this.shown + seconds * 45);
      if (full) this.closing += seconds;
      if (this.closing >= CLOSING_SECONDS) {
        this.shown = 0;
        this.closing = -1;
        this.closed = null;
        body.push(0, 0, 0.42, 0.10);
        body.kick(-2.4);
        this.onSwallow();
      }
      return;
    }
    if (!main) return;
    // The first drop always appears at the top.
    this.turn = this.shown === 0 ? -0.5 / RING : this.turn + seconds * 0.006;
    const before = Math.floor(this.shown);
    const goal = Math.min(RING - 1, Math.floor(this.progress(main, now) * RING) + 1);
    this.shown = Math.min(goal, this.shown + seconds * 4);
    if (Math.floor(this.shown) > before) {
      this.onDrop(before);
      if (main.activity === 'PAINTING') body.push(BLOTS[before][0] * this.size, BLOTS[before][1] * this.size, 0.13, -0.07);
    }
  }

  /** Radius, number of drops, size of the drops and turn of the ring. */
  get ring(): [number, number, number, number] {
    if (this.shown <= 0) return [RADIUS, 0, 0, 0];
    const fall = Math.max(0, this.closing) / CLOSING_SECONDS;
    return [RADIUS * (1 - 0.62 * fall * fall * fall), this.shown, 0.058 * (1 + 0.5 * fall), this.turn];
  }

  /** The three thought drops as x, y and radius. */
  thoughts(now: number, gentle: boolean): [number, number, number][] {
    if (this.thought < 0.03) return [];
    return ([[0.63, 0.68, 0.042], [0.73, 0.86, 0.06], [0.82, 1.08, 0.082]] as const).map(([x, y, radius], i) => {
      const there = Math.max(0, Math.min(1, this.thought * 1.9 - i * 0.42));
      const hop = gentle ? 0 : Math.max(0, Math.sin(now * 5.2 - i * 0.95)) * 0.07;
      const out = there * there * (3 - 2 * there);
      return [x * (0.6 + 0.4 * out), y * (0.6 + 0.4 * out) + hop * out, radius * out];
    });
  }

  /** The blots of color as x, y and radius. */
  get blots(): [number, number, number][] {
    return BLOTS.map(([x, y], i) => {
      const age = Math.max(0, this.shown - i);
      return [x, y, age === 0 ? 0 : 0.37 * (1 - Math.exp(-age * 0.9)) + 0.05];
    });
  }

  /** How strong the colors are. */
  get paint(): number {
    return this.color;
  }

  /** Where the light is that reads a photo, from 1 (top) to -1, or null. */
  scan(now: number): number | null {
    return this.main?.activity === 'LOOKING' ? Math.cos(((now - this.main.since) * Math.PI) / 1.6) * 0.86 : null;
  }

  /** The magnifying glass wanders while it searches. */
  place(now: number, gentle: boolean): [number, number] {
    if (gentle || this.main?.activity !== 'SEARCHING') return [0, 0];
    const t = now - this.main.since;
    return [Math.sin(t * 1.9) * 0.13, Math.sin(t * 2.9) * 0.08];
  }
}
