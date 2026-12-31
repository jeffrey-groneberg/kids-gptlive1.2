/** Loads the layers of a shape and gives them to the graphics chip. The server prepares them, see ShapeBaker.java. */

const SIZE = 256;
const DETAIL_SIZE = 512;

export interface Shape {
  /** Distance to the outline and height, see FIELD in shaders.ts. */
  body: WebGLTexture;
  detail: WebGLTexture;
  hasDetail: boolean;
  /** The colors of its layers and parts, and which of its parts each point belongs to. */
  colors: WebGLTexture | null;
  numbers: WebGLTexture | null;
  /** How far the body really reaches from the middle, from 0 to 1. A beam is wide but not high. */
  reach: {right: number; left: number; top: number; bottom: number};
}

/** The outermost points that are still inside of the body. */
function reachOf(isInside: (point: number) => boolean): Shape['reach'] {
  const reach = {right: 0, left: 0, top: 0, bottom: 0};
  for (let row = 0; row < SIZE; row += 2) {
    for (let column = 0; column < SIZE; column += 2) {
      if (!isInside(row * SIZE + column)) continue;
      const x = (column / SIZE) * 2 - 1, y = 1 - (row / SIZE) * 2;
      reach.right = Math.max(reach.right, x);
      reach.left = Math.max(reach.left, -x);
      reach.top = Math.max(reach.top, y);
      reach.bottom = Math.max(reach.bottom, -y);
    }
  }
  return reach;
}

/** Writes a number as 16 bit float, the smallest format that the graphics chip can blend smoothly. */
function halfFloat(value: number): number {
  const sign = value < 0 ? 0x8000 : 0;
  const size = Math.abs(value);
  if (size < 6.1e-5) return sign | Math.round(size / 5.96e-8);
  const exponent = Math.floor(Math.log2(size));
  return sign | ((exponent + 15) << 10) | Math.min(1023, Math.round((size / 2 ** exponent - 1) * 1024));
}

function write(layers: Uint16Array, point: number, distance: number, height: number): void {
  const rough = Math.floor(height * 32) / 32;
  layers[point * 4] = halfFloat(distance);
  layers[point * 4 + 1] = halfFloat(rough);
  layers[point * 4 + 2] = halfFloat(height - rough);
}

function texture(gl: WebGL2RenderingContext, filter: number): WebGLTexture {
  const result = gl.createTexture()!;
  gl.bindTexture(gl.TEXTURE_2D, result);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, filter);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
  return result;
}

function shape(gl: WebGL2RenderingContext, layers: Uint16Array, detail: Uint8Array | null, reach: Shape['reach'],
  painted: {colors: Uint8Array; numbers: Uint8Array} | null = null): Shape {
  const body = texture(gl, gl.LINEAR);
  gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA16F, SIZE, SIZE, 0, gl.RGBA, gl.HALF_FLOAT, layers);
  const detailTexture = texture(gl, gl.LINEAR);
  gl.pixelStorei(gl.UNPACK_ALIGNMENT, 1);
  if (detail) gl.texImage2D(gl.TEXTURE_2D, 0, gl.R8, DETAIL_SIZE, DETAIL_SIZE, 0, gl.RED, gl.UNSIGNED_BYTE, detail);
  else gl.texImage2D(gl.TEXTURE_2D, 0, gl.R8, 1, 1, 0, gl.RED, gl.UNSIGNED_BYTE, new Uint8Array([128]));
  let colors: WebGLTexture | null = null, numbers: WebGLTexture | null = null;
  if (painted) {
    colors = texture(gl, gl.LINEAR_MIPMAP_LINEAR);
    gl.texImage2D(gl.TEXTURE_2D, 0, gl.SRGB8_ALPHA8, DETAIL_SIZE, DETAIL_SIZE, 0, gl.RGBA, gl.UNSIGNED_BYTE, painted.colors);
    gl.generateMipmap(gl.TEXTURE_2D);
    // Between part 1 and part 3 there is no part 2, so numbers are never mixed.
    numbers = texture(gl, gl.NEAREST);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.NEAREST);
    gl.texImage2D(gl.TEXTURE_2D, 0, gl.R8, DETAIL_SIZE, DETAIL_SIZE, 0, gl.RED, gl.UNSIGNED_BYTE, painted.numbers);
  }
  return {body, detail: detailTexture, hasDetail: detail !== null, colors, numbers, reach};
}

/** Calculates a shape right here: used for the drop, the frame of a picture and the magnifying glass. */
export function drawnShape(gl: WebGL2RenderingContext, at: (x: number, y: number) => [distance: number, height: number]): Shape {
  const layers = new Uint16Array(SIZE * SIZE * 4);
  for (let row = 0; row < SIZE; row++) {
    for (let column = 0; column < SIZE; column++) {
      const [distance, height] = at(((column + 0.5) / SIZE) * 2 - 1, 1 - ((row + 0.5) / SIZE) * 2);
      write(layers, row * SIZE + column, Math.max(-0.5, Math.min(0.5, distance)), height);
    }
  }
  // The sign of a 16 bit float is its first bit, and inside of the body the distance is negative.
  return shape(gl, layers, null, reachOf(point => (layers[point * 4] & 0x8000) !== 0));
}

const DROP_RADIUS = 0.84;

export const drop = (gl: WebGL2RenderingContext) => drawnShape(gl, (x, y) => {
  const r = Math.hypot(x, y);
  return [r - DROP_RADIUS, Math.sqrt(Math.max(0, 1 - (r / DROP_RADIUS) ** 2))];
});

export const pictureFrame = (gl: WebGL2RenderingContext) => drawnShape(gl, (x, y) => {
  const qx = Math.abs(x) - 0.76;
  const qy = Math.abs(y) - 0.76;
  const distance = Math.hypot(Math.max(qx, 0), Math.max(qy, 0)) + Math.min(Math.max(qx, qy), 0) - 0.1;
  return [distance, 0.3];
});

/** A magnifying glass: the body wears it while it looks something up. */
export const lens = (gl: WebGL2RenderingContext) => drawnShape(gl, (x, y) => {
  const px = x + 0.17;
  const py = y - 0.19;
  const rim = Math.abs(Math.hypot(px, py) - 0.55) - 0.13;
  // The handle is a line with a thickness.
  const along = Math.max(0, Math.min(1, ((px - 0.42) + (-py - 0.42)) / 0.84));
  const handle = Math.hypot(px - 0.42 - along * 0.42, py + 0.42 + along * 0.42) - (0.10 + 0.055 * along);
  const h = Math.max(0.14 - Math.abs(rim - handle), 0) / 0.14;
  const distance = Math.min(rim, handle) - h * h * 0.035;
  const depth = Math.min(1, Math.max(0, -distance / 0.14));
  return [distance, 0.42 * Math.sqrt(1 - (1 - depth) ** 2)];
});

/** A round window: a flat plate, and a rim that lies around it like a bead of cream. */
export const lensGlass = (gl: WebGL2RenderingContext) => drawnShape(gl, (x, y) => {
  const r = Math.hypot(x, y) - 0.83;
  return [r, 0.10 * Math.sqrt(Math.min(1, Math.max(0, -r / 0.05)))];
});
export const lensRim = (gl: WebGL2RenderingContext) => drawnShape(gl, (x, y) => {
  const r = Math.abs(Math.hypot(x, y) - 0.815) - 0.045;
  return [r, 0.10 + 0.13 * Math.sqrt(Math.max(0, 1 - ((r + 0.045) / 0.045) ** 2))];
});

export class ShapeShelf {
  private readonly shapes = new Map<string, Promise<Shape>>();

  constructor(private readonly gl: WebGL2RenderingContext) {
  }

  /** The display has little memory, so only the last shapes stay. */
  private static readonly MOST = 18;

  load(address: string): Promise<Shape> {
    const known = this.shapes.get(address);
    if (known) {
      this.shapes.delete(address);
      this.shapes.set(address, known);
      return known;
    }
    const loading = this.fetch(address);
    this.shapes.set(address, loading);
    loading.catch(() => this.shapes.delete(address));
    return loading;
  }

  /** Deletes what was not used for the longest time, but never a shape that is visible. */
  tidy(visible: Shape[]): void {
    for (const [address, loading] of this.shapes) {
      if (this.shapes.size <= ShapeShelf.MOST) return;
      this.shapes.delete(address);
      void loading.then(old => {
        if (!visible.includes(old)) {
          this.gl.deleteTexture(old.body);
          this.gl.deleteTexture(old.detail);
          this.gl.deleteTexture(old.colors);
          this.gl.deleteTexture(old.numbers);
        } else {
          this.shapes.set(address, loading);
        }
      });
    }
  }

  private async fetch(address: string): Promise<Shape> {
    const response = await fetch(`/api/shapes/${encodeURIComponent(address)}`);
    if (!response.ok) throw new Error(`Shape ${address} is missing`);
    const file = await response.arrayBuffer();
    const distances = new Int16Array(file, 0, SIZE * SIZE);
    const heights = new Uint16Array(file, SIZE * SIZE * 2, SIZE * SIZE);
    const detail = new Uint8Array(file, SIZE * SIZE * 4, DETAIL_SIZE * DETAIL_SIZE);
    const layers = new Uint16Array(SIZE * SIZE * 4);
    for (let i = 0; i < distances.length; i++) write(layers, i, (distances[i] / 32767) * 0.5, heights[i] / 65535);
    const next = SIZE * SIZE * 4 + DETAIL_SIZE * DETAIL_SIZE, many = DETAIL_SIZE * DETAIL_SIZE;
    const painted = file.byteLength < next + many * 5 ? null
      : {colors: new Uint8Array(file, next, many * 4), numbers: new Uint8Array(file, next + many * 4, many)};
    return shape(this.gl, layers, detail, reachOf(point => distances[point] < 0), painted);
  }
}
