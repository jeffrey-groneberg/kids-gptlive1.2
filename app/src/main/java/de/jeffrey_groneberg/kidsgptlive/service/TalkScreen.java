package de.jeffrey_groneberg.kidsgptlive.service;

import de.jeffrey_groneberg.kidsgptlive.model.Link;
import de.jeffrey_groneberg.kidsgptlive.model.Speaker;
import de.jeffrey_groneberg.kidsgptlive.model.scene.SceneElement;

/** What a running talk can do with the display. The services do not know how the display is connected. */
public interface TalkScreen {
    /** What the assistant is busy with, and how many seconds it usually takes. The avatar shows it. */
    enum Activity {
        THINKING(3), SEARCHING(8), LOOKING(6), PAINTING(17);

        private final int seconds;

        Activity(int seconds) {
            this.seconds = seconds;
        }

        public int seconds() {
            return seconds;
        }
    }

    enum Mood { NORMAL, CALM }

    /** The talk is connected. {@code photoToken} allows a phone to show a photo in this talk. */
    void ready(String talkId, String photoToken);

    /** Plays checked sound: 24 kHz, 16 bit, mono. */
    void play(byte[] sound);

    /** Stops the sound at once, because the person interrupts. */
    void silence();

    /** Words as they are being spoken. {@code finished} ends the sentence on the screen. */
    void words(Speaker speaker, String text, boolean finished);

    /** Everything flows back together, and the avatar is round again. */
    void clear();

    /** The assistant begins with something. {@code about} names it, for example the title of the picture, or is null. */
    void begin(Activity activity, String about);

    void finish(Activity activity);

    void picture(String pictureId, String title);

    /**
     * A real photo from the web, with the page from which it comes.
     *
     * @param photoId see {@link FoundPhotoService}
     */
    void photo(String photoId, String shows, Link link);

    /** A page that was checked. One tap opens it in the browser. */
    void link(Link link);

    void mood(Mood mood);

    /** The director has an idea. The avatar already begins to move, because its first thing can take a moment. */
    void imagine();

    /** A new scene begins. Things that are also in the last one stay and change. */
    void beginScene();

    /** One more element of the scene, or a new version of one with the same name. */
    void scene(SceneElement element);

    /** The scene is complete. Until then its clock is slow, so that nothing is missed. */
    void sceneComplete();

    /** The visible scene also fits to what was just said, so it goes on. */
    void sceneStays();

    /** A recorded sentence is being played. It is shown as a whole, for example with a phone number. */
    void notice(String text);

    /** The talk is over. {@code problem} is a sentence for the family, or null if everything was fine. */
    void ended(String problem);

    /** The talk is over, or cannot begin, because the daily limit is used up. Parents can change that. */
    void usedUp(String text);
}
