package de.jeffrey_groneberg.kidsgptlive.model;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

/** A named value, for example the scrambled parent PIN. */
@Entity
public class Setting {
    @Id
    private String name;
    private String value;

    protected Setting() {
        // for JPA
    }

    public Setting(String name, String value) {
        this.name = name;
        this.value = value;
    }

    public String getName() {
        return name;
    }

    public String getValue() {
        return value;
    }
}
