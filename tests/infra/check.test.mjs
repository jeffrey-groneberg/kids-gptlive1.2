/** The check before the first deployment. The tests play Azure and azd, so they need neither of them, and cost nothing. */
import assert from 'node:assert/strict';
import {execSync, spawnSync} from 'node:child_process';
import {mkdtempSync, readFileSync, rmSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {test} from 'node:test';
import {fileURLToPath} from 'node:url';
import {readTemplate, run} from '../../infra/requirements.mjs';

const SUBSCRIPTION = '11111111-2222-3333-4444-555555555555', TOKEN = 'a-secret-token', PERSON = 'anna@contoso.com';
const MODELS = 'Microsoft.CognitiveServices/locations/swedencentral/models', USAGES = 'Microsoft.CognitiveServices/locations/swedencentral/usages';
const CAPACITIES = 'Microsoft.CognitiveServices/modelCapacities', ACCOUNTS = 'Microsoft.CognitiveServices/accounts', DEPLOYMENTS = `${ACCOUNTS}/aif-demo/deployments`;
const APP_USAGES = 'Microsoft.Web/locations/swedencentral/usages', PLANS = 'Microsoft.Web/serverfarms';
const databaseIn = region => `Microsoft.DBforPostgreSQL/locations/${region}/capabilities`;

const template = readTemplate();
/** What is deployed if nobody changes a setting. */
const CHOSEN = [...template.models, template.newestPainter], ALL = [...CHOSEN, template.painterInEu];
const [voice, director, helper, painter] = CHOSEN.map(({name}) => name), painterInEu = template.painterInEu.name;
const APP = 'App Service B2', DEMO = {AZURE_ENV_NAME: 'demo', AZURE_LOCATION: 'swedencentral', AZURE_SUBSCRIPTION_ID: SUBSCRIPTION};

const usage = (name, currentValue, limit) => ({name: {value: name}, currentValue, limit});
const DATA_ZONE = 'DataZoneStandard', GLOBAL = 'GlobalStandard', RETIRED = '2999-01-01';
const quota = ({name, type}) => `Some.${type}.${name}`;
/** Azure offers every model as Global Standard, and all but the newest painter also in the data zone. */
const offer = (model, types = [...new Set([GLOBAL, model.type])], kind = 'AIServices') => {
  const {format, name, version} = model, skus = types.map(type => ({name: type, usageName: quota({name, type}), deprecationDate: `${RETIRED}T00:00:00Z`}));
  return {kind, model: {format, name, version, lifecycleStatus: name === painter ? 'Preview' : 'GenerallyAvailable', skus}};
};
const capacity = ({format, name, version, type}, availableCapacity, skuName = type, location = 'swedencentral') =>
  ({location, properties: {skuName, availableCapacity, model: {format, name, version}}});
/** Azure tells twice how much of a model is free, and also for types and regions that don't matter here. */
const quotas = (lists, limit, used = () => 0) => {
  lists[USAGES] = ALL.map(model => usage(quota(model), used(model.name), limit));
  lists[CAPACITIES] = ALL.flatMap(model => [capacity(model, 0, model.type === GLOBAL ? DATA_ZONE : GLOBAL), capacity(model, limit - used(model.name)), capacity(model, 0, undefined, 'eastus2')]);
};
const DATABASE = {supportedServerEditions: [{name: 'Burstable', supportedServerSkus: [{name: 'Standard_B1ms', status: null}, {name: 'Standard_B2s'}]}]};

/** Runs the check in a subscription where everything is fine. Every test changes only what it's about. */
async function check({change = () => {}, values = DEMO, env = {}, azd = {}} = {}) {
  const lists = {
    // As in reality: each model once for our kind of account, and once more for another one.
    [MODELS]: ALL.flatMap(model => [offer(model), offer(model, undefined, 'OpenAI')]),
    [ACCOUNTS]: [],
    [APP_USAGES]: [usage('B1', 2, 13), usage('B2', 0, 10), usage('*', 0, 12)],
    [PLANS]: [],
    [databaseIn('swedencentral')]: [DATABASE],
    [databaseIn('northeurope')]: [DATABASE],
    subscriptions: [{subscriptionId: SUBSCRIPTION, state: 'Enabled'}],
  };
  quotas(lists, 333);
  change(lists);
  const requests = [], commands = [], lines = [];
  const fetch = async (url, options) => {
    requests.push({url, method: options.method ?? 'GET'});
    const list = lists[new URL(url).pathname.replace(/^\/subscriptions$/, 'subscriptions').replace(/^\/subscriptions\/[^/]+(\/resourceGroups\/[^/]+)?\/providers\//, '')];
    if (list instanceof Error) throw list;
    const {status = 200, body = {value: list, nextLink: null}} = Array.isArray(list) ? {} : list ?? {status: 404, body: {error: {code: 'NotFound'}}};
    return {ok: status === 200, status, json: async () => body};
  };
  const result = await run({
    fetch, env, print: line => lines.push(line),
    azd: async (...command) => {
      const name = command.slice(0, 2).join(' ');
      commands.push(name);
      const answer = {'env list': values ? [{Name: 'other', IsDefault: false}, {Name: 'demo', IsDefault: true}] : [], 'env get-values': values, 'auth token': {token: TOKEN}, ...azd}[name];
      if (answer instanceof Error) throw answer;
      return {stdout: JSON.stringify(answer)};
    },
  });
  const text = lines.join('\n');
  /** What the table says about something, for example "OK 1 needed, 333 free". */
  const says = what => text.split('\n').filter(line => /^(OK|PROBLEM|UNKNOWN|OPEN) /.test(line) && line.includes(` ${what} `)).map(line => line.replace(what, '').replace(/\s+/g, ' ')).join(' | ');
  return {result, text, says, requests, commands};
}

const azureError = (status, code) => ({status, body: {error: {code, message: `The client '${PERSON}' can’t read '/subscriptions/${SUBSCRIPTION}'`}}});

test('everything fits', async () => {
  const {result, text, says} = await check();
  assert.equal(result, 0);
  assert.equal(says(voice), 'OK 1 needed, 333 free');
  assert.equal(says(director), 'OK 300 needed, 333 free');
  assert.equal(says(helper), 'OK 100 needed, 333 free');
  assert.equal(says(painter), 'OK 4 needed, 333 free, a preview that Azure retires on 2999-01-01');
  assert.equal(says(painterInEu), '', 'nobody has asked for the other painter');
  assert.equal(says(APP), 'OK 1 needed, 10 free');
  assert.equal(says('Database'), 'OPEN swedencentral may be full', 'nobody can promise that');
  assert.match(text, /only the deployment shows whether there is room right now/);
  assert.match(text, /Go on with azd up/);
});

test('an unclear number is never a yes', async t => {
  for (const [what, list, name] of [...CHOSEN.map(model => [model.name, USAGES, quota(model)]), [APP, APP_USAGES, 'B2'], [APP, APP_USAGES, '*']]) {
    for (const [field, value] of [['currentValue', null], ['currentValue', undefined], ['currentValue', -1], ['currentValue', '0'], ['limit', null], ['limit', undefined], ['limit', -1]]) {
      await t.test(`${what}: ${field} of ${name} is ${JSON.stringify(value)}`, async () => {
        const {result, says} = await check({change: lists => { lists[list].find(entry => entry.name.value === name)[field] = value; }});
        assert.match(says(what), /^UNKNOWN /);
        assert.equal(result, 2);
      });
    }
  }
  for (const value of [null, undefined, -1, '333']) {
    await t.test(`${director}: the capacity is ${JSON.stringify(value)}`, async () => {
      const {result, says} = await check({change: lists => { lists[CAPACITIES] = ALL.map(model => capacity(model, model.name === director ? value : 333)); }});
      assert.match(says(director), /^UNKNOWN /);
      assert.match(says(voice), /^OK /);
      assert.equal(result, 2);
    });
  }
});

test('of two numbers, the smaller one counts', async () => {
  const {result, says} = await check({change: lists => { lists[CAPACITIES] = ALL.map(model => capacity(model, model.name === director ? 120 : 333)); }});
  assert.equal(says(director), 'PROBLEM 300 needed, 120 free', 'there is quota, but the region is full');
  assert.equal(result, 1);
  for (const other of [[GLOBAL], [DATA_ZONE, 'francecentral']]) {
    const elsewhere = await check({change: lists => { lists[CAPACITIES] = ALL.map(model => capacity(model, 333, ...other)); }});
    assert.match(elsewhere.says(director), /^UNKNOWN /);
  }
});

test('Azure still lists versions that nobody can deploy any more', async () => {
  const change = (field, value) => lists => { for (const {model} of lists[MODELS]) if (model.name === voice) field === 'status' ? model.lifecycleStatus = value : model.skus.forEach(sku => { sku.deprecationDate = value; }); };
  const retired = await check({change: change('date', '2020-06-22T00:00:00Z')});
  assert.match(retired.says(voice), /^PROBLEM Version 2026-12-18 was retired on 2020-06-22/);
  assert.match(retired.text, /newest version of this repository/);
  assert.equal(retired.result, 1);
  const soon = await check({change: change('status', 'Deprecating')});
  assert.match(soon.says(voice), /^UNKNOWN .*new subscriptions may not get it/);
  assert.equal(soon.result, 2);
});

test('no answer is never a yes', async t => {
  const wrong = {
    'forbidden': azureError(403, 'AuthorizationFailed'), 'the wrong tenant': azureError(401, 'InvalidAuthenticationTokenTenant'), 'overloaded': azureError(503, 'ServerBusy'),
    'no connection': new TypeError('fetch failed'), 'something else': {body: {}}, 'an empty list': [], 'an empty entry': [{}],
  };
  for (const [name, answer] of Object.entries(wrong)) {
    for (const [list, concerned] of [[MODELS, CHOSEN], [USAGES, CHOSEN], [CAPACITIES, CHOSEN], [APP_USAGES, [{name: APP}]], [databaseIn('swedencentral'), [{name: 'Database'}]]]) {
      await t.test(`${list}: ${name}`, async () => {
        const {result, says} = await check({change: lists => { lists[list] = answer; }});
        for (const one of concerned) assert.match(says(one.name), /^UNKNOWN /);
        assert.equal(result, 2);
      });
    }
  }
  const {text} = await check({change: lists => { lists[MODELS] = azureError(409, 'MissingSubscriptionRegistration'); }});
  assert.match(text, /Microsoft\.CognitiveServices is new in this subscription/);
  assert.match(text, /Resource providers/);
});

test('exactly the version of the template has to be offered', async () => {
  const other = await check({change: lists => { lists[MODELS] = ALL.map(model => offer(model.name === voice ? {...model, version: '2027-03-01'} : model)); }});
  assert.match(other.says(voice), /^PROBLEM .*2026-12-18 isn’t offered in swedencentral, but 2027-03-01/);
  assert.match(other.says(director), /^OK /);
  assert.equal(other.result, 1);

  const none = await check({change: lists => { lists[MODELS] = lists[MODELS].filter(({kind, model}) => kind === 'OpenAI' || model.name !== voice); }});
  assert.match(none.says(voice), /^PROBLEM .*doesn’t offer it/, 'another kind of account doesn’t help');
});

test('the voice, the director and the helper have to be processed in the EU', async () => {
  for (const name of [voice, director, helper]) {
    const {result, text, says} = await check({change: lists => { lists[MODELS] = ALL.map(model => offer(model, model.name === name ? [GLOBAL] : undefined)); }});
    assert.match(says(name), /^PROBLEM .*DataZoneStandard, which keeps the processing in the EU/);
    assert.doesNotMatch(text, /Global/, 'nobody is led out of the EU');
    assert.equal(result, 1);
  }
});

test('whatever is wrong with the newest painter, there is the one inside the EU', async t => {
  const only = change => lists => lists[MODELS].filter(({model}) => model.name === painter).forEach(({model}) => change(model));
  const used = amount => lists => quotas(lists, 12, name => name === painter ? amount : 0);
  const small = {...DEMO, DIRECTOR_CAPACITY: '10', HELPER_CAPACITY: '10'};
  for (const [name, options, expected] of [
    ['not offered', {change: lists => { lists[MODELS] = lists[MODELS].filter(({model}) => model.name !== painter); }}, /^PROBLEM .*doesn’t offer it/],
    ['another version', {change: only(model => { model.version = '2027-03-01'; })}, /^PROBLEM .*2026-11-02 isn’t offered .*2027-03-01/],
    ['another type', {change: only(model => { model.skus[0].name = DATA_ZONE; })}, /^PROBLEM Azure doesn’t offer it as GlobalStandard$/],
    ['retired', {change: only(model => { model.skus[0].deprecationDate = '2020-02-17T00:00:00Z'; })}, /^PROBLEM .*retired on 2020-02-17/],
    ['retired soon', {change: only(model => { model.lifecycleStatus = 'Deprecating'; })}, /^UNKNOWN /],
    ['no quota', {change: used(10), values: small}, /^PROBLEM 4 needed, 2 free, a preview that Azure retires on 2999-01-01$/],
  ]) {
    await t.test(name, async () => {
      const {text, says} = await check(options);
      assert.match(says(painter), expected);
      assert.match(text, /azd env set PAINTER_IN_EU true takes MAI-Image-2\.6-Flash instead, which works inside the EU/);
      const {result, says: then} = await check({...options, values: {...options.values ?? DEMO, PAINTER_IN_EU: 'true'}});
      assert.match(then(painterInEu), /^OK 4 needed, \d+ free$/, 'and that really helps');
      assert.equal(then(painter), '');
      assert.equal(result, 0);
    });
  }
});

test('the painter inside the EU is only taken from the EU', async () => {
  const values = {...DEMO, PAINTER_IN_EU: 'true'};
  const {result, text, says} = await check({values, change: lists => { lists[MODELS] = ALL.map(model => offer(model, model.name === painterInEu ? [GLOBAL] : undefined)); }});
  assert.match(says(painterInEu), /^PROBLEM .*DataZoneStandard, which keeps the processing in the EU/);
  assert.doesNotMatch(text, /Global|2\.7/, 'nobody is led out of the EU');
  assert.equal(result, 1);
  const full = await check({values, change: lists => quotas(lists, 333, () => 330)});
  assert.equal(full.says(painterInEu), 'PROBLEM 4 needed, 3 free');
  assert.doesNotMatch(full.text, /PAINTER_IN_EU/, 'that wouldn’t help any more');
  assert.match((await check({values: {...DEMO, PAINTER_IN_EU: 'yes'}})).says('PAINTER_IN_EU'), /^PROBLEM .*only true or false/);
});

test('one model can have several entries, and its quota is only counted once', async () => {
  const {result, says} = await check({change: lists => {
    lists[MODELS] = ALL.flatMap(model => [offer(model, [GLOBAL]), offer(model, [model.type]), offer(model, [model.type])]);
    quotas(lists, 333, () => 33);
  }});
  assert.equal(says(director), 'OK 300 needed, 300 free');
  assert.equal(result, 0);
});

test('too little quota comes with what helps', async () => {
  const free = amount => lists => quotas(lists, 333, () => 333 - amount);
  const some = await check({change: free(250)});
  assert.equal(some.says(director), 'PROBLEM 300 needed, 250 free');
  assert.match(some.text, /azd env set DIRECTOR_CAPACITY 250\./);

  const little = await check({change: free(20)});
  assert.match(little.says(helper), /^PROBLEM /);
  assert.match(little.text, /pictures are missing/);
  assert.doesNotMatch(little.text, /azd env set (DIRECTOR|HELPER)_CAPACITY/, 'that would not be enough for a conversation');

  const none = await check({change: free(0)});
  assert.equal(none.says(voice), 'PROBLEM 1 needed, 0 free');
  assert.equal(none.text.match(/Foundry portal/g).length, 1, 'said once, although it helps four times');
  assert.equal(none.result, 1);
});

test('the settings of the environment count', async () => {
  const few = lists => quotas(lists, 60);
  const less = await check({change: few, values: {...DEMO, DIRECTOR_CAPACITY: '50', HELPER_CAPACITY: '40'}});
  assert.equal(less.says(director), 'OK 50 needed, 60 free');
  assert.match(less.text, /one lively conversation needs about 190/, 'it fits, but this is good to know');
  assert.equal(less.says(helper), 'OK 40 needed, 60 free');
  assert.equal(less.result, 0);

  const empty = await check({values: {...DEMO, DIRECTOR_CAPACITY: ''}});
  assert.equal(empty.says(director), 'OK 300 needed, 333 free', 'azd takes the usual value then');

  for (const value of ['many', '0', '1.5', '-3']) {
    const {result, text, says} = await check({values: {...DEMO, DIRECTOR_CAPACITY: value}});
    assert.match(says(director), /^PROBLEM .*has to be a whole number/);
    assert.match(text, /azd env set DIRECTOR_CAPACITY 300/);
    assert.equal(result, 1);
  }
});

test('only the models: nobody asks for the app and its database', async () => {
  const {result, text, says, requests} = await check({values: {...DEMO, HOST_APP: 'false'}, change: lists => { lists[APP_USAGES] = [usage('B2', 0, 0)]; }});
  assert.equal(says(APP) + says('Database'), '');
  assert.ok(!requests.some(({url}) => /Microsoft\.(Web|DBforPostgreSQL)/.test(url)));
  assert.match(text, /Go on with azd provision/);
  assert.doesNotMatch(text, /azd up/, 'there is no app that could be deployed');
  assert.equal(result, 0);

  assert.match((await check({values: {...DEMO, HOST_APP: 'no'}})).says('HOST_APP'), /^PROBLEM /);
});

test('no room for the app', async () => {
  for (const change of [lists => { lists[APP_USAGES] = [usage('B2', 0, 0)]; }, lists => { lists[APP_USAGES] = [usage('B2', 0, 10), usage('*', 0, 0)]; }]) {
    const {result, text, says} = await check({change});
    assert.equal(says(APP), 'PROBLEM 1 needed, 0 free');
    assert.match(text, /Quotas > App Service/);
    assert.match(text, /azd env set HOST_APP false/);
    assert.equal(result, 1);
  }
  const missing = await check({change: lists => { lists[APP_USAGES] = [usage('*', 0, 12)]; }});
  assert.match(missing.says(APP), /^UNKNOWN /);
});

test('the database in its own region', async () => {
  const north = await check({values: {...DEMO, DATABASE_LOCATION: 'northeurope'}});
  assert.equal(north.says('Database'), 'OPEN northeurope may be full');
  assert.match(north.text, /DATABASE_LOCATION polandcentral/, 'the next one to try');

  const refused = {
    'the region is closed': [{reason: 'Provisioning is restricted in this region.', supportedServerEditions: []}],
    'another size': [{supportedServerEditions: [{supportedServerSkus: [{name: 'Standard_B2s'}]}]}],
    'switched off': [{supportedServerEditions: [{supportedServerSkus: [{name: 'Standard_B1ms', status: 'Disabled'}]}]}],
  };
  for (const answer of Object.values(refused)) {
    const {result, text, says} = await check({change: lists => { lists[databaseIn('swedencentral')] = answer; }});
    assert.match(says('Database'), /^PROBLEM /);
    assert.match(text, /azd env set DATABASE_LOCATION northeurope/);
    assert.equal(result, 1);
  }
});

test('nothing leaves the EU', async () => {
  for (const name of ['AZURE_LOCATION', 'DATABASE_LOCATION']) {
    const {result, says, requests} = await check({values: {...DEMO, [name]: 'southindia'}});
    assert.match(says(name), /^PROBLEM “southindia” isn’t possible/);
    assert.ok(!requests.some(({url}) => url.includes('southindia')));
    assert.equal(result, 1);
  }
});

test('after a failed attempt, what is already there doesn’t have to be free once more', async t => {
  const tags = {app: 'kidsgptlive', 'azd-env-name': 'demo'}, sku = {name: DATA_ZONE, capacity: 300};
  const account = {id: `/subscriptions/${SUBSCRIPTION}/resourceGroups/rg-demo/providers/${ACCOUNTS}/aif-demo`, location: 'swedencentral', tags};
  const deployment = {name: 'gpt-6.2-sol', sku, properties: {model: {name: 'gpt-6.2-sol', version: '2026-11-17'}}};
  const plan = {location: 'Sweden Central', tags, sku: {name: 'B2', capacity: 1}};
  const used = (theAccount, theDeployment, thePlan, sol = 333, plans = 10) => lists => {
    quotas(lists, 333, name => name === director ? sol : 0);
    lists[APP_USAGES] = [usage('B2', plans, 10)];
    Object.assign(lists, {[ACCOUNTS]: [theAccount], [DEPLOYMENTS]: [theDeployment], [PLANS]: [thePlan]});
  };

  const own = await check({change: used(account, deployment, plan)});
  assert.equal(own.says(director), 'OK 300 needed, 300 free');
  assert.equal(own.says(APP), 'OK 1 needed, 1 free');
  assert.equal(own.result, 0);

  const late = await check({change: used(account, deployment, plan, 0, 0), values: {...DEMO, DIRECTOR_CAPACITY: '400'}});
  assert.equal(late.says(director), 'PROBLEM 400 needed, 333 free', 'Azure hasn’t counted it yet, and still nobody gets more than the limit');

  const foreign = {
    'another project with the same name for its environment': [{...account, tags: {'azd-env-name': 'demo'}}, deployment, {...plan, tags: {'azd-env-name': 'demo'}}],
    'another app': [{...account, tags: {...tags, app: 'shop'}}, deployment, {...plan, tags: {...tags, app: 'shop'}}],
    'another environment': [{...account, tags: {...tags, 'azd-env-name': 'prod'}}, deployment, {...plan, tags: {...tags, 'azd-env-name': 'prod'}}],
    'another region': [{...account, location: 'eastus'}, deployment, {...plan, location: 'East US'}],
    'another deployment and another size': [account, {...deployment, name: 'judge'}, {...plan, sku: {name: 'B1', capacity: 1}}],
    'another type': [account, {...deployment, sku: {name: GLOBAL, capacity: 300}}, {...plan, tags: null}],
  };
  for (const [name, resources] of Object.entries(foreign)) {
    await t.test(name, async () => {
      const {result, says} = await check({change: used(...resources)});
      assert.equal(says(director), 'PROBLEM 300 needed, 0 free');
      assert.equal(says(APP), 'PROBLEM 1 needed, 0 free');
      assert.equal(result, 1);
    });
  }
  const unclear = await check({change: used(account, {...deployment, sku: {name: DATA_ZONE}}, plan)});
  assert.match(unclear.says(director), /^UNKNOWN /);
});

test('lists can have several pages', async () => {
  const page = (address, first) => lists => { lists.first = lists[MODELS].slice(first); lists[MODELS] = {body: {value: lists[MODELS].slice(0, first), nextLink: address}}; };
  const {result, requests} = await check({change: lists => { page('https://management.azure.com/subscriptions/x/providers/second', 2)(lists); lists.second = lists.first; }});
  assert.equal(result, 0);
  assert.ok(requests.some(({url}) => url.endsWith('/second')));

  const elsewhere = await check({change: page('https://example.com/second', 2)});
  assert.match(elsewhere.says(voice), /^UNKNOWN /);
  assert.ok(!elsewhere.requests.some(({url}) => url.includes('example.com')), 'the sign-in never goes there');
});

test('it only reads, and shows nothing that is secret or personal', async () => {
  for (const change of [undefined, lists => { for (const name of Object.keys(lists)) lists[name] = azureError(403, `Refused ${SUBSCRIPTION}`); }]) {
    const {text, requests} = await check({change});
    for (const secret of [SUBSCRIPTION, TOKEN, PERSON]) assert.ok(!text.includes(secret));
    assert.ok(requests.length > 0 && requests.every(({url, method}) => method === 'GET' && url.startsWith('https://management.azure.com/')));
  }
});

test('before there is an environment, the usual settings count, and none is created', async () => {
  const {result, text, commands} = await check({values: null});
  assert.equal(result, 0);
  assert.match(text, /no azd environment yet/);
  assert.deepEqual(commands, ['env list', 'auth token'], '"azd env get-values" would create one');
});

test('what is missing is said, and is never a success', async () => {
  const failed = (message, code = 1) => Object.assign(new Error(message), {code, stderr: message});
  const two = lists => { lists.subscriptions = [{subscriptionId: SUBSCRIPTION, state: 'Enabled'}, {subscriptionId: 'another', state: 'Enabled'}]; };
  for (const [options, expected] of [
    [{azd: {'env list': failed('spawn azd ENOENT', 'ENOENT')}}, /Azure Developer CLI is missing/],
    [{azd: {'env list': failed('unknown flag')}}, /up to date/],
    [{azd: {'auth token': failed('ERROR: not logged in, run `azd auth login` to login')}}, /Run azd auth login$/],
    [{azd: {'auth token': failed(`failed to resolve user '${PERSON}' access to subscription with ID '${SUBSCRIPTION}'`)}}, /--tenant-id/],
    [{values: null, change: two}, /azd env new demo --subscription <ID> --location swedencentral/],
    [{values: {AZURE_ENV_NAME: 'demo'}, change: two}, /azd env set AZURE_SUBSCRIPTION_ID <ID>/],
    [{values: null, change: lists => { lists.subscriptions = [{subscriptionId: SUBSCRIPTION, state: 'Disabled'}]; }}, /has no subscription/],
    [{values: null, change: lists => { lists.subscriptions = azureError(500, 'Oops'); }}, /Try again/],
  ]) {
    const {result, text} = await check(options);
    assert.match(text, expected);
    assert.match(text, /^Nothing was checked\. /);
    assert.equal(result, 2);
    for (const secret of [SUBSCRIPTION, PERSON]) assert.ok(!text.includes(secret));
  }
});

test('the command itself runs, also where azd is missing or nobody is signed in', () => {
  const settings = mkdtempSync(join(tmpdir(), 'azd-'));
  try {
    const {status, stdout, stderr} = spawnSync(process.execPath, [fileURLToPath(new URL('../../infra/check.mjs', import.meta.url))],
      {encoding: 'utf8', cwd: settings, env: {...process.env, AZD_CONFIG_DIR: settings, AZURE_DEV_COLLECT_TELEMETRY: 'no'}});
    assert.match(stdout, /^Nothing was checked\. (The Azure Developer CLI is missing|Nobody is signed in)/, stderr);
    assert.equal(status, 2);
  } finally {
    rmSync(settings, {recursive: true, force: true, maxRetries: 5});
  }
});

test('if the template is written in another way, the check stops instead of leaving something out', () => {
  const file = name => readFileSync(new URL(`../../infra/azure/${name}`, import.meta.url), 'utf8');
  for (const [name, from, to] of [['foundry.bicep', "format: 'Microsoft'\n", ''], ['foundry.bicep', "'DataZoneStandard'", 'type'], ['foundry.bicep', 'inEu: {', 'other: {'], ['main.bicep', "@allowed([\n  'swedencentral'\n])", '@allowed(regions)'],
    ['app-service.bicep', "planSku string = 'B2'", 'planSku string'], ['database.bicep', "'Standard_B1ms'", 'size'], ['main.bicep', "workload = 'kidsgptlive'", 'workload = other']]) {
    assert.ok(file(name).includes(from), `${name} has changed, so this test needs another example`);
    assert.throws(() => readTemplate(one => one === name ? file(one).replace(from, to) : file(one)), /can’t read the files in infra\/azure/, `${name}: ${from}`);
  }
});

test('the check needs exactly what Bicep deploys', {skip: !process.env.CI && 'only in CI, because it takes the Bicep compiler'}, () => {
  const compiled = JSON.parse(execSync('az bicep build --file infra/azure/main.bicep --stdout', {cwd: fileURLToPath(new URL('../..', import.meta.url)), maxBuffer: 1 << 26, stdio: ['ignore', 'pipe', 'ignore']}));
  const module = name => Object.values(compiled.resources).find(resource => resource.name?.includes(`'${name}-{0}'`)).properties.template;
  const resource = (name, type) => Object.values(module(name).resources).find(one => one.type === type);
  const {models, painters, painter: chosen} = module('foundry').variables;
  const plain = ({key, ...one}) => one, compiledOne = ({name, sku, model, capacity}) => ({deployment: name, type: sku, ...model, capacity: String(capacity).replace(/^\[parameters\('(\w+)'\)]$/, '$1')});
  assert.deepEqual(template.models.map(plain), models.map(compiledOne));
  assert.deepEqual(plain(template.newestPainter), compiledOne(painters.newest));
  assert.deepEqual(plain(template.painterInEu), compiledOne(painters.inEu));
  assert.equal(chosen, "[if(parameters('painterInEu'), variables('painters').inEu, variables('painters').newest)]");
  assert.equal(template.kind, resource('foundry', 'Microsoft.CognitiveServices/accounts').kind);
  assert.match(resource('foundry', 'Microsoft.CognitiveServices/accounts/deployments').sku.name, /\.sku]$/, 'every model with its own type');
  assert.equal(template.plan, module('app').parameters.planSku.defaultValue);
  assert.equal(template.database, resource('database', 'Microsoft.DBforPostgreSQL/flexibleServers').sku.name);
  assert.equal(template.workload, compiled.variables.workload);
  for (const name of ['location', 'databaseLocation']) assert.deepEqual(template.regions[name], compiled.parameters[name].allowedValues);
});
