import {fileURLToPath} from 'node:url';

/** Everything that is different on another computer. */
export const APP = process.env.APP_URL ?? 'http://localhost:8080/';

/** The Foundry resource of the app is enough: it also lends the children a voice, writes down what was heard, judges and keeps the grades. */
const FOUNDRY = need('FOUNDRY_RESOURCE');
export const SPEECH = `https://${FOUNDRY}.cognitiveservices.azure.com`;
export const EVALS = `https://${FOUNDRY}.services.ai.azure.com/api/projects/kids-gptlive/openai/v1/evals`;
export const JUDGE = `https://${FOUNDRY}.openai.azure.com`;
export const JUDGE_MODEL = process.env.JUDGE_MODEL ?? 'gpt-6.2-sol';

const DISPLAYS = {portrait: {width: 1080, height: 1920}, landscape: {width: 1760, height: 935}};
/** Half of the visits happen in front of a wide display. SCREEN=portrait or SCREEN=landscape chooses one for all. */
export const displayFor = name => DISPLAYS[process.env.SCREEN] ?? DISPLAYS[[...name].reduce((sum, letter) => sum + letter.charCodeAt(0), 0) % 2 ? 'landscape' : 'portrait'];

/** Microsoft Edge is on every Windows computer. BROWSER=chrome takes Chrome. */
export const BROWSER = {channel: process.env.BROWSER ?? 'msedge', headless: true};

export const OUT = fileURLToPath(new URL('../results/visits/', import.meta.url));

function need(name) {
  if (process.env[name]) return process.env[name];
  console.error(`Please set ${name}, as for the app itself.`);
  process.exit(2);
}
