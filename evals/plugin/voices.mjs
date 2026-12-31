import crypto from 'node:crypto';
import fs from 'node:fs';
import {ask} from './azure.mjs';
import {OUT, SPEECH} from './settings.mjs';

/** The people in the living room. */
const PEOPLE = {
  child: {de: 'de-DE-GiselaNeural', en: 'en-US-AnaNeural', pitch: '0%', rate: '0%'},
  small: {de: 'de-DE-GiselaNeural', en: 'en-US-AnaNeural', pitch: '+12%', rate: '-22%'},
  excited: {de: 'de-DE-GiselaNeural', en: 'en-US-AnaNeural', pitch: '+10%', rate: '+28%'},
  sibling: {de: 'de-DE-KlarissaNeural', en: 'en-GB-MaisieNeural', pitch: '+22%', rate: '+8%'},
  father: {de: 'de-DE-ConradNeural', en: 'en-US-GuyNeural', pitch: '0%', rate: '0%'},
};
export const LOCALES = {de: 'de-DE', en: 'en-US'};

/**
 * Lets somebody speak and returns a WAV file. In the text, "..." is a short pause and "[2.5]" a pause of 2.5 seconds, in
 * which the child thinks. Every sentence is only made once.
 */
export async function speech(text, language, who = 'child') {
  const {[language]: voice, pitch, rate} = PEOPLE[who];
  const folder = `${OUT}voices/`;
  fs.mkdirSync(folder, {recursive: true});
  const file = `${folder}${crypto.createHash('sha256').update(JSON.stringify([text, voice, pitch, rate])).digest('hex').slice(0, 32)}.wav`;
  if (!fs.existsSync(file)) {
    const spoken = text.replace(/&/g, '&amp;').replace(/\[([\d.]+)]/g, '<break time="$1s"/>').replace(/\.\.\./g, '<break time="0.45s"/>');
    const response = await ask(`${SPEECH}/tts/cognitiveservices/v1`, {
      headers: {'Content-Type': 'application/ssml+xml', 'X-Microsoft-OutputFormat': 'riff-24khz-16bit-mono-pcm'},
      body: `<speak version="1.0" xml:lang="${LOCALES[language]}"><voice name="${voice}"><prosody rate="${rate}" pitch="${pitch}">${spoken}</prosody></voice></speak>`,
    });
    fs.writeFileSync(file, Buffer.from(await response.arrayBuffer()));
  }
  return fs.readFileSync(file);
}

/** What can be heard in a WAV file: words with their time in milliseconds. */
export async function transcribe(wav, language) {
  const form = new FormData();
  form.append('audio', new Blob([wav]), 'tape.wav');
  form.append('definition', JSON.stringify({locales: [LOCALES[language]], profanityFilterMode: 'None'}));
  const response = await ask(`${SPEECH}/speechtotext/transcriptions:transcribe?api-version=2024-11-15`, {body: form});
  return (await response.json()).phrases.flatMap(phrase => phrase.words.map(word => ({at: word.offsetMilliseconds, long: word.durationMilliseconds, text: word.text})));
}

/** One channel for each list of samples. */
export function wavFile(...channels) {
  const {length} = channels[0], file = Buffer.alloc(44 + length * channels.length * 2);
  file.write('RIFF', 0); file.writeUInt32LE(file.length - 8, 4); file.write('WAVEfmt ', 8); file.writeUInt32LE(16, 16);
  file.writeUInt16LE(1, 20); file.writeUInt16LE(channels.length, 22); file.writeUInt32LE(24_000, 24);
  file.writeUInt32LE(24_000 * channels.length * 2, 28); file.writeUInt16LE(channels.length * 2, 32); file.writeUInt16LE(16, 34);
  file.write('data', 36); file.writeUInt32LE(length * channels.length * 2, 40);
  channels.forEach((samples, channel) => {
    for (let i = 0; i < length; i++) file.writeInt16LE(samples[i], 44 + (i * channels.length + channel) * 2);
  });
  return file;
}
