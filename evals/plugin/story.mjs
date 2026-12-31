const seconds = ms => `${(ms / 1000).toFixed(1)} s`;
const LOUD = 1100;

/** The times in which the loudspeaker was heard. Pauses between words belong to it. */
export function speaking(speaker, pause = 350) {
  const result = [];
  for (let i = 0; i < speaker.length; i += 240) {
    let loudest = 0;
    for (let k = i; k < Math.min(speaker.length, i + 240); k++) loudest = Math.max(loudest, Math.abs(speaker[k]));
    if (loudest < LOUD) continue;
    const at = i / 24, last = result.at(-1);
    if (last && at - last.end < pause) last.end = at + 10;
    else result.push({start: at, end: at + 10});
  }
  return result;
}

const inside = (times, at) => times.some(({start, end}) => at >= start && at <= end);

/** How loud the assistant is between two moments. */
function loudness(speaker, from, to) {
  let sum = 0;
  const part = speaker.subarray(Math.max(0, from * 24), Math.max(0, to * 24));
  for (const value of part) sum += value * value;
  return Math.sqrt(sum / Math.max(1, part.length));
}

/** The director can turn one thing into another, which then keeps its name: a horse can become a dinosaur. So its shape is named, too. */
const seen = ({copies, name, address}) => `${copies > 1 ? `${copies}× ` : ''}${name}${address && !address.startsWith('c-') && address !== name ? ` (${address})` : ''}`;

/** The whole visit as text, for the judges and for people. */
export function story({log, said, heard, speaker}) {
  const voice = speaking(speaker);
  const lines = said.map(({start, end, text, who}) => [start, `${who.toUpperCase()} (until ${seconds(end)}): ${text}`]);
  // Nobody can read in the words that the voice gets quieter while somebody talks over it.
  for (const {start, end} of said) {
    if (!inside(voice, start - 100) || !inside(voice, start + 700)) continue;
    const before = loudness(speaker, start - 900, start), after = loudness(speaker, start + 400, Math.min(end + 300, start + 1400));
    if (after < before * 0.5) lines.push([start + 300, '  [Sound: Blubb now only speaks quietly to make room for the child]']);
  }
  let phrase = null;
  for (const {at, long, text} of heard) {
    if (!phrase || at - phrase.end > 900) lines.push([at, phrase = {text: '', end: 0}]);
    phrase.text += ` ${text}`;
    phrase.end = at + long;
  }
  const names = {THINKING: 'thinking', SEARCHING: 'searching the web', PAINTING: 'painting', LOOKING: 'looking at a photo'};
  let scene = null;
  for (const {at, kind, data} of log) {
    if (kind === 'swallowed') lines.push([at, '  [Picture: the body shows that it has heard]']);
    if (kind !== 'event') continue;
    if (data.type === 'begin') lines.push([at, `  [Picture: Blubb is ${names[data.activity]}${data.about ? `: ${data.about}` : ''}]`]);
    if (data.type === 'finish') {
      const shown = log.some(other => other.kind === 'event' && other.data.type === 'picture' && Math.abs(other.at - at) < 600);
      lines.push([at, data.activity === 'PAINTING' && !shown ? '  [Picture: the painting was called off, nothing is painted any more]' : `  [Picture: Blubb is no longer ${names[data.activity]}]`]);
    }
    if (data.type === 'picture') lines.push([at, `  [Picture: the painted picture "${data.title}" can be seen]`]);
    if (data.type === 'clear') lines.push([at, '  [Picture: the round drop again]']);
    if (data.type === 'notice') lines.push([at, `  [Picture: the note "${data.text}"]`]);
    if (data.type === 'beginScene') lines.push([at, scene = {scene: []}]);
    if (data.type === 'scene' && scene) scene.scene.push(data.element.kind === 'thing' ? seen(data.element) : data.element.texts?.join(', ') ?? data.element.items?.join(', ') ?? '');
  }
  return lines.sort((a, b) => a[0] - b[0]).map(([at, line]) => `${seconds(at).padStart(7)}  ${typeof line === 'string' ? line
    : line.scene ? `  [Picture: a scene with ${[...new Set(line.scene.filter(Boolean))].join(', ')}]` : `BLUBB (until ${seconds(line.end)}):${line.text}`}`).join('\n');
}
