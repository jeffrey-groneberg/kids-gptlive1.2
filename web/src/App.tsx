import {useCallback, useEffect, useRef, useState} from 'react';
import {api, type Family, type Profile, type Talk} from './api';
import {LiquidAvatar} from './avatar/LiquidAvatar';
import {COLORS, css} from './colors';
import {Icon} from './Icon';
import {isInstalled, useInstall} from './install';
import {Memory} from './screens/Memory';
import {Parents} from './screens/Parents';
import {People} from './screens/People';
import {ShowMe} from './screens/ShowMe';
import {speak, t} from './texts';
import {useNewestVersion} from './useNewestVersion';
import {useTalk} from './useTalk';
import {Words} from './Words';

type Sheet = 'people' | 'memory' | 'parents' | 'show' | null;

const EVERYBODY = 'everybody';

export function App() {
  const canvas = useRef<HTMLCanvasElement>(null);
  const marks = useRef<HTMLDivElement>(null);
  const avatar = useRef<LiquidAvatar | null>(null);
  const [family, setFamily] = useState<Family | null>(null);
  const [profileId, setProfileId] = useState(EVERYBODY);
  const [lastTalk, setLastTalk] = useState<Talk | null>(null);
  const [sheet, setSheet] = useState<Sheet>(null);
  const [trouble, setTrouble] = useState<string | null>(null);
  const [blind, setBlind] = useState(false);
  const talk = useTalk(avatar);
  const install = useInstall();
  useNewestVersion(talk.state === 'idle' && sheet === null);

  const profile: Profile | undefined = family?.profiles.find(person => person.id === profileId) ?? family?.profiles[0];
  const color = profile?.color ?? 'NIGHT';

  const loadFamily = useCallback(() => {
    return api.family().then(result => {
      speak(result.language);
      setFamily(result);
      setTrouble(null);
    }, error => setTrouble(error.message));
  }, []);
  useEffect(() => void loadFamily(), [loadFamily]);

  // A dropped connection must not reopen the camera when the next conversation starts.
  useEffect(() => {
    if (!talk.photoToken) setSheet(current => current === 'show' ? null : current);
  }, [talk.photoToken]);

  useEffect(() => {
    let body: LiquidAvatar;
    try {
      body = new LiquidAvatar(canvas.current!, marks.current);
    } catch {
      setBlind(true);
      return;
    }
    avatar.current = body;
    body.start();
    const watcher = new ResizeObserver(() => body.resize());
    watcher.observe(canvas.current!.parentElement!);
    const visible = () => document.hidden ? body.stop() : body.start();
    document.addEventListener('visibilitychange', visible);
    Object.assign(window, {avatar: body});
    return () => {
      body.stop();
      watcher.disconnect();
      document.removeEventListener('visibilitychange', visible);
    };
  }, []);

  useEffect(() => {
    if (avatar.current) avatar.current.wallColor = COLORS[color];
    document.documentElement.style.setProperty('--wall', css(color));
    document.querySelector('meta[name=theme-color]')?.setAttribute('content', css(color));
  }, [color]);

  // The last talk is offered on the first screen, so it can be continued with one tap.
  useEffect(() => {
    if (talk.state !== 'idle' || !profile) return;
    api.talks(profile.id).then(talks => setLastTalk(talks[0] ?? null), () => setLastTalk(null));
  }, [talk.state, profile]);

  // Behind the parent area nobody sees the avatar, and the display has other liquids to draw.
  useEffect(() => {
    if (sheet !== 'parents') return;
    avatar.current?.stop();
    return () => avatar.current?.start();
  }, [sheet]);

  // Nobody touches the display while talking, so it would switch itself off.
  useEffect(() => {
    if (talk.state === 'idle' && sheet !== 'parents') return;
    let lock: WakeLockSentinel | undefined, over = false;
    navigator.wakeLock?.request('screen').then(result => {
      lock = result;
      if (over) void lock.release();
    }, () => undefined);
    return () => {
      over = true;
      void lock?.release();
    };
  }, [talk.state === 'idle', sheet]);

  const begin = (talkId: string | null) => {
    if (!profile) return;
    setSheet(null);
    void talk.start(profile.id, talkId);
  };

  const activate = () => {
    if (talk.state === 'idle' && !trouble) begin(null);
    else talk.hush();
  };

  const talking = talk.state !== 'idle';
  const message = trouble ?? talk.problem ?? (blind && !talking ? t.cannotDraw : null);

  return (
    <main className={`stage ${talking ? 'is-talking' : ''}`}>
      <header>
        <button className="person" onClick={() => setSheet('people')} disabled={talking}>
          <span>{profile?.name ?? ' '}</span>
          {!talking && <Icon name="forward" />}
        </button>
        {!talking && (
          <button className="round" onClick={() => setSheet('parents')} aria-label={t.parents}>
            <Icon name="parents" />
          </button>
        )}
      </header>

      <button className="avatar" aria-label={talking ? t.interruptMe : t.talkToMe}
        onPointerDown={event => {
          avatar.current?.touch(event.clientX, event.clientY);
          activate();
        }}
        onClick={event => { if (event.detail === 0) activate(); }}>
        <canvas ref={canvas} />
        <div className="scene" ref={marks} aria-hidden="true" />
      </button>

      <section className="words" aria-live="polite">
        {message ? <p className="said">{message}</p>
          : talk.state === 'idle' ? <p className="said">{family && t.tapMe}</p>
            : talk.state === 'connecting' ? <p className="said">{t.wakingUp}</p>
              : <Words subtitles={talk.subtitles} />}
      </section>

      <nav>
        {talking ? <>
          <button className="action" onClick={() => setSheet('show')} disabled={!talk.photoToken} aria-label={t.showMe}>
            <Icon name="camera" />{!talk.link && t.showMe}
          </button>
          {talk.link && (
            <a className="action is-link" href={talk.link.address} target="_blank" rel="noopener noreferrer">
              <Icon name="link" /><span>{talk.link.title}</span>
            </a>
          )}
          <button className="action is-strong" onClick={() => talk.stop()}><Icon name="stop" />{t.finish}</button>
        </> : family && <>
          {talk.usedUp && <button className="action is-strong" onClick={() => setSheet('parents')}><Icon name="parents" />{t.goOnToday}</button>}
          {lastTalk && !talk.usedUp && (
            <button className="action is-talk" onClick={() => begin(lastTalk.id)}>
              {lastTalk.shapeId ? <img src={api.shapePictureUrl(lastTalk.shapeId)} alt="" /> : <Icon name="talks" />}
              <span><small>{t.goOn}</small>{lastTalk.title}</span>
            </button>
          )}
          <button className="action" onClick={() => setSheet('memory')}><Icon name="pictures" />{t.memory}</button>
          {install && !isInstalled() && <button className="action" onClick={install}><Icon name="install" />{t.install}</button>}
        </>}
      </nav>

      {sheet === 'people' && family && (
        <People family={family} current={profileId} onClose={() => setSheet(null)} onDoorOpen={loadFamily}
          onChoose={id => {
            setProfileId(id);
            setSheet(null);
            avatar.current?.wakeUp();
            avatar.current?.sleep();
          }} />
      )}
      {sheet === 'memory' && profile && <Memory profile={profile} onClose={() => setSheet(null)} onContinue={begin} />}
      {sheet === 'parents' && family && <Parents family={family} onChange={loadFamily} onClose={() => setSheet(null)} />}
      {sheet === 'show' && talk.photoToken && <ShowMe token={talk.photoToken} onClose={() => setSheet(null)} />}
    </main>
  );
}
