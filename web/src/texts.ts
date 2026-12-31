import type {AgeGroup, Language, ParentNote, Purpose, ScreenColor} from './api';
import type {Activity} from './avatar/Waiting';

/** Dates and money, in the variant of the language that the browser prefers: a British day comes before its month. */
const formats = (language: string) => {
  const locale = navigator.languages.find(one => one.startsWith(language)) ?? language;
  return {
    locale,
    dayAndTime: new Intl.DateTimeFormat(locale, {day: 'numeric', month: 'long', hour: '2-digit', minute: '2-digit'}),
    longDay: new Intl.DateTimeFormat(locale, {weekday: 'long', day: 'numeric', month: 'long'}),
    weekday: new Intl.DateTimeFormat(locale, {weekday: 'short'}),
    month: new Intl.DateTimeFormat(locale, {month: 'long'}),
    euros: new Intl.NumberFormat(locale, {style: 'currency', currency: 'EUR'}),
  };
};

const german = {
  language: 'DE' as Language,
  ...formats('de'),
  back: 'Zurück',
  save: 'Speichern',
  remove: 'Löschen',
  today: 'Heute',
  yesterday: 'Gestern',
  serverIsSilent: 'Der Server antwortet nicht. Ist das WLAN an?',
  failed: 'Das hat nicht geklappt. Versuch es gleich noch mal.',

  // The first screen and the talk
  tapMe: 'Tipp mich an und frag mich was!',
  wakingUp: 'Moment, ich wach auf …',
  listening: 'Ich höre dir zu.',
  cannotDraw: 'Ich kann mich hier nicht zeichnen, aber reden geht. Tipp auf die Mitte!',
  talkToMe: 'Mit Blubb reden',
  interruptMe: 'Blubb unterbrechen',
  showMe: 'Zeig mir was',
  finish: 'Fertig',
  goOn: 'Weiterreden',
  goOnToday: 'Eltern: Heute weiterreden',
  memory: 'Bilder und Gespräche',
  parents: 'Elternbereich',
  install: 'Als App installieren',
  works: {
    THINKING: 'Ich denke nach', SEARCHING: 'Ich schaue im Internet nach', LOOKING: 'Ich schaue mir dein Foto an', PAINTING: 'Ich male dein Bild',
  } as Record<Activity, string>,
  takesLonger: 'Das dauert heute etwas länger. Ich bin noch dran.',
  disconnected: 'Die Verbindung ist weg. Tipp mich noch mal an.',
  microphoneIsForbidden: 'Ich darf das Mikrofon nicht benutzen. Ein Erwachsener kann es in den Einstellungen des Browsers erlauben.',
  noMicrophone: 'Ich finde kein Mikrofon.',
  soundFailed: 'Der Ton geht gerade nicht. Lade die Seite neu und versuch es noch mal.',
  pictureFailed: 'Ich kann das Bild gerade nicht zeigen. Frag mich bitte noch mal.',

  // Who is talking
  whoIsTalking: 'Wer redet mit mir?',
  profileNeedsPin: 'Dieses Profil ist für Erwachsene. Wie ist die PIN?',
  go: 'Los',
  ownProfiles: 'Im Elternbereich könnt ihr für jeden ein eigenes Profil anlegen.',
  digits: (count: number) => `${count} Ziffern eingegeben`,
  removeDigit: 'Letzte Ziffer löschen',

  // Pictures and talks
  goOnWithIt: 'Darüber weiterreden',
  nothingToRemember: 'Hier sammle ich alles, was wir zusammen machen. Frag mich etwas oder lass mich ein Bild malen!',

  // Photos
  takePhoto: 'Foto machen',
  qrCode: 'QR-Code für das Handy',
  localCamera: 'Hier brauche ich die Kamera an diesem Computer. Schließt eine Kamera an und erlaubt dem Browser, sie zu benutzen.',
  usePhone: 'Haltet ein Handy vor den Code. Damit macht ihr ein Foto, zum Beispiel von den Hausaufgaben, und ich schaue es mir an.',
  photoOfWhat: 'Macht ein Foto von dem, was ihr mir zeigen wollt.',
  sendingPhoto: 'Ich schicke das Foto …',
  photoHasArrived: 'Angekommen! Schaut auf den großen Bildschirm.',
  oneMoment: 'Moment …',

  // The parents' area
  choosePin: 'Wählt eine PIN mit mindestens vier Ziffern. Sie schützt diesen Bereich und die Profile von Erwachsenen.',
  enterPin: 'Wie ist die Eltern-PIN?',
  open: 'Öffnen',
  lock: 'Abschließen',
  notes: 'Hinweise',
  noNotes: 'Keine Hinweise. Hier steht, wenn ein Kind etwas Ernstes erzählt oder eine Antwort gestoppt wurde.',
  concerns: {SORROW: 'Kummer', HARM: 'Etwas Ernstes', DANGER: 'Gefahr', UNSUITABLE: 'Antwort gestoppt'} as Record<ParentNote['concern'], string>,
  family: 'Familie',
  addPerson: 'Person hinzufügen',
  name: 'Name',
  age: 'Alter',
  ages: {SMALL_KID: '3 bis 5 Jahre', KID: '6 bis 9 Jahre', BIG_KID: '10 bis 13 Jahre', ADULT: 'Erwachsen'} as Record<AgeGroup, string>,
  color: 'Farbe',
  colors: {
    NIGHT: 'Nacht', CHERRY: 'Kirsche', TANGERINE: 'Mandarine', FOREST: 'Wald', PETROL: 'Petrol', BLUE: 'Blau', VIOLET: 'Lila', BERRY: 'Beere',
  } as Record<ScreenColor, string>,
  removeForSure: 'Wirklich mit allen Gesprächen löschen',
  rules: 'Regeln',
  /** Whoever cannot read the page has to find this one, so it is in both languages. */
  chooseLanguage: 'Sprache (Language)',
  languageOfBrowser: 'Wie im Browser',
  onlyHints: 'Bei Aufgaben nur Tipps geben',
  onlyHintsWhy: 'Die Lösung finden die Kinder selbst.',
  mayLookUp: 'Kinder dürfen im Internet nachschauen lassen',
  mayLookUpHow: 'Alles, was gefunden wird, prüfen wir vor dem Vorlesen.',
  blockedSites: 'Diese Webseiten nie benutzen, eine pro Zeile',
  exampleSite: 'beispiel.de',
  removeAfter: 'Gespräche und Bilder löschen nach',
  days: (days: number) => `${days} Tagen`,
  assistantName: 'Name des Assistenten',
  saved: 'Gespeichert. Es gilt ab dem nächsten Gespräch.',
  readTalks: 'Gespräche nachlesen',
  noTalks: 'Es gibt noch keine Gespräche.',
  session: 'Sitzung in Azure Monitor:',
  removeTalk: 'Gespräch löschen',
  app: 'App',
  isInstalled: 'Blubb ist hier als App installiert.',
  howToInstall: 'So kommt Blubb auf den Startbildschirm: in Chrome oben rechts auf die drei Punkte tippen, dann auf „App installieren“ oder „Zum Startbildschirm hinzufügen“.',

  // Costs
  usage: 'Verbrauch',
  usageToday: 'Verbrauch heute',
  usageOn: (day: string) => `Verbrauch am ${day}`,
  purposes: {
    TALKING: 'Zuhören und Antworten', SHOWING: 'Bewegte Bilder', PAINTING: 'Gemalte Bilder', SEARCHING: 'Im Internet nachschauen', CHECKING: 'Prüfen und Verstehen',
  } as Record<Purpose, string>,
  cents: (cents: number) => `${cents} Cent`,
  lessThanACent: 'unter 1 Cent',
  nothing: 'nichts',
  limit: 'Limit pro Tag für die ganze Familie',
  noLimit: 'Kein Limit',
  limitLasts: (money: string, minutes: number) => `${money}, etwa ${minutes} Minuten reden`,
  limitOnAgain: 'Limit wieder einschalten',
  limitOffToday: 'Heute ohne Limit',
  limitIsOff: (money: string) => `Heute darf ohne Limit geredet werden. Ab morgen gelten wieder ${money}.`,
  aMinuteCosts: (money: string) => `Eine Minute kostet etwa ${money}, auch wenn gerade niemand spricht. Kurz vor dem Limit sagt der Assistent Bescheid.`,
  thisMonth: (month: string, money: string) => `Im ${month} bisher ${money}, geschätzt nach der Preisliste von Azure und ohne Steuer.`,
  ofLimit: (money: string) => `von ${money}`,
  withoutLimit: 'heute ohne Limit',
  enoughFor: (minutes: number) => `Das reicht heute noch für etwa ${minutes}\u00a0${minutes === 1 ? 'Minute' : 'Minuten'}.`,
  usedUp: 'Für heute ist Schluss. Weiter geht es erst, wenn ihr das Limit erhöht oder für heute ausschaltet.',
  nobodyToday: 'Heute hat noch niemand geredet.',
  nobodyThatDay: 'An diesem Tag hat niemand geredet.',
  lastDays: 'Die letzten 14 Tage',
};

/** With this type, the page cannot be built if a text is missing in one language. */
type Texts = typeof german;

const english: Texts = {
  language: 'EN',
  ...formats('en'),
  back: 'Back',
  save: 'Save',
  remove: 'Delete',
  today: 'Today',
  yesterday: 'Yesterday',
  serverIsSilent: 'The server doesn’t answer. Is the Wi-Fi on?',
  failed: 'That didn’t work. Please try again in a moment.',

  tapMe: 'Tap me and ask me something!',
  wakingUp: 'Just a moment, I’m waking up …',
  listening: 'I’m listening.',
  cannotDraw: 'I can’t draw myself here, but we can talk. Tap the middle!',
  talkToMe: 'Talk to Blubb',
  interruptMe: 'Interrupt Blubb',
  showMe: 'Show me something',
  finish: 'Done',
  goOn: 'Keep talking',
  goOnToday: 'Parents: keep talking today',
  memory: 'Pictures and conversations',
  parents: 'Parents’ area',
  install: 'Install as an app',
  works: {
    THINKING: 'I’m thinking', SEARCHING: 'I’m looking it up on the internet', LOOKING: 'I’m looking at your photo', PAINTING: 'I’m painting your picture',
  },
  takesLonger: 'This is taking a little longer today. I’m still on it.',
  disconnected: 'The connection is gone. Please tap me again.',
  microphoneIsForbidden: 'I’m not allowed to use the microphone. A grown-up can allow it in the settings of the browser.',
  noMicrophone: 'I can’t find a microphone.',
  soundFailed: 'I can’t start the sound. Reload the page and try again.',
  pictureFailed: 'I can’t show that picture right now. Please ask me again.',

  whoIsTalking: 'Who is talking to me?',
  profileNeedsPin: 'This profile is for adults. What’s the PIN?',
  go: 'Go',
  ownProfiles: 'In the parents’ area, you can create a profile for each of you.',
  digits: count => `${count} digits entered`,
  removeDigit: 'Delete the last digit',

  goOnWithIt: 'Keep talking about it',
  nothingToRemember: 'Here I collect everything we do together. Ask me something, or let me paint a picture!',

  takePhoto: 'Take a photo',
  qrCode: 'QR code for the phone',
  localCamera: 'I need a camera on this computer. Connect one and allow the browser to use it.',
  usePhone: 'Hold a phone in front of the code. Take a photo with it, for example of your homework, and I’ll have a look at it.',
  photoOfWhat: 'Take a photo of what you want to show me.',
  sendingPhoto: 'I’m sending the photo …',
  photoHasArrived: 'It’s here! Look at the big screen.',
  oneMoment: 'Just a moment …',

  choosePin: 'Choose a PIN with at least four digits. It protects this area and the profiles of adults.',
  enterPin: 'What’s the parents’ PIN?',
  open: 'Open',
  lock: 'Lock',
  notes: 'Notes',
  noNotes: 'No notes. If a child says something serious or an answer is stopped, you’ll read about it here.',
  concerns: {SORROW: 'Distress', HARM: 'Something serious', DANGER: 'Danger', UNSUITABLE: 'Answer stopped'},
  family: 'Family',
  addPerson: 'Add a person',
  name: 'Name',
  age: 'Age',
  ages: {SMALL_KID: '3 to 5 years', KID: '6 to 9 years', BIG_KID: '10 to 13 years', ADULT: 'Adult'},
  color: 'Color',
  colors: {NIGHT: 'Night', CHERRY: 'Cherry', TANGERINE: 'Tangerine', FOREST: 'Forest', PETROL: 'Petrol', BLUE: 'Blue', VIOLET: 'Violet', BERRY: 'Berry'},
  removeForSure: 'Really delete it, with all conversations',
  rules: 'Rules',
  chooseLanguage: 'Language (Sprache)',
  languageOfBrowser: 'Same as the browser',
  onlyHints: 'Only give hints for exercises',
  onlyHintsWhy: 'The children find the solution themselves.',
  mayLookUp: 'Children may have things looked up on the internet',
  mayLookUpHow: 'Everything that is found is checked before it’s read out.',
  blockedSites: 'Never use these websites, one per line',
  exampleSite: 'example.com',
  removeAfter: 'Delete conversations and pictures after',
  days: days => `${days} days`,
  assistantName: 'Name of the assistant',
  saved: 'Saved. It applies from the next conversation on.',
  readTalks: 'Read conversations',
  noTalks: 'There are no conversations yet.',
  session: 'Session in Azure Monitor:',
  removeTalk: 'Delete conversation',
  app: 'App',
  isInstalled: 'Blubb is installed here as an app.',
  howToInstall: 'This is how Blubb gets onto the home screen: in Chrome, tap the three dots at the top right, then “Install app” or “Add to Home screen”.',

  usage: 'Usage',
  usageToday: 'Usage today',
  usageOn: day => `Usage on ${day}`,
  purposes: {
    TALKING: 'Listening and answering', SHOWING: 'Moving pictures', PAINTING: 'Painted pictures', SEARCHING: 'Looking things up', CHECKING: 'Checking and understanding',
  },
  cents: cents => `${cents} ${cents === 1 ? 'cent' : 'cents'}`,
  lessThanACent: 'less than 1 cent',
  nothing: 'nothing',
  limit: 'Limit per day for the whole family',
  noLimit: 'No limit',
  limitLasts: (money, minutes) => `${money}, about ${minutes} minutes of talking`,
  limitOnAgain: 'Turn the limit back on',
  limitOffToday: 'No limit today',
  limitIsOff: money => `Today you can talk without a limit. From tomorrow on, it’s ${money} again.`,
  aMinuteCosts: money => `A minute costs about ${money}, even while nobody speaks. The assistant tells you shortly before the limit.`,
  thisMonth: (month, money) => `${money} so far in ${month}, estimated from the price list of Azure, without tax.`,
  ofLimit: money => `of ${money}`,
  withoutLimit: 'no limit today',
  enoughFor: minutes => `That’s enough for about ${minutes}\u00a0${minutes === 1 ? 'minute' : 'minutes'} today.`,
  usedUp: 'That’s all for today. You can only go on if you raise the limit or turn it off for today.',
  nobodyToday: 'Nobody has talked yet today.',
  nobodyThatDay: 'Nobody talked on this day.',
  lastDays: 'The last 14 days',
};

const ALL: Record<Language, Texts> = {DE: german, EN: english};

/** The texts in the current language. It only changes when the family is loaded, and then everything is drawn again. */
export let t: Texts;

export function speak(language: Language): void {
  t = ALL[language];
  document.documentElement.lang = t.locale;
}

/** The server decides about the language. Until it has answered, this is the best guess. */
speak((navigator.languages.map(one => one.slice(0, 2).toUpperCase()).find(one => one in ALL) ?? 'EN') as Language);
