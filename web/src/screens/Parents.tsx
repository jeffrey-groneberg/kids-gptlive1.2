import {type FormEvent, useCallback, useEffect, useState} from 'react';
import {type AgeGroup, api, type Family, type Language, type Message, type ParentNote, type Profile, type ScreenColor, type Settings, type Talk} from '../api';
import {COLORS, css} from '../colors';
import {Costs} from '../costs/Costs';
import {Icon} from '../Icon';
import {isInstalled, useInstall} from '../install';
import {t} from '../texts';
import {PinPad} from './PinPad';
import {Sheet} from './Sheet';

/** Everything that only parents may see and change. */
export function Parents({family, onChange, onClose}: {family: Family; onChange: () => Promise<void>; onClose: () => void}) {
  const [open, setOpen] = useState(family.parentAreaOpen);

  if (!family.pinChosen) {
    return (
      <Sheet title={t.parents} onClose={onClose}>
        <PinPad question={t.choosePin} button={t.save} onPin={async pin => {
            await api.choosePin(pin);
            await api.openDoor(pin);
            setOpen(true);
            await onChange();
          }} />
      </Sheet>
    );
  }
  if (!open) {
    return (
      <Sheet title={t.parents} onClose={onClose}>
        <PinPad question={t.enterPin} button={t.open} onPin={async pin => {
          await api.openDoor(pin);
          setOpen(true);
          await onChange();
        }} />
      </Sheet>
    );
  }
  const lock = async () => {
    await api.closeDoor();
    await onChange();
    onClose();
  };
  return (
    <Sheet title={t.parents} onClose={onClose} actions={<button className="action" onClick={() => void lock()}><Icon name="parents" />{t.lock}</button>}>
      <div className="parents">
        <Costs />
        <Notes />
        <Profiles family={family} onChange={onChange} />
        <Rules onChange={onChange} />
        <TalksOfAll family={family} />
        <Installation />
      </div>
    </Sheet>
  );
}

/** Chrome hides the installation in its menu, and some displays do not have it at all. */
function Installation() {
  const install = useInstall();
  return (
    <section>
      <h2>{t.app}</h2>
      {isInstalled() ? <p>{t.isInstalled}</p> : install
        ? <button className="action" onClick={install}><Icon name="install" />{t.install}</button>
        : <p>{t.howToInstall}</p>}
    </section>
  );
}

function Notes() {
  const [notes, setNotes] = useState<ParentNote[] | null>(null);
  useEffect(() => {
    api.notes().then(setNotes, () => setNotes([]));
  }, []);
  return (
    <section>
      <h2>{t.notes}</h2>
      {notes?.length === 0 && <p>{t.noNotes}</p>}
      <ul className="rows">
        {notes?.map((note, i) => (
          <li key={i} className={note.concern === 'UNSUITABLE' ? '' : 'is-serious'}>
            <strong>{t.concerns[note.concern]}</strong> · {note.profileName}, {t.dayAndTime.format(new Date(note.createdAt))}
            <p>{note.detail}</p>
          </li>
        ))}
      </ul>
    </section>
  );
}

const NEW: Omit<Profile, 'id' | 'needsPin'> = {name: '', color: 'BLUE', ageGroup: 'KID'};

function Profiles({family, onChange}: {family: Family; onChange: () => Promise<void>}) {
  const [editing, setEditing] = useState<Profile | typeof NEW | null>(null);
  return (
    <section>
      <h2>{t.family}</h2>
      <ul className="rows">
        {family.profiles.map(person => (
          <li key={person.id}>
            <button onClick={() => setEditing(person)}>
              <i style={{background: css(person.color)}} />
              <span>{person.name}<small>{t.ages[person.ageGroup]}</small></span>
              <Icon name="forward" />
            </button>
          </li>
        ))}
      </ul>
      {editing
        ? <ProfileForm key={'id' in editing ? editing.id : 'new'} start={editing} onDone={() => {
          setEditing(null);
          void onChange();
        }} />
        : <button className="action" onClick={() => setEditing(NEW)}><Icon name="plus" />{t.addPerson}</button>}
    </section>
  );
}

function ProfileForm({start, onDone}: {start: Profile | typeof NEW; onDone: () => void}) {
  const [person, setPerson] = useState(start);
  const [problem, setProblem] = useState<string | null>(null);
  const [sure, setSure] = useState(false);
  const attempt = (action: Promise<unknown>) => action.then(onDone, error => setProblem(error.message));
  const save = (event: FormEvent) => {
    event.preventDefault();
    void attempt('id' in person ? api.changeProfile(person) : api.addProfile(person));
  };
  const everybody = 'id' in person && person.id === 'everybody';
  return (
    <form className="form" onSubmit={save}>
      <label>{t.name}<input value={person.name} maxLength={30} required onChange={event => setPerson({...person, name: event.target.value})} /></label>
      <label>{t.age}
        <select value={person.ageGroup} onChange={event => setPerson({...person, ageGroup: event.target.value as AgeGroup})}>
          {(Object.keys(t.ages) as AgeGroup[]).filter(age => !everybody || age !== 'ADULT').map(age => <option key={age} value={age}>{t.ages[age]}</option>)}
        </select>
      </label>
      <fieldset>
        <legend>{t.color}</legend>
        {(Object.keys(COLORS) as ScreenColor[]).map(color => (
          <label key={color} className="swatch" style={{background: css(color)}} title={t.colors[color]}>
            <input type="radio" name="color" checked={person.color === color} onChange={() => setPerson({...person, color})} aria-label={t.colors[color]} />
          </label>
        ))}
      </fieldset>
      {problem && <p role="alert">{problem}</p>}
      <div className="buttons">
        <button className="action is-strong">{t.save}</button>
        {'id' in person && !everybody && (
          <button type="button" className="action" onClick={() => sure ? void attempt(api.removeProfile((person as Profile).id)) : setSure(true)}>
            <Icon name="trash" />{sure ? t.removeForSure : t.remove}
          </button>
        )}
      </div>
    </form>
  );
}

function Rules({onChange}: {onChange: () => Promise<void>}) {
  const [settings, setSettings] = useState<Settings | null>(null);
  const [sites, setSites] = useState('');
  const [message, setMessage] = useState<string | null>(null);
  useEffect(() => {
    void api.settings().then(result => {
      setSettings(result);
      setSites(result.blockedSites.join('\n'));
    });
  }, []);
  if (!settings) return null;
  const change = (part: Partial<Settings>) => {
    setMessage(null);
    setSettings({...settings, ...part});
  };
  const save = async (event: FormEvent) => {
    event.preventDefault();
    try {
      await api.changeSettings({...settings, blockedSites: sites.split(/\s+/).filter(Boolean)});
      // Perhaps the language is another one now, and then this is already said in it.
      await onChange();
      setMessage(t.saved);
    } catch (error) {
      setMessage((error as Error).message);
    }
  };
  return (
    <section>
      <h2>{t.rules}</h2>
      <form className="form" onSubmit={event => void save(event)}>
        <label>{t.chooseLanguage}
          <select value={settings.language ?? ''} onChange={event => change({language: (event.target.value || null) as Language | null})}>
            <option value="">{t.languageOfBrowser}</option>
            <option value="DE">Deutsch</option>
            <option value="EN">English</option>
          </select></label>
        <label className="check"><input type="checkbox" checked={settings.homeworkHints} onChange={event => change({homeworkHints: event.target.checked})} />
          <span>{t.onlyHints}<small>{t.onlyHintsWhy}</small></span></label>
        <label className="check"><input type="checkbox" checked={settings.webSearch} onChange={event => change({webSearch: event.target.checked})} />
          <span>{t.mayLookUp}<small>{t.mayLookUpHow}</small></span></label>
        <label>{t.blockedSites}
          <textarea rows={3} value={sites} placeholder={t.exampleSite} onChange={event => {
            setMessage(null);
            setSites(event.target.value);
          }} /></label>
        <label>{t.removeAfter}
          <select value={settings.keepDays} onChange={event => change({keepDays: Number(event.target.value)})}>
            {[...new Set([7, 30, 90, 180, 365, settings.keepDays])].sort((a, b) => a - b).map(days => <option key={days} value={days}>{t.days(days)}</option>)}
          </select></label>
        <label>{t.assistantName}<input value={settings.assistantName} maxLength={20} required onChange={event => change({assistantName: event.target.value})} /></label>
        <div className="buttons"><button className="action is-strong">{t.save}</button>{message && <p role="status">{message}</p>}</div>
      </form>
    </section>
  );
}

function TalksOfAll({family}: {family: Family}) {
  const [talks, setTalks] = useState<(Talk & {who: string})[]>([]);
  const [open, setOpen] = useState<{id: string; messages: Message[]} | null>(null);
  const load = useCallback(() => {
    void Promise.all(family.profiles.map(async person => (await api.talks(person.id)).map(talk => ({...talk, who: person.name}))))
      .then(all => setTalks(all.flat().sort((a, b) => b.updatedAt.localeCompare(a.updatedAt))));
  }, [family]);
  useEffect(load, [load]);
  return (
    <section>
      <h2>{t.readTalks}</h2>
      {talks.length === 0 && <p>{t.noTalks}</p>}
      <ul className="rows">
        {talks.map(talk => (
          <li key={talk.id}>
            <button aria-expanded={open?.id === talk.id} onClick={() => open?.id === talk.id ? setOpen(null)
              : void api.talk(talk.id).then(({messages}) => setOpen({id: talk.id, messages}))}>
              <span>{talk.title}<small>{talk.who}, {t.dayAndTime.format(new Date(talk.updatedAt))}</small></span>
              <Icon name="forward" />
            </button>
            {open?.id === talk.id && (
              <div className="protocol">
                {open.messages.map((message, i) => (
                  <p key={i} className={message.speaker === 'PERSON' ? 'is-person' : ''}>
                    <small>{message.speaker === 'PERSON' ? talk.who : family.assistantName}</small>
                    {message.pictureId && <img src={api.pictureUrl(message.pictureId)} alt="" loading="lazy" />}{message.text}
                  </p>
                ))}
                <p className="trace">{t.session} <code>{talk.id}</code></p>
                <button className="action" onClick={() => void api.removeTalk(talk.id).then(() => {
                  setOpen(null);
                  load();
                })}><Icon name="trash" />{t.removeTalk}</button>
              </div>
            )}
          </li>
        ))}
      </ul>
    </section>
  );
}
