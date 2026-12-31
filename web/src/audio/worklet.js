/** Samples in one message: 40 ms. */
const PIECE = 960;

/**
 * Runs beside the page, so the sound does not stutter when the page is busy. "ear" collects the microphone in pieces of 40 ms. "mouth"
 * plays the pieces that arrive from the server one after the other.
 */
class Ear extends AudioWorkletProcessor {
  constructor() {
    super();
    this.begin();
  }

  begin() {
    this.piece = new Int16Array(PIECE);
    this.filled = 0;
  }

  process([microphone], [output]) {
    const heard = microphone[0];
    if (!heard) return true;
    // It goes on to the avatar, which moves with it.
    output[0].set(heard);
    for (const sample of heard) {
      this.piece[this.filled] = Math.max(-1, Math.min(1, sample)) * 32767;
      if (++this.filled === PIECE) {
        this.port.postMessage(this.piece.buffer, [this.piece.buffer]);
        this.begin();
      }
    }
    return true;
  }
}

const MS = sampleRate / 1000;
/** So short that nobody hears it, but long enough that starting and stopping does not click. */
const FADE = Math.round(8 * MS);
const SMALLEST_CUSHION = 240;
const LARGEST_CUSHION = 600;
/** Quieter than this is a pause between words. */
const QUIET = 0.01;

/**
 * The voice arrives in real time, so a piece that is late would leave a hole in the middle of a word. Therefore:
 *
 * - An answer starts when a small cushion of sound has been collected.
 * - When the cushion becomes thin, the next pause between two words is made longer until it is thick again.
 * - If there is a hole anyway, the cushion grows for the rest of the talk.
 */
class Mouth extends AudioWorkletProcessor {
  constructor({processorOptions}) {
    super();
    this.pieces = [];
    this.position = 0;
    this.stored = 0;
    this.cushion = Math.max(SMALLEST_CUSHION, Math.min(LARGEST_CUSHION, processorOptions?.cushion ?? SMALLEST_CUSHION));
    this.waiting = true;
    this.waited = 0;
    this.sinceEmpty = 0;
    this.brokeOff = false;
    this.withoutHole = 0;
    this.stretched = 0;
    this.volume = 0;
    this.loudness = 0;
    this.port.onmessage = ({data}) => {
      if (data === 'silence') {
        this.shortenTo(FADE);
      } else {
        const piece = new Int16Array(data);
        this.pieces.push(piece);
        this.stored += piece.length;
      }
    };
  }

  /** Keeps just enough to fade out. */
  shortenTo(samples) {
    const piece = this.pieces[0];
    if (!piece || this.waiting) {
      this.pieces = [];
      this.position = this.stored = 0;
      return;
    }
    this.loudness = 0;
    this.pieces = [piece.subarray(0, Math.min(piece.length, this.position + samples))];
    this.stored = this.pieces[0].length - this.position;
  }

  process(_, [output]) {
    const out = output[0];
    const passed = out.length / MS;
    if (this.waiting) {
      this.sinceEmpty += passed;
      if (this.stored === 0) return true;
      this.waited += passed;
      // A very short answer never fills the cushion, so it does not wait forever.
      if (this.stored < this.cushion * MS && this.waited < this.cushion) return true;
      this.start();
    }
    if (this.loudness < QUIET && this.stored < this.cushion * 0.5 * MS && this.stretched < this.cushion && this.stored > 0) {
      this.stretched += passed;
      this.volume = 0;
      return true;
    }
    let loudest = 0;
    for (let i = 0; i < out.length; i++) {
      if (this.stored === 0) {
        this.waiting = true;
        this.waited = 0;
        this.sinceEmpty = 0;
        this.brokeOff = this.loudness > QUIET;
        this.volume = 0;
        break;
      }
      const piece = this.pieces[0];
      this.volume = Math.min(1, this.volume + 1 / FADE, this.stored / FADE);
      const sample = piece[this.position++] / 32768;
      out[i] = sample * this.volume;
      loudest = Math.max(loudest, Math.abs(sample));
      this.stored--;
      if (this.position === piece.length) {
        this.pieces.shift();
        this.position = 0;
      }
    }
    this.loudness += (loudest - this.loudness) * 0.35;
    if (this.stored > this.cushion * 0.8 * MS) this.stretched = 0;
    this.withoutHole += passed;
    if (this.withoutHole > 30_000 && this.cushion > SMALLEST_CUSHION) this.resize(-50);
    return true;
  }

  start() {
    // The voice ended in the middle of a word and goes on now: the sound was late.
    if (this.brokeOff && this.sinceEmpty < 2000) {
      this.port.postMessage({hole: Math.round(this.sinceEmpty)});
      this.resize(100);
    }
    this.brokeOff = false;
    this.waiting = false;
    this.stretched = 0;
  }

  resize(change) {
    this.cushion = Math.max(SMALLEST_CUSHION, Math.min(LARGEST_CUSHION, this.cushion + change));
    this.withoutHole = 0;
    this.port.postMessage({cushion: this.cushion});
  }
}

registerProcessor('ear', Ear);
registerProcessor('mouth', Mouth);
