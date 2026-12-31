import type {Language} from '../api.ts';
import type {Timing} from './elements.ts';
import {isSaid, plain} from './words.ts';

/** Something that appears at a certain moment. "begun" is that moment in the time of the scene, or null while it waits. */
export interface Cue {
  timing: Timing;
  begun: number | null;
  /** Has the cause happened for which it waits? */
  happened?: () => boolean;
}

/** Words of one expression can have others in between: "der innere, feste Kern". */
const TOGETHER = 5;
/** What was said before the scene came does not appear all at once. */
const ONE_AFTER_THE_OTHER = 0.35;
/** What was never said appears after the voice has ended, one after the other. */
const REST = 1.0;
/** Without any voice the scene does not wait for ever. */
const LONGEST_SILENCE = 7;
/** A cause that never happens does not stop the explanation. */
const LONGEST_CAUSE = 7;

/**
 * Lets things appear in the moment in which the assistant speaks of them. The words arrive a little before the sound, so
 * they come with the time until they can be heard.
 */
export class Cues {
  private readonly language: Language;
  private readonly waiting = new Set<Cue>();
  private said: string[] = [];
  private scheduled: {cue: Cue; at: number}[] = [];
  /** How long nobody has said anything, and whether the answer has ended. */
  private quiet = 0;
  private over = false;
  /** How long nothing has happened for those who wait for a cause. */
  private stuck = 0;

  /** @param before what the assistant has already said in this answer */
  constructor(language: Language, before = '') {
    this.language = language;
    this.said = plain(before);
  }

  /** The scene is not over as long as something waits. */
  get isWaiting(): boolean {
    return this.waiting.size > 0 || this.scheduled.length > 0;
  }

  add(cue: Cue): void {
    if (cue.timing.words.length === 0 && cue.timing.once.length > 0) {
      this.waiting.add(cue);
      return;
    }
    if (cue.timing.words.length === 0) {
      cue.begun = cue.timing.after ?? 0;
      return;
    }
    if (this.matches(cue, 0)) {
      const last = Math.max(0, ...this.scheduled.map(({at}) => at));
      this.scheduled.push({cue, at: last + ONE_AFTER_THE_OTHER});
    } else this.waiting.add(cue);
  }

  /** @param delay seconds until the words can be heard */
  hear(text: string, delay: number): void {
    const first = Math.max(0, this.said.length - TOGETHER);
    this.said.push(...plain(text));
    this.quiet = -delay;
    this.over = false;
    for (const cue of this.waiting) {
      if (!this.matches(cue, first)) continue;
      this.waiting.delete(cue);
      this.scheduled.push({cue, at: delay});
    }
  }

  /** The answer is complete. @param delay seconds until its last words were heard */
  end(delay: number): void {
    this.over = true;
    this.quiet = -delay;
  }

  /** @param complete no more elements will come */
  move(seconds: number, clock: number, complete: boolean): void {
    this.quiet += seconds;
    this.scheduled = this.scheduled.filter(one => {
      one.at -= seconds;
      if (one.at > 0) return true;
      one.cue.begun = clock;
      return false;
    });
    this.causes(seconds, clock, complete);
    if (complete && this.words > 0 && this.quiet > (this.over ? REST : LONGEST_SILENCE)) {
      const next = [...this.waiting].find(({timing}) => timing.words.length > 0)!;
      this.waiting.delete(next);
      next.begun = clock;
      // The next one follows after the same short time.
      this.quiet = 0;
      this.over = true;
      for (const cue of this.waiting) {
        // The layer, its label and its arrow belong together.
        if (cue.timing.words.length === 0 || cue.timing.words.join() !== next.timing.words.join()) continue;
        this.waiting.delete(cue);
        cue.begun = clock;
      }
    }
  }

  /** How many wait for a word. */
  private get words(): number {
    return [...this.waiting].filter(({timing}) => timing.words.length > 0).length;
  }

  /** Whoever waits for a cause begins in the moment in which it happens. */
  private causes(seconds: number, clock: number, complete: boolean): void {
    const waiting = [...this.waiting].filter(({timing}) => timing.once.length > 0);
    let begun = waiting.filter(cue => cue.happened?.());
    this.stuck = begun.length > 0 || waiting.length === 0 || !complete ? 0 : this.stuck + seconds;
    if (this.stuck > LONGEST_CAUSE) begun = waiting.slice(0, 1);
    for (const cue of begun) {
      this.waiting.delete(cue);
      this.stuck = 0;
      if (cue.timing.after) this.scheduled.push({cue, at: cue.timing.after});
      else cue.begun = clock;
    }
  }

  private matches({timing}: Cue, first: number): boolean {
    return timing.words.some(expression => {
      const words = plain(expression);
      if (words.length === 0) return false;
      for (let i = first; i < this.said.length; i++) {
        const near = this.said.slice(i, i + (words.length === 1 ? 1 : TOGETHER));
        if (words.every(word => near.some(said => isSaid(word, said, this.language)))) return true;
      }
      return false;
    });
  }
}
