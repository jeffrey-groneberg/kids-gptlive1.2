---
title: Deploy to Azure
description: Create the models, the app and its sign-in with one command. If anything stops it, run the same command again.
---

One command creates everything: the models, the app, its database, its sign-in and the monitoring. You can repeat it as often as you like. It keeps what is already there and adds what’s missing.

From that moment on it costs money, about 1.50 euros a day plus the conversations. [Remove it](#remove-everything) when the demo is over.

## Before you begin

- **Get the source code.** Open the [repository on GitHub](https://github.com/jeffrey-groneberg/kids-gptlive1.2) or [download the ZIP](https://github.com/jeffrey-groneberg/kids-gptlive1.2/archive/refs/heads/main.zip).
- [Check your subscription](./azure-prerequisites.md#check-your-subscription). It’s optional, but it finds missing quota in 15 seconds instead of in the middle of the deployment.
- Install the [Azure Developer CLI](https://learn.microsoft.com/azure/developer/azure-developer-cli/install-azd), version 1.33 or later. It’s the only tool you need for the deployment itself. `azd version` shows yours.

- **Do pictures have to stay in the EU?** Then [choose the other painter](./azure-prerequisites.md#keep-the-painter-inside-the-eu) before you deploy. By default, it’s the newest one, which may work anywhere in the world.

You don’t need Docker, Java or Node.js. Azure builds the app.

## Deploy

1. If you downloaded the ZIP, extract it and open a terminal in the extracted folder. Otherwise, clone the repository:

   ```bash
   git clone https://github.com/jeffrey-groneberg/kids-gptlive1.2.git
   cd kids-gptlive1.2
   ```

   Keep the folder until you have removed everything: azd remembers there what it has created for you, in the hidden folder `.azure`.

2. Sign in. If you work with several tenants, add `--tenant-id` with the ID of the right one:

   ```bash
   azd auth login
   ```

3. Create everything:

   ```bash
   azd up
   ```

   It asks three questions and remembers your answers:

   | Question | Answer |
   | --- | --- |
   | Environment name | A short name such as `demo`. It becomes part of all resource names |
   | Subscription | The one for your demos |
   | Location | Sweden Central. There is no other choice, because only this region in Europe has all four models |

   This takes about 15 minutes the first time, most of it for the database. A warning about role assignments that “were not verified” is normal.

4. Open the address after **Endpoint** in the last lines of the output and sign in with the account you deployed with. Touch the drop, then allow the microphone.

At the first sign-in, Microsoft Entra ID may ask whether the app can read your basic profile. That’s needed to recognize you.

## If something stops it

Read the last lines of the output, fix the reason and run `azd up` again. Nothing has to be cleaned up before. If you have interrupted it, Azure goes on working in the background, so wait five minutes first. [Troubleshooting](../operate/troubleshooting.md#while-you-deploy) lists the usual reasons.

If the output says that nothing has changed although something is missing, this checks every resource again:

```bash
azd provision --no-state
```

### If Azure has no room for the database

`RegionalAllocationFailed` means that the region has no free capacity for this small database at the moment. It isn’t about your quota. On 30 December 2026, we got this message in Sweden Central, Italy North and Spain Central. North Europe, which is in Ireland, had room:

```bash
azd env set DATABASE_LOCATION northeurope
azd up
```

Only the database moves. The app and the models stay in Sweden Central, and the template connects both regions privately. You can also try `francecentral`, `germanywestcentral`, `italynorth`, `polandcentral`, `spaincentral` or `westeurope`. All of them are in the EU.

:::caution[Not tested as a whole yet]
We have created the database in North Europe with this template. But we haven’t run the app with a database in another region yet.
:::

Decide this before the first deployment succeeds. Afterwards, the app would begin with a new, empty database, and the old one would stay until you [remove everything](#remove-everything).

## Let other people in

At first, only you can open the app. This lets in others. Use the names with which they sign in, separated by commas:

```bash
azd env set ALLOWED_USERS "anna@contoso.com,ben@contoso.com"
azd provision
```

- You can add up to 12 people, and they need an account in the same tenant. You always have access yourself.
- The list replaces the one before. To remove somebody, set it again without them. A session that is already open doesn’t necessarily end at once.

## Create only the models

To [run the app on your own computer](./run-locally.mdx), you don’t need any hosting:

```bash
azd env new demo
azd env set HOST_APP false
azd provision
```

If you want the hosted app later, set `HOST_APP` to `true` and run `azd up`.

## Update

```bash
git pull
azd up
```

Does your environment paint with `MAI-Image-2.6-Flash`, and should that stay so? Then [set `PAINTER_IN_EU`](./azure-prerequisites.md#keep-the-painter-inside-the-eu) before you run `azd up`. Otherwise, the app now takes the newer painter, which may work anywhere in the world.

Without git, extract the new ZIP file, copy the hidden folder `.azure` from the old folder into the new one, and run `azd up` there.

## What is created

Everything is in one resource group whose name begins with `rg-kidsgptlive`.

| Resource | Name begins with | What it’s for |
| --- | --- | --- |
| Microsoft Foundry | `aif-` | The four models |
| App Service plan and web app | `asp-`, `app-` | Run the app as one Linux container |
| Azure Database for PostgreSQL | `psql-` | Keeps conversations, pictures and settings |
| Virtual network and private DNS zone | `vnet-`, the zone ends in `postgres.database.azure.com` | The only way to the database |
| Container registry | `cr` | Holds the image of the app |
| Managed identity | `id-` | Lets the app work with Azure without a password |
| Log Analytics and Application Insights | `log-`, `appi-` | [Sessions, costs](../operate/sessions-and-costs.md) and access logs, kept for 30 days |

There is also an app registration in Microsoft Entra ID, called “Kids GPT Live showcase”.

Names and tags follow the Cloud Adoption Framework: the [recommended abbreviation](https://learn.microsoft.com/azure/cloud-adoption-framework/ready/azure-best-practices/resource-abbreviations), then workload and environment, and a short code that makes the name unique. Each resource says in its tags which app and environment it belongs to. One resource group for each environment keeps a demo separate from everything else.

## What the hosted app remembers

Conversations, pictures, profiles and settings are in the database, so they survive a restart and an update. The app deletes conversations after 30 days. You can change that in the parents’ area, or delete a single conversation there right away.

Azure keeps a backup of the database for seven days, and you can [restore it to any point in that time](https://learn.microsoft.com/azure/postgresql/backup-restore/concepts-backup-restore). What was deleted is in there until then.

To start a demo with an empty app, delete the conversations in the parents’ area, or use a new environment.

## Remove everything

```bash
azd down --purge
```

This deletes the resource group and also removes the Foundry resource for good. Otherwise Azure would reserve its name [for 48 hours](https://learn.microsoft.com/azure/ai-services/recover-purge-resources).

The app registration stays and costs nothing. Leave it if you may deploy again: the next `azd up` finds and uses it.
