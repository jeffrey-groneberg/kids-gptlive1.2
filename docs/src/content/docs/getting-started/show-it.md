---
title: Show it to a customer
description: How to prepare, a demo of about ten minutes with questions that work well, and honest answers to what people ask.
---

The app follows the language of your browser: English, or German if that comes first. You can choose one for everybody in the parents’ area, under **Rules**.

## Prepare

- [ ] Deploy at least a day before. In the first hour, [an answer or a picture can be missing](../operate/troubleshooting.md#when-the-picture-is-missing).
- [ ] Hold a complete conversation the day before, in the same setup and with the same loudspeaker.
- [ ] Start a conversation a few minutes before your demo. The first one after a start takes longer.
- [ ] Use a quiet room. A headset works anywhere. With an open microphone, stand close to it.
- [ ] Use a current version of Chrome or Edge, and show the page on the whole screen.
- [ ] Open the [workbook with sessions and costs](../operate/sessions-and-costs.md) in a second tab.
- [ ] Open `docs/public/demo.mp4` from your local copy, not a browser tab that still needs the network. The [recorded tour](/kids-gptlive1.2/demo.mp4) is a 37-second silent, scripted example using the app’s renderer.

Play the child yourself. For a demo, nobody should have a real child talk to it.

## A one-minute rehearsal

1. Open the app in the browser and account you’ll use on stage. Select the drop with a tap or with **Tab** and **Enter**. Allow the microphone. The conversation starts only after the browser has opened the microphone and loaded the audio code.
2. Ask the first question below. Check that you hear the reply, see the words and get a scene. If the room echoes, use a headset. If a step fails, see [Troubleshooting](../operate/troubleshooting.md#when-you-talk).
3. Choose **Done** and check that the microphone turns off. Start again to make sure a second conversation works. End it before switching to the slides or the recorded tour.

If the live demo fails, play the local video and narrate the two tracks: “The voice can start answering while the director is still planning. The director sends instructions, not video. The browser draws the liquid and uses spoken words as cues.” Pause on the butterfly to show how the tracks line up. Make it clear this is a recording, not a live answer.

## The demo

Activate the drop and wait for the greeting. These are things to look for, not guaranteed answers.

| Say | In German | Point out |
| --- | --- | --- |
| “What does a caterpillar turn into?” | „Was wird aus einer Raupe?“ | The voice doesn’t wait for the picture. The change comes on the word |
| “Is a blue whale bigger than a bus?” | „Ist ein Blauwal größer als ein Bus?“ | The browser draws the lengths the director supplies to scale. The model can still get a length wrong |
| “Why are there day and night?” | „Warum gibt es Tag und Nacht?“ | The light really comes from the sun in the scene |
| In the middle of the answer: “Stop! How does a fish breathe?” | „Stopp! Wie atmet ein Fisch?“ | Listen for the interruption and watch the change of subject. If the voice misses “stop”, tap the drop to interrupt it |
| “Paint me a dragon in rubber boots.” | „Mal mir einen Drachen mit Gummistiefeln.“ | It takes about 15 seconds, and you can go on talking |
| “What will the weather be like tomorrow?” | „Wie wird morgen das Wetter?“ | The voice hands the question over and says something in the meantime. The source appears as a link |

Then let your audience ask something. This is the most convincing part, because nobody could have prepared the answer. The first three questions are similar to examples in the director’s instructions, so say so if somebody asks.

Finish with **Done** at the bottom. In the workbook, choose your session and show what happened behind the scenes and what it cost. It takes a few minutes until everything has arrived.

## What else you can show

- **Show me something:** choose the button with this name during a conversation and hold a worksheet or a toy in front of the camera. If the camera is unavailable, the hosted app offers a QR code for a phone. Sign in on the phone too. A phone can’t reach your laptop’s `localhost`, so local demos need a camera on that computer.
- **The parents’ area:** the button at the top right. Choose a PIN, then create profiles for different ages, set a daily limit or read past conversations. With another age the same question gets another answer.

## Questions you’ll hear

**Why two models?** One holds the conversation, the other one directs the picture, and neither waits for the other. [The short version for customers](../concepts/two-models.mdx#in-one-minute-for-your-customer)

**Is this a product?** No. It’s a showcase with source code, and it comes without support.

**Is it safe for children?** It has several checks, and they lower the risk. Nobody can promise that nothing unsuitable gets through. [What the checks can and can’t do](../operate/privacy-and-limits.md)

**Is it processed in the EU?** The voice, the director and the helper: yes. The painter only if you’ve [chosen the one inside the EU](./azure-prerequisites.md#keep-the-painter-inside-the-eu), so decide that before the demo. A web search and the search for a real photo always leave it. [Where data is processed](./azure-prerequisites.md#where-data-is-processed)

**What does it cost?** About 10 euro cents for each minute of conversation, estimated from the public price list. The workbook shows it for your own session.

**Can we use it for something else than children?** The idea fits wherever somebody explains something: training, museums, service desks. You’d change the instructions for the voice and the director. [Where to change what](../develop/code.md#where-to-change-what)
