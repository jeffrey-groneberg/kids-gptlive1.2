package de.jeffrey_groneberg.kidsgptlive.dto;

import java.util.List;

/** A talk with everything that was said in it. */
public record TalkDetailsDto(TalkDto talk, List<MessageDto> messages) {
}
