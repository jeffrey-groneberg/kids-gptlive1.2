package de.jeffrey_groneberg.kidsgptlive.model;

import java.io.Serializable;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;

/** What was spent on one day for one purpose. */
@Entity
@IdClass(DailyExpense.Key.class)
public class DailyExpense {
    public record Key(String day, Purpose purpose) implements Serializable {
    }

    /** For example 2026-12-24. In this form, days can be sorted and compared as text. */
    @Id
    private String day;
    @Id
    @Enumerated(EnumType.STRING)
    private Purpose purpose;
    private double cents;

    protected DailyExpense() {
        // for JPA
    }

    public String getDay() {
        return day;
    }

    public Purpose getPurpose() {
        return purpose;
    }

    public double getCents() {
        return cents;
    }
}
