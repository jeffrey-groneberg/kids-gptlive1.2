---
title: Security
description: Who can open the app, what the app may do, how it follows the Secure Future Initiative, and what to add before real use.
---

Two questions matter: who may use the app, and what may the app do? Microsoft Entra ID answers both, and there isn’t a single key or password.

## Who can open the app

App Service stands in front of the whole app: the page, its API and the connection for the conversation. Without a sign-in, nothing reaches the app at all. After the sign-in, App Service checks whether the account is on your list. A colleague from the same tenant who isn’t on it stays outside.

[Let other people in](../getting-started/deploy-to-azure.md#let-other-people-in) shows how to change the list. It can’t be empty by mistake, because an empty list would let in the whole tenant. The template refuses to deploy it.

When you [run the app on your own computer](../getting-started/run-locally.mdx), there is no sign-in. In exchange, the app only accepts connections from the same computer.

The parents’ PIN inside the app has another purpose. It keeps children away from settings and profiles of adults. It’s no protection against strangers.

### Why there is no MSAL in the code

MSAL is Microsoft’s library for signing in. This app doesn’t need it in its own code:

- **For people**, App Service does the whole sign-in. With MSAL in the page, the page would have to be public, the app would have to check a token in every request, and WebSockets would need a detour, because browsers can’t send such a token when they open one.
- **For the app**, the official [Spring Cloud Azure starter](https://learn.microsoft.com/azure/developer/java/spring-framework/developer-guide-overview) gets the tokens. It uses the Azure Identity library, which uses MSAL.

MSAL in your own code is the right choice when the app calls something in the name of the person, such as Microsoft Graph, when different people may do different things, or when it runs somewhere without such a sign-in.

## What the app may do

The app has its own managed identity. With it, the app signs in everywhere, also to its database, so there is no password. Each permission applies to a single resource:

| Role | On | Why |
| --- | --- | --- |
| Foundry User | the Foundry resource | Call the models |
| AcrPull | the container registry | Get its own image |
| Monitoring Metrics Publisher | Application Insights | Send traces |
| Microsoft Entra administrator | the PostgreSQL server | Create and use its tables. The server holds nothing but this database |

Whoever runs `azd up` also gets the first and the third one, to be able to run the app locally. Nobody else can sign in to the database, unless an Owner of the subscription changes that.

## How it follows the Secure Future Initiative

The [Secure Future Initiative](https://learn.microsoft.com/security/zero-trust/sfi/secure-future-initiative-adoption) groups Microsoft’s security work into six pillars.

| Pillar | What this showcase does |
| --- | --- |
| Protect identities and secrets | Keys and passwords are turned off in Foundry, PostgreSQL, the registry, Application Insights and the log workspace. Even the sign-in has no client secret: the managed identity vouches for the app |
| Protect tenants and isolate systems | One resource group for each environment. The app’s identity has the permissions above and nothing else |
| Protect networks | HTTPS only, with TLS 1.3. The database has no public address, only the app reaches it through a private network. FTP and passwords for deployment are turned off |
| Protect engineering systems | The whole environment is code. The container uses only base images from Microsoft and runs without root rights. All tests run after every push, also those for the rules of the architecture, for example that only one package talks to Azure |
| Monitor and detect threats | Sign-ins, web requests, deployments and changes in Foundry are logged for 30 days |
| Accelerate response | The same command that created the environment also repairs it, and another one removes it |

## What it leaves out

This is a template for demos. Before you use it for anything else, add at least:

- **Private networking for the rest.** Foundry, the registry and monitoring can be reached from the internet, though only with a valid sign-in. Private endpoints close that off.
- **Threat detection.** Turn on Microsoft Defender for Cloud and set alerts on the logs.
- **Access for a group.** Named people are fine for a demo. For more than a few, use a group in Microsoft Entra ID and Conditional Access.
- **A database that never sleeps.** The template takes the smallest server, without a second one that steps in. For real use, choose a larger one with [high availability](https://learn.microsoft.com/azure/postgresql/high-availability/concepts-high-availability), and give the app a database role of its own in place of the administrator.
- **A review** of everything on the page about [privacy and limits](./privacy-and-limits.md).
