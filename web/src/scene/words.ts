import type {Language} from '../api.ts';

/** Only small letters, one word after the other. */
export const plain = (text: string) => text.toLowerCase().replace(/ß/g, 'ss').replace(/[^\p{L}\p{N}\s]/gu, ' ').split(/\s+/).filter(Boolean);

/**
 * Is this the word that was said? People use other forms than the director has written.
 *
 * @param cue what the director waits for
 */
export const isSaid = (cue: string, said: string, language: Language) => language === 'DE' ? isSaidInGerman(cue, said) : withoutEnding(cue) === withoutEnding(said);

/** German puts words together, so long ones are also found as a part of others, for example "Kern" in "Erdkern". */
function isSaidInGerman(cue: string, said: string): boolean {
  const wanted = cue.length < 5 ? cue : cue.replace(/(en|er|es|em|e|n|s)$/, '');
  return wanted.length >= 4 ? said.includes(wanted) : said === cue || (wanted.length === 3 && said.startsWith(wanted));
}

/** English words are short and hide in others: "wing" in "flowing", "star" in "start". So only their endings may be different. */
function withoutEnding(word: string): string {
  const verb = /^(.*[aeiouy].*)(ing|(?<!e)ed)$/.exec(word)?.[1] ?? '';
  // "swimming" belongs to "swim", but "rolling" to "roll".
  if (verb.length > 2) return withoutE(verb.replace(/([^aeioulsz])\1$/, '$1'));
  if (/..ies$/.test(word)) return word.replace(/ies$/, 'y');
  if (/(s|x|z|ch|sh)es$/.test(word)) return word.slice(0, -2);
  return withoutE(/..[^siu]s$/.test(word) ? word.slice(0, -1) : word);
}

/** "moving" has lost the last letter of "move". */
const withoutE = (word: string) => word.length > 3 ? word.replace(/e$/, '') : word;
