/**
 * Asks Azure whether your subscription can run the showcase, before anything is created: are the models offered, and is enough of
 * your quota free? It only reads, and it costs nothing. "azd up" doesn't need it.
 *
 *     node infra/check.mjs
 *
 * It uses your sign-in to the Azure Developer CLI. It ends with 0 if nothing stands in the way, with 1 if something does, and with 2
 * if something couldn't be checked.
 */
import {execFile} from 'node:child_process';
import {fileURLToPath} from 'node:url';
import {promisify} from 'node:util';
import {run} from './requirements.mjs';

const project = fileURLToPath(new URL('..', import.meta.url));
const azd = (...command) => promisify(execFile)('azd', [...command, '--output', 'json', '--no-prompt'], {cwd: project});

process.exitCode = await run({azd, fetch, env: process.env, print: console.log});
