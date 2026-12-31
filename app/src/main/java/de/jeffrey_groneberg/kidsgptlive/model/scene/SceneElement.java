package de.jeffrey_groneberg.kidsgptlive.model.scene;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

/**
 * One element of a scene. A scene explains something with liquid bodies, and a language model invents it for exactly the
 * question that was asked, out of any number of these elements. They are data, never code.
 *
 * <p>Places go from -1 to 1 in both directions. Most elements do not say where they are but how they belong together, and
 * the page finds the places.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "kind")
@JsonSubTypes({
        @JsonSubTypes.Type(value = SceneElement.Thing.class, name = "thing"),
        @JsonSubTypes.Type(value = SceneElement.Opened.class, name = "opened"),
        @JsonSubTypes.Type(value = SceneElement.Group.class, name = "group"),
        @JsonSubTypes.Type(value = SceneElement.Stream.class, name = "stream"),
        @JsonSubTypes.Type(value = SceneElement.Link.class, name = "link"),
        @JsonSubTypes.Type(value = SceneElement.Lens.class, name = "lens"),
        @JsonSubTypes.Type(value = SceneElement.Label.class, name = "label"),
        @JsonSubTypes.Type(value = SceneElement.Arrow.class, name = "arrow"),
        @JsonSubTypes.Type(value = SceneElement.Text.class, name = "text"),
        @JsonSubTypes.Type(value = SceneElement.Items.class, name = "items"),
        @JsonSubTypes.Type(value = SceneElement.Camera.class, name = "camera"),
        @JsonSubTypes.Type(value = SceneElement.Length.class, name = "length")})
public sealed interface SceneElement {
    /**
     * When something can be seen.
     *
     * @param words it appears as soon as the assistant says one of them. Empty if it does not wait for the voice
     * @param once  names. With one of them it waits until that one has arrived or is complete, with two until they touch.
     *              Empty if it does not wait for another element
     * @param after seconds since the scene began, or null
     * @param until seconds since the scene began, or null if it stays
     */
    record Timing(List<String> words, List<String> once, Double after, Double until) {
    }

    /**
     * How a thing gets to its next place.
     *
     * @param via     points in between, in their order
     * @param seconds how long it takes
     */
    record Way(List<Place> via, double seconds) {
    }

    /**
     * A thing that is a vessel. Its form is clear, and there is liquid in it.
     *
     * @param level from 0 (empty) to 1 (full)
     * @param color of the liquid
     */
    record Filling(Motion level, String color) {
    }

    /**
     * Where something is.
     *
     * @param where a direction such as "above", the name of a point such as "mouth", or null for the thing itself
     * @param of    the name of a thing, a layer or a part, or null for the point x/y of the stage
     */
    record Place(String where, String of, double x, double y) {
    }

    /**
     * Everything is liquid. This says of which kind.
     *
     * @param color  for example "#e74b54", or null for white
     * @param liquid for example "clear", or null if it is thick as cream
     */
    record Paint(String color, String liquid) {
    }

    /** @param kinds for example "orbit", see Grammar.java */
    record Behavior(List<String> kinds, String around, double speed) {
    }

    /**
     * A point of a form that has a name.
     *
     * @param number   the number of the part in the form, or 0 if it is only a point such as the mouth of an animal
     * @param liquid   its own kind of liquid, or null
     * @param x        from -1 to 1 in the form
     */
    record Spot(String name, int number, String liquid, double x, double y) {
    }

    /**
     * A liquid body, or several equal ones.
     *
     * @param address where the display gets the form
     * @param x       its place, or how far it is moved from {@code at}. Null if the page has to find a place
     * @param size    half of its width, or null if {@code real} says how large it is
     * @param real    its length in reality. All things with this number have the same scale.
     * @param turn    in degrees
     * @param copies  how many; each copy knows its number, so they can be in different places
     * @param each    true if there are so many copies for each copy of the thing at which they are
     * @param shines  true if it lights up the others
     * @param label   what is written next to it, or null
     * @param melt    true if it flows together with what it touches. Otherwise it is solid, and later things lie in
     *                front of earlier ones.
     * @param rough   true while a sculptor is still working on the real form
     * @param way     how it gets here from where it was before, or null for the straight way
     * @param filling what is in it, or null
     * @param lens    the name of the lens in which it is seen, or null
     * @param pivot   the point that stays at its place while it turns: left, right, top, bottom or the name of one of its spots. Null is its middle
     * @param figure  a person. The page draws it itself, because it moves all the time. Null for everything else
     */
    record Thing(String name, String address, List<Spot> spots, Place at, Motion x, Motion y, Motion size, Double real,
                 Motion turn, Paint paint, int copies, String layout, boolean each, Behavior does, boolean shines, String label,
                 Timing timing, boolean melt, boolean rough, Way way, Filling filling, String lens, String pivot, Figure figure) implements SceneElement {
        /** The same thing with its real form. */
        public Thing finished(String realAddress, List<Spot> realSpots) {
            return new Thing(name, realAddress, realSpots, at, x, y, size, real, turn, paint, copies, layout, each, does, shines, label,
                    timing, melt, false, way, filling, lens, pivot, figure);
        }
    }

    /**
     * A person of the same liquid, with a face and with arms and legs. It can do and feel what has to be explained.
     *
     * @param who   "child", "adult" or "baby"
     * @param looks "left", "right", "front", or the name of a thing. Then its hands reach for it, too
     * @param wears the color of its clothes, or null for the usual one
     */
    record Figure(String who, String mood, String pose, String looks, String wears) {
    }

    /**
     * A thing is cut open. Until then it is closed.
     *
     * @param thing  its name
     * @param layers from the outside to the middle
     */
    record Opened(String thing, String address, List<Spot> spots, List<Layer> layers) implements SceneElement {
    }

    /** @param timing until then the layer is white, and then it gets its color */
    record Layer(String name, Timing timing) {
    }

    record Group(String name, List<String> members, Motion x, Motion y, Motion turn, Motion size, String layout, Behavior does,
                 Timing timing) implements SceneElement {
    }

    /**
     * Many small things on their way.
     *
     * @param via    points in between, in their order
     * @param amount how many are on their way at the same time
     * @param width  how far they are apart
     * @param pipe   true if a clear tube goes around the way
     * @param pours  which part of {@code to} becomes full by it, from 0 to 1. {@code from} becomes less by the same amount. 0 if
     *               nothing changes
     */
    record Stream(String name, Place from, Place to, List<Place> via, String address, double size, int amount, double width, double speed,
                  boolean pipe, double pours, Paint paint, String label, String lens, Timing timing) implements SceneElement {
    }

    /**
     * A body that always reaches from one point to another, however these move: a rod, a rope or a muscle.
     *
     * @param size half of its thickness
     * @param type for example "muscle", see Grammar.java
     */
    record Link(String name, Place from, Place to, String type, double size, Paint paint, String label, String lens, Timing timing)
            implements SceneElement {
    }

    /**
     * A round window in which something is seen much larger. What it shows are the things with its name in {@code lens}.
     *
     * @param of what is magnified, or null if the window only shows a second scene
     */
    record Lens(String name, Place of, Place at, Motion x, Motion y, Motion size, String label, Timing timing) implements SceneElement {
    }

    /** Words at the side with a line to the point they mean. */
    record Label(String text, Place of, String color, Timing timing) implements SceneElement {
    }

    /** @param flow true if something moves along the arrow, for example water or blood */
    record Arrow(Place start, Place end, List<Place> via, String label, boolean flow, String color, String lens, Timing timing) implements SceneElement {
    }

    /**
     * Something to read.
     *
     * @param texts usually one. Several are placed like the copies of a thing, for example a number on every box.
     * @param x     as for things
     * @param size  height of the letters
     */
    record Text(List<String> texts, Place at, String layout, Motion x, Motion y, Motion size, String color, Timing timing)
            implements SceneElement {
    }

    /**
     * Facts to read, for example the players of a team or the steps of a recipe. Two lists stand side by side.
     *
     * @param numbered true if the order matters
     */
    record Items(String title, List<String> items, boolean numbered, Timing timing) implements SceneElement {
    }

    /** @param of what to look at, or null for everything */
    record Camera(Place of, double zoom, Timing timing) implements SceneElement {
    }

    /** The scene begins again after this time. */
    record Length(double seconds) implements SceneElement {
    }

    /**
     * How a number changes over time. The formula is already taken apart into single steps, numbers and names of
     * operations, so the display only has to calculate: {@code 2*sin(t)} is {@code [2, "t", "sin", "*"]}.
     */
    record Motion(List<Object> steps) {
        public static Motion fixed(double value) {
            return new Motion(List.of(value));
        }
    }
}
