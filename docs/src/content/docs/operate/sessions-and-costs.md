---
title: Sessions and costs
description: Follow a conversation from the first word to the last model call in Azure Monitor, and see what it cost.
---

Every conversation is one trace in Azure Monitor. It contains each question, each call to a model, how long it took and what it probably cost. **What people say is never in there**, only times, tokens, costs and names of models.

## Open the workbook

This command shows its address:

```bash
azd env get-value WORKBOOK_URL
```

In the Azure portal you also find it in Application Insights under **Workbooks**, as “Kids GPT Live: sessions and costs”.

| Part | What it answers |
| --- | --- |
| **Sessions** | When, how long, how many questions, and how much for the voice, the scenes and everything else? |
| **The chosen session: its questions** | How long did people wait for the first sound and the first picture? |
| **The chosen session: every call** | Which model did what, how long did it take, and how many tokens did it need? |
| **Costs by step** and **by model** | Where does the money go over time? |

Choose a row in **Sessions** to fill the two parts below it. New data takes a few minutes to arrive.

## Find one particular conversation

Each conversation has a session ID. In the app, open the parents’ area, choose a conversation under **Read conversations**. The ID is at its end, after **Session in Azure Monitor**.

In Application Insights, choose **Search**, paste the ID and open the result **session**. You see everything on one timeline:

```text
session
├─ voice                              gpt-live-1.2, from beginning to end
├─ greeting
├─ question                           from the first word to the last call it led to
│  ├─ checks                          is it fit to be heard?
│  ├─ questions to the small model    what was meant?
│  ├─ scene                           gpt-6.2-sol writes the script
│  └─ agent                           only if the voice has handed something over
│     └─ tool search_web
├─ question
└─ closing                            the conversation gets a title
```

You can see here that the two models really work at the same time: the voice is one long bar, and the scenes run below it.

The traces use OpenTelemetry and its names for generative AI. So the view **Agents (preview)** in Application Insights understands them as well.

## What a conversation costs

As a rule of thumb, **a minute costs about 10 euro cents** with everything that belongs to it. We measured that in lively conversations. With a painted picture and two web searches it was 12 cents. About half of the money goes to the voice, because GPT-Live is billed for every second, also while nobody speaks. The rest goes mostly to checks and scenes, and grows with every sentence.

The app calculates with these prices, without tax:

| What | Price |
| --- | --- |
| `gpt-live-1.2` | 3.28 euros for an hour |
| `gpt-6.2-sol` | 2.19 euros for a million tokens read, 10.94 euros written |
| `gpt-6-luna` | 0.11 euros for a million tokens read, 0.55 euros written |
| `MAI-Image-2.7-Flash` | 2.3 cents for a painted picture, 1.5 cents for a new shape |
| `MAI-Image-2.6-Flash`, [inside the EU](../getting-started/azure-prerequisites.md#keep-the-painter-inside-the-eu) | 5.2 cents for a painted picture, 3.3 cents for a new shape |
| Text check | 0.03 cents for up to 1,000 characters |
| Picture check | 0.07 cents |
| Web search | 1.3 cents, plus tokens |

They come from the Azure price list for Sweden Central on 29 and 30 December 2026: Global Standard for `MAI-Image-2.7-Flash`, and Data Zone Standard for all other models. The list also has a lower standby price for GPT-Live, but doesn’t say when it applies, so the app always uses the higher one. If prices change, adjust them under `assist.prices` in `application.yaml`.

:::note
These are estimates. What counts is your invoice. In Cost Management, the real costs appear [8 to 24 hours later](https://learn.microsoft.com/azure/cost-management-billing/costs/understand-cost-mgt-data), with pay-as-you-go after up to 72 hours.
:::

**Hosting** comes on top, about 1.50 euros a day: 0.80 euros for App Service (B2), 0.55 euros for PostgreSQL (B1ms with 32 GB) and 0.15 euros for the registry. Monitoring is negligible for a demo, and it’s limited to 1 GB a day.

## Keep the costs under control

- **End a conversation** with **Done** when you pause. After 45 seconds of silence it also ends by itself.
- **Set a daily limit** in the parents’ area, with **Limit per day for the whole family**. It applies to everybody who uses this installation. In the hosted app, a day begins at midnight in Berlin, unless the setting `TZ` of the web app names another time zone. It only stops the app, not your Azure subscription.
- **Set a budget** with an alert for the [subscription or resource group](https://learn.microsoft.com/azure/cost-management-billing/costs/tutorial-acm-create-budgets).
- **Remove everything** with `azd down --purge` after the demo.

## Ask your own questions

In Application Insights, choose **Logs**. This query lists the ten most expensive sessions of the last week:

```kusto
dependencies
| where timestamp > ago(7d) and isnotempty(session_Id)
| extend Cents = todouble(customDimensions["assist.cost_cents"])
| summarize Started = min(timestamp), Cents = round(sum(Cents), 1) by session_Id
| top 10 by Cents
```

Only calls to models and services carry a cost, so adding them up counts nothing twice.
