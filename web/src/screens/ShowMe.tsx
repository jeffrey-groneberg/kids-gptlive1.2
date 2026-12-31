import {useEffect, useRef, useState} from 'react';
import {api} from '../api';
import {Icon} from '../Icon';
import {t} from '../texts';
import {Sheet} from './Sheet';

// A phone would open its own loopback address, not the computer running the demo.
const local = ['localhost', '127.0.0.1', '[::1]'].includes(location.hostname);

/** Shows something to the assistant: with the camera of the display if there is one, otherwise with a phone. */
export function ShowMe({token, onClose}: {token: string; onClose: () => void}) {
  const video = useRef<HTMLVideoElement>(null);
  const [camera, setCamera] = useState<'searching' | 'ready' | 'none'>('searching');
  const [problem, setProblem] = useState<string | null>(null);

  useEffect(() => {
    let stream: MediaStream | null = null;
    let closed = false;
    navigator.mediaDevices.getUserMedia({video: {width: {ideal: 1920}, height: {ideal: 1080}}}).then(result => {
      if (closed) return result.getTracks().forEach(track => track.stop());
      stream = result;
      video.current!.srcObject = result;
      setCamera('ready');
    }, () => setCamera('none'));
    return () => {
      closed = true;
      stream?.getTracks().forEach(track => track.stop());
    };
  }, []);

  const take = async () => {
    const picture = document.createElement('canvas');
    picture.width = video.current!.videoWidth;
    picture.height = video.current!.videoHeight;
    picture.getContext('2d')!.drawImage(video.current!, 0, 0);
    const photo = await new Promise<Blob | null>(resolve => picture.toBlob(resolve, 'image/jpeg', 0.9));
    try {
      await api.showPhoto(token, photo!);
      onClose();
    } catch (error) {
      setProblem((error as Error).message);
    }
  };

  return (
    <Sheet title={t.showMe} onClose={onClose}>
      <div className="show">
        <video ref={video} autoPlay playsInline muted hidden={camera !== 'ready'} />
        {camera === 'ready' && <button className="action is-strong" onClick={() => void take()}><Icon name="camera" />{t.takePhoto}</button>}
        {camera === 'none' && local && <p>{t.localCamera}</p>}
        {camera === 'none' && !local && <>
          <img className="qr" src={api.qrCodeUrl(token)} alt={t.qrCode} />
          <p>{t.usePhone}</p>
        </>}
        {problem && <p role="alert">{problem}</p>}
      </div>
    </Sheet>
  );
}
