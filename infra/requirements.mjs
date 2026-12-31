/**
 * What the showcase needs from a subscription, and whether it has that. The command is check.mjs. The connection to Azure comes from
 * outside, so all of this can be tested without it.
 *
 * The most important rule: a yes needs a clear answer from Azure. Whatever is missing, odd or refused stays UNKNOWN.
 */
import {readFileSync} from 'node:fs';

const AZURE = 'https://management.azure.com';
const VERSIONS = {'Microsoft.CognitiveServices': '2026-09-01', 'Microsoft.Web': '2025-03-01', 'Microsoft.DBforPostgreSQL': '2025-08-01'};

/** What one lively conversation needs in its busiest minute, and what happens with less. The painter counts pictures, the others thousands of tokens. */
const LIVELY = {
  directorCapacity: {needs: 190, less: 'With less, the voice goes on, but pictures are missing'},
  helperCapacity: {needs: 30, less: 'Don’t take less, because this model also checks what the assistant says'},
  painterCapacity: {needs: 4, less: 'With less, some pictures fail'},
};

/** This deployment type keeps the processing in the EU. */
const IN_EU = 'DataZoneStandard';

/** Both had room for the database when Sweden Central had none. */
const OTHER_DATABASE_REGIONS = ['northeurope', 'polandcentral'];

/** Nothing can be checked. The message is for the person who runs the check. */
class Stop extends Error {}

/** One question stays open. The message never quotes Azure or azd, because their errors contain names and IDs. */
class NoAnswer extends Error {
  constructor(message, ...help) {
    super(message);
    this.help = help;
  }
}

/** What the template needs. It comes from the Bicep files themselves, so both always agree. */
export function readTemplate(read = name => readFileSync(new URL(`azure/${name}`, import.meta.url), 'utf8')) {
  const [main, foundry, app, database] = ['main', 'foundry', 'app-service', 'database'].map(name => read(`${name}.bicep`));
  // A painter has a key before its bracket, because only one of them is deployed.
  const all = [...foundry.matchAll(/(?:(\w+): )?{\s+(?:\/\/.*\s+)*name: '(.+)'\s+sku: '(.+)'\s+model: {\s+format: '(.+)'\s+name: '(.+)'\s+version: '(.+)'\s+}\s+capacity: (\w+)/g)]
    .map(([, key, deployment, type, format, name, version, capacity]) => ({key, deployment, type, format, name, version, capacity}));
  const template = {
    models: all.filter(({key}) => !key),
    newestPainter: all.find(({key}) => key === 'newest'),
    painterInEu: all.find(({key}) => key === 'inEu'),
    kind: foundry.match(/kind: '(\w+)'/)?.[1],
    plan: app.match(/param planSku string = '(\w+)'/)?.[1],
    database: database.match(/name: '(Standard_\w+)'/)?.[1],
    workload: main.match(/var workload = '(\w+)'/)?.[1],
    regions: Object.fromEntries([...main.matchAll(/@allowed\(\[([^\]]+)]\)(?:(?!\bparam )[^])*param (\w+)/g)]
      .map(([, list, parameter]) => [parameter, list.match(/\w+/g)])),
    parameters: JSON.parse(read('main.parameters.json')).parameters,
  };
  const versions = foundry.match(/\bversion: /g)?.length;
  if (all.length !== versions || Object.values(template).includes(undefined) || !template.regions.location || !template.regions.databaseLocation) {
    throw new Stop('This check can’t read the files in infra/azure any more. Somebody has probably written them in another way. You can still deploy without it.');
  }
  return template;
}

const day = ({deprecationDate}) => deprecationDate.slice(0, 10);
const result = state => (what, text, ...help) => ({state, what, text, help});
const [ok, problem, unknown, open] = ['OK', 'PROBLEM', 'UNKNOWN', 'OPEN'].map(result);

/**
 * @param list reads a list from Azure: list(path, query). The path is a resource ID, or begins with the name of a service.
 * @returns the results, and the command that deploys with these settings
 */
export async function check(template, values, list) {
  const wrong = [];
  /** As azd reads it: "${NAME=default}", and an empty value counts as none. */
  const setting = parameter => {
    const [, name, usual] = template.parameters[parameter].value.match(/^\${(\w+)=?(.*)}$/);
    return {name, usual, value: values[name] || usual};
  };
  const region = parameter => {
    const {name, value} = setting(parameter), allowed = template.regions[parameter];
    if (value && !allowed.includes(value)) {
      wrong.push(problem(name, `“${value}” isn’t possible. The template allows ${allowed.join(', ')}`, `${name}: azd env set ${name} ${allowed[0]}`));
    }
    return allowed.includes(value) ? value : allowed[0];
  };
  const location = region('location'), databaseLocation = region('databaseLocation');
  const flag = parameter => {
    const {name, usual, value} = setting(parameter), isTrue = /^(true|t|1)$/i.test(value);
    if (isTrue || /^(false|f|0)$/i.test(value)) return isTrue;
    wrong.push(problem(name, `“${value}” isn’t possible, only true or false`, `${name}: azd env set ${name} ${usual}`));
    return usual === 'true';
  };
  const hosted = flag('hostApp'), painter = flag('painterInEu') ? template.painterInEu : template.newestPainter;
  const chosen = [...template.models, painter];

  /** Whatever goes wrong with a question, it stays open. It never counts as a yes. */
  const ask = async (names, question) => {
    try {
      return await question();
    } catch (error) {
      return names.map(name => error instanceof NoAnswer ? unknown(name, error.message, ...error.help) : unknown(name, 'Azure’s answer looks different than expected'));
    }
  };
  const filled = async (path, query) => {
    const items = await list(path, query);
    if (items.length === 0) throw new NoAnswer('Azure’s answer is empty', 'UNKNOWN: run this check again in a minute');
    return items;
  };
  const amount = value => {
    if (!Number.isFinite(value) || value < 0) throw new NoAnswer('Azure doesn’t say how much is free');
    return value;
  };
  const smallest = numbers => amount(Math.min(...numbers));
  const isHere = place => place?.replaceAll(' ', '').toLowerCase() === location;

  /** What this showcase has already created here, for example in an attempt that failed. Another project can have an environment with the same name. */
  const mine = items => items.filter(({tags, location: place}) => values.AZURE_ENV_NAME && tags?.['azd-env-name'] === values.AZURE_ENV_NAME
    && tags.app === template.workload && isHere(place));
  const capacityOf = resources => resources.reduce((sum, {sku}) => sum + amount(sku.capacity), 0);
  /** @param own is counted as used, but doesn't have to be free once more. Azure sometimes counts late, and more than the limit is never free. */
  const freeOf = ({limit, currentValue}, own) => Math.max(amount(limit) - Math.max(amount(currentValue) - own, 0), 0);

  const model = async ({deployment, type, format, name, version, capacity}, offers, usages, deployed) => {
    const inEu = type === IN_EU;
    // The newest painter is a preview, and not everybody gets it. The other one isn't, and it has a quota of its own.
    const instead = inEu ? [] : [`${name}: azd env set ${setting('painterInEu').name} true takes ${template.painterInEu.name} instead, which works inside the EU`];
    const notOffered = inEu ? [`${name}: use another subscription`] : instead;
    const wanted = /^\d+$/.test(capacity) ? {value: capacity} : setting(capacity);
    if (!/^[1-9]\d*$/.test(wanted.value)) {
      return problem(name, `${wanted.name} is “${wanted.value}”, but has to be a whole number`, `${name}: azd env set ${wanted.name} ${wanted.usual}`);
    }

    // Azure lists a model several times, for example once for each kind of account. Only the kind in the template counts.
    const entries = offers.filter(offer => offer.kind === template.kind && offer.model.format === format && offer.model.name === name).map(offer => offer.model);
    const exact = entries.filter(entry => entry.version === version), newer = `${name}: get the newest version of this repository`;
    if (entries.length === 0) return problem(name, `Azure doesn’t offer it to this subscription in ${location}`, ...notOffered);
    if (exact.length === 0) {
      return problem(name, `Version ${version} isn’t offered in ${location}, but ${[...new Set(entries.map(entry => entry.version))].join(', ')}`,
        `${newer}. If that doesn’t help, change the version in infra/azure/foundry.bicep`, ...instead);
    }
    const types = exact.flatMap(({skus}) => skus).filter(sku => sku.name === type);
    if (types.length === 0) return problem(name, `Azure doesn’t offer it as ${type}${inEu ? ', which keeps the processing in the EU' : ''}`, ...notOffered);
    // Azure goes on listing versions that nobody can deploy any more.
    const current = types.filter(({deprecationDate}) => !(Date.parse(deprecationDate) < Date.now()));
    if (current.length === 0) return problem(name, `Version ${version} was retired on ${day(types[0])}`, newer, ...instead);
    if (exact.some(({lifecycleStatus}) => /^Deprecat/.test(lifecycleStatus))) {
      throw new NoAnswer(`Azure is retiring version ${version}, and new subscriptions may not get it any more`, newer, ...instead);
    }
    const preview = exact.some(({lifecycleStatus}) => lifecycleStatus === 'Preview') ? `, a preview that Azure retires on ${day(current[0])}` : '';

    // Azure tells in two places how much is free: what is left of the quota, and what the region can still give. The smaller number counts.
    const own = capacityOf(deployed.filter(({name: its, sku, properties}) => its === deployment && sku.name === type && properties.model.name === name));
    const quotas = usages.filter(usage => current.some(({usageName}) => usageName === usage.name.value));
    const rooms = (await filled('Microsoft.CognitiveServices/modelCapacities', {modelFormat: format, modelName: name, modelVersion: version}))
      .filter(({location: place, properties}) => isHere(place) && properties.skuName === type && properties.model.name === name && properties.model.version === version);
    const free = Math.min(smallest(quotas.map(quota => freeOf(quota, own))), smallest(rooms.map(({properties}) => amount(properties.availableCapacity) + own)));

    const needed = Number(wanted.value), {needs, less} = LIVELY[capacity] ?? {}, few = needs ? [`${name}: one lively conversation needs about ${needs}. ${less}`] : [];
    const text = `${needed} needed, ${free} free${preview}`;
    if (free >= needed) return ok(name, text, ...needed < needs ? few : []);
    return problem(name, text, ...instead,
      ...free >= needs ? [`${name}: azd env set ${wanted.name} ${free}. One lively conversation needs about ${needs}, so that’s enough`] : few,
      'More quota for a model: ask for it in the Foundry portal, https://ai.azure.com, under Manage > Quota. Without a project there, use https://aka.ms/oai/stuquotarequest. '
        + 'Or delete deployments that nobody needs');
  };

  const models = () => ask(chosen.map(({name}) => name), async () => {
    const at = `Microsoft.CognitiveServices/locations/${location}`;
    const [offers, usages, accounts] = await Promise.all([filled(`${at}/models`), filled(`${at}/usages`), list('Microsoft.CognitiveServices/accounts')]);
    if (!offers.every(offer => offer.kind && offer.model.name)) throw new TypeError();
    const deployed = (await Promise.all(mine(accounts).map(({id}) => list(`${id}/deployments`)))).flat();
    return (await Promise.all(chosen.map(one => ask([one.name], () => model(one, offers, usages, deployed))))).flat();
  });

  const app = `App Service ${template.plan}`;
  const room = () => ask([app], async () => {
    const [usages, plans] = await Promise.all([filled(`Microsoft.Web/locations/${location}/usages`), list('Microsoft.Web/serverfarms')]);
    // "*" is the limit for all sizes together.
    const limits = usages.filter(({name}) => name.value === template.plan), all = usages.filter(({name}) => name.value === '*');
    const own = capacityOf(mine(plans).filter(({sku}) => sku.name === template.plan));
    const free = Math.min(smallest(limits.map(limit => freeOf(limit, own))), ...all.map(limit => freeOf(limit, own)));
    return free >= 1 ? ok(app, `1 needed, ${free} free`)
      : problem(app, '1 needed, 0 free', `${app}: ask for one instance in ${location}, in the Azure portal under Quotas > App Service`,
        `${app}: or do without it. Create only the models with azd env set ${setting('hostApp').name} false, and run the app on your own computer`);
  });

  const database = () => ask(['Database'], async () => {
    const offers = await filled(`Microsoft.DBforPostgreSQL/locations/${databaseLocation}/capabilities`);
    const sizes = offers.flatMap(offer => offer.supportedServerEditions ?? []).flatMap(edition => edition.supportedServerSkus ?? []);
    const elsewhere = `azd env set ${setting('databaseLocation').name} ${OTHER_DATABASE_REGIONS.find(name => name !== databaseLocation)}`;
    if (sizes.some(({name, status}) => name === template.database && status !== 'Disabled')) {
      return open('Database', `${databaseLocation} may be full`, `Database: Azure offers it in ${databaseLocation}, but only the deployment shows whether there is room right now. `
        + `If it says RegionalAllocationFailed, ${elsewhere} and deploy again`);
    }
    if (sizes.length === 0 && !offers.some(({reason}) => reason)) throw new NoAnswer('Azure doesn’t say whether it’s offered');
    return problem('Database', `Azure doesn’t offer ${template.database} to this subscription in ${databaseLocation}`, `Database: ${elsewhere}`);
  });

  const answers = await Promise.all((hosted ? [models, room, database] : [models]).map(question => question()));
  return {results: [...wrong, ...answers.flat()], command: hosted ? 'azd up' : 'azd provision'};
}

async function get(url, token, fetch, service) {
  let answer, body;
  try {
    answer = await fetch(url, {headers: {authorization: `Bearer ${token}`}, redirect: 'error', signal: AbortSignal.timeout(30_000)});
    body = await answer.json();
  } catch {
    throw new NoAnswer(answer ? `Azure’s answer can’t be read (HTTP ${answer.status})` : 'Azure can’t be reached', 'UNKNOWN: run this check again in a minute');
  }
  if (answer.ok) return body;
  if (/NotRegistered|MissingSubscriptionRegistration/.test(body?.error?.code)) {
    throw new NoAnswer(`${service} is new in this subscription`, `${service}: the deployment registers it. To check first, do it yourself in the Azure portal, `
      + 'under Subscriptions > Resource providers, and run this check again');
  }
  if ([401, 403, 404].includes(answer.status)) {
    throw new NoAnswer(`Your sign-in can’t read this (HTTP ${answer.status})`, 'UNKNOWN: you need at least the role Reader on the whole subscription. '
      + 'If it’s in another tenant, run azd auth login --tenant-id <ID of the tenant>');
  }
  throw new NoAnswer(`Azure doesn’t answer (HTTP ${answer.status})`, 'UNKNOWN: run this check again in a minute');
}

/** Reads lists, with all their pages. It only ever sends GET, and the token only goes to Azure. */
function reader(token, subscription, fetch) {
  return async (path, query) => {
    const service = path.match(/Microsoft\.\w+/)[0], items = [];
    const parameters = new URLSearchParams({...query, 'api-version': VERSIONS[service]});
    let next = `${AZURE}${path.startsWith('/') ? path : `/subscriptions/${subscription}/providers/${path}`}?${parameters}`;
    while (next) {
      if (!next.startsWith(`${AZURE}/`)) throw new NoAnswer('Azure’s answer goes on at another address');
      const {value, nextLink} = await get(next, token, fetch, service);
      items.push(...value);
      next = nextLink;
    }
    return items;
  };
}

/** The settings of the selected environment. Without one, nothing is read: "azd env get-values" would create it. */
async function settings(azd, env) {
  const read = async (...command) => {
    try {
      return JSON.parse((await azd(...command)).stdout);
    } catch (error) {
      if (error.code === 'ENOENT') {
        throw new Stop('The Azure Developer CLI is missing: https://learn.microsoft.com/azure/developer/azure-developer-cli/install-azd');
      }
      throw new Stop(`“azd ${command.join(' ')}” doesn’t work. Is your azd up to date?`);
    }
  };
  const environments = await read('env', 'list');
  const selected = environments.find(({Name, IsDefault}) => env.AZURE_ENV_NAME ? Name === env.AZURE_ENV_NAME : IsDefault)?.Name;
  return {...env, AZURE_ENV_NAME: undefined, ...selected && await read('env', 'get-values', '--environment', selected)};
}

async function signIn(azd) {
  try {
    return JSON.parse((await azd('auth', 'token')).stdout).token;
  } catch (error) {
    throw new Stop(/not logged in/i.test(error.stderr) ? 'Nobody is signed in. Run azd auth login'
      : 'Your sign-in doesn’t work for this subscription. Is AZURE_SUBSCRIPTION_ID right? If it’s in another tenant, run azd auth login --tenant-id <ID of the tenant>');
  }
}

/** Whoever has only one subscription doesn't have to say which. */
async function onlySubscription(token, fetch, environment) {
  let all;
  try {
    const {value, nextLink} = await get(`${AZURE}/subscriptions?api-version=2022-12-01`, token, fetch);
    all = value.filter(({state}) => state === 'Enabled');
    if (all.length === 1 && !nextLink) return all[0].subscriptionId;
  } catch {
    throw new Stop('Azure doesn’t say which subscriptions you have. Try again in a minute');
  }
  throw new Stop(all.length === 0 ? 'Your sign-in has no subscription. If it’s in another tenant, run azd auth login --tenant-id <ID of the tenant>'
    : 'You have several subscriptions. Say which one is for the showcase, and the deployment takes it, too:\n\n'
      + `  azd env ${environment ? 'set AZURE_SUBSCRIPTION_ID <ID>' : 'new demo --subscription <ID> --location swedencentral'}\n\n`
      + 'The Azure portal shows the IDs under Subscriptions.');
}

/** @returns how the command ends: 0 if nothing stands in the way, 1 for a problem, 2 if something couldn't be checked */
export async function run({azd, fetch, env, print}) {
  try {
    const template = readTemplate();
    const values = await settings(azd, env), environment = values.AZURE_ENV_NAME;
    const token = await signIn(azd);
    const subscription = values.AZURE_SUBSCRIPTION_ID || await onlySubscription(token, fetch, environment);
    print('Can your subscription run the showcase? This only reads, costs nothing and takes about 15 seconds.');
    print(environment ? `The settings come from your azd environment “${environment}”.\n` : 'You have no azd environment yet, so these are the usual settings.\n');

    const {results, command} = await check(template, values, reader(token, subscription, fetch));
    const width = Math.max(...results.map(({what}) => what.length)), has = state => results.some(one => one.state === state);
    for (const {state, what, text} of results) print(`${state.padEnd(7)}  ${what.padEnd(width)}  ${text}`);
    const help = new Set(results.flatMap(one => one.help));
    if (help.size > 0) print(`\nWhat helps:\n${[...help].map(line => `- ${line}.`).join('\n')}`);
    print(`\n${has('PROBLEM') ? 'The deployment would fail. Solve every PROBLEM first, then run this check again.'
      : has('UNKNOWN') ? 'No problem found, but UNKNOWN isn’t a yes: that part couldn’t be checked.'
        : `Nothing that Azure tells in advance stands in the way. Go on with ${command}`}`);
    print('Your roles aren’t part of this check: see docs/src/content/docs/getting-started/azure-prerequisites.md');
    return has('PROBLEM') ? 1 : has('UNKNOWN') ? 2 : 0;
  } catch (error) {
    if (!(error instanceof Stop)) throw error;
    print(`Nothing was checked. ${error.message}`);
    return 2;
  }
}
