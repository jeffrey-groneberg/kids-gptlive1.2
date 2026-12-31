---
title: What you need in Azure
description: Check in 15 seconds whether your subscription can run the showcase, and read about models, region, roles, limits and costs.
---

The showcase uses four models in Microsoft Foundry. Not everybody gets them, and often the quota is too small. So check that before you create anything.

## Check your subscription

You need the [source code](./deploy-to-azure.md#before-you-begin), [Node.js 24](https://nodejs.org) or later and the [Azure Developer CLI](https://learn.microsoft.com/azure/developer/azure-developer-cli/install-azd). Then run this in the folder with the code:

```bash
azd auth login
node infra/check.mjs
```

It only reads, costs nothing and takes about 15 seconds. This is what it says about a subscription without enough quota:

```text
PROBLEM  gpt-live-1.2         1 needed, 0 free
PROBLEM  gpt-6.2-sol          300 needed, 33 free
OK       gpt-6-luna           100 needed, 333 free
OK       MAI-Image-2.7-Flash  4 needed, 12 free, a preview that Azure retires on 2027-02-17
OK       App Service B2       1 needed, 10 free
OPEN     Database             swedencentral may be full
```

Below that, it tells you what helps.

| Word | What it means |
| --- | --- |
| `OK` | Azure offers exactly this version with the deployment type of the template, hasn’t retired it, and enough is free |
| `PROBLEM` | The deployment would fail |
| `UNKNOWN` | Azure gave no clear answer. That can be fine or not. In a new subscription it’s normal, because some services aren’t registered yet |
| `OPEN` | Nobody can know it in advance. Azure doesn’t say whether [the database has room](./deploy-to-azure.md#if-azure-has-no-room-for-the-database) |

- **You don’t have to use it.** `azd up` works without this check, and tells you by itself if something is missing. But then some of it already exists.
- **It uses the settings of your azd environment,** if you have one, for example `DIRECTOR_CAPACITY`, `PAINTER_IN_EU` or `HOST_APP`. What an earlier attempt has already created isn’t counted twice.
- **It only needs the role Reader** on the subscription, so a colleague can run it for you. It doesn’t check whether [your roles](#roles) are enough for the deployment.
- **It shows no IDs,** so you can send its output to somebody who helps you.

The facts on the rest of this page come from Microsoft Learn and the model catalog of Azure. We checked them on 29 and 30 December 2026. Availability changes often, so run the check again before a customer demo.

## Models

| What it does | Model | Status | Azure retires it on |
| --- | --- | --- | --- |
| Holds the spoken conversation | [`gpt-live-1.2`](https://learn.microsoft.com/azure/foundry/openai/concepts/gpt-live#supported-models), version 2026-12-18 | Available, in the EU data zone | 22 June 2027 |
| Plans the animated scenes | [`gpt-6.2-sol`](https://learn.microsoft.com/azure/foundry/foundry-models/concepts/models-sold-directly-by-azure), version 2026-11-17 | Available, in the EU data zone | 17 November 2027 |
| Supports safety checks and tools | [`gpt-6-luna`](https://learn.microsoft.com/azure/foundry/foundry-models/concepts/models-sold-directly-by-azure), version 2026-09-22 | Available, in the EU data zone | 11 March 2028 |
| Paints pictures | [`MAI-Image-2.7-Flash`](https://learn.microsoft.com/azure/foundry/foundry-models/how-to/use-foundry-models-mai-image), version 2026-11-02 | **Preview, not in the EU data zone** | **17 February 2027** |

### The two painters

You can choose between two:

|  | The default | [Inside the EU](#keep-the-painter-inside-the-eu) |
| --- | --- | --- |
| Model | `MAI-Image-2.7-Flash` | `MAI-Image-2.6-Flash` |
| Version | 2026-11-02 | 2026-07-31 |
| Status | **Preview** | Available |
| Deployment type | Global Standard, because Azure offers nothing else | Data Zone Standard |
| In the EU data zone | **No** | Yes |
| Azure retires it on | **17 February 2027** | 1 May 2027 |
| Price of a painted picture | 2.3 cents | 5.2 cents |

A preview has no service-level agreement, and Microsoft [doesn’t recommend it for production](https://learn.microsoft.com/azure/foundry/foundry-models/how-to/use-foundry-models-mai-image).

**The default painter has an end date.** From 17 February 2027 on, it doesn’t paint any more, and nobody can deploy it, so `azd up` stops with an error. Then get the newest version of this repository, or take [the painter inside the EU](#keep-the-painter-inside-the-eu). The check above shows the date, too.

## Region

The models are deployed in **Sweden Central**. It’s the only region in Europe that offers all of them: France Central has no painter, and the other nine European regions we checked don’t have the voice.

The app and its database run in Sweden Central, too. If Azure has no room for the database there, [put it in another region in the EU](./deploy-to-azure.md#if-azure-has-no-room-for-the-database).

## Where data is processed

**The voice, the director and the helper work inside the EU. The painter may work anywhere in the world,** unless you choose the other one. The [deployment type](https://learn.microsoft.com/azure/foundry/foundry-models/concepts/deployment-types#data-processing-locations) decides that: *Data Zone Standard* keeps processing in the EU, *Global Standard* may use any region. What is stored stays in the EU with both.

| What is processed | Where, by default | With the painter inside the EU |
| --- | --- | --- |
| Speech, conversation, scenes and checks | In the EU | In the EU |
| Descriptions of pictures, and the pictures painted from them | Anywhere in the world | In the EU |

The painter never gets the voice, the conversation or a photo. It only gets a description, for example “a dragon in rubber boots”. But that can contain what a child has said. It also gets one when nobody has asked for a picture, because the director can order a new shape for a scene.

### Keep the painter inside the EU

This setting takes `MAI-Image-2.6-Flash` instead. Then all four models work inside the EU:

```bash
azd env new demo
azd env set PAINTER_IN_EU true
```

Skip the first line if you already have an environment. Then deploy as usual.

- **It’s older, and costs more than twice as much:** 5.2 instead of 2.3 cents for a picture.
- **You can change your mind.** Set it to `false` or `true` and run `azd up` again. The other painter then stays in your Foundry resource. It costs nothing, but keeps its quota until you delete it there.

### What else leaves Europe

Two more things leave Europe or the Azure compliance boundary, and only if somebody asks for them:

- **A web search** [has other terms](../operate/privacy-and-limits.md#where-the-data-goes) than the models.
- **A real photo** comes from an encyclopedia on the internet. It learns which word was looked up, but nothing about the child.

For children, one switch turns off both, in the parents’ area under **Rules**. It doesn’t turn off painting.

So you can say that speech, conversation and scenes are processed in the EU. Don’t say that about pictures unless you’ve chosen the painter inside the EU, and never say that no data leaves Europe.

The tables on Microsoft Learn don’t list the EU data zone for `gpt-live-1.2` and `MAI-Image-2.6-Flash` yet, but the model catalog of Azure does. The [check](#check-your-subscription) looks there.

## Roles

| To do this | You need |
| --- | --- |
| Create the resources and give the app its roles | Owner on the subscription, or Contributor together with Role Based Access Control Administrator |
| Register the app in Microsoft Entra ID, so that people can sign in | Nothing extra in many tenants. If yours doesn’t let everybody register apps, the role Application Developer |
| Call the models | Foundry User on the Foundry resource. The template gives it to the app and to you |

Owner and Contributor manage a Foundry resource, but [neither can call its models](https://learn.microsoft.com/azure/foundry/concepts/rbac-foundry#permissions-for-each-built-in-role). That’s why the template assigns Foundry User on top.

Company tenants often restrict app registrations. A subscription in a demo tenant of your own saves you that discussion.

## Limits

Quota decides how much of a model you can use, and the EU data zone has its own. The [check](#check-your-subscription) compares what is free with what the template takes:

- **Quota for the voice:** the template takes 1 of `gpt-live-1.2`. There isn’t much of it: our subscription has 3 in the EU. In our test, 1 was enough for two conversations at the same time.
- **Quota for the director:** the template reserves 300,000 tokens a minute for `gpt-6.2-sol`, because the director reads about 14,000 tokens for every decision. If your quota is smaller, choose less, for example with `azd env set DIRECTOR_CAPACITY 200`. In our test, one lively conversation needed 186,000 in its busiest minute. With less, the voice goes on, but some pictures stay out.
- **Quota for the helper:** the template reserves 100,000 tokens a minute for `gpt-6-luna`. In our test, the busiest minute needed 26,000. You can change it with `azd env set HELPER_CAPACITY 50`, for example. Don’t go below 30: if the helper reaches its limit, the app plays answers that came too early, no longer notices when a child calls something off, and skips [the check after every sentence](../concepts/conversation.mdx#checked-before-its-heard).
- **Quota for the painter:** 4 pictures a minute, because a new shape can take up to three attempts. You can change it with `azd env set PAINTER_CAPACITY 2`, for example. With less, some pictures fail. Each painter has its own quota: our subscription gets 12 for `MAI-Image-2.7-Flash`, and 12 for `MAI-Image-2.6-Flash` in the EU. Learn [doesn’t list version 2.7 yet](https://learn.microsoft.com/azure/foundry/foundry-models/how-to/use-foundry-models-mai-image#api-quotas-and-limits). For version 2.6 it’s 6 in tier 1, and none without a tier.
- **Conversations:** GPT-Live limits how many sessions a subscription can run [at the same time](https://learn.microsoft.com/azure/foundry/openai/quotas-limits#gpt-live-concurrent-session-limits). The limit is 10 without a tier and 25 in tier 1.
- **Room for the app:** one instance of the size B2 in App Service. Some subscriptions have none in some regions.

If something is missing, ask for more:

- **For a model,** in the [Foundry portal](https://ai.azure.com) under **Manage** > **Quota**. Without a project there, use [this form](https://aka.ms/oai/stuquotarequest). Free subscriptions can’t ask, and [nobody can promise](https://learn.microsoft.com/azure/foundry/openai/how-to/quota#request-more-quota) that you’ll get it.
- **For the app,** in the Azure portal under **Quotas** > **App Service**.

Often some quota is only blocked. Delete deployments that nobody needs. If somebody has deleted a whole Foundry resource without purging it, its quota stays blocked [for 48 hours](https://learn.microsoft.com/azure/foundry/openai/how-to/quota#resource-deletion).

## Costs

- **A conversation** costs about 10 euro cents a minute, with everything that belongs to it. GPT-Live is billed for [the whole session](https://learn.microsoft.com/azure/foundry/openai/concepts/gpt-live#cost-model), also while nobody speaks.
- **Hosting** costs about 1.50 euros a day, until you remove it.

These are estimates from the public price list. [Sessions and costs](../operate/sessions-and-costs.md) shows how they’re made and how you follow them.

## Before a customer demo

1. [Check your subscription](#check-your-subscription) again.
2. Hold one full test conversation in the setup you'll use for the demo, hosted or on your own computer. That tests the roles, the deployments and the limits together.
