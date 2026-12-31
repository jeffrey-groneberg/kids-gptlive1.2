import fs from 'node:fs';
import {chromium} from 'playwright-core';
import {BROWSER} from './settings.mjs';

/** Films the visit in small pictures. The browser delivers them by itself, so the page is not slowed down. */
export async function film(page, folder) {
  fs.rmSync(folder, {recursive: true, force: true});
  fs.mkdirSync(folder, {recursive: true});
  const camera = await page.context().newCDPSession(page), frames = [];
  let zero = null;
  camera.on('Page.screencastFrame', ({data, metadata, sessionId}) => {
    void camera.send('Page.screencastFrameAck', {sessionId}).catch(() => {});
    if (zero === null) return;
    const at = Math.round(metadata.timestamp * 1000 - zero), file = `${folder}/${String(Math.max(0, at)).padStart(7, '0')}.jpg`;
    fs.writeFileSync(file, Buffer.from(data, 'base64'));
    frames.push({at, file});
  });
  await camera.send('Page.startScreencast', {format: 'jpeg', quality: 72, maxWidth: 750, maxHeight: 750, everyNthFrame: 8});
  return {
    frames,
    /** The clock of the film is the clock of the room. */
    async synchronize() { zero = await page.evaluate(() => Date.now() - (room.context.currentTime * 1000 - room.start)); },
    stop: () => camera.send('Page.stopScreencast').catch(() => {}),
  };
}

/** Puts the film on large sheets with the time below every picture, so that a model can look at it. */
export async function sheets(frames, name, {every = 900, columns = 9, rows = 3, width = 190} = {}) {
  const chosen = [];
  for (const frame of frames) if (!chosen.length || frame.at - chosen.at(-1).at >= every) chosen.push(frame);
  const browser = await chromium.launch(BROWSER), page = await browser.newPage({viewport: {width: columns * width, height: 800}});
  const files = [];
  for (let first = 0; first < chosen.length; first += columns * rows) {
    const cells = chosen.slice(first, first + columns * rows).map(({at, file}) =>
      `<figure><img src="data:image/jpeg;base64,${fs.readFileSync(file).toString('base64')}"><figcaption>${(at / 1000).toFixed(1)} s</figcaption></figure>`);
    await page.setContent(`<style>body{margin:0;background:#111;color:#fff;font:700 17px sans-serif;display:grid;grid-template-columns:repeat(${columns},${width}px)}figure{margin:0}img{width:100%;display:block}figcaption{text-align:center;padding:2px 0 6px}</style>${cells.join('')}`);
    await page.waitForTimeout(150);
    const file = `${name}-film-${files.length + 1}.jpg`;
    await page.screenshot({path: file, type: 'jpeg', quality: 82, fullPage: true});
    files.push(file);
  }
  await browser.close();
  return files;
}
