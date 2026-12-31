package de.jeffrey_groneberg.kidsgptlive.service.talk;

import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import de.jeffrey_groneberg.kidsgptlive.model.Talk;
import de.jeffrey_groneberg.kidsgptlive.model.Text;
import de.jeffrey_groneberg.kidsgptlive.service.HistoryService;
import de.jeffrey_groneberg.kidsgptlive.service.LiveTalk;
import de.jeffrey_groneberg.kidsgptlive.service.LiveTalkService;
import de.jeffrey_groneberg.kidsgptlive.service.NotFoundException;
import de.jeffrey_groneberg.kidsgptlive.service.SettingsService;
import de.jeffrey_groneberg.kidsgptlive.service.TalkScreen;
import org.springframework.stereotype.Service;

@Service
class LiveTalkServiceImpl implements LiveTalkService {
    private final TalkTools tools;
    private final HistoryService history;
    private final SettingsService settings;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, LiveTalk> running = new ConcurrentHashMap<>();

    LiveTalkServiceImpl(TalkTools tools, HistoryService history, SettingsService settings) {
        this.tools = tools;
        this.history = history;
        this.settings = settings;
    }

    @Override
    public Optional<LiveTalk> begin(Visitor visitor, TalkScreen screen) {
        if (tools.usage().budget().isUsedUp()) {
            screen.usedUp(tools.clips().in(visitor.language()).enough().text());
            return Optional.empty();
        }
        Talk talk = history.talk(visitor.talkId() != null ? visitor.talkId()
                : history.startTalk(visitor.profileId(), Text.NEW_TALK.in(visitor.language())).getId());
        if (!talk.getProfile().getId().equals(visitor.profileId())) {
            throw new NotFoundException(Text.TALK_OF_SOMEBODY_ELSE);
        }
        byte[] bytes = new byte[12];
        random.nextBytes(bytes);
        String token = HexFormat.of().formatHex(bytes);
        RunningTalk runningTalk = new RunningTalk(tools, talk, settings.current(), visitor, token, screen, () -> running.remove(token));
        running.put(token, runningTalk);
        runningTalk.start();
        return Optional.of(runningTalk);
    }

    @Override
    public Optional<LiveTalk> byPhotoToken(String token) {
        return Optional.ofNullable(running.get(token));
    }
}
