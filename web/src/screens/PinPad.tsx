import {useState} from 'react';
import {Icon} from '../Icon';
import {t} from '../texts';

/** Large keys for the parent PIN. */
export function PinPad({question, button, onPin}: {question: string; button: string; onPin: (pin: string) => Promise<void>}) {
  const [pin, setPin] = useState('');
  const [problem, setProblem] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const type = (digit: string) => {
    setProblem(null);
    setPin(before => (before + digit).slice(0, 8));
  };
  const send = async () => {
    setBusy(true);
    try {
      await onPin(pin);
    } catch (error) {
      setProblem((error as Error).message);
    }
    setPin('');
    setBusy(false);
  };

  return (
    <form className="pin" onSubmit={event => {
      event.preventDefault();
      void send();
    }}>
      <p>{question}</p>
      <output aria-label={t.digits(pin.length)}>{Array.from({length: Math.max(4, pin.length)}, (_, i) =>
        <i key={i} className={i < pin.length ? 'is-filled' : ''} />)}</output>
      <p className="problem" role="alert">{problem}</p>
      <div className="keys">
        {['1', '2', '3', '4', '5', '6', '7', '8', '9'].map(digit =>
          <button type="button" key={digit} onClick={() => type(digit)}>{digit}</button>)}
        <button type="button" onClick={() => setPin(pin.slice(0, -1))} aria-label={t.removeDigit}><Icon name="delete" /></button>
        <button type="button" onClick={() => type('0')}>0</button>
        <button className="is-strong" disabled={pin.length < 4 || busy}>{button}</button>
      </div>
    </form>
  );
}
