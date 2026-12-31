import {useSyncExternalStore} from 'react';

/** Chrome tells only once, and often before the page is drawn, that it can install the app. */
let offer: BeforeInstallPromptEvent | null = null;
const listeners = new Set<() => void>();
const change = (next: BeforeInstallPromptEvent | null) => {
  offer = next;
  listeners.forEach(tell => tell());
};
addEventListener('beforeinstallprompt', event => {
  event.preventDefault();
  change(event);
});
addEventListener('appinstalled', () => change(null));

export const isInstalled = () => matchMedia('(display-mode: fullscreen), (display-mode: standalone)').matches && !document.fullscreenElement;

/** Installs the app, or null if the browser does not offer that. */
export function useInstall(): (() => void) | null {
  const current = useSyncExternalStore(tell => {
    listeners.add(tell);
    return () => listeners.delete(tell);
  }, () => offer);
  return current && (() => {
    // The browser accepts an offer only once.
    change(null);
    void current.prompt();
  });
}
