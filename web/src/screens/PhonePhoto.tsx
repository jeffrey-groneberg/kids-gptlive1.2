import {useEffect, useState} from 'react';
import {api} from '../api';
import {Icon} from '../Icon';
import {t} from '../texts';

/** The page that opens on a phone after the QR code was scanned. */
export function PhonePhoto({token}: {token: string}) {
  const [text, setText] = useState(t.photoOfWhat);
  const [state, setState] = useState<'ready' | 'sending' | 'over'>('ready');

  useEffect(() => {
    api.checkPhotoToken(token).catch(error => {
      setText(error.message);
      setState('over');
    });
  }, [token]);

  const send = async (photo: File | undefined) => {
    if (!photo) return;
    setState('sending');
    setText(t.sendingPhoto);
    try {
      await api.showPhoto(token, photo);
      setText(t.photoHasArrived);
      setState('ready');
    } catch (error) {
      setText((error as Error).message);
      setState('ready');
    }
  };

  return (
    <main className="phone">
      <h1>{text}</h1>
      {state !== 'over' && (
        <label className="action is-strong">
          <Icon name="camera" />{state === 'sending' ? t.oneMoment : t.takePhoto}
          <input type="file" accept="image/*" capture="environment" disabled={state === 'sending'}
            onChange={event => {
              void send(event.target.files?.[0]);
              event.target.value = '';
            }} />
        </label>
      )}
    </main>
  );
}
