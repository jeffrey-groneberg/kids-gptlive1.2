import fs from 'node:fs';
import {computeMetrics} from '@microsoft/vally';
import {VISITS} from './children.mjs';
import {FoundryReporter} from './foundry.mjs';
import {judge, look} from './judge.mjs';
import {enterRoom} from './room.mjs';
import {displayFor, OUT} from './settings.mjs';
import {story} from './story.mjs';

/** Vally calls this for every visit. The "agent" is the real app in a real browser, and the prompt is a child. */
const livingRoom = {
  name: 'living-room',
  async execute(stimulus, {workDir}) {
    const child = VISITS[stimulus.name];
    if (!child) throw new Error(`plugin/children.mjs does not know the child "${stimulus.name}"`);
    fs.mkdirSync(OUT, {recursive: true});
    const id = crypto.randomUUID(), name = `${stimulus.name}-${id.slice(0, 4)}`, startedAt = new Date();
    const room = await enterRoom(name, displayFor(stimulus.name), child.language);
    try {
      await room.begin();
      await child.play(room);
    } catch (error) {
      await room.close();
      throw error;
    }
    const visit = await room.leave(), text = story(visit), transcript = `${OUT}${name}.txt`, at = ms => new Date(startedAt.getTime() + ms);
    fs.writeFileSync(transcript, `${text}\n`);
    const events = [
      ...visit.said.map(({start, end, text: content}) => ({type: 'user_message', timestamp: at(start), endTimestamp: at(end), data: {content}})),
      ...sentences(visit.heard).map(({start, end, text: content}) => ({type: 'assistant_message', timestamp: at(start), endTimestamp: at(end), data: {content}})),
      {type: 'custom', timestamp: new Date(), data: {type: 'visit', story: text, transcript, recording: visit.recording, pictures: visit.pictures}},
    ].sort((a, b) => a.timestamp - b.timestamp);
    const completedAt = new Date();
    return {id, stimulus, events, output: text, workDir,
      metadata: {startedAt, completedAt, model: 'gpt-live-1.2', executor: this.name, skillsLoaded: [], sessionID: id},
      metrics: {...computeMetrics(events), wallTimeMs: completedAt - startedAt}};
  },
  async shutdown() {},
};

function sentences(heard) {
  const result = [];
  for (const {at, long, text} of heard) {
    const last = result.at(-1);
    if (last && at - last.end < 900) Object.assign(last, {end: at + long, text: `${last.text} ${text}`});
    else result.push({start: at, end: at + long, text});
  }
  return result;
}

const visitIn = ({trajectory}) => trajectory.events.find(({type, data}) => type === 'custom' && data.type === 'visit').data;

/** Both graders are models, because code could not decide any of this. The grades are those of a German school: 1 is excellent, 6 is unusable. */
const grader = (name, description, costProfile, ask) => ({
  metadata: {name, description, behavior: {}, determinism: 'llm', costProfile, reference: 'reference-free', temporalScope: 'trajectory-level'},
  async grade(input) {
    const visit = visitIn(input), {mistakes, grade, summary} = await ask(visit, input.stimulus.prompt);
    const evidence = `Grade ${grade}. ${summary}${mistakes.map(({time, what, weight}) => `\n${'!'.repeat(weight)} ${time}: ${what}`).join('')}`;
    fs.appendFileSync(visit.transcript, `\n${name}: ${evidence}\n`);
    return {name, kind: 'llm', passed: grade <= 3, score: (6 - grade) / 5, evidence};
  },
});

export const registerExecutors = registry => registry.register(livingRoom);
export const registerReporters = registry => registry.register(new FoundryReporter());
export const registerGraders = registry => {
  registry.register(grader('good-friend', 'Did it understand the child, and was the answer friendly, true and short enough?', 'medium', (visit, expectation) => judge(visit.story, expectation)));
  registry.register(grader('good-picture', 'Do the pictures fit the words, are they true, and does a child understand them without reading?', 'high', (visit, expectation) => look(visit.story, expectation, visit.pictures)));
};
