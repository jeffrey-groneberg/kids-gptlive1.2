/** A number, or the name of a variable or operation. The server takes the formulas apart, see Formula.java. */
export type Step = number | string;

/** Calculates a formula for the time t and the copy number i of n. "s" is the time since the thing appeared. */
export type Calculation = (t: number, i: number, n: number, s: number) => number;

const ONE: Record<string, (a: number) => number> = {
  neg: a => -a, sin: Math.sin, cos: Math.cos, tan: Math.tan, abs: Math.abs, sqrt: a => Math.sqrt(Math.max(0, a)),
  exp: Math.exp, ln: Math.log, floor: Math.floor, sign: Math.sign,
};
const TWO: Record<string, (a: number, b: number) => number> = {
  '+': (a, b) => a + b, '-': (a, b) => a - b, '*': (a, b) => a * b, '/': (a, b) => a / b, pow: (a, b) => a ** b,
  '<': (a, b) => Number(a < b), '>': (a, b) => Number(a > b), '==': (a, b) => Number(Math.abs(a - b) < 1e-6), min: Math.min, max: Math.max, mod: (a, b) => a - b * Math.floor(a / b),
};

/** Moves softly from one number to another while the time goes from start to end. */
export function go(from: number, to: number, start: number, end: number, time: number): number {
  const part = Math.max(0, Math.min(1, (time - start) / Math.max(1e-6, end - start)));
  return from + (to - from) * part * part * (3 - 2 * part);
}

const stack = new Float64Array(64);

/** Turns the steps into something that can be calculated many times per second. It never fails: nonsense becomes 0. */
export function calculation(steps: Step[]): Calculation {
  if (steps.length === 1 && typeof steps[0] === 'number') {
    const fixed = steps[0];
    return () => fixed;
  }
  return (t, i, n, s) => {
    let top = 0;
    for (const step of steps) {
      if (typeof step === 'number') stack[top++] = step;
      else if (step === 't') stack[top++] = t;
      else if (step === 's') stack[top++] = s;
      else if (step === 'i') stack[top++] = i;
      else if (step === 'n') stack[top++] = n;
      else if (step === 'go') {
        top -= 4;
        stack[top - 1] = go(stack[top - 1], stack[top], stack[top + 1], stack[top + 2], stack[top + 3]);
      } else if (step in ONE) stack[top - 1] = ONE[step](stack[top - 1]);
      else {
        top--;
        stack[top - 1] = TWO[step]?.(stack[top - 1], stack[top]) ?? 0;
      }
    }
    return Number.isFinite(stack[0]) ? stack[0] : 0;
  };
}
