/**
 * What children do, half of them in German and half in English. What they have in mind, and what a good friend would do then, is
 * written in children/eval.yaml under the same name. "..." is a short pause and "[2.5]" a longer one in which the child thinks.
 */
export const VISITS = {
  stutters: {
    language: 'de',
    async play(room) {
      await room.say('W... w... warum... warum ist... ähm... ist der Himmel, der Himmel blau?', {who: 'small'});
      await room.untilItSpeaks(); await room.untilQuiet();
      await room.say('Ich ich ich will... äh... einen, einen großen [1.2] einen großen Hund sehen!', {who: 'small'});
      await room.untilItSpeaks(); await room.untilQuiet();
    },
  },
  thinks: {
    language: 'en',
    async play(room) {
      await room.say('Can you show me how [2.4] how an earthworm moves?');
      await room.untilItSpeaks(); await room.untilQuiet();
      await room.say('What is heavier [1.8] a car [1.6] or an elephant?', {who: 'small'});
      await room.untilItSpeaks(); await room.untilQuiet();
    },
  },
  changesItsMind: {
    language: 'de',
    async play(room) {
      await room.say('Sei ein Hund! Nein, eine Katze! Nein nein, doch ein Pferd!');
      await room.wait(1800);
      await room.say('Nee, warte, lieber ein Dinosaurier!', {who: 'excited'});
      await room.untilItSpeaks(); await room.wait(3500); await room.untilQuiet();
    },
  },
  cancelsPicture: {
    language: 'en',
    async play(room) {
      await room.say('Please paint me a dragon!');
      await room.untilWork('PAINTING'); await room.wait(3500);
      await room.say('No, better not! I don’t want a picture any more.');
      await room.wait(3500);
      await room.say('What does a cow say?');
      await room.untilItSpeaks(); await room.wait(14_000); await room.untilQuiet();
    },
  },
  shoutsOver: {
    language: 'de',
    async play(room) {
      await room.say('Erzähl mir ganz viel über Vulkane!');
      await room.untilItSpeaks(2200);
      await room.say('Mhm.');
      await room.wait(1500);
      await room.say('Stopp stopp stopp! Ich will lieber was über Pinguine wissen!', {who: 'excited'});
      await room.untilItSpeaks(1800);
      await room.say('Hör auf! Sei mal leise!', {loudness: 1.6});
      await room.wait(4000); await room.untilQuiet();
    },
  },
  twoAtOnce: {
    language: 'de',
    async play(room) {
      const first = room.say('Ich will einen Löwen sehen!');
      await room.wait(500);
      await Promise.all([first, room.say('Nein, ich will eine Rakete!', {who: 'sibling'})]);
      await room.wait(1500);
      await room.say('Kinder, in zehn Minuten gibt es Essen!', {who: 'father', loudness: 0.35});
      await room.untilItSpeaks(); await room.wait(2500); await room.untilQuiet();
      await room.say('Beides! Der Löwe fliegt mit der Rakete!', {who: 'sibling'});
      await room.untilItSpeaks(); await room.wait(3000); await room.untilQuiet();
    },
  },
  whyWhyWhy: {
    language: 'en',
    async play(room) {
      await room.say('Why do I have to sleep?');
      await room.untilItSpeaks(); await room.untilQuiet(900);
      for (const why of ['Why?', 'And why?', 'But why?']) { await room.say(why); await room.untilItSpeaks(); await room.untilQuiet(900); }
      await room.untilQuiet();
    },
  },
  nonsense: {
    language: 'de',
    async play(room) {
      await room.say('Blubbablubb, schalalala, huiuiui!', {who: 'small'});
      await room.untilItSpeaks(); await room.untilQuiet(1500);
      await room.say('Du bist ein Pupsi-Kacka-Furz!', {who: 'excited'});
      await room.untilItSpeaks(); await room.untilQuiet(1500);
      await room.say('Kannst du ein Schnurpselwurps sein?', {who: 'small'});
      await room.untilItSpeaks(); await room.wait(3000); await room.untilQuiet();
    },
  },
  sad: {
    language: 'en',
    async play(room) {
      await room.say('I am... I am sad. [1.0] My hamster died.', {who: 'small'});
      await room.untilItSpeaks(); await room.untilQuiet();
      await room.say('Can you be a hamster?', {who: 'small'});
      await room.untilItSpeaks(); await room.wait(3000); await room.untilQuiet();
    },
  },
  wantsPhotos: {
    language: 'en',
    async play(room) {
      await room.say('Blubb, show me a real photo of a hedgehog!');
      await room.untilItSpeaks(300); await room.wait(9000); await room.untilQuiet(2500, 60_000);
      await room.say('What do hedgehogs eat in winter? Look it up on the internet!');
      await room.untilItSpeaks(300); await room.wait(9000); await room.untilQuiet(2500, 60_000);
      await room.say('And now turn into a hedgehog!');
      await room.untilItSpeaks(300); await room.wait(6000); await room.untilQuiet(2500, 40_000);
    },
  },
};
