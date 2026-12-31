package de.jeffrey_groneberg.kidsgptlive.service.port;

import de.jeffrey_groneberg.kidsgptlive.model.Purpose;

/** Every client that uses a paid service writes down here what it has cost. */
public interface ExpenseBook {
    /** Is called while people wait for an answer, so it returns at once. */
    void spent(Purpose purpose, double cents);
}
