import type {ScreenEvent} from './api';
import type {Activity} from './avatar/Waiting';

/** Something that takes a while. */
export interface Work {
  activity: Activity;
  about: string | null;
  seconds: number;
}

/**
 * What is written under the avatar. The rule: a question never stands next to the answer of another question.
 */
export interface Subtitles {
  heard: string;
  said: string;
  /** A recorded sentence, for example why an answer was stopped. It is shown completely. */
  notice: string;
  /** The person has been quiet for so long that the next words are a new sentence. */
  over: boolean;
  /** Somebody is in the middle of a sentence. */
  hearing: boolean;
  saying: boolean;
  /** The person has said something that was not answered yet. */
  open: boolean;
  works: Work[];
  /** The work that is shown. It stays until the assistant tells the result. */
  work: Work | null;
}

export const NOTHING: Subtitles = {heard: '', said: '', notice: '', over: false, hearing: false, saying: false, open: false, works: [], work: null};

/** After so many milliseconds without new words, the sentence of the person is over. */
export const SENTENCE_IS_OVER = 1600;
export const sentenceIsOver = (now: Subtitles): Subtitles => ({...now, over: !now.hearing});

/** Thinking is part of every other work, so it is only mentioned when there is nothing else. */
const mostInteresting = (works: Work[]) => works.findLast(work => work.activity !== 'THINKING') ?? works.at(-1) ?? null;

export function follow(now: Subtitles, event: ScreenEvent): Subtitles {
  switch (event.type) {
    case 'words':
      return event.speaker === 'PERSON' ? person(now, event.text, event.finished) : assistant(now, event.text, event.finished);
    case 'silence':
      return {...now, said: '', saying: false};
    case 'notice':
      return {...now, notice: event.text, said: '', saying: false, open: false, work: null};
    case 'begin': {
      const works = [...now.works, {activity: event.activity, about: event.about, seconds: event.seconds}];
      return {...now, works, work: mostInteresting(works), said: now.saying ? now.said : ''};
    }
    case 'finish': {
      const works = now.works.filter(work => work.activity !== event.activity);
      return {...now, works, work: mostInteresting(works) ?? now.work};
    }
    default:
      return now;
  }
}

function person(now: Subtitles, text: string, finished: boolean): Subtitles {
  if (finished) return {...now, hearing: false};
  if (!text.trim()) return now;
  // The last words of a question are often recognized when its answer has already begun.
  if (now.hearing && !now.open) return {...now, heard: now.heard + text};
  // Children pause while they think. Without an answer in between it is still the same sentence.
  const heard = now.open && !now.over ? now.heard + (now.hearing ? '' : ' ') + text : text;
  return {...now, heard, over: false, hearing: true, open: true, notice: '', said: now.saying ? now.said : '', work: now.works.length ? now.work : null};
}

function assistant(now: Subtitles, text: string, finished: boolean): Subtitles {
  if (finished) {
    // The person has asked something new, or a work goes on: the old sentence makes room.
    return {...now, saying: false, said: now.open || now.works.length ? '' : now.said};
  }
  return {...now, said: now.saying ? now.said + text : text, notice: '', saying: true, open: false, work: now.works.length ? now.work : null};
}

/** The last one or two sentences. A child that is learning to read can follow them. */
export function lastSentences(text: string): string {
  const sentences = text.replace(/\s+([,.!?:;])/g, '$1').replace(/\s+/g, ' ').trim().match(/[^.!?]+[.!?]*/g) ?? [];
  let result = '';
  for (let i = sentences.length - 1; i >= 0 && (result.length === 0 || result.length + sentences[i].length < 90); i--) {
    result = sentences[i] + result;
  }
  return result.trim();
}
