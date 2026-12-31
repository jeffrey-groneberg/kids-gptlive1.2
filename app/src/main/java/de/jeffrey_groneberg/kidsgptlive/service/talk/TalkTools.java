package de.jeffrey_groneberg.kidsgptlive.service.talk;

import java.time.Clock;
import java.util.concurrent.ScheduledExecutorService;

import de.jeffrey_groneberg.kidsgptlive.config.AssistProperties;
import de.jeffrey_groneberg.kidsgptlive.service.HistoryService;
import de.jeffrey_groneberg.kidsgptlive.service.SafetyService;
import de.jeffrey_groneberg.kidsgptlive.service.SceneService;
import de.jeffrey_groneberg.kidsgptlive.service.UsageService;
import de.jeffrey_groneberg.kidsgptlive.service.port.ImageModel;
import de.jeffrey_groneberg.kidsgptlive.service.port.TalkAgent;
import de.jeffrey_groneberg.kidsgptlive.service.port.VoiceModel;
import de.jeffrey_groneberg.kidsgptlive.service.port.WebSearch;
import de.jeffrey_groneberg.kidsgptlive.telemetry.Telemetry;
import org.springframework.stereotype.Component;

/** Everything a {@link RunningTalk} works with. The same tools serve all talks. */
@Component
record TalkTools(VoiceModel voiceModel, Clips clips, ImageModel imageModel, SafetyService safety, SceneService scenes,
                 HistoryService history, TalkAgent agent, WebSearch webSearch, PhotoReader photoReader, PhotoFinder photoFinder, LinkCheck linkCheck,
                 WishReader wishes, Summarizer summarizer, UsageService usage, Telemetry telemetry,
                 AssistProperties properties, ScheduledExecutorService talkClock, Clock clock) {
}
