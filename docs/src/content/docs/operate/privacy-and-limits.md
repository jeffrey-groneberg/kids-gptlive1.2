---
title: Privacy and limits
description: Where voices, words and pictures go, how long they stay, and what this showcase can't promise.
---

:::caution
This is a showcase for adults who demonstrate a technology. It hasn’t been reviewed for use with real children. If you want to build something for children from it, plan that review as a project of its own.
:::

## Where the data goes

| What | Where it goes | How long it stays |
| --- | --- | --- |
| Voices | Through the app to GPT-Live-1.2 in your Foundry resource | The app never stores sound |
| The conversation in words | In the app’s database. The director, the helper and the text check in your Foundry resource read it | 30 days, or as long as you choose in the parents’ area. You can also delete it there at once. In Azure, a backup keeps it for up to seven days more |
| Photos and painted pictures | In the same database. The helper and the picture check read them | The same |
| Questions for the web, and the time zone | To the web search tool of Foundry | See the note below |
| Topics for real photos | One word goes to simple.wikipedia.org, or to klexikon.zum.de for German | The app keeps the last 30 photos in memory |
| Times, tokens, costs, session IDs | Application Insights | 30 days |
| Who has signed in and when | Log Analytics | 30 days |

What people say never gets into Azure Monitor. The app’s own log isn’t sent there either, because an error message could contain a sentence.

**What Foundry does with it:** Microsoft doesn’t use your prompts and answers to train the base models. A part of them can be stored for a while to detect abuse. [Data, privacy, and security in Foundry](https://learn.microsoft.com/azure/foundry/responsible-ai/openai/data-privacy) has the details.

**Where it’s processed:** the voice, the director and the helper work inside the EU. The painter may work anywhere in the world, unless you [keep it inside the EU](../getting-started/azure-prerequisites.md#keep-the-painter-inside-the-eu). It only gets the description of a picture. A web search and the search for a real photo leave the EU, too. [More about this](../getting-started/azure-prerequisites.md#where-data-is-processed)

**Web search leaves this frame.** With this tool, data [might be sent outside the Azure compliance boundary](https://learn.microsoft.com/azure/foundry/openai/how-to/web-search), and other terms apply. Turn it off in the parents’ area, under **Rules**, if you don’t want that. This also turns off the search for real photos, and covers the children’s profiles. An adult’s profile can always search.

## What the checks can’t do

The app checks speech before it’s heard and pictures before they’re shown. It understands some worries and answers them carefully. All of this lowers a risk. None of it removes it.

- **Checks make mistakes** in both directions. Something unsuitable can pass, and something harmless can be stopped.
- **One filter is less strict than the default.** For violence and sexual content, the filter in Foundry only blocks clear cases, and the app judges the rest. [The reason](../concepts/conversation.mdx#the-filter-in-foundry) is that the default also stops harmless questions.
- **The most thorough check runs along with the answer.** For a sentence that only sounds harmless, the voice can stop when its first words have already been heard.
- **Facts can be wrong.** The voice and the director know a lot, but not everything. A scene can be convincing and still show something incorrectly.
- **It doesn’t recognize who is speaking.** The age comes from the chosen profile and not from the voice.
- **It’s no help in an emergency.** A recorded sentence and a note for the parents replace nobody.

## What else to know

- **One model is a preview.** `MAI-Image-2.7-Flash` has no service-level agreement, and Azure retires this version [on 17 February 2027](../getting-started/azure-prerequisites.md#models). [The painter inside the EU](../getting-started/azure-prerequisites.md#keep-the-painter-inside-the-eu) isn’t a preview.
- **Only one instance.** Running conversations live in the memory of the app. For many people at the same time it would need a different architecture.
- **Two languages.** The page, the fixed sentences and the rules for cue words exist in English and German. People can also talk in another language, but the page stays as it is, and changes in a picture can come late.
- **No phone number for every country.** In English, the fixed sentences name the emergency numbers 112 and 911, but no helpline for children, because each country has its own.
- **No support.** The code is here to learn from and to build on. Nobody maintains it as a product.

## What you can say in a demo

- “Speech is checked before you hear it.” That’s true, and you can show it in the code.
- “The checks lower the risk.” Not: “It’s safe for children.”
- “Speech, conversation and scenes are processed in the EU, and nobody needs a key.” Not: “No data ever leaves Europe.” For pictures, it depends on the painter you’ve chosen.
- “This shows what is possible.” Not: “You can use it like this tomorrow.”
