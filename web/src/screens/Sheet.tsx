import {type ReactNode, useEffect, useRef} from 'react';
import {Icon} from '../Icon';
import {t} from '../texts';

/** A page that slides over the avatar. Escape and the button close it. */
export function Sheet({title, onClose, children, actions}: {title: string; onClose: () => void; children: ReactNode; actions?: ReactNode}) {
  const dialog = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    dialog.current?.showModal();
  }, []);
  return (
    <dialog ref={dialog} className="sheet" onClose={onClose} aria-label={title}>
      <header>
        <button className="round" onClick={() => dialog.current?.close()} aria-label={t.back}><Icon name="back" /></button>
        <h1>{title}</h1>
        {actions}
      </header>
      <div className="content">{children}</div>
    </dialog>
  );
}
