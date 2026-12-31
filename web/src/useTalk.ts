import {type RefObject, useCallback, useEffect, useRef, useState} from 'react';
import {api, type Link, openTalk, type ScreenEvent} from './api';
import {Sound} from './audio/Sound';
import type {LiquidAvatar} from './avatar/LiquidAvatar';
import {follow, NOTHING, SENTENCE_IS_OVER, sentenceIsOver} from './subtitles';
import {t} from './texts';

export type TalkState = 'idle' | 'connecting' | 'talking';

/** Connects microphone, server and avatar for the time of a talk. */
export function useTalk(avatar: RefObject<LiquidAvatar | null>) {
  const [state, setState] = useState<TalkState>('idle');
  const [subtitles, setSubtitles] = useState(NOTHING);
  const loadingPicture = useRef<HTMLImageElement | null>(null);
  /** A page that belongs to what is being said or seen. */
  const [link, setLink] = useState<Link | null>(null);
  const [photoToken, setPhotoToken] = useState<string | null>(null);
  const [problem, setProblem] = useState<string | null>(null);
  /** The daily limit has ended the talk. */
  const [usedUp, setUsedUp] = useState(false);
  const running = useRef<{sound: Sound; socket: WebSocket | null} | null>(null);
  const pause = useRef(0);
  /** Somebody has said something since the link appeared. */
  const asksAgain = useRef(false);

  /** The next scene is the first thing that can be seen after a question. */
  const isAsked = useRef(false);

  /** Tells the server how long somebody had to wait. */
  const report = useCallback((what: 'FIRST_SOUND' | 'FIRST_PICTURE', after: number) => {
    const socket = running.current?.socket;
    if (socket?.readyState === WebSocket.OPEN) socket.send(JSON.stringify({type: 'moment', what, after: Math.round(after)}));
  }, []);

  const showLink = useCallback((next: Link | null) => {
    asksAgain.current = false;
    setLink(next);
  }, []);

  const stop = useCallback((why: string | null = null) => {
    const talk = running.current;
    if (!talk) return;
    running.current = null;
    clearTimeout(pause.current);
    isAsked.current = asksAgain.current = false;
    if (talk.socket?.readyState === WebSocket.OPEN) {
      const {framesPerSecond, quality} = avatar.current?.speed ?? {framesPerSecond: 0, quality: 0};
      talk.socket.send(JSON.stringify({type: 'report', holes: talk.sound.holes, cushion: talk.sound.cushion, framesPerSecond, quality}));
    }
    talk.socket?.close();
    talk.sound.close();
    avatar.current?.sleep();
    void avatar.current?.becomeRound();
    setState('idle');
    setPhotoToken(null);
    loadingPicture.current = null;
    setLink(null);
    setSubtitles(NOTHING);
    setProblem(why);
  }, [avatar]);

  const react = useCallback((event: ScreenEvent) => {
    const body = avatar.current;
    setSubtitles(now => follow(now, event));
    if (event.type === 'words' && event.speaker === 'PERSON') {
      clearTimeout(pause.current);
      if (event.finished) pause.current = window.setTimeout(() => setSubtitles(sentenceIsOver), SENTENCE_IS_OVER);
    }
    switch (event.type) {
      case 'ready':
        setState('talking');
        setPhotoToken(event.photoToken);
        break;
      case 'silence':
        running.current?.sound.silence();
        break;
      case 'words':
        if (event.speaker === 'PERSON') {
          if (event.text.trim()) {
            body?.personSaid();
            isAsked.current = true;
            asksAgain.current = true;
          }
        } else if (event.finished) body?.voiceEnds(running.current?.sound.ahead);
        else body?.hearWords(event.text, running.current?.sound.ahead);
        break;
      case 'clear':
        loadingPicture.current = null;
        setLink(null);
        void body?.becomeRound();
        break;
      case 'begin':
        if (event.activity === 'SEARCHING') setLink(null);
        body?.begin(event.activity, event.seconds);
        break;
      case 'finish':
        body?.finish(event.activity);
        break;
      case 'page':
        showLink(event.link);
        break;
      case 'photo':
      case 'picture': {
        showLink(event.type === 'photo' ? event.link : null);
        const image = new Image();
        loadingPicture.current = image;
        image.src = event.type === 'photo' ? api.photoUrl(event.id) : api.pictureUrl(event.id);
        // Decoding may finish after the next scene or even the next conversation.
        void image.decode().then(() => {
          if (loadingPicture.current !== image) return;
          loadingPicture.current = null;
          return body?.showPicture(image);
        }, () => {
          if (loadingPicture.current !== image) return;
          loadingPicture.current = null;
          setSubtitles(now => now.notice ? now : follow(now, {type: 'notice', text: t.pictureFailed}));
        });
        break;
      }
      case 'imagine':
        body?.imagine();
        break;
      case 'beginScene':
        loadingPicture.current = null;
        if (isAsked.current) report('FIRST_PICTURE', running.current?.sound.sinceLastWord ?? 0);
        isAsked.current = false;
        // The next question leads to a new scene, so the page about the last one is not needed any more. But a search also gets a scene for its answer.
        if (asksAgain.current) setLink(null);
        body?.beginScene();
        break;
      case 'scene':
        body?.addToScene(event.element);
        break;
      case 'sceneStays':
        body?.keepScene();
        break;
      case 'sceneComplete':
        body?.completeScene();
        break;
      case 'notice':
        body?.flinch();
        break;
      case 'mood':
        if (body) body.calm = event.name === 'CALM';
        break;
      case 'ended':
        stop(event.problem);
        setUsedUp(event.usedUp);
    }
  }, [avatar, stop]);

  const start = useCallback(async (profileId: string, talkId: string | null) => {
    if (running.current) return;
    const talk: {sound: Sound; socket: WebSocket | null} = {sound: new Sound(), socket: null};
    running.current = talk;
    setUsedUp(false);
    setProblem(null);
    setState('connecting');
    avatar.current?.wakeUp();
    // Opening the socket starts a billed conversation. Don't lose the greeting behind a permission prompt.
    try {
      await talk.sound.open(piece => {
        if (talk.socket?.readyState === WebSocket.OPEN) talk.socket.send(piece);
      }, () => {
        if (running.current === talk) stop(t.noMicrophone);
      });
    } catch (error) {
      if (running.current !== talk) return;
      const reason = error instanceof DOMException ? error.name : '';
      if (reason === 'NotAllowedError') stop(t.microphoneIsForbidden);
      else if (reason === 'NotFoundError') stop(t.noMicrophone);
      else stop(t.soundFailed);
      return;
    }
    if (running.current !== talk) return;
    try {
      talk.socket = openTalk(profileId, talkId, avatar.current?.stage ?? {width: 1, height: 1}, {
        event: event => running.current === talk && react(event),
        sound: piece => running.current === talk && talk.sound.play(piece),
        closed: () => running.current === talk && stop(t.disconnected),
      });
    } catch (error) {
      stop(t.disconnected);
      if (!(error instanceof DOMException)) throw error;
      return;
    }
    talk.sound.onAnswer = after => report('FIRST_SOUND', after);
    if (avatar.current) {
      avatar.current.hearPerson = talk.sound.hearPerson;
      avatar.current.hearAssistant = talk.sound.hearAssistant;
      avatar.current.waiting.onDrop = number => talk.sound.drop(number);
      avatar.current.waiting.onSwallow = () => talk.sound.swallow();
    }
  }, [avatar, react, stop]);

  useEffect(() => () => stop(), [stop]);

  /** A tap makes the assistant stop speaking. Returns false if it was quiet anyway. */
  const hush = useCallback((): boolean => {
    const talk = running.current;
    if (!talk?.sound.speaking || talk.socket?.readyState !== WebSocket.OPEN) return false;
    talk.sound.hush();
    talk.socket.send(JSON.stringify({type: 'hush'}));
    return true;
  }, []);

  return {state, subtitles, link, photoToken, problem, usedUp, start, stop, hush};
}
