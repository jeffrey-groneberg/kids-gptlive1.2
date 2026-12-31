# Kids GPT Live

**“Is a blue whale bigger than a bus?”** GPT-Live-1.2 answers aloud as a drop of liquid becomes a whale. On the word *bus*, a yellow bus appears beside it, drawn to scale.

**[Play demo](https://jeffrey-groneberg.github.io/kids-gptlive1.2/demo.mp4)** · [Rehearse](https://jeffrey-groneberg.github.io/kids-gptlive1.2/getting-started/show-it/#a-one-minute-rehearsal) · [Deploy to Azure](https://jeffrey-groneberg.github.io/kids-gptlive1.2/getting-started/deploy-to-azure/)

![Two timelines show speech and animation working in parallel. A drop becomes a whale beside a bus, a caterpillar becomes a butterfly, and day turns to night.](docs/public/demo.gif)

*37 seconds, silent. This scripted demo uses the app’s own renderer. [Offline MP4](docs/public/demo.mp4)*

## Why two models?

Planning a scene can take seconds. The conversation shouldn’t have to wait.

- **GPT-Live-1.2 is the voice.** It listens as it speaks, so you can interrupt.
- **GPT-6.2 Sol is the director.** It reads along and streams stage directions to the browser, which draws the scene. If the director falls behind, the voice keeps going.

**Words are the clock.** In the [caterpillar scene](https://jeffrey-groneberg.github.io/kids-gptlive1.2/concepts/pictures/#one-thing-can-become-another), `"when": ["butterfly"]` tells the browser to start the transformation on that word. [Step through both timelines](https://jeffrey-groneberg.github.io/kids-gptlive1.2/concepts/two-models/).

## Show it to a customer

This demo is for Azure solution engineers. Play the child’s part yourself. The app [hasn’t been reviewed for use by children](https://jeffrey-groneberg.github.io/kids-gptlive1.2/operate/privacy-and-limits/).

1. Ask **“Why are there day and night?”** Point out how the Sun lights just one side of Earth.
2. Interrupt with **“Stop! How does a fish breathe?”** Then invite a new question in English or German.
3. Select **Done**. A few minutes later, open the [Azure Monitor workbook](https://jeffrey-groneberg.github.io/kids-gptlive1.2/operate/sessions-and-costs/). Compare time to first sound and first picture. The trace shows model calls and estimated costs without the spoken text.

## Deploy to Azure

The [Bicep templates](infra/azure/) deploy the Spring Boot and React app to Azure App Service with Microsoft Entra sign-in, managed identity and a private PostgreSQL database.

- **Access:** Check your [deployment roles](https://jeffrey-groneberg.github.io/kids-gptlive1.2/getting-started/azure-prerequisites/#roles) and quota for four Microsoft Foundry models in Sweden Central.
- **Supporting models:** GPT-6 Luna handles checks and tools. MAI-Image-2.7-Flash paints images and creates new shapes.
- **Image processing:** The default painter may process images outside the EU. This preview retires on 17 February 2027. [Choose the EU alternative](https://jeffrey-groneberg.github.io/kids-gptlive1.2/getting-started/azure-prerequisites/#keep-the-painter-inside-the-eu) before deploying if needed.
- **Estimated cost:** €1.50 per day for hosting plus €0.10 per minute of conversation.

Install the [Azure Developer CLI](https://learn.microsoft.com/azure/developer/azure-developer-cli/install-azd) 1.33 or later. No local Docker setup is needed.

From your clone or extracted ZIP, sign in. If you have Node.js 24 or later, run the optional [quota check](https://jeffrey-groneberg.github.io/kids-gptlive1.2/getting-started/azure-prerequisites/#check-your-subscription) too:

```bash
azd auth login
node infra/check.mjs
```

The free, read-only check covers model availability and quota. It can’t confirm your permissions or guarantee database capacity.

Run `azd up` and choose **Sweden Central**. Allow about 15 minutes for the first deployment. Open the endpoint, sign in, select the drop and allow microphone access.

**After the demo**, `azd down --purge` deletes the resource group and purges the Foundry resource. The [Entra app registration remains](https://jeffrey-groneberg.github.io/kids-gptlive1.2/getting-started/deploy-to-azure/#remove-everything).

## Explore the project

[Interactive guide](https://jeffrey-groneberg.github.io/kids-gptlive1.2/) · [Conversation and safety checks](https://jeffrey-groneberg.github.io/kids-gptlive1.2/concepts/conversation/) · [Run locally](https://jeffrey-groneberg.github.io/kids-gptlive1.2/getting-started/run-locally/) · [Troubleshooting](https://jeffrey-groneberg.github.io/kids-gptlive1.2/operate/troubleshooting/)

[Code map](https://jeffrey-groneberg.github.io/kids-gptlive1.2/develop/code/) · [Tests and evals](https://jeffrey-groneberg.github.io/kids-gptlive1.2/develop/tests-and-evals/) · [Guide source](docs/src/content/docs/)

**License:** [MIT](LICENSE). The bundled [Andika](https://software.sil.org/andika/) font uses the [SIL Open Font License](https://openfontlicense.org).
