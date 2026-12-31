import {useEffect} from 'react';

const EVERY = 5 * 60_000;

/** The build gives a script a new name whenever its content changes. */
const scriptsOf = (page: Document) => [...page.querySelectorAll('script[src]')].map(script => script.getAttribute('src')).join();

async function look(): Promise<void> {
  const answer = await fetch('/', {cache: 'no-store'});
  const newest = scriptsOf(new DOMParser().parseFromString(await answer.text(), 'text/html'));
  if (answer.ok && newest && newest !== scriptsOf(document)) location.reload();
}

/** A display on the wall is never closed. So when nobody uses it, the page looks if there is a newer one, and opens that. */
export function useNewestVersion(isUnused: boolean): void {
  useEffect(() => {
    if (!isUnused) return;
    // Without a connection, or if somebody has to sign in again, the old page is better than none.
    const timer = setInterval(() => void look().catch(() => undefined), EVERY);
    return () => clearInterval(timer);
  }, [isUnused]);
}
