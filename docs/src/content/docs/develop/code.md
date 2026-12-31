---
title: Find your way around the code
description: How the repository is organized, which rules the tests enforce, and where to change the voice, the models or the language.
---

There are two parts: a Java program and the page it serves. Both end up in one file and one container.

```text
app/          The program: Java 21 and Spring Boot
web/          The page: TypeScript, React and WebGL 2
tests/app/    Tests of the program, a Maven module of their own
tests/page/   Tests of the page
tests/infra/  Tests of the check before a deployment
evals/        Simulated children who talk with the app, judged by a model
infra/azure/  Everything in Azure, in Bicep
infra/        The check before a deployment
docs/         This guide
```

## How the program is built

Dependencies point inward. The services in the middle know neither Azure nor the web nor the database.

| Package | What it does | Used by |
| --- | --- | --- |
| `rest` | Talks to the page: a small API and one WebSocket | nobody |
| `service` | Everything that makes up the app: the conversation, the scenes, the checks | `rest`, `client` |
| `service.port` | Interfaces for what the services need, for example `VoiceModel` | `service`, `client` |
| `client` | Fulfils these interfaces with GPT-Live, the Copilot SDK, Content Safety and so on | nobody |
| `dao` | Reads and writes the database | `service` |
| `telemetry` | Turns a conversation into a trace. Accepts numbers and names, but no text | `service`, `client` |
| `config` | The settings | `service`, `client` |
| `model` | The words of the subject, such as profile, talk and concern | everybody |

So you can replace a model or a service without touching the conversation. Write a new class in `client` that implements the interface.

`ArchitectureTest` checks these rules with [ArchUnit](https://www.archunit.org) in every build. For example, a build fails if a service calls Azure directly, if packages need each other in a circle, or if anything outside of `telemetry` writes into a trace.

## Where to change what

| You want to change | Look at |
| --- | --- |
| How the assistant talks, and its character | `Instructions` for the voice, `AgeGroup` for each age |
| What the family reads or hears word for word | `Text` for the server, `texts.ts` for the page, `resources/clips` for the recorded sentences |
| What the director shows, and how | `Script`, with its rules and examples |
| What a scene can contain | `Grammar`, and `web/src/scene` for drawing it |
| The finished shapes | `shapes.json`, see [Add shapes to the library](./shapes.mdx) |
| The tables of the database | `db/migration`. Add a new file, such as `V3__colors.sql`, and never change an old one |
| What the agent can do | `TalkActions` and `CopilotTalkAgent` |
| How strict the checks are | `SafetyServiceImpl` |
| Voice, models, prices, waiting times | `application.yaml`, or [environment variables](../getting-started/run-locally.mdx#settings) |
| Colors and layout of the page | `web/src/styles.css` |
| Region, size, access | `infra/azure`. [The check](../getting-started/azure-prerequisites.md#check-your-subscription) reads the same files, so it follows by itself |

### Add a language

The models get their instructions in English, and one word in them says which language they should speak and write. So you don’t translate any instructions, only what people read or hear:

1. **On the server,** add the language to `Language`. Java then doesn’t compile until every text has it, in `Text` and `Objection`, and until there is an encyclopedia for real photos.
2. **On the page,** add it to `Language` in `api.ts`. TypeScript then asks for the texts in `texts.ts`. In `scene/words.ts` you decide how two forms of a word are compared.
3. **For serious moments,** copy `resources/clips/en/clips.json` into a new folder and translate it. Check the phone numbers. This records the sentences with the voice of the assistant:

   ```bash
   FOUNDRY_RESOURCE=<name> ./mvnw -pl app spring-boot:run -Dspring-boot.run.profiles=record-clips
   ```

4. **For the time without any model,** add the clearest cries for help to `WorryWords`.

## Build and test

```bash
npm --prefix web ci && npm --prefix web run build   # the page
./mvnw verify                                       # the program and all its tests
npm --prefix tests/page test                        # the tests of the page
node --test tests/infra/check.test.mjs              # the tests of the check before a deployment
```

No test calls a model or anything else in Azure, so they run without a subscription and cost nothing. They cover, for example, that no unchecked sound leaves the speech gate, that a scene survives any mistake of the director, that no spoken word gets into a trace, and that the packaged app starts.

Two groups need something on your computer:

- **PostgreSQL:** the tests of the database run with SQLite, and once more with PostgreSQL if Docker is there.
- **A browser:** the tests of the page open it in Microsoft Edge. With `BROWSER=chrome` they take Chrome.

How good the answers and pictures are is another question, and tests can’t answer it. [Tests and evals](./tests-and-evals.mdx) explains the difference.

While you work on the page, `npm --prefix web run dev` shows every change at once under `http://localhost:5180`. The app has to run at the same time.

To preview your changes to this guide, use `npm --prefix docs ci` and `npm --prefix docs run dev`. The build fails if a link inside the guide leads nowhere.

## Keep it up to date

GitHub runs all tests after every push and for every pull request, see the workflow **Build**. Once a month, Dependabot suggests newer versions as pull requests. Merge one when its tests are green. The Azure starter only accepts [certain versions of Spring Boot](https://aka.ms/spring/versions), so these two come in one pull request.

## Publish this guide

After every change to `docs` on `main`, the workflow **Publish the guide** puts it on GitHub Pages: [jeffrey-groneberg.github.io/kids-gptlive1.2](https://jeffrey-groneberg.github.io/kids-gptlive1.2/). You can also start it by hand under **Actions**. It doesn’t touch Azure.

The guide and the repository are public. Keep personal details, subscription IDs and private addresses out of both.
