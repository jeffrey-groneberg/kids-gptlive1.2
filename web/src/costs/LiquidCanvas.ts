import {Program} from '../avatar/Program';

/** The slowest frame that still looks fluent. If a display needs longer, the picture gets fewer points. */
const SLOW = 24;
const LEAST_SCALE = 0.45;

export const linear = (channel: number) => channel <= 0.04045 ? channel / 12.92 : ((channel + 0.055) / 1.055) ** 2.4;
export const lightOf = (color: string) => [1, 3, 5].map(at => linear(parseInt(color.slice(at, at + 2), 16) / 255)) as [number, number, number];

/** A canvas that is drawn by a single shader. It rests while nobody can see it. */
export abstract class LiquidCanvas {
  protected readonly gl: WebGL2RenderingContext;
  protected readonly program: Program;
  protected width = 1;
  protected height = 1;
  protected time = 0;
  /** Nobody who is dizzy from movement has to see waves. Then everything is at once as it will be. */
  protected readonly isCalm = matchMedia('(prefers-reduced-motion: reduce)').matches;
  private running = 0;
  private last = 0;
  private scale = Math.min(2, devicePixelRatio);
  private slowFrames = 0;
  private isVisible = false;
  private readonly watchers: {disconnect: () => void}[];

  protected constructor(protected readonly canvas: HTMLCanvasElement, fragment: string) {
    const gl = canvas.getContext('webgl2', {alpha: true, premultipliedAlpha: true, antialias: false, depth: false});
    if (!gl) throw new Error('This browser cannot draw liquids');
    this.gl = gl;
    this.program = new Program(gl, fragment);
    gl.bindBuffer(gl.ARRAY_BUFFER, gl.createBuffer());
    gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1, -1, 3, -1, -1, 3]), gl.STATIC_DRAW);
    gl.enableVertexAttribArray(0);
    gl.vertexAttribPointer(0, 2, gl.FLOAT, false, 0, 0);
    const size = new ResizeObserver(() => this.resize()), sight = new IntersectionObserver(([entry]) => {
      this.isVisible = entry.isIntersecting;
      this.goOn();
    });
    size.observe(canvas);
    sight.observe(canvas);
    document.addEventListener('visibilitychange', this.goOn);
    this.watchers = [size, sight, {disconnect: () => document.removeEventListener('visibilitychange', this.goOn)}];
  }

  /** Lets some time pass, and tells the shader how everything is now. */
  protected abstract move(seconds: number): void;

  close(): void {
    cancelAnimationFrame(this.running);
    this.running = -1;
    this.watchers.forEach(watcher => watcher.disconnect());
    this.gl.getExtension('WEBGL_lose_context')?.loseContext();
  }

  private readonly goOn = () => {
    if (this.running < 0) return;
    cancelAnimationFrame(this.running);
    this.running = 0;
    if (!this.isVisible || document.hidden) return;
    this.last = performance.now();
    this.running = requestAnimationFrame(this.step);
  };

  private resize(): void {
    const {clientWidth, clientHeight} = this.canvas;
    if (clientWidth === 0) return;
    this.width = this.canvas.width = Math.round(clientWidth * this.scale);
    this.height = this.canvas.height = Math.round(clientHeight * this.scale);
    this.draw(0);
  }

  private readonly step = (now: number) => {
    const took = now - this.last;
    this.last = now;
    this.slowFrames = took > SLOW && took < 200 ? this.slowFrames + 1 : Math.max(0, this.slowFrames - 0.5);
    if (this.slowFrames > 20 && this.scale > LEAST_SCALE) {
      this.scale = Math.max(LEAST_SCALE, this.scale * 0.75);
      this.slowFrames = 0;
      this.resize();
    }
    this.draw(Math.min(0.05, took / 1000));
    this.running = requestAnimationFrame(this.step);
  };

  private draw(seconds: number): void {
    const {gl, program} = this;
    this.time += seconds;
    gl.viewport(0, 0, this.width, this.height);
    gl.useProgram(program.program);
    const wall = getComputedStyle(this.canvas).color.match(/[\d.]+/g)!.slice(0, 3).map(channel => linear(+channel / 255));
    gl.uniform3f(program.at('wall'), wall[0], wall[1], wall[2]);
    program.number('time', this.isCalm ? 0 : this.time);
    this.move(seconds);
    gl.drawArrays(gl.TRIANGLES, 0, 3);
  }
}
