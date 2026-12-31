package de.jeffrey_groneberg.kidsgptlive.service;

import java.util.List;
import java.util.Optional;

import de.jeffrey_groneberg.kidsgptlive.model.AgeGroup;
import de.jeffrey_groneberg.kidsgptlive.model.shape.KnownShape;
import de.jeffrey_groneberg.kidsgptlive.model.scene.SceneElement;
import de.jeffrey_groneberg.kidsgptlive.model.shape.ShapeSpec;

/** Makes the forms that the avatar and the things of a scene can have. */
public interface ShapeService {
    /**
     * A form that is ready.
     *
     * @param address where the display gets it
     * @param spots   its named parts and points
     */
    record Form(String address, List<SceneElement.Spot> spots) {
    }

    /** The part of the library that is the same in every home. */
    List<KnownShape> builtIn();

    /** All finished sculptures. The library grows: what was sculpted once stays. */
    List<KnownShape> library();

    /**
     * Prepares a form. Takes a few milliseconds.
     *
     * @throws IllegalArgumentException when the description makes no sense or must not be shown
     */
    Form prepare(ShapeSpec spec, AgeGroup age);

    /**
     * Lets the image model make a new sculpture. Takes about 15 seconds.
     *
     * @param name English name under which it is kept
     * @param look exact English description
     * @throws IllegalArgumentException when it must not be shown
     */
    Form sculpt(String name, String look, AgeGroup age);

    /** The form as the graphics chip needs it. */
    Optional<byte[]> layers(String address);

    /** A sculpture of the library as a picture with a transparent background. */
    Optional<byte[]> picture(String id);
}
