import type {Look} from '../scene/liquids';
import {type Filling, type Looks, Scene, type SceneElement} from '../scene/Scene';
import {type Room, SceneMarks} from '../scene/SceneMarks';
import {t} from '../texts';
import {Crowd, fillingOf} from './Crowd';
import {FIELD, LIGHT, MOST_DROPS, MOST_LAMPS, MOST_PUSHES, WAVES} from './shaders';
import {Program} from './Program';
import {Puppets} from './Puppets';
import {drop, lens, lensGlass, lensRim, pictureFrame, type Shape, ShapeShelf} from './shapes';
import {type Activity, type Body, Waiting} from './Waiting';

/** How loud a voice is right now, from 0 to 1, split into low and high tones. */
export interface Voice {
  low: number;
  high: number;
  level: number;
}

const SILENT: Voice = {low: 0, high: 0, level: 0};
const MORPH_SECONDS = 1.05;
/** After such a pause the person has probably finished. */
const PERSON_IS_FINISHED = 0.3;
/** If no answer comes for so long, the body stops stirring. */
const LONGEST_STIR = 7;
/** Half of the room that the avatar needs around its middle, with its thought drops. */
const LEAST_WIDTH = 0.98;
const LEAST_HEIGHT = 1.16;
/** The canvas is a little larger than the stage, so that shadows and flying drops are not cut off. */
const MARGIN = 0.16;
/** While a list is visible, the avatar is small and sits above it. */
const BESIDE_A_LIST = 0.26;

/**
 * Levels for weak and strong displays. "waves" and "field" say how many points the invisible calculations have for a
 * distance of 1, "scale" is the resolution of the visible picture compared with the screen. "crowd" is as "field" for the
 * other things of a scene, which can have fine drawings.
 */
const QUALITY = [
  {waves: 36, field: 95, crowd: 110, scale: 0.42},
  {waves: 42, field: 119, crowd: 150, scale: 0.55},
  {waves: 48, field: 142, crowd: 200, scale: 0.72},
  {waves: 60, field: 190, crowd: 300, scale: 1.0},
  {waves: 60, field: 260, crowd: 440, scale: 1.0},
];
const WHITE: Look = {color: [1, 1, 1], clear: 0, glow: 0};
/** The time of the last answer until its end can really be heard, if nobody knows better. */
const SAID_BEFORE = 400;

/** A picture in the memory of the graphics chip that can be drawn on. */
class Sheet {
  readonly texture: WebGLTexture;
  private readonly buffer: WebGLFramebuffer;

  constructor(private readonly gl: WebGL2RenderingContext, readonly width: number, readonly height: number) {
    this.texture = gl.createTexture()!;
    gl.bindTexture(gl.TEXTURE_2D, this.texture);
    gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA16F, width, height, 0, gl.RGBA, gl.HALF_FLOAT, null);
    for (const [name, value] of [[gl.TEXTURE_MIN_FILTER, gl.LINEAR], [gl.TEXTURE_MAG_FILTER, gl.LINEAR],
      [gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE], [gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE]] as const) {
      gl.texParameteri(gl.TEXTURE_2D, name, value);
    }
    this.buffer = gl.createFramebuffer()!;
    gl.bindFramebuffer(gl.FRAMEBUFFER, this.buffer);
    gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.COLOR_ATTACHMENT0, gl.TEXTURE_2D, this.texture, 0);
    if (gl.checkFramebufferStatus(gl.FRAMEBUFFER) !== gl.FRAMEBUFFER_COMPLETE) throw new Error('No float sheets');
    gl.clearColor(0, 0, 0, 0);
    gl.clear(gl.COLOR_BUFFER_BIT);
  }

  draw(): void {
    this.gl.bindFramebuffer(this.gl.FRAMEBUFFER, this.buffer);
    this.gl.viewport(0, 0, this.width, this.height);
    this.gl.drawArrays(this.gl.TRIANGLE_STRIP, 0, 4);
  }

  remove(): void {
    this.gl.deleteTexture(this.texture);
    this.gl.deleteFramebuffer(this.buffer);
  }
}

/** A value that follows its goal like a weight on a spring. It overshoots a little and then settles. */
class Spring {
  private speed = 0;

  constructor(public value: number, private readonly stiffness = 120, private readonly friction = 11) {
  }

  move(goal: number, seconds: number): number {
    this.speed += ((goal - this.value) * this.stiffness - this.speed * this.friction) * seconds;
    this.value += this.speed * seconds;
    return this.value;
  }

  kick(speed: number): void {
    this.speed += speed;
  }
}

/** A small drop that flies on a curve and is pulled back by the body. */
interface Splash {
  x: number;
  y: number;
  vx: number;
  vy: number;
  radius: number;
  age: number;
}

/** Where the avatar itself is. */
interface Anchor {
  x: number;
  y: number;
  size: number;
  /** In degrees. */
  turn: number;
}

const ease = (t: number) => t < 0.5 ? 4 * t * t * t : 1 - (-2 * t + 2) ** 3 / 2;
const linear = (channel: number) => channel <= 0.04045 ? channel / 12.92 : ((channel + 0.055) / 1.055) ** 2.4;

/** The liquid body. It decides how it moves; the shaders only draw. */
export class LiquidAvatar {
  /** The two voices. The app replaces these functions as soon as there is sound. */
  hearPerson: () => Voice = () => SILENT;
  hearAssistant: () => Voice = () => SILENT;
  calm = false;
  awake = false;
  readonly waiting = new Waiting();

  private readonly gl: WebGL2RenderingContext;
  private readonly wavesProgram: Program;
  private readonly fieldProgram: Program;
  private readonly lightProgram: Program;
  private readonly shelf: ShapeShelf;
  private readonly drop: Shape;
  private readonly frame: Shape;
  private readonly lens: Shape;
  private readonly window: {glass: Shape; rim: Shape};
  private readonly picture: WebGLTexture;
  private readonly crowd: Crowd;
  private readonly puppets: Puppets;
  private readonly marks: SceneMarks | null;
  private scene: Scene | null = null;
  /** The last scene while it flows back. */
  private oldScene: Scene | null = null;
  private readonly dissolved = new Spring(0, 70, 15);
  private readonly gentle = matchMedia('(prefers-reduced-motion: reduce)').matches;

  private sheets!: {wavesNow: Sheet; wavesNext: Sheet; field: Sheet};
  private quality: number;
  private frameTime = 16;
  private measured = 0;
  private running = 0;
  private last = 0;
  private time = Math.random() * 100;

  private from: Shape;
  private to: Shape;
  private morph = 1;
  private sequence = 0;
  private morphDone: (() => void) | null = null;
  private readonly squash = new Spring(1, 150, 9);
  private readonly lean = new Spring(0, 60, 9);
  private readonly lift = new Spring(1, 90, 12);
  private readonly size = new Spring(1, 95, 13);
  private readonly placeX = new Spring(0, 40, 9);
  private readonly placeY = new Spring(0, 40, 9);
  /** The shape for the time after the wait. */
  private wished: Shape;
  private stirring = 0;
  private heardWords = false;
  private quietFor = 0;
  private swallowed = false;
  /** The thing of the scene that the avatar is right now, and its way there. */
  private role: string | null = null;
  private anchor: Anchor = {x: 0, y: 0, size: 1, turn: 0};
  private leaving: Anchor = this.anchor;
  private way = 1;
  private readonly glaze: [number, number, number] = [1, 1, 1];
  /** How clear and how bright its liquid is, and how its layers look. */
  private readonly made: [number, number] = [0, 0];
  private looks: Looks | null = null;
  private filling: Filling | null = null;
  /** What the assistant has said in its answer until now. */
  private said = '';
  private answerIsOver = false;
  private rough = false;
  private melts = 1;
  /** The director has an idea, but its first thing is not there yet. */
  private imagining = false;
  /** Something was said, and the director has not decided yet what that means for the scene. */
  private undecided = 0;
  private knead = 0;
  private reachX = 1;
  private reachY = 1;
  private room: Room = {width: 1, height: 1, unit: 1};
  private pictureGoal = 0;
  private pictureShown = 0;
  private pictureSize: [number, number] = [1, 1];
  private readonly splashes: Splash[] = [];
  private readonly pushes: [number, number, number, number][] = [];
  private lowBefore = 0;
  private wall = [0.02, 0.03, 0.08];

  /** @param words an element over the canvas for the words and arrows of a scene */
  constructor(private readonly canvas: HTMLCanvasElement, words: HTMLElement | null = null) {
    this.marks = words && new SceneMarks(words);
    const gl = canvas.getContext('webgl2', {alpha: true, premultipliedAlpha: true, antialias: false, depth: false,
      powerPreference: 'high-performance'});
    if (!gl?.getExtension('EXT_color_buffer_float') && !gl?.getExtension('EXT_color_buffer_half_float')) {
      throw new Error('WebGL 2 is missing');
    }
    this.gl = gl!;
    const corners = this.gl.createBuffer();
    this.gl.bindBuffer(this.gl.ARRAY_BUFFER, corners);
    this.gl.bufferData(this.gl.ARRAY_BUFFER, new Float32Array([-1, -1, 1, -1, -1, 1, 1, 1]), this.gl.STATIC_DRAW);
    this.gl.enableVertexAttribArray(0);
    this.gl.vertexAttribPointer(0, 2, this.gl.FLOAT, false, 0, 0);
    this.wavesProgram = new Program(this.gl, WAVES);
    this.fieldProgram = new Program(this.gl, FIELD);
    this.lightProgram = new Program(this.gl, LIGHT);
    this.shelf = new ShapeShelf(this.gl);
    this.drop = drop(this.gl);
    this.frame = pictureFrame(this.gl);
    this.lens = lens(this.gl);
    this.window = {glass: lensGlass(this.gl), rim: lensRim(this.gl)};
    this.crowd = new Crowd(this.gl);
    this.puppets = new Puppets(this.gl);
    this.from = this.to = this.wished = this.drop;
    this.picture = this.gl.createTexture()!;
    this.gl.bindTexture(this.gl.TEXTURE_2D, this.picture);
    this.gl.texImage2D(this.gl.TEXTURE_2D, 0, this.gl.RGBA, 1, 1, 0, this.gl.RGBA, this.gl.UNSIGNED_BYTE, new Uint8Array(4));
    this.quality = Math.min(QUALITY.length - 1, Number(localStorage.getItem('avatar-quality') ?? 2));
    this.resize();
  }

  // ---- What the app can ask for

  start(): void {
    cancelAnimationFrame(this.running);
    this.last = performance.now();
    this.running = requestAnimationFrame(this.step);
  }

  stop(): void {
    cancelAnimationFrame(this.running);
    this.running = 0;
  }

  /** The color of the wall behind the avatar. It shines onto the body and is mirrored in it. */
  set wallColor(rgb: [number, number, number]) {
    this.wall = rgb.map(channel => linear(channel / 255));
  }

  /** How much room there is for a scene, in the measure of the scene. */
  get stage(): {width: number; height: number} {
    return {width: this.room.width, height: this.room.height};
  }

  /** Something is about to happen: the body already begins to form. */
  imagine(): void {
    this.imagining = true;
    this.body.kick(-1.4);
  }

  /** A new scene begins. The avatar turns into its main thing, and what was already visible goes on from where it is. */
  beginScene(): void {
    const before = this.scene;
    this.endScene();
    this.sequence++;
    this.pictureGoal = 0;
    this.stirring = 0;
    this.imagining = false;
    this.undecided = 0;
    this.scene = new Scene(address => this.shelf.load(address), this.drop, this.window, this.puppets, before, this.stage, t.language, this.said);
    this.body.kick(-1.2);
  }

  addToScene(element: SceneElement): void {
    this.scene?.add(element);
  }

  completeScene(): void {
    this.scene?.finish();
  }

  /** The assistant says something. Things that belong to these words appear. @param delay seconds until it can be heard */
  hearWords(text: string, delay = 0): void {
    if (this.answerIsOver) this.said = '';
    this.answerIsOver = false;
    this.said = (this.said + text).slice(-SAID_BEFORE);
    this.scene?.hearWords(text, delay);
  }

  /** The assistant has finished its answer. */
  voiceEnds(delay = 0): void {
    this.answerIsOver = true;
    this.scene?.voiceEnds(delay);
  }

  /** The scene still fits to what was said, so it goes on. */
  keepScene(): void {
    this.undecided = 0;
    this.imagining = false;
  }

  /** Everything flows back into the avatar. */
  private endScene(): void {
    if (!this.scene) return;
    this.scene.end();
    this.oldScene = this.scene;
    this.scene = null;
    this.wished = this.drop;
  }

  /** The avatar is a drop again. */
  async becomeRound(): Promise<void> {
    this.sequence++;
    this.imagining = false;
    this.endScene();
    this.wished = this.drop;
    // The work goes on, so the body keeps the shape that shows it.
    if (this.workShape()) return;
    this.pictureGoal = 0;
    await this.flowTo(this.drop);
  }

  /** The body becomes a canvas and the picture develops in the liquid. */
  async showPicture(image: HTMLImageElement): Promise<void> {
    const mine = ++this.sequence;
    this.endScene();
    this.wished = this.frame;
    // First the paint and the ring come together, and then the picture comes out of them.
    while (this.waiting.visible === 'PAINTING') {
      await new Promise(resolve => setTimeout(resolve, 40));
      if (mine !== this.sequence) return;
    }
    const gl = this.gl;
    gl.bindTexture(gl.TEXTURE_2D, this.picture);
    gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, image);
    gl.generateMipmap(gl.TEXTURE_2D);
    const longest = Math.max(image.naturalWidth, image.naturalHeight);
    this.pictureSize = [image.naturalWidth / longest, image.naturalHeight / longest];
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR_MIPMAP_LINEAR);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
    await this.flowTo(this.frame);
    if (mine === this.sequence) this.pictureGoal = 1;
  }

  /** Something takes a while. The body shows what it is doing and how far it is. */
  begin(activity: Activity, seconds: number): void {
    this.stirring = 0;
    this.waiting.begin(activity, seconds, this.time);
    const shape = this.workShape();
    if (shape) this.endScene();
    if (shape && shape !== this.to) {
      this.sequence++;
      this.pictureGoal = 0;
      void this.flowTo(shape);
    }
  }

  finish(activity: Activity): void {
    this.waiting.finish(activity);
  }

  private workShape(): Shape | null {
    switch (this.waiting.visible) {
      case 'SEARCHING': return this.lens;
      case 'PAINTING':
      case 'LOOKING': return this.frame;
      default: return null;
    }
  }

  /** The assistant stops itself: the body pulls together as if it held its hand over its mouth, and then relaxes. */
  flinch(): void {
    this.stirring = 0;
    this.body.kick(3.4);
    this.body.push(0, -0.05, 0.4, -0.16);
  }

  /** The person has said words. As soon as the voice pauses, the body shows that it has got them. */
  personSaid(): void {
    this.heardWords = true;
    // What was said before is about something else.
    this.said = '';
  }

  /** A finger touches the body. The position is given in points of the page. */
  touch(clientX: number, clientY: number, strength = 0.12): void {
    const box = this.canvas.getBoundingClientRect();
    const x = (((clientX - box.left) / box.width) * 2 - 1) * this.reachX;
    const y = (1 - ((clientY - box.top) / box.height) * 2) * this.reachY;
    this.push(x, y, 0.15, -strength);
    this.squash.kick(-5 * strength);
    this.lean.kick((x - this.anchor.x) * strength * 2.4);
  }

  wakeUp(): void {
    this.awake = true;
    this.squash.kick(-2.2);
    this.body.push(0, 0, 0.35, 0.09);
    for (let i = 0; i < 4; i++) this.splash(Math.random() * Math.PI * 2, 1.4 + Math.random());
  }

  sleep(): void {
    this.awake = false;
    this.calm = false;
    this.waiting.clear();
    this.stirring = 0;
    this.heardWords = false;
    this.hearPerson = this.hearAssistant = () => SILENT;
  }

  // ---- Movement

  /**
   * The avatar follows the main thing of the scene. When that changes, it flows there from where it is, no matter
   * whether the next thing has another form, another place or both.
   */
  private follow(seconds: number): void {
    const main = this.scene?.main ?? null;
    // A thing can only jump when the scene begins again. Then the avatar glides back.
    const jump = main && this.way >= 1 && Math.hypot(main.x - this.anchor.x, main.y - this.anchor.y, main.size - this.anchor.size) > 0.3;
    if ((main?.name ?? null) !== this.role || jump) {
      this.role = main?.name ?? null;
      this.leaving = {...this.anchor};
      this.way = 0;
    }
    if (main) {
      this.wished = main.shape;
      if (main.shape !== this.to) void this.flowTo(main.shape);
    } else if (this.scene && this.wished !== this.drop) {
      this.wished = this.drop;
      void this.flowTo(this.drop);
    } else if (!this.scene && this.wished === this.drop && this.to !== this.drop && !this.workShape()) {
      void this.flowTo(this.drop);
    }
    this.way = Math.min(1, this.way + seconds / (this.calm ? MORPH_SECONDS * 1.5 : MORPH_SECONDS));
    const goal: Anchor = main ?? {x: this.placeX.value, y: this.placeY.value, size: this.size.value, turn: 0};
    const part = ease(this.way), from = this.leaving;
    // The shorter way around.
    const turn = goal.turn - from.turn - Math.round((goal.turn - from.turn) / 360) * 360;
    this.anchor = this.way >= 1 ? {x: goal.x, y: goal.y, size: goal.size, turn: goal.turn}
      : {x: from.x + (goal.x - from.x) * part, y: from.y + (goal.y - from.y) * part, size: from.size + (goal.size - from.size) * part,
        turn: from.turn + turn * part};
    const {color, clear, glow} = main?.look ?? WHITE;
    this.looks = main?.looks ?? null;
    this.filling = main?.filling ?? null;
    this.rough = main?.rough ?? false;
    // While it changes it is liquid, and afterward it is what the director wants.
    this.melts += ((main && this.way >= 1 ? main.melt : 1) - this.melts) * Math.min(1, seconds * 6);
    color.forEach((channel, i) => { this.glaze[i] += (channel - this.glaze[i]) * Math.min(1, seconds * 4); });
    [clear, glow].forEach((value, i) => { this.made[i] += (value - this.made[i]) * Math.min(1, seconds * 4); });
    for (const scene of [this.scene, this.oldScene]) if (scene) scene.home = {x: this.anchor.x, y: this.anchor.y};
    if ((this.rough || this.imagining) && (this.knead -= seconds) < 0) {
      // Invisible hands press the body into a new form.
      const angle = Math.random() * Math.PI * 2;
      this.body.push(Math.cos(angle) * 0.3, Math.sin(angle) * 0.35, 0.16, (Math.random() < 0.5 ? -1 : 1) * 0.05);
      this.body.kick((Math.random() - 0.5) * 1.1);
      this.knead = 0.3;
    }
  }

  private flowTo(shape: Shape): Promise<void> {
    if (shape === this.to) return Promise.resolve();
    this.morphDone?.();
    // In the middle of a change the body is mostly a drop, so a new change can start from there without a jump.
    this.from = this.morph < 0.45 ? this.from : this.morph < 1 ? this.drop : this.to;
    this.to = shape;
    this.morph = 0;
    this.squash.kick(this.gentle ? 0 : -1.6);
    if (!this.gentle) for (let i = 0; i < 3; i++) this.splash(Math.random() * Math.PI * 2, 1.2 + Math.random());
    for (const one of [this.shelf, this.puppets]) one.tidy([this.from, this.to, ...this.scene?.shapes ?? [], ...this.oldScene?.shapes ?? []]);
    return new Promise(resolve => {
      this.morphDone = resolve;
    });
  }

  private push(x: number, y: number, radius: number, strength: number): void {
    if (this.pushes.length < MOST_PUSHES) this.pushes.push([x, y, radius, strength]);
  }

  private splash(angle: number, speed: number): void {
    // Next to other things a flying drop would look like one more of them.
    if (this.splashes.length < 3 && (this.scene?.isAlone ?? true)) {
      const {x, y, size} = this.anchor;
      this.splashes.push({x: x + Math.cos(angle) * 0.55 * size, y: y + Math.sin(angle) * 0.55 * size, vx: Math.cos(angle) * speed,
        vy: Math.sin(angle) * speed, radius: (0.07 + Math.random() * 0.06) * Math.min(1, 0.3 + size * 0.7), age: 0});
    }
  }

  private readonly step = (now: number) => {
    this.running = requestAnimationFrame(this.step);
    // Some displays ask for 120 frames per second. Water at 60 looks the same and needs half the power.
    if (now - this.last < 13) return;
    // Nobody is talking: half the frames are enough and keep the display cool.
    const resting = !this.awake && this.morph >= 1 && this.pushes.length === 0;
    if (resting && now - this.last < 30) return;
    const passed = now - this.last;
    this.last = now;
    if (!resting) this.watchSpeed(passed);
    const seconds = Math.min(0.05, passed / 1000);
    this.move(seconds);
    this.draw(seconds);
  };

  private move(seconds: number): void {
    this.time += seconds * (this.calm ? 0.55 : 1);
    if (this.morph < 1) {
      this.morph = Math.min(1, this.morph + seconds / (this.calm ? MORPH_SECONDS * 1.5 : MORPH_SECONDS));
      if (this.morph === 1) {
        this.squash.kick(this.gentle ? 0 : 1.1);
        this.body.push(0, 0, 0.4, 0.05);
        this.morphDone?.();
        this.morphDone = null;
      }
    }
    this.notice(seconds);
    const shapeForWork = this.workShape();
    this.waiting.move(seconds, this.time, this.body);
    // The ring has just fallen into the body, so the shape for the work is not needed any more.
    if (shapeForWork && this.to === shapeForWork && shapeForWork !== this.workShape()) void this.flowTo(this.workShape() ?? this.wished);
    this.undecided = Math.max(0, this.undecided - seconds);
    const person = this.hearPerson().level, attention = {voice: person, listening: this.quietFor < 0.4 && this.hearAssistant().level < 0.05,
      thinking: this.undecided > 0 || this.imagining || this.waiting.visible === 'THINKING'};
    this.scene?.move(seconds, attention);
    this.oldScene?.move(seconds, attention);
    if (this.oldScene?.isOver) this.oldScene = null;
    this.follow(seconds);
    // A scene without a main thing: the avatar goes completely into the others, or makes room for words.
    this.dissolved.move(this.scene && !this.scene.isEmpty && !this.scene.isList && this.role === null ? 1 : 0, seconds);
    const voice = this.hearAssistant();
    // Every stressed syllable gives the body a push from the inside.
    const attack = Math.max(0, voice.low - this.lowBefore);
    this.lowBefore += (voice.low - this.lowBefore) * Math.min(1, seconds * 14);
    if (attack > 0.05) this.body.push(0, 0.05, 0.30, attack * 0.075);
    if (voice.high > 0.08) {
      const angle = this.time * 7.3;
      this.body.push(Math.cos(angle) * 0.32, Math.sin(angle * 1.3) * 0.32, 0.10, voice.high * 0.022 * Math.sin(this.time * 38));
    }
    for (const splash of this.splashes) {
      splash.age += seconds;
      const toX = splash.x - this.anchor.x, toY = splash.y - this.anchor.y;
      const distance = Math.hypot(toX, toY) || 1;
      const pull = 3.2 + splash.age * 7;
      splash.vx -= (toX / distance) * pull * seconds;
      splash.vy -= (toY / distance) * pull * seconds;
      splash.x += splash.vx * seconds;
      splash.y += splash.vy * seconds;
      const reach = Math.hypot(splash.x - this.anchor.x, splash.y - this.anchor.y);
      if (reach > 1.19) {
        splash.vx *= 0.6;
        splash.vy *= 0.6;
      }
      if (splash.age > 0.25 && reach < 0.6 * this.anchor.size) {
        this.push(splash.x, splash.y, 0.14, -0.05);
        splash.radius = 0;
      }
    }
    for (let i = this.splashes.length - 1; i >= 0; i--) if (this.splashes[i].radius === 0) this.splashes.splice(i, 1);
    const besideList = this.scene?.isList === true && this.role === null;
    const [x, y] = besideList ? [0, this.room.height - BESIDE_A_LIST - 0.06] : this.waiting.place(this.time, this.gentle);
    this.placeX.move(x, seconds);
    this.placeY.move(y, seconds);
    this.size.move(besideList ? BESIDE_A_LIST : this.waiting.size, seconds);
    const scan = this.waiting.scan(this.time);
    if (scan !== null && !this.gentle) this.push((Math.random() - 0.5) * 0.9, scan * this.size.value, 0.09, 0.012);
    this.pictureShown += (this.pictureGoal - this.pictureShown) * Math.min(1, seconds * (this.pictureGoal ? 1.3 : 5));
  }

  /** Pushes and movements measured from the middle of the avatar, wherever it is and however large. */
  private readonly body: Body = {
    push: (x, y, radius, strength) => {
      const {size} = this.anchor;
      this.push(this.anchor.x + x * size, this.anchor.y + y * size, Math.max(0.06, radius * size),
        (this.gentle ? strength * 0.3 : strength) * Math.min(1, 0.35 + size * 0.65));
    },
    kick: speed => this.squash.kick(this.gentle ? 0 : speed),
  };

  /**
   * The moment between a question and its answer. Nobody should wonder whether they were heard: as soon as the person
   * stops, the body swallows the words, and then something stirs in it until the answer comes.
   */
  private notice(seconds: number): void {
    const person = this.hearPerson().level;
    this.quietFor = person > 0.12 ? 0 : this.quietFor + seconds;
    if (this.quietFor === 0) this.swallowed = false;
    if (this.heardWords && this.quietFor > PERSON_IS_FINISHED) {
      this.heardWords = false;
      // The last words are recognized after the voice has stopped. They belong to the same mouthful.
      if (this.swallowed) return;
      this.swallowed = true;
      if (this.hearAssistant().level < 0.05) {
        this.body.push(0, 0, 0.34, -0.13);
        this.body.kick(-1.9);
        this.scene?.nod();
        this.undecided = LONGEST_STIR;
        // If something else is going on, the body already shows that.
        if (!this.waiting.active) this.stirring = LONGEST_STIR;
      }
    }
    if (this.stirring <= 0) return;
    this.stirring = this.quietFor === 0 || this.hearAssistant().level > 0.05 ? 0 : this.stirring - seconds;
    const angle = this.time * 5.5;
    this.body.push(Math.cos(angle) * 0.36, Math.sin(angle) * 0.36, 0.15, -0.013);
  }

  // ---- Drawing

  private draw(seconds: number): void {
    const gl = this.gl;
    const {field} = this.sheets;
    gl.disable(gl.BLEND);
    const person = this.hearPerson();
    const assistant = this.hearAssistant();

    const waves = this.wavesProgram;
    gl.useProgram(waves.program);
    waves.texture('field', 1, field.texture);
    waves.number('damping', this.calm ? 0.975 : 0.987);
    gl.uniform2f(waves.at('reach'), this.reachX, this.reachY);
    gl.uniform2f(waves.at('texel'), 1 / this.sheets.wavesNow.width, 1 / this.sheets.wavesNow.height);
    // The water needs even steps, also when a frame takes longer.
    const steps = Math.max(1, Math.min(3, Math.round(seconds * 60)));
    for (let i = 0; i < steps; i++) {
      const list = new Float32Array(MOST_PUSHES * 4).fill(1);
      for (let k = 0; k < MOST_PUSHES; k++) list.set(i === 0 && this.pushes[k] ? this.pushes[k] : [0, 0, 1, 0], k * 4);
      gl.uniform4fv(waves.at('pushes'), list);
      waves.number('rim', person.level * 0.0085 * Math.sin((this.time + i / 60) * 17) + person.high * 0.003 * Math.sin((this.time + i / 60) * 31));
      waves.texture('waves', 0, this.sheets.wavesNow.texture);
      this.sheets.wavesNext.draw();
      [this.sheets.wavesNow, this.sheets.wavesNext] = [this.sheets.wavesNext, this.sheets.wavesNow];
    }
    this.pushes.length = 0;

    const breath = Math.sin(this.time * 1.15) * (this.awake ? 0.010 : 0.016);
    const squash = this.squash.move(1 + breath, seconds);
    const lift = this.lift.move(this.awake ? 1 + person.level * 0.045 + assistant.level * 0.03 : 0.985, seconds);
    const lean = this.lean.move(Math.sin(this.time * 0.53) * 0.018, seconds);
    const {anchor} = this;
    const size = lift * Math.max(0.02, anchor.size);
    const pose = [size / Math.sqrt(squash), size * squash, lean, Math.sin(this.time * 0.37) * 0.014 - (anchor.turn * Math.PI) / 180];
    const ring = this.waiting.ring;

    const bodies = [...this.oldScene?.bodies() ?? [], ...this.scene?.bodies() ?? []].filter(one => !one.isSelf || this.way >= 1);
    if (this.scene ?? this.oldScene) this.puppets.drawAll();
    const crowded = bodies.length > 0 ? 1 : 0;
    if (crowded) {
      const {crowd} = QUALITY[this.quality];
      this.crowd.resize(Math.round(this.reachX * 2 * crowd), Math.round(this.reachY * 2 * crowd));
      this.crowd.draw(bodies, this.reachX, this.reachY, this.time);
      // The voice also moves the things of a scene.
      if (assistant.level > 0.08 && Math.random() < 0.3) {
        const one = bodies[Math.floor(Math.random() * bodies.length)];
        this.push(one.x, one.y, Math.max(0.08, one.size * 0.5), assistant.level * 0.035);
      }
    }
    const shown = this.scene ?? this.oldScene;
    if (shown) this.marks?.draw(shown, this.room, seconds);
    else this.marks?.clear();

    const fieldProgram = this.fieldProgram;
    gl.useProgram(fieldProgram.program);
    gl.uniform2f(fieldProgram.at('reach'), this.reachX, this.reachY);
    fieldProgram.texture('crowd', 3, this.crowd.surface);
    fieldProgram.texture('crowdOutline', 4, this.crowd.outline);
    fieldProgram.number('crowded', crowded);
    fieldProgram.number('melts', this.melts);
    fieldProgram.number('dissolved', Math.max(0, Math.min(1, this.dissolved.value)));
    fieldProgram.texture('shapeA', 0, this.from.body);
    fieldProgram.texture('shapeB', 1, this.to.body);
    fieldProgram.texture('waves', 2, this.sheets.wavesNow.texture);
    fieldProgram.number('morph', this.gentle ? this.morph : ease(this.morph));
    fieldProgram.number('time', this.time);
    fieldProgram.number('wobble', this.to === this.drop ? 0.8 : this.to === this.frame ? 0.25 : 0.4);
    fieldProgram.number('waveSize', this.gentle ? 0.25 : this.to === this.frame ? 0.35 : 1);
    gl.uniform4fv(fieldProgram.at('pose'), pose);
    gl.uniform2f(fieldProgram.at('place'), anchor.x, anchor.y);
    gl.uniform4fv(fieldProgram.at('ring'), ring);
    const drops = new Float32Array(MOST_DROPS * 3);
    const near = Math.max(0.45, anchor.size);
    [...this.waiting.thoughts(this.time, this.gentle).map(([x, y, radius]) => [anchor.x + x * near, anchor.y + y * near, radius * near]),
      ...this.splashes.map(s => [s.x, s.y, s.radius])].slice(0, MOST_DROPS)
      .forEach((values, i) => drops.set(values, i * 3));
    gl.uniform3fv(fieldProgram.at('drops'), drops);
    field.draw();

    const light = this.lightProgram;
    gl.useProgram(light.program);
    gl.uniform2f(light.at('reach'), this.reachX, this.reachY);
    gl.uniform3fv(light.at('ownGlaze'), this.glaze);
    gl.bindFramebuffer(gl.FRAMEBUFFER, null);
    gl.viewport(0, 0, this.canvas.width, this.canvas.height);
    light.texture('field', 0, field.texture);
    light.texture('detailA', 1, this.from.detail);
    light.texture('detailB', 2, this.to.detail);
    light.texture('picture', 3, this.picture);
    light.texture('crowd', 4, this.crowd.surface);
    light.texture('glazes', 5, this.crowd.color);
    light.texture('made', 6, this.crowd.made);
    const {from, to} = this;
    light.texture('colorsA', 7, from.colors ?? this.picture);
    light.texture('colorsB', 8, to.colors ?? this.picture);
    light.texture('numbersB', 9, to.numbers ?? this.picture);
    light.number('colorsOfA', from.colors && this.morph < 1 ? Math.max(0, 1 - this.morph * 2.2) : 0);
    light.number('colorsOfB', to.colors && this.looks ? Math.max(0, Math.min(1, this.morph * 2.2 - 1.2)) : 0);
    if (this.looks) gl.uniform4fv(light.at('looks'), this.looks);
    gl.uniform2fv(light.at('ownMade'), this.made);
    gl.uniform4fv(light.at('ownFilling'), this.morph >= 0.6 ? fillingOf({filling: this.filling, shape: to}) : [0, 0, 0, 9]);
    const lamps = new Float32Array(MOST_LAMPS * 4), lampColors = new Float32Array(MOST_LAMPS * 3);
    (shown?.lamps ?? []).slice(0, MOST_LAMPS).forEach(({x, y, size: wide, strength, color}, i) => {
      lamps.set([x, y, wide, strength], i * 4);
      lampColors.set(color, i * 3);
    });
    gl.uniform4fv(light.at('lamps'), lamps);
    gl.uniform3fv(light.at('lampColors'), lampColors);
    light.number('crowded', crowded);
    light.number('unit', (1.3 * this.reachX * 2) / this.canvas.width);
    gl.uniform2f(light.at('fieldTexel'), 1 / field.width, 1 / field.height);
    light.number('detailOfA', this.from.hasDetail ? Math.max(0, 1 - this.morph * 4) : 0);
    light.number('detailOfB', this.to.hasDetail ? Math.max(0, (this.morph - 0.72) / 0.28) : 0);
    light.number('pictureShown', this.pictureShown);
    gl.uniform2f(light.at('pictureSize'), ...this.pictureSize);
    light.number('paint', this.waiting.paint);
    gl.uniform3fv(light.at('blots'), this.waiting.blots.flat());
    gl.uniform2f(light.at('place'), anchor.x, anchor.y);
    gl.uniform4fv(light.at('ring'), ring);
    light.number('scan', this.waiting.scan(this.time) ?? 9);
    light.number('glow', assistant.level);
    light.number('time', this.time);
    gl.uniform3fv(light.at('wall'), this.wall);
    gl.uniform4fv(light.at('pose'), pose);
    gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
  }

  // ---- Speed

  /** Fills the element around the canvas. The avatar is as large as possible, and the rest is room for scenes. */
  resize(): void {
    const {clientWidth, clientHeight} = this.canvas.parentElement!;
    const across = Math.max(80, clientWidth) / 2, down = Math.max(80, clientHeight) / 2;
    const unit = Math.min(across / LEAST_WIDTH, down / LEAST_HEIGHT);
    this.room = {width: Math.min(2, across / unit - 0.03), height: Math.min(2, down / unit - 0.04), unit};
    this.reachX = Math.min(2, across / unit) + MARGIN;
    this.reachY = Math.min(2, down / unit) + MARGIN;
    const width = this.reachX * 2 * unit, height = this.reachY * 2 * unit;
    this.canvas.style.width = `${width}px`;
    this.canvas.style.height = `${height}px`;
    const {waves, field, scale} = QUALITY[this.quality];
    this.canvas.width = Math.round(width * devicePixelRatio * scale);
    this.canvas.height = Math.round(height * devicePixelRatio * scale);
    if (this.sheets) Object.values(this.sheets).forEach(sheet => sheet.remove());
    const sheet = (points: number) => new Sheet(this.gl, Math.round(this.reachX * 2 * points), Math.round(this.reachY * 2 * points));
    this.sheets = {wavesNow: sheet(waves), wavesNext: sheet(waves), field: sheet(field)};
  }

  private useQuality(quality: number): void {
    this.quality = quality;
    this.resize();
    localStorage.setItem('avatar-quality', String(quality));
  }

  /** Lowers the resolution when the display cannot keep up, and raises it carefully when there is time left. */
  private watchSpeed(passed: number): void {
    if (passed > 250) return;
    this.frameTime += (passed - this.frameTime) * 0.04;
    if (++this.measured < 90) return;
    if (this.frameTime > 21 && this.quality > 0) {
      this.ceiling = this.quality - 1;
      this.useQuality(this.ceiling);
      this.measured = 0;
    } else if (this.frameTime < 17.4 && this.quality < this.ceiling && this.measured > 900) {
      this.useQuality(this.quality + 1);
      this.measured = 0;
    }
  }

  private ceiling = QUALITY.length - 1;

  get speed(): {framesPerSecond: number; quality: number} {
    return {framesPerSecond: Math.round(1000 / this.frameTime), quality: this.quality};
  }
}
