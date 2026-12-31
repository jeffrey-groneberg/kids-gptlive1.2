import {useState} from 'react';
import {api, type Family, type Profile} from '../api';
import {css} from '../colors';
import {t} from '../texts';
import {PinPad} from './PinPad';
import {Sheet} from './Sheet';

/** Who is talking? Children choose with one tap, adults need the PIN. */
export function People({family, current, onChoose, onClose, onDoorOpen}: {
  family: Family; current: string; onChoose: (id: string) => void; onClose: () => void; onDoorOpen: () => void;
}) {
  const [locked, setLocked] = useState<Profile | null>(null);
  if (locked) {
    return (
      <Sheet title={locked.name} onClose={onClose}>
        <PinPad question={t.profileNeedsPin} button={t.go} onPin={async pin => {
          await api.openDoor(pin);
          onDoorOpen();
          onChoose(locked.id);
        }} />
      </Sheet>
    );
  }
  return (
    <Sheet title={t.whoIsTalking} onClose={onClose}>
      <ul className="people">
        {family.profiles.map(person => (
          <li key={person.id}>
            <button style={{background: css(person.color)}} aria-current={person.id === current}
              onClick={() => person.needsPin && !family.parentAreaOpen ? setLocked(person) : onChoose(person.id)}>
              {person.name}
            </button>
          </li>
        ))}
      </ul>
      {family.profiles.length === 1 && <p className="hint">{t.ownProfiles}</p>}
    </Sheet>
  );
}
