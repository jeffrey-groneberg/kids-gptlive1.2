package de.jeffrey_groneberg.kidsgptlive.dto;

public record PinDto(String pin) {
    /** Keeps the PIN out of log files. */
    @Override
    public String toString() {
        return "PinDto[pin=****]";
    }
}
