import {useEffect, useState} from 'react';
import {lastSentences, type Subtitles, type Work} from './subtitles';
import {t} from './texts';

/** What is being said right now, or what the avatar is doing. */
export function Words({subtitles: {said, heard, notice, work}}: {subtitles: Subtitles}) {
  if (notice) return <p className="notice">{notice}</p>;
  if (said) {
    return <>
      {heard && <p className="heard">{lastSentences(heard)}</p>}
      <p className="said">{lastSentences(said)}</p>
    </>;
  }
  if (work) return <Working key={work.activity} work={work} />;
  // While somebody speaks, their own words are the important ones.
  return <p className="said">{lastSentences(heard) || t.listening}</p>;
}

function Working({work}: {work: Work}) {
  const [late, setLate] = useState(false);
  useEffect(() => {
    const timer = setTimeout(() => setLate(true), work.seconds * 1600 + 2000);
    return () => clearTimeout(timer);
  }, [work]);
  const detail = late ? t.takesLonger : work.about;
  return (
    <div className="work">
      <p className="said">{t.works[work.activity]}<span className="drops" aria-hidden="true"><i /><i /><i /></span></p>
      {detail && <p className="heard">{detail}</p>}
    </div>
  );
}
