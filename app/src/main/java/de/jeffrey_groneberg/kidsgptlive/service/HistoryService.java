package de.jeffrey_groneberg.kidsgptlive.service;

import java.time.Instant;
import java.util.List;

import de.jeffrey_groneberg.kidsgptlive.model.Concern;
import de.jeffrey_groneberg.kidsgptlive.model.Message;
import de.jeffrey_groneberg.kidsgptlive.model.ParentNote;
import de.jeffrey_groneberg.kidsgptlive.model.Picture;
import de.jeffrey_groneberg.kidsgptlive.model.PictureKind;
import de.jeffrey_groneberg.kidsgptlive.model.Speaker;
import de.jeffrey_groneberg.kidsgptlive.model.Talk;

/** Everything that is remembered: talks with their messages and pictures, and the notes for the parents. */
public interface HistoryService {
    /** @param title for the time until a model has found a better one */
    Talk startTalk(String profileId, String title);

    /** @throws NotFoundException when there is no such talk */
    Talk talk(String talkId);

    /** The talks of a person, newest first, without those in which nothing was said. */
    List<Talk> talksOf(String profileId);

    List<Message> messagesOf(String talkId);

    void describe(String talkId, String title, String summary, String shapeId);

    void addMessage(String talkId, Speaker speaker, String text, Instant at);

    /** Keeps a picture and adds it to the talk as a message. */
    Picture addPicture(String talkId, PictureKind kind, String title, byte[] file);

    Picture picture(String pictureId);

    byte[] pictureFile(String pictureId);

    /** The pictures that were painted for a person, newest first. */
    List<Picture> paintingsOf(String profileId);

    void removeTalk(String talkId);

    void addNote(String profileId, Concern concern, String detail);

    List<ParentNote> notes();
}
