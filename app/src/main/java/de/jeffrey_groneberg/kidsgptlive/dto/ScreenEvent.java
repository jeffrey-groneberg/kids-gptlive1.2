package de.jeffrey_groneberg.kidsgptlive.dto;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import de.jeffrey_groneberg.kidsgptlive.model.Link;
import de.jeffrey_groneberg.kidsgptlive.model.Speaker;
import de.jeffrey_groneberg.kidsgptlive.model.scene.SceneElement;

/** What the server tells the display during a talk. Sound is sent separately, as binary data. */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({
        @JsonSubTypes.Type(value = ScreenEvent.Ready.class, name = "ready"),
        @JsonSubTypes.Type(value = ScreenEvent.Silence.class, name = "silence"),
        @JsonSubTypes.Type(value = ScreenEvent.Words.class, name = "words"),
        @JsonSubTypes.Type(value = ScreenEvent.Clear.class, name = "clear"),
        @JsonSubTypes.Type(value = ScreenEvent.Begin.class, name = "begin"),
        @JsonSubTypes.Type(value = ScreenEvent.Finish.class, name = "finish"),
        @JsonSubTypes.Type(value = ScreenEvent.Picture.class, name = "picture"),
        @JsonSubTypes.Type(value = ScreenEvent.Photo.class, name = "photo"),
        @JsonSubTypes.Type(value = ScreenEvent.Page.class, name = "page"),
        @JsonSubTypes.Type(value = ScreenEvent.Imagine.class, name = "imagine"),
        @JsonSubTypes.Type(value = ScreenEvent.BeginScene.class, name = "beginScene"),
        @JsonSubTypes.Type(value = ScreenEvent.Scene.class, name = "scene"),
        @JsonSubTypes.Type(value = ScreenEvent.SceneComplete.class, name = "sceneComplete"),
        @JsonSubTypes.Type(value = ScreenEvent.SceneStays.class, name = "sceneStays"),
        @JsonSubTypes.Type(value = ScreenEvent.Notice.class, name = "notice"),
        @JsonSubTypes.Type(value = ScreenEvent.Mood.class, name = "mood"),
        @JsonSubTypes.Type(value = ScreenEvent.Ended.class, name = "ended")})
public sealed interface ScreenEvent {
    record Ready(String talkId, String photoToken) implements ScreenEvent {
    }

    record Silence() implements ScreenEvent {
    }

    record Words(Speaker speaker, String text, boolean finished) implements ScreenEvent {
    }

    record Clear() implements ScreenEvent {
    }

    /** The assistant is busy with something that usually takes this many seconds. */
    record Begin(String activity, String about, int seconds) implements ScreenEvent {
    }

    record Finish(String activity) implements ScreenEvent {
    }

    record Picture(String id, String title) implements ScreenEvent {
    }

    record Photo(String id, String title, Link link) implements ScreenEvent {
    }

    record Page(Link link) implements ScreenEvent {
    }

    record Imagine() implements ScreenEvent {
    }

    record BeginScene() implements ScreenEvent {
    }

    record Scene(SceneElement element) implements ScreenEvent {
    }

    record SceneStays() implements ScreenEvent {
    }

    record SceneComplete() implements ScreenEvent {
    }

    record Notice(String text) implements ScreenEvent {
    }

    record Mood(String name) implements ScreenEvent {
    }

    /** @param usedUp the daily limit was the reason */
    record Ended(String problem, boolean usedUp) implements ScreenEvent {
    }
}
