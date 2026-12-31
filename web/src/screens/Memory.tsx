import {useEffect, useState} from 'react';
import {api, type Picture, type Profile, type Talk} from '../api';
import {Icon} from '../Icon';
import {t} from '../texts';
import {Sheet} from './Sheet';

function when(time: string): string {
  const days = Math.round((new Date().setHours(0, 0, 0, 0) - new Date(time).setHours(0, 0, 0, 0)) / 86_400_000);
  return days === 0 ? t.today : days === 1 ? t.yesterday : t.longDay.format(new Date(time));
}

/** Pictures that were painted and talks that can be continued. */
export function Memory({profile, onClose, onContinue}: {profile: Profile; onClose: () => void; onContinue: (talkId: string) => void}) {
  const [talks, setTalks] = useState<Talk[] | null>(null);
  const [pictures, setPictures] = useState<Picture[]>([]);
  const [open, setOpen] = useState<Picture | null>(null);
  const [problem, setProblem] = useState<string | null>(null);

  useEffect(() => {
    Promise.all([api.talks(profile.id), api.pictures(profile.id)]).then(([allTalks, allPictures]) => {
      setTalks(allTalks);
      setPictures(allPictures);
    }, error => setProblem(error.message));
  }, [profile.id]);

  if (open) {
    return (
      <Sheet title={open.title} onClose={() => setOpen(null)}>
        <figure className="painting">
          <img src={api.pictureUrl(open.id)} alt={open.title} />
          <button className="action is-strong" onClick={() => onContinue(open.talkId)}><Icon name="talks" />{t.goOnWithIt}</button>
        </figure>
      </Sheet>
    );
  }
  return (
    <Sheet title={t.memory} onClose={onClose}>
      {problem && <p className="hint" role="alert">{problem}</p>}
      {talks?.length === 0 && <p className="hint">{t.nothingToRemember}</p>}
      {pictures.length > 0 && (
        <ul className="gallery">
          {pictures.map(picture => (
            <li key={picture.id}>
              <button onClick={() => setOpen(picture)}><img src={api.pictureUrl(picture.id)} alt={picture.title} loading="lazy" /></button>
            </li>
          ))}
        </ul>
      )}
      {talks && talks.length > 0 && (
        <ul className="talks">
          {talks.map(talk => (
            <li key={talk.id}>
              <button onClick={() => onContinue(talk.id)}>
                {talk.shapeId ? <img src={api.shapePictureUrl(talk.shapeId)} alt="" loading="lazy" /> : <Icon name="talks" />}
                <span>{talk.title}<small>{when(talk.updatedAt)}</small></span>
                <Icon name="forward" />
              </button>
            </li>
          ))}
        </ul>
      )}
    </Sheet>
  );
}
