import {setTimeout as wait} from 'node:timers/promises';
import {DefaultAzureCredential, getBearerTokenProvider} from '@azure/identity';

/** The same sign-in as the app, for example that of the Azure CLI. The library renews the tokens. */
const you = new DefaultAzureCredential();
const forModels = getBearerTokenProvider(you, 'https://cognitiveservices.azure.com/.default');
const forProjects = getBearerTokenProvider(you, 'https://ai.azure.com/.default');

/**
 * Asks a service of Azure, if necessary five times. A visit has cost money and must not be lost because the network fails, or because the
 * service is so new that not every server knows it. After five seconds, Node opens a new connection, which can reach another server.
 */
export async function ask(address, {headers, body} = {}) {
  const login = address.includes('/api/projects/') ? forProjects : forModels;
  for (let attempt = 1; ; attempt++) {
    let problem;
    try {
      const response = await fetch(address, {method: body ? 'POST' : 'GET', headers: {...headers, Authorization: `Bearer ${await login()}`}, body});
      if (response.ok) return response;
      problem = `${response.status} ${await response.text()}`;
    } catch (error) {
      problem = error.cause?.message ?? error.message;
    }
    if (attempt === 5) throw new Error(`No answer from ${address}: ${problem}`);
    await wait(5000);
  }
}
