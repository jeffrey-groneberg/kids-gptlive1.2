package de.jeffrey_groneberg.kidsgptlive.rest;

import de.jeffrey_groneberg.kidsgptlive.dto.ProblemDto;
import de.jeffrey_groneberg.kidsgptlive.model.InvalidInputException;
import de.jeffrey_groneberg.kidsgptlive.model.Language;
import de.jeffrey_groneberg.kidsgptlive.model.Text;
import de.jeffrey_groneberg.kidsgptlive.service.NotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Turns exceptions into answers that the app can show. */
@RestControllerAdvice
class ProblemAdvice {
    private final Languages languages;

    ProblemAdvice(Languages languages) {
        this.languages = languages;
    }

    @ExceptionHandler(ParentDoor.LockedException.class)
    @ResponseStatus(HttpStatus.UNAUTHORIZED)
    ProblemDto locked(HttpServletRequest request) {
        return new ProblemDto(Text.PIN_NEEDED.in(languages.of(request)));
    }

    @ExceptionHandler(NotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    ProblemDto notFound(NotFoundException problem, HttpServletRequest request) {
        return new ProblemDto(problem.in(languages.of(request)));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    ProblemDto wrongInput(IllegalArgumentException problem, HttpServletRequest request) {
        return new ProblemDto(reason(problem, request));
    }

    /** The checks inside of our records arrive wrapped in this exception. */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    ProblemDto unreadable(HttpMessageNotReadableException problem, HttpServletRequest request) {
        return new ProblemDto(reason(problem.getMostSpecificCause(), request));
    }

    private String reason(Throwable problem, HttpServletRequest request) {
        Language language = languages.of(request);
        return problem instanceof InvalidInputException wrong ? wrong.in(language) : Text.INCOMPLETE.in(language);
    }
}
