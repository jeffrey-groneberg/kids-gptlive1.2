package de.jeffrey_groneberg.kidsgptlive.service.impl;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;

import de.jeffrey_groneberg.kidsgptlive.dao.MessageDao;
import de.jeffrey_groneberg.kidsgptlive.dao.ParentNoteDao;
import de.jeffrey_groneberg.kidsgptlive.dao.PictureDao;
import de.jeffrey_groneberg.kidsgptlive.dao.PictureFileDao;
import de.jeffrey_groneberg.kidsgptlive.dao.ProfileDao;
import de.jeffrey_groneberg.kidsgptlive.dao.TalkDao;
import de.jeffrey_groneberg.kidsgptlive.model.Concern;
import de.jeffrey_groneberg.kidsgptlive.model.Message;
import de.jeffrey_groneberg.kidsgptlive.model.ParentNote;
import de.jeffrey_groneberg.kidsgptlive.model.Picture;
import de.jeffrey_groneberg.kidsgptlive.model.PictureFile;
import de.jeffrey_groneberg.kidsgptlive.model.PictureKind;
import de.jeffrey_groneberg.kidsgptlive.model.Speaker;
import de.jeffrey_groneberg.kidsgptlive.model.Talk;
import de.jeffrey_groneberg.kidsgptlive.model.Text;
import de.jeffrey_groneberg.kidsgptlive.service.HistoryService;
import de.jeffrey_groneberg.kidsgptlive.service.NotFoundException;
import de.jeffrey_groneberg.kidsgptlive.service.SettingsService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
class HistoryServiceImpl implements HistoryService {
    private static final Logger log = LoggerFactory.getLogger(HistoryServiceImpl.class);

    private final ProfileDao profiles;
    private final TalkDao talks;
    private final MessageDao messages;
    private final PictureDao pictures;
    private final PictureFileDao files;
    private final ParentNoteDao notes;
    private final SettingsService settings;
    private final Clock clock;

    HistoryServiceImpl(ProfileDao profiles, TalkDao talks, MessageDao messages, PictureDao pictures,
                       PictureFileDao files, ParentNoteDao notes, SettingsService settings, Clock clock) {
        this.profiles = profiles;
        this.talks = talks;
        this.messages = messages;
        this.pictures = pictures;
        this.files = files;
        this.notes = notes;
        this.settings = settings;
        this.clock = clock;
    }

    @Override
    public Talk startTalk(String profileId, String title) {
        return talks.save(new Talk(profiles.getReferenceById(profileId), title, clock.instant()));
    }

    @Override
    @Transactional(readOnly = true)
    public Talk talk(String talkId) {
        return talks.findWithProfile(talkId)
                .orElseThrow(() -> new NotFoundException(Text.TALK_IS_GONE));
    }

    @Override
    @Transactional(readOnly = true)
    public List<Talk> talksOf(String profileId) {
        return talks.findSpokenTalks(profileId, Limit.of(60));
    }

    @Override
    @Transactional(readOnly = true)
    public List<Message> messagesOf(String talkId) {
        return messages.findByTalkIdOrderByCreatedAtAscIdAsc(talkId);
    }

    @Override
    public void describe(String talkId, String title, String summary, String shapeId) {
        talk(talkId).describe(title, summary, shapeId);
    }

    @Override
    public void addMessage(String talkId, Speaker speaker, String text, Instant at) {
        Talk talk = talk(talkId);
        messages.save(new Message(talk, speaker, text, null, at));
        talk.touch(clock.instant());
    }

    @Override
    public Picture addPicture(String talkId, PictureKind kind, String title, byte[] file) {
        Talk talk = talk(talkId);
        Picture picture = pictures.save(new Picture(talk, kind, title, clock.instant()));
        files.save(new PictureFile(picture.getId(), file));
        Speaker speaker = kind == PictureKind.PHOTO ? Speaker.PERSON : Speaker.ASSISTANT;
        messages.save(new Message(talk, speaker, title, picture, clock.instant()));
        talk.touch(clock.instant());
        return picture;
    }

    @Override
    @Transactional(readOnly = true)
    public Picture picture(String pictureId) {
        return pictures.findWithProfile(pictureId)
                .orElseThrow(() -> new NotFoundException(Text.PICTURE_IS_GONE));
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] pictureFile(String pictureId) {
        return files.findById(pictureId).map(PictureFile::getContent)
                .orElseThrow(() -> new NotFoundException(Text.PICTURE_IS_GONE));
    }

    @Override
    @Transactional(readOnly = true)
    public List<Picture> paintingsOf(String profileId) {
        return pictures.findByTalkProfileIdAndKindOrderByCreatedAtDesc(profileId, PictureKind.PAINTED, Limit.of(120));
    }

    @Override
    public void removeTalk(String talkId) {
        // The database deletes its messages and pictures as well.
        talks.deleteById(talkId);
    }

    @Override
    public void addNote(String profileId, Concern concern, String detail) {
        notes.save(new ParentNote(profiles.getReferenceById(profileId), concern, detail, clock.instant()));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ParentNote> notes() {
        return notes.findNewest(Limit.of(100));
    }

    /** Every night: deletes what is older than the parents want, and talks in which nothing was said. */
    @Scheduled(cron = "0 30 3 * * *")
    void cleanUp() {
        Instant oldest = clock.instant().minus(Duration.ofDays(settings.current().keepDays()));
        List<String> old = Stream.concat(talks.findByUpdatedAtBefore(oldest).stream(),
                        talks.findEmptyTalksBefore(clock.instant().minus(Duration.ofDays(1))).stream())
                .map(Talk::getId).distinct().toList();
        old.forEach(this::removeTalk);
        notes.deleteByCreatedAtBefore(oldest);
        log.info("{} old talks removed", old.size());
    }
}
