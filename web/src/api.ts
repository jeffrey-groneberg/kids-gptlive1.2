import type {Activity} from './avatar/Waiting';
import type {SceneElement} from './scene/Scene';
import {t} from './texts';

/** The languages of the app, see Language.java and texts.ts. */
export type Language = 'DE' | 'EN';
export type AgeGroup = 'SMALL_KID' | 'KID' | 'BIG_KID' | 'ADULT';
export type ScreenColor = 'NIGHT' | 'CHERRY' | 'TANGERINE' | 'FOREST' | 'PETROL' | 'BLUE' | 'VIOLET' | 'BERRY';

export interface Profile {
  id: string;
  name: string;
  color: ScreenColor;
  ageGroup: AgeGroup;
  needsPin: boolean;
}

export interface Family {
  language: Language;
  assistantName: string;
  profiles: Profile[];
  pinChosen: boolean;
  parentAreaOpen: boolean;
}

export interface Talk {
  id: string;
  title: string;
  shapeId: string | null;
  updatedAt: string;
}

export interface Picture {
  id: string;
  title: string;
  talkId: string;
  createdAt: string;
}

export interface Message {
  speaker: 'PERSON' | 'ASSISTANT';
  text: string;
  pictureId: string | null;
  createdAt: string;
}

export interface ParentNote {
  profileName: string;
  concern: 'SORROW' | 'HARM' | 'DANGER' | 'UNSUITABLE';
  detail: string;
  createdAt: string;
}

export interface Settings {
  /** null: the language of the browser */
  language: Language | null;
  assistantName: string;
  homeworkHints: boolean;
  keepDays: number;
  webSearch: boolean;
  blockedSites: string[];
}

export type Purpose = 'TALKING' | 'SHOWING' | 'PAINTING' | 'SEARCHING' | 'CHECKING';

export type Spent = Partial<Record<Purpose, number>>;

/** What the assistant costs, in cents. A limit of 0 means that there is none. The last day is today. */
export interface Usage {
  limit: number;
  /** Today the limit does not count. Tomorrow it is back by itself. */
  offToday: boolean;
  thisMonth: number;
  days: {date: string; cents: Spent}[];
}

/** A page on the web that was checked. */
export interface Link {
  title: string;
  address: string;
}

/** What the server says during a talk, see ScreenEvent.java. */
export type ScreenEvent =
  | {type: 'ready'; talkId: string; photoToken: string}
  | {type: 'silence'}
  | {type: 'words'; speaker: 'PERSON' | 'ASSISTANT'; text: string; finished: boolean}
  | {type: 'clear'}
  | {type: 'begin'; activity: Activity; about: string | null; seconds: number}
  | {type: 'finish'; activity: Activity}
  | {type: 'picture'; id: string; title: string}
  | {type: 'photo'; id: string; title: string; link: Link}
  | {type: 'page'; link: Link}
  | {type: 'imagine'}
  | {type: 'beginScene'}
  | {type: 'scene'; element: SceneElement}
  | {type: 'sceneComplete'}
  | {type: 'sceneStays'}
  | {type: 'notice'; text: string}
  | {type: 'mood'; name: 'NORMAL' | 'CALM'}
  | {type: 'ended'; problem: string | null; usedUp: boolean};

/** A problem with a sentence that can be shown to the family. */
export class Problem extends Error {
  constructor(message: string, readonly status: number) {
    super(message);
  }
}

async function request<T>(method: string, path: string, body?: unknown): Promise<T> {
  let response: Response;
  try {
    const isForm = body instanceof FormData, isBlob = body instanceof Blob;
    response = await fetch(`/api${path}`, {
      method,
      headers: body && !isForm ? {'Content-Type': isBlob ? body.type || 'application/octet-stream' : 'application/json'} : undefined,
      body: isForm || isBlob ? body : body === undefined ? undefined : JSON.stringify(body),
    });
  } catch {
    throw new Problem(t.serverIsSilent, 0);
  }
  const text = await response.text();
  if (!response.ok) {
    let message = t.failed;
    try {
      message = JSON.parse(text).message ?? message;
    } catch {
      // The answer was not written by our server.
    }
    throw new Problem(message, response.status);
  }
  return (text ? JSON.parse(text) : undefined) as T;
}

export const api = {
  family: () => request<Family>('GET', '/family'),
  talks: (profileId: string) => request<Talk[]>('GET', `/profiles/${profileId}/talks`),
  pictures: (profileId: string) => request<Picture[]>('GET', `/profiles/${profileId}/pictures`),
  pictureUrl: (id: string) => `/api/pictures/${id}`,
  photoUrl: (id: string) => `/api/found/${id}`,
  shapePictureUrl: (id: string) => `/api/shapes/${id}/picture`,
  qrCodeUrl: (token: string) => `/api/photos/${token}/qr`,
  checkPhotoToken: (token: string) => request<void>('GET', `/photos/${token}`),
  showPhoto: (token: string, photo: Blob) => {
    const form = new FormData();
    form.append('photo', photo, 'foto.jpg');
    return request<void>('POST', `/photos/${token}`, form);
  },
  openDoor: (pin: string) => request<void>('POST', '/parents/door', {pin}),
  closeDoor: () => request<void>('DELETE', '/parents/door'),
  choosePin: (pin: string) => request<void>('PUT', '/parents/pin', {pin}),
  settings: () => request<Settings>('GET', '/parents/settings'),
  changeSettings: (settings: Settings) => request<void>('PUT', '/parents/settings', settings),
  usage: () => request<Usage>('GET', '/parents/usage'),
  changeLimit: (cents: number) => request<void>('PUT', '/parents/limit', {cents}),
  limitOffToday: (off: boolean) => request<void>(off ? 'PUT' : 'DELETE', '/parents/limit/off-today'),
  addProfile: (profile: Omit<Profile, 'id' | 'needsPin'>) => request<Profile>('POST', '/parents/profiles', profile),
  changeProfile: ({id, name, color, ageGroup}: Profile) => request<Profile>('PUT', `/parents/profiles/${id}`, {name, color, ageGroup}),
  removeProfile: (id: string) => request<void>('DELETE', `/parents/profiles/${id}`),
  notes: () => request<ParentNote[]>('GET', '/parents/notes'),
  talk: (id: string) => request<{talk: Talk; messages: Message[]}>('GET', `/parents/talks/${id}`),
  removeTalk: (id: string) => request<void>('DELETE', `/parents/talks/${id}`),
};

/** Opens the connection for a talk. Sound is sent as binary data, everything else as {@link ScreenEvent}. */
export function openTalk(profileId: string, talkId: string | null, stage: {width: number; height: number}, on: {
  event: (event: ScreenEvent) => void;
  sound: (piece: ArrayBuffer) => void;
  closed: () => void;
}): WebSocket {
  const query = new URLSearchParams({profile: profileId, width: stage.width.toFixed(2), height: stage.height.toFixed(2), zone: Intl.DateTimeFormat().resolvedOptions().timeZone});
  if (talkId) query.set('talk', talkId);
  const socket = new WebSocket(`${location.origin.replace(/^http/, 'ws')}/api/talk?${query}`);
  socket.binaryType = 'arraybuffer';
  socket.onmessage = ({data}) => typeof data === 'string' ? on.event(JSON.parse(data)) : on.sound(data);
  socket.onclose = on.closed;
  return socket;
}
