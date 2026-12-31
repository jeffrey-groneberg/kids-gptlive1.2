import type {Voice} from '../avatar/LiquidAvatar';
import worklet from './worklet.js?worker&url';

const SAMPLE_RATE = 24_000;

/** A voice that is quieter by this than the one before is somewhere else in the room. The measure is 1 for about 40 decibels. */
const FAR_AWAY = 0.28;
/** After ten seconds even a whisper counts again. */
const FORGETS = 0.05;

/** Listens to a sound and tells how loud its low and high tones are. The avatar moves with it. */
class Meter {
  readonly node: AnalyserNode;
  private readonly tones: Uint8Array<ArrayBuffer>;
  private readonly voice: Voice = {low: 0, high: 0, level: 0};
  /** How loud the person was who is speaking with the assistant. It is slowly forgotten. */
  private near = 0;
  /** How loud it was in the last 1.2 seconds. */
  private readonly before: number[] = [];
  private lastKept = 0;
  private lastRead = 0;

  /** @param ignoresNoise true if it gets used to the noise of the room, for example a vacuum cleaner */
  constructor(context: AudioContext, private readonly ignoresNoise = false) {
    this.node = context.createAnalyser();
    this.node.fftSize = 512;
    this.node.smoothingTimeConstant = 0.55;
    this.tones = new Uint8Array(this.node.frequencyBinCount);
  }

  read = (): Voice => {
    this.node.getByteFrequencyData(this.tones);
    // One step is 47 Hz: 90 to 520 Hz is the melody of a voice, 1.4 to 6 kHz are its consonants.
    this.voice.low = this.average(2, 11);
    this.voice.high = this.average(30, 128);
    this.voice.level = Math.min(1, this.voice.low * 0.8 + this.voice.high * 0.6);
    if (this.ignoresNoise) this.removeNoise();
    return this.voice;
  };

  /** Between two syllables only the noise is left. So the quietest moment of the last second is the noise of the room. */
  private removeNoise(): void {
    const now = performance.now(), {level} = this.voice;
    if (now - this.lastKept > 40) {
      this.lastKept = now;
      this.before.push(level);
      if (this.before.length > 30) this.before.shift();
    }
    const noise = this.before.length < 30 ? 0 : Math.min(...this.before);
    const seconds = Math.min(1, (now - this.lastRead) / 1000);
    this.lastRead = now;
    this.near = Math.max(level, this.near - seconds * FORGETS);
    // A television also has a voice, but it is much quieter than somebody who stands in front of the display.
    const isNear = Math.max(0, Math.min(1, (level - this.near + FAR_AWAY) / 0.08));
    const left = level > 0 ? (Math.max(0, level - noise * 1.2) / level) * isNear : 0;
    this.voice.low *= left;
    this.voice.high *= left;
    this.voice.level *= left;
  }

  private average(from: number, to: number): number {
    let sum = 0;
    for (let i = from; i < to; i++) sum += this.tones[i];
    const loudness = sum / (to - from) / 255;
    return Math.max(0, Math.min(1, (loudness - 0.18) * 1.7));
  }
}

/** Notes that sound friendly in any order. Every drop of the ring is a little higher than the one before. */
const NOTES = [523, 587, 659, 784, 880, 1047, 1175, 1319, 1568, 1760, 2093, 2349];
const CUSHION = 'sound-cushion';
/** The assistant speaks this quietly while somebody talks over it. */
const POLITE = 0.25;
/**
 * Whoever has said more than "mhm" probably wants to say something. It takes so many milliseconds until the server knows,
 * and until then the assistant stays quiet.
 */
const WAITS_FOR_THE_SERVER = 2000;
const MORE_THAN_MHM = 350;
const TICK = 50;

/** The browser keeps the assistant from hearing itself, removes noise and makes quiet voices louder. */
const MICROPHONE: MediaTrackConstraints = {echoCancellation: true, noiseSuppression: true, autoGainControl: true, channelCount: 1};

/**
 * On a touch screen a talk begins as soon as a finger touches, but the browser only takes it for a permission when the finger leaves again.
 * Without a second attempt the first talk after opening the page would stay silent.
 */
function wakeUp(context: AudioContext): void {
  const events = ['pointerup', 'touchend', 'click'] as const, attempt = () => void context.resume().catch(() => undefined);
  events.forEach(event => addEventListener(event, attempt, true));
  context.addEventListener('statechange', () => context.state !== 'suspended' && events.forEach(event => removeEventListener(event, attempt, true)));
  attempt();
}

/** Microphone and loudspeaker of the display. */
export class Sound {
  /** How often the voice broke off because sound was late. */
  holes = 0;
  /** How much sound is collected before the voice starts, in milliseconds. A slow WLAN needs more. */
  cushion = Number(localStorage.getItem(CUSHION) ?? 240);

  private context: AudioContext | null = null;
  private microphone: MediaStream | null = null;
  private mouth: AudioWorkletNode | null = null;
  private person: Meter | null = null;
  private assistant: Meter | null = null;
  private volume: GainNode | null = null;
  private listening = 0;
  private talkedOver = 0;
  private politeUntil = 0;
  /** When the person was heard last, and whether an answer to that is still missing. */
  private lastWord = 0;
  private isAsked = false;
  /** Is told how many milliseconds it was quiet between the person and the answer. */
  onAnswer: (after: number) => void = () => undefined;
  /** Until then nothing is played, because somebody has asked for silence. */
  private hushedUntil = 0;
  /** When the last sound that has arrived will be over. */
  private playedUntil = 0;

  get hearPerson(): () => Voice {
    return this.person!.read;
  }

  get hearAssistant(): () => Voice {
    return this.assistant!.read;
  }

  /** Must be called because of a tap, otherwise the browser allows no sound. */
  async open(onSound: (piece: ArrayBuffer) => void, onMicrophoneLost: () => void): Promise<void> {
    const context = new AudioContext({sampleRate: SAMPLE_RATE, latencyHint: 'balanced'});
    this.context = context;
    wakeUp(context);
    const microphone = await navigator.mediaDevices.getUserMedia({audio: MICROPHONE});
    if (this.context !== context) {
      microphone.getTracks().forEach(track => track.stop());
      return;
    }
    // Take ownership before loading the worklet so close() also releases the mic if loading fails.
    this.microphone = microphone;
    microphone.getAudioTracks()[0].addEventListener('ended', onMicrophoneLost, {once: true});
    await context.audioWorklet.addModule(worklet);
    if (this.context !== context) return;
    this.person = new Meter(context, true);
    this.assistant = new Meter(context);
    const ear = new AudioWorkletNode(context, 'ear', {outputChannelCount: [1]});
    ear.port.onmessage = ({data}: MessageEvent<ArrayBuffer>) => onSound(data);
    new MediaStreamAudioSourceNode(context, {mediaStream: microphone}).connect(ear).connect(this.person.node);

    this.mouth = new AudioWorkletNode(context, 'mouth', {numberOfInputs: 0, outputChannelCount: [1],
      processorOptions: {cushion: this.cushion}});
    this.mouth.port.onmessage = ({data}) => {
      if (data.hole !== undefined) this.holes++;
      if (data.cushion !== undefined) {
        this.cushion = data.cushion;
        localStorage.setItem(CUSHION, String(data.cushion));
      }
    };
    this.volume = new GainNode(context);
    this.mouth.connect(this.assistant.node).connect(this.volume).connect(context.destination);
    this.listening = window.setInterval(() => this.beQuietWhenSomebodySpeaks(), TICK);
  }

  /**
   * It takes a second until the server knows that somebody interrupts. A polite person gets quiet at once, so the
   * assistant does the same.
   */
  private beQuietWhenSomebodySpeaks(): void {
    if (!this.person || !this.assistant || !this.volume || !this.context) return;
    const person = this.person.read().level, assistant = this.assistant.read().level, talksOver = person > 0.25 && assistant > 0.03;
    this.measure(person, assistant);
    this.talkedOver = talksOver ? Math.min(600, this.talkedOver + TICK) : Math.max(0, this.talkedOver - TICK / 2);
    // Only once, because a television in the background never stops.
    if (this.talkedOver >= MORE_THAN_MHM && this.politeUntil === 0) this.politeUntil = performance.now() + WAITS_FOR_THE_SERVER;
    const stays = performance.now() < this.politeUntil;
    if (this.talkedOver === 0 && !stays) this.politeUntil = 0;
    const goal = this.talkedOver >= 200 && (stays || this.politeUntil === 0) || stays ? POLITE : this.talkedOver === 0 || this.politeUntil > 0 ? 1 : null;
    if (goal !== null) this.volume.gain.setTargetAtTime(goal, this.context.currentTime, goal < 1 ? 0.05 : 0.15);
  }

  /** How long it takes until the answer can really be heard. Only the display knows that. */
  private measure(person: number, assistant: number): void {
    if (person > 0.12 && assistant < 0.03) {
      this.lastWord = performance.now();
      this.isAsked = true;
    } else if (assistant > 0.03 && this.isAsked) {
      this.isAsked = false;
      // After such a short time it was not an answer, but the echo of the assistant itself.
      if (this.sinceLastWord > 250) this.onAnswer(this.sinceLastWord);
    }
  }

  get sinceLastWord(): number {
    return performance.now() - this.lastWord;
  }

  get speaking(): boolean {
    return !!this.assistant && this.assistant.read().level > 0.02;
  }

  play(piece: ArrayBuffer): void {
    if (performance.now() < this.hushedUntil) return;
    const now = performance.now();
    this.playedUntil = Math.max(this.playedUntil, now + this.cushion) + (piece.byteLength / 2 / SAMPLE_RATE) * 1000;
    this.mouth?.port.postMessage(piece, [piece]);
  }

  /** So many seconds of sound are still waiting. Words that arrive now are heard after them. */
  get ahead(): number {
    return Math.min(3, Math.max(0, (this.playedUntil - performance.now()) / 1000));
  }

  silence(): void {
    this.hushedUntil = this.politeUntil = this.playedUntil = 0;
    this.mouth?.port.postMessage('silence');
  }

  /** Quiet at once. Sound that is already on its way is not played, until the server knows it and says "silence". */
  hush(): void {
    this.silence();
    this.hushedUntil = performance.now() + 800;
  }

  /** A quiet drop of water. Who waits can also hear that it goes on. Nobody is disturbed while speaking. */
  drop(number: number): void {
    if (this.somebodySpeaks()) return;
    this.tone(NOTES[number % NOTES.length], 1.6, 0.05, 0.16);
  }

  /** The ring falls into the body. */
  swallow(): void {
    if (!this.somebodySpeaks()) this.tone(330, 0.45, 0.09, 0.24);
  }

  private somebodySpeaks(): boolean {
    return !this.person || !this.assistant || this.person.read().level > 0.12 || this.assistant.read().level > 0.05;
  }

  private tone(pitch: number, glide: number, volume: number, seconds: number): void {
    const context = this.context;
    if (!context) return;
    const now = context.currentTime;
    const tone = new OscillatorNode(context, {frequency: pitch * 0.7});
    const loudness = new GainNode(context, {gain: 0});
    tone.frequency.exponentialRampToValueAtTime(pitch * 0.7 * glide, now + seconds * 0.45);
    loudness.gain.linearRampToValueAtTime(volume, now + 0.012);
    loudness.gain.exponentialRampToValueAtTime(0.0001, now + seconds);
    tone.connect(loudness).connect(context.destination);
    tone.start(now);
    tone.stop(now + seconds);
  }

  /** Switches the microphone off at once. The voice fades out. */
  close(): void {
    clearInterval(this.listening);
    this.microphone?.getTracks().forEach(track => track.stop());
    this.microphone = null;
    this.silence();
    const context = this.context;
    this.context = null;
    this.mouth = null;
    if (context) setTimeout(() => void context.close(), 400);
  }
}
