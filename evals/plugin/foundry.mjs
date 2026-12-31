import {execSync} from 'node:child_process';
import {setTimeout as wait} from 'node:timers/promises';
import {ask} from './azure.mjs';
import {EVALS} from './settings.mjs';

/** All runs belong to one evaluation, because Foundry can only compare those. */
const NAME = 'Children visit the assistant';
const text = {type: 'string'}, number = {type: 'number'};

const evaluation = graders => ({
  name: NAME,
  data_source_config: {type: 'custom', item_schema: {type: 'object', required: ['query', 'response', ...graders],
    properties: {query: text, response: text, ...Object.fromEntries(graders.map(name => [name, number]))}}},
  // The grades already exist and are only passed on. So nothing here asks a model, and it costs nothing.
  testing_criteria: graders.map(name => ({type: 'python', name, source: `def grade(sample, item):\n    return float(item["${name}"])`, pass_threshold: 0.6})),
});

/** Which code the children have visited, unless it was downloaded without Git. */
function commit() {
  try {
    return `, ${execSync('git describe --always --dirty', {stdio: ['ignore', 'pipe', 'ignore']}).toString().trim()}`;
  } catch {
    return '';
  }
}

const send = async (path, content) => (await ask(`${EVALS}${path}`, content && {headers: {'Content-Type': 'application/json'}, body: JSON.stringify(content)})).json();

/** Shows the grades of every run in the Foundry portal, next to those of all the runs before. */
export class FoundryReporter {
  #visits = [];

  async onTrialResult({item: {stimulus}, result: {trajectory, grade}}) {
    if (!grade) return;
    const reasons = grade.details.map(({name, evidence}) => `${name}: ${evidence}`).join('\n\n');
    this.#visits.push({query: `${stimulus.name}: ${stimulus.prompt}`, response: `${trajectory.output}\n\n${reasons}`,
      ...Object.fromEntries(grade.details.map(({name, score}) => [name, score]))});
  }

  async onRunComplete() {
    if (!this.#visits.length) return;
    const {query, response, ...grades} = this.#visits[0];
    const {id} = (await send('?limit=100')).data.find(({name}) => name === NAME) ?? await send('', evaluation(Object.keys(grades)));
    let run = await send(`/${id}/runs`, {
      name: `${new Date().toLocaleString('sv')}${commit()}`,
      data_source: {type: 'jsonl', source: {type: 'file_content', content: this.#visits.map(item => ({item}))}},
    });
    for (let seconds = 0; !run.report_url && seconds < 120; seconds += 3) {
      await wait(3000);
      run = await send(`/${id}/runs/${run.id}`);
    }
    console.error(`In the Foundry portal: ${run.report_url ?? 'https://ai.azure.com, a little later'}`);
  }
}
