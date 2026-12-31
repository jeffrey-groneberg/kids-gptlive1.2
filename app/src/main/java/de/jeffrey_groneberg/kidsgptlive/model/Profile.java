package de.jeffrey_groneberg.kidsgptlive.model;

import java.util.UUID;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;

/** A member of the family. */
@Entity
public class Profile {
    /** The profile that is active when nobody chose one. Everybody can use it, so it always stays strict. */
    public static final String EVERYBODY = "everybody";

    @Id
    private String id;
    /** Empty for {@link #EVERYBODY} until somebody chooses another one, because that name depends on the language. */
    private String name;
    @Enumerated(EnumType.STRING)
    private ScreenColor color;
    @Enumerated(EnumType.STRING)
    private AgeGroup ageGroup;
    /** The order on the screen. */
    private int position;

    protected Profile() {
        // for JPA
    }

    public Profile(String name, ScreenColor color, AgeGroup ageGroup, int position) {
        this.id = UUID.randomUUID().toString();
        this.position = position;
        change(name, color, ageGroup);
    }

    public final void change(String newName, ScreenColor newColor, AgeGroup newAgeGroup) {
        if (newName == null || newName.isBlank() || newName.length() > 30) {
            throw new InvalidInputException(Text.NAME_LENGTH);
        }
        if (EVERYBODY.equals(id) && !newAgeGroup.child()) {
            throw new InvalidInputException(Text.PROFILE_STAYS_STRICT);
        }
        this.name = EVERYBODY.equals(id) && Text.EVERYBODY.is(newName) ? "" : newName.strip();
        this.color = newColor;
        this.ageGroup = newAgeGroup;
    }

    public String getId() {
        return id;
    }

    public String nameIn(Language language) {
        return name.isEmpty() ? Text.EVERYBODY.in(language) : name;
    }

    public ScreenColor getColor() {
        return color;
    }

    public AgeGroup getAgeGroup() {
        return ageGroup;
    }

    public int getPosition() {
        return position;
    }
}
