---
title: Troubleshooting
description: What to do when the deployment stops, nobody can sign in, the voice stays silent or no pictures appear.
---

Almost everything can be repeated without harm. When in doubt, run `azd up` again.

## While you deploy

| What you see | Reason | What to do |
| --- | --- | --- |
| `InsufficientQuota` or “quota” in the message | Your subscription has no free quota for a model. [The check](../getting-started/azure-prerequisites.md#check-your-subscription) shows which one | For `gpt-6.2-sol`, take less: `azd env set DIRECTOR_CAPACITY 200`. For `gpt-6-luna`, it’s `HELPER_CAPACITY`, and at least 30. For the painter, it’s `PAINTER_CAPACITY`, or you take [the one inside the EU](../getting-started/azure-prerequisites.md#keep-the-painter-inside-the-eu), which has its own quota. Otherwise [ask for more](../getting-started/azure-prerequisites.md#limits), or delete deployments that nobody needs. Then run `azd up` again |
| `RegionalAllocationFailed` or `SkuNotAvailable` | Azure has no free capacity for the database in this region, or doesn’t offer it to your subscription there | [Put only the database](../getting-started/deploy-to-azure.md#if-azure-has-no-room-for-the-database) in another region in the EU |
| `SubscriptionIsOverQuotaForSku` and “App Service instances” | Your subscription may not run an app of this size in this region | In the Azure portal, open **Quotas** > **App Service** and ask for one B2 instance in Sweden Central. Or [create only the models](../getting-started/deploy-to-azure.md#create-only-the-models) and run the app on your own computer |
| A **warning** about quota, although the models already exist | `azd` compares with what is still free, and doesn’t count what this environment already has | Go on. The deployment works |
| A **warning** that role assignments “were not verified” | `azd` can’t check them in advance | Go on. If a role is really missing, the deployment says `AuthorizationFailed` |
| `ServerIsBusy` | You interrupted an earlier run, and Azure is still creating the database | Wait five minutes, then run `azd up` again |
| The message names `MAI-Image-2.7-Flash` and says that it’s deprecated, retired or not available | It’s a preview, and Azure retires this version on 17 February 2027 | Get the newest version of this repository, or take [the painter inside the EU](../getting-started/azure-prerequisites.md#keep-the-painter-inside-the-eu). Then run `azd up` again |
| A model isn’t supported in the region | Azure doesn’t offer it to your subscription | Try another subscription. [The check](../getting-started/azure-prerequisites.md#check-your-subscription) shows what yours gets |
| `Insufficient privileges` or `Authorization_RequestDenied` | You may not register apps in this tenant | Ask for the role Application Developer, or use a demo tenant |
| `AuthorizationFailed` with “roleAssignments” | You may create resources, but not assign roles | Ask for Owner, or for Role Based Access Control Administrator in addition to Contributor |
| A person from `ALLOWED_USERS` isn’t found | The name isn’t exactly the sign-in name, or the person isn’t in this tenant | Look the person up in the Microsoft Entra admin center and copy **User principal name** |
| “uniqueName already exists” | The app registration was deleted, but is still in the recycle bin | Restore it in the Microsoft Entra admin center under **App registrations** > **Deleted applications**, then run `azd up` again |
| The Foundry name is taken | A deleted resource reserves its name for 48 hours | Always remove everything with `azd down --purge`. Now, [purge the old resource](https://learn.microsoft.com/azure/ai-services/recover-purge-resources) |
| `azd` is too old | The template needs version 1.33 | Update `azd` |
| Anything else, or the connection was lost | | Run `azd up` again |

## When you open the app

| What you see | Reason | What to do |
| --- | --- | --- |
| Error 403 or “You do not have permission to view this directory or page” | The account isn’t on the list | [Let the person in](../getting-started/deploy-to-azure.md#let-other-people-in), or sign in with the other account in a private window |
| “Need admin approval” | In this tenant, people can’t agree to an app themselves | An administrator opens the app registration “Kids GPT Live showcase” and grants consent |
| A placeholder page from Microsoft, or an error in the first minutes | The app hasn’t been deployed yet, or is still starting, which takes about a minute | Wait a few minutes. If it stays like this, run `azd deploy`. If that doesn’t help, the [log](#read-the-log) says why |
| `localhost` refuses the connection | The app isn’t running | Read the last lines in its window. If a setting is missing, the message says which one |

## When you talk

The app shows these messages in the language of your browser, or in the one that is set in the parents’ area under **Rules**.

| What you notice | Reason | What to do |
| --- | --- | --- |
| “I’m not allowed to use the microphone” | The browser blocks it | Choose the icon in front of the address, allow the microphone and reload the page |
| “I can’t start the sound” | The browser can’t use the microphone or its audio. Often another program has it, such as a video call | Leave the call or close the program, then reload the page |
| “I can’t find a microphone” during a conversation | The microphone was unplugged or switched off | Connect it and touch the drop again |
| “I can’t reach the internet right now” | GPT-Live can’t be reached. The [log](#read-the-log) says why | `Nobody is signed in to Azure`: run `azd auth login` and start the app again. `HTTP 401` or `403`: you’re signed in to the wrong tenant, or the role isn’t effective yet, which can take a few minutes. `HTTP 429`: too many conversations at the same time |
| The assistant interrupts itself | It hears its own voice | Turn the loudspeaker down, move the microphone away from it, or use a headset |
| It answers people who talk to each other | It hears the whole room | Move closer to the microphone, or use a headset |
| The voice has gaps | The network is slow | Use a cable or another network. The app adapts after the first gap |
| “Oops! My minder has just stopped me”, although the question was harmless | The filter in Foundry only sees words, not what they mean | Ask in other words. If it happens often, the models still have the default filter: run `azd provision`, which sets [the filter of this template](../concepts/conversation.mdx#the-filter-in-foundry), and wait half an hour until it’s effective everywhere |
| “We have talked enough for today” | The daily limit is used up | In the parents’ area, choose **No limit today** or set a higher one |

## When the picture is missing

| What you notice | Reason | What to do |
| --- | --- | --- |
| Only the drop, but the voice works | The director found nothing to show, or it’s slow | Ask for something that can be shown, such as “How does a fish breathe?”. If nothing ever appears, look for errors in the step **scene** in the [workbook](./sessions-and-costs.md) |
| In the first hour after `azd up`, a picture or an answer is missing now and then. The error is `AccountNotFound` or `DeploymentNotFound` (HTTP 404) | Some of Azure’s servers don’t know the new models yet. We saw this after removing an environment and deploying it again with the same name | Wait. The app asks up to five servers one after the other, so this gets rare quickly. In our test, 11 of 12 servers knew the models after 45 minutes |
| “I can’t show that picture right now” | The browser couldn’t load it, for example because the network was gone for a moment | Ask for it again |
| Changes come late | The voice used other words, or people talk in another language than the app | That’s how it’s meant to be: what was never said appears after the answer |
| “I can’t draw myself here” | The browser can’t use the graphics chip | Turn on hardware acceleration in the settings of the browser, or use another device |
| The movement isn’t smooth | The device is slow, or saves energy | Plug it in and close other tabs. The app lowers its resolution by itself |

## Read the log

On your own computer, the log is in the window of the app.

In Azure, open the web app in the Azure portal and choose **Log stream**. If nothing appears there, turn on **App Service logs** > **File System** first.

If the app doesn’t even start, App Service keeps the messages of the last start by itself. This downloads them. They are in the folder `LogFiles/StartupLogs`:

```bash
az webapp log download --name <web app> --resource-group <resource group>
```

The log can contain words from a conversation. Read it before you pass it on, and turn it off again afterwards.

## When the workbook stays empty

New data takes a few minutes. If a local app doesn’t show up, `APPLICATIONINSIGHTS_CONNECTION_STRING` wasn’t set when it started. After the first deployment, it can take a few minutes until the app may send anything.
