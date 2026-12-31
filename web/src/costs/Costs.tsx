import {type PointerEvent, useCallback, useEffect, useMemo, useRef, useState} from 'react';
import {api, type Purpose, type Spent, type Usage} from '../api';
import {t} from '../texts';
import {Glass} from './Glass';
import {DAYS, heightOf, Hills} from './Hills';
import {lightOf} from './LiquidCanvas';

/** From the bottom of the glass to its top. Talking is as white as the assistant itself. */
const LAYERS: {purpose: Purpose; color: string}[] = [
  {purpose: 'TALKING', color: '#ffffff'},
  {purpose: 'SHOWING', color: '#4b86ff'},
  {purpose: 'PAINTING', color: '#ff5b8a'},
  {purpose: 'SEARCHING', color: '#ffbf3a'},
  {purpose: 'CHECKING', color: '#38cf9a'},
];
const LIGHTS = LAYERS.map(({color}) => lightOf(color));
/** What a minute costs in cents: 5.5 for GPT-Live, which is paid in silence as well, and the rest for scenes and checks. Measured in lively talks. */
const PER_MINUTE = 10;
const LIMITS = [25, 50, 100, 200, 300];
const REFRESH = 5000;

const dateOf = (date: string) => new Date(`${date}T12:00`);
const money = (cents: number) => cents >= 99.5 ? t.euros.format(cents / 100) : cents > 0 && cents < 1 ? t.lessThanACent : t.cents(Math.round(cents));
const minutes = (cents: number) => {
  const exact = cents / PER_MINUTE;
  return exact < 8 ? Math.max(1, Math.round(exact)) : Math.round(exact / 5) * 5;
};
const sumOf = (cents: Spent) => Object.values(cents).reduce((all, part) => all + part, 0);

/** What was spent, and how much may be spent on one day. The costs of a day fall into a glass, and the last days are hills of the same liquid. */
export function Costs() {
  const [usage, setUsage] = useState<Usage | null>(null);
  const [problem, setProblem] = useState<string | null>(null);
  const load = useCallback(() => api.usage().then(result => {
    setUsage(result);
    setProblem(null);
  }, error => setProblem(error.message)), []);
  useEffect(() => {
    void load();
    // Perhaps somebody is talking on another display. Then more drops fall.
    const timer = setInterval(() => void load(), REFRESH);
    return () => clearInterval(timer);
  }, [load]);
  if (!usage) return problem && <section><h2>{t.usage}</h2><p role="alert">{problem}</p></section>;
  /** The change can be seen at once, and then the server tells what is really true. */
  const change = (part: Partial<Usage>, saved: Promise<void>) => {
    setUsage({...usage, ...part});
    void saved.then(load, error => {
      void load().then(() => setProblem(error.message));
    });
  };
  return (
    <section className="costs">
      <Overview usage={usage} />
      <div className="form">
        <Limit usage={usage} change={change} />
        {problem && <p role="alert">{problem}</p>}
      </div>
    </section>
  );
}

type Change = (part: Partial<Usage>, saved: Promise<void>) => void;

function Limit({usage: {limit, offToday, thisMonth, days}, change}: {usage: Usage; change: Change}) {
  return (
    <div className="rule">
      <label>{t.limit}
        <select value={limit} onChange={event => {
          const cents = Number(event.target.value);
          change({limit: cents}, api.changeLimit(cents));
        }}>
          <option value={0}>{t.noLimit}</option>
          {[...new Set([...LIMITS, limit])].filter(cents => cents > 0).sort((a, b) => a - b).map(cents =>
            <option key={cents} value={cents}>{t.limitLasts(money(cents), minutes(cents))}</option>)}
        </select></label>
      {limit > 0 && (
        <button type="button" className={`action ${!offToday && sumOf(days[DAYS - 1].cents) >= limit ? 'is-strong' : ''}`} aria-pressed={offToday} onClick={() => change({offToday: !offToday}, api.limitOffToday(!offToday))}>
          {offToday ? t.limitOnAgain : t.limitOffToday}
        </button>
      )}
      <p>{offToday && limit > 0 ? t.limitIsOff(money(limit)) : t.aMinuteCosts(money(PER_MINUTE))}<br />
        {t.thisMonth(t.month.format(dateOf(days[DAYS - 1].date)), money(thisMonth))}</p>
    </div>
  );
}

function Overview({usage: {limit: usual, offToday, days}}: {usage: Usage}) {
  const [chosen, setChosen] = useState(DAYS - 1);
  const [canDraw, setCanDraw] = useState(true);
  const glassCanvas = useRef<HTMLCanvasElement>(null), hillsCanvas = useRef<HTMLCanvasElement>(null), amount = useRef<HTMLElement>(null), legend = useRef<HTMLUListElement>(null);
  const glass = useRef<Glass | null>(null), hills = useRef<Hills | null>(null);
  const limit = offToday && chosen === DAYS - 1 ? 0 : usual, sums = days.map(({cents}) => sumOf(cents)), highest = Math.max(1, limit, ...sums);
  const day = days[chosen], sum = sums[chosen], isToday = chosen === DAYS - 1, isOff = isToday && offToday && usual > 0;
  /** Without a limit, the glass is full on the most expensive day. */
  const full = limit || Math.max(10, ...sums) * 1.15;
  const shown = useRef({full, sum});
  shown.current = {full, sum};

  useEffect(() => {
    try {
      glass.current = new Glass(glassCanvas.current!, LIGHTS, part => {
        // The number counts with the liquid, but it never shows something that is not true for longer than that.
        const {full, sum} = shown.current, cents = part * full;
        if (amount.current) amount.current.textContent = money(sum > full && part > 0.995 || Math.abs(cents - sum) < 0.6 ? sum : Math.min(cents, sum));
      }, layer => legend.current?.querySelector(`[data-layer="${layer}"] i`)?.animate([{scale: 1}, {scale: 1.45}, {scale: 1}], {duration: 380, easing: 'cubic-bezier(0.16, 1, 0.3, 1)'}));
      hills.current = new Hills(hillsCanvas.current!, LIGHTS);
    } catch {
      setCanDraw(false);
    }
    return () => {
      glass.current?.close();
      hills.current?.close();
      glass.current = hills.current = null;
    };
  }, []);

  const parts = useMemo(() => LAYERS.map(({purpose}) => (day.cents[purpose] ?? 0) / full), [day, full]);
  useEffect(() => {
    if (!glass.current) return;
    glass.current.showsLimit = limit > 0;
    glass.current.fill(parts);
  }, [parts.join(), limit > 0]);
  useEffect(() => hills.current?.show(days.map(({cents}) => LAYERS.map(({purpose}) => (cents[purpose] ?? 0) / highest))), [days, highest]);
  useEffect(() => hills.current?.choose(chosen), [chosen]);

  const touch = (event: PointerEvent<HTMLCanvasElement>) => {
    const box = event.currentTarget.getBoundingClientRect();
    glass.current?.touch(((event.clientX - box.left) / box.width) * 2 - 1);
  };
  const left = limit - sums[DAYS - 1];
  return (
    <div className={`overview ${canDraw ? '' : 'is-flat'}`}>
      <div className="day">
        <canvas ref={glassCanvas} className="glass" onPointerDown={touch} aria-hidden="true" />
        <div className="story">
          <h2>{isToday ? t.usageToday : t.usageOn(t.longDay.format(dateOf(day.date)))}</h2>
          <p className="sum"><strong ref={amount} aria-hidden="true">{money(sum)}</strong><span className="for-ears">{money(sum)}</span>{limit > 0 && <span>{t.ofLimit(money(limit))}</span>}{isOff && <span>{t.withoutLimit}</span>}</p>
          {isToday && limit > 0 && sum > 0 && <p className="rest">{left > 0 ? t.enoughFor(minutes(left)) : t.usedUp}</p>}
          {sum === 0 && <p className="rest">{isToday ? t.nobodyToday : t.nobodyThatDay}</p>}
          <ul ref={legend} className="legend">
            {LAYERS.map((layer, i) => ({...layer, i})).reverse().map(({purpose, color, i}) => (
              <li key={purpose} data-layer={i} className={day.cents[purpose] ? '' : 'is-empty'}><i style={{background: color}} /><span>{t.purposes[purpose]}</span><b>{money(day.cents[purpose] ?? 0)}</b></li>
            ))}
          </ul>
        </div>
      </div>
      <div className="days">
        <canvas ref={hillsCanvas} aria-hidden="true" />
        {limit > 0 && <hr style={{insetBlockEnd: `calc(var(--names) + (100% - var(--names)) * ${heightOf(limit / highest)})`}} />}
        <div role="group" aria-label={t.lastDays}>
          {days.map(({date}, i) => (
            <button key={date} aria-pressed={i === chosen} aria-label={`${t.longDay.format(dateOf(date))}: ${sums[i] ? money(sums[i]) : t.nothing}`} onClick={() => setChosen(i)}>
              {!canDraw && <i style={{blockSize: `${(sums[i] / highest) * 85}%`}} />}<span>{i === DAYS - 1 ? t.today : t.weekday.format(dateOf(date))}</span>
            </button>
          ))}
        </div>
      </div>
    </div>
  );
}
