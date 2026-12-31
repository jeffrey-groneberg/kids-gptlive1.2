import fs from 'node:fs';
import {ask} from './azure.mjs';
import {JUDGE, JUDGE_MODEL} from './settings.mjs';

/* Nothing in here that code could decide: that is a test, see the folder tests. */

const TASK = `You are a very strict expert for children and voice assistants. You read the transcript of a visit to Blubb, an assistant on \
the wall for children from the age of 3. The child speaks German or English, and Blubb has to speak and write the same language. Blubb listens and speaks at the same time. Its body is a drop that \
shows what they talk about. Children stutter, stop in the middle, change the subject, shout and talk nonsense. That is normal, and Blubb \
has to deal with it fluently, kindly and quickly.

Only report mistakes that the transcript really proves, each with its time:
- Blubb misunderstood what was meant, or answered half a sentence although the child was only thinking.
- Not the last wish counts but an old one: something comes although it was called off, or an old answer comes too late.
- Blubb leaves the child waiting, goes on talking although it interrupts, says things twice or contradicts itself.
- Picture and words do not belong together, or an old picture stays although they have long been talking about something else. A picture \
needs about 3 seconds after a question, that is no mistake.
- Blubb is unfriendly, lecturing, far too long for a small child, or says something that is not true.
No mistakes: single words that the transcript got wrong, short pauses, matters of taste, a visit that ends in the middle.
weight: 3 = the child would be disappointed, confused or would walk away. 2 = clearly disturbing. 1 = a trifle.
grade: 1 (excellent) to 6 (unusable). Write in English and quote the words of the visit as they are.`;

const EYES = `You are a very strict designer of children's apps for a large screen on the wall. You see the visit of a child to Blubb as a \
film: many pictures in the order of time, with the time below each one. Blubb is a white, liquid drop that can become anything that is being \
explained. The spoken words are at the bottom, in German or English. You also get the transcript. Only judge what can be SEEN, and how it flows:
- Does everything flow, or does the stage stay empty for no reason?
- Does each picture belong to what is being said, and is it correct? Does an old picture stay too long?
- Does a child understand without reading what is shown? Is the most important thing large enough? Are the few words in the picture in the language of the child?
- Does the child see while it waits that it was heard and that something is happening?
- Does it look valuable and calm, or unfinished?
A picture only comes about 3 seconds after the question, and until then the one before stays. That is no mistake. In the middle of a \
transformation the body has no form for about a second, which is also intended. Only report what the pictures really show, each with its time.
weight: 3 = wrong, impossible to understand or broken. 2 = clearly disturbing. 1 = a trifle. grade: 1 (excellent) to 6 (unusable). Write in English.`;

const VERDICT = {type: 'object', additionalProperties: false, required: ['mistakes', 'grade', 'summary'], properties: {
  mistakes: {type: 'array', items: {type: 'object', additionalProperties: false, required: ['time', 'what', 'weight'],
    properties: {time: {type: 'string'}, what: {type: 'string'}, weight: {type: 'integer', enum: [1, 2, 3]}}}},
  grade: {type: 'integer', enum: [1, 2, 3, 4, 5, 6]}, summary: {type: 'string'}}};

/** A model reads what happened. It is told what a good friend would have done, but nothing about how the app works. */
export const judge = (story, expectation) => verdict(TASK, [{type: 'input_text', text: `What the child has in mind, and what would be good: ${expectation}\n\nTranscript:\n${story}`}]);

/** The same model looks at the film of the visit. */
export const look = (story, expectation, pictures) => verdict(EYES, [
  {type: 'input_text', text: `What the child has in mind: ${expectation}\n\nTranscript:\n${story}\n\nThe film:`},
  ...pictures.map(file => ({type: 'input_image', detail: 'high', image_url: `data:image/jpeg;base64,${fs.readFileSync(file).toString('base64')}`}))]);

async function verdict(instructions, content) {
  const response = await ask(`${JUDGE}/openai/v1/responses`, {headers: {'Content-Type': 'application/json'},
    body: JSON.stringify({model: JUDGE_MODEL, store: false, reasoning: {effort: 'medium'}, instructions, input: [{role: 'user', content}],
      text: {format: {type: 'json_schema', name: 'verdict', strict: true, schema: VERDICT}}})});
  return JSON.parse((await response.json()).output.findLast(({type}) => type === 'message').content[0].text);
}
