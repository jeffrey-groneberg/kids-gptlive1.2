package de.jeffrey_groneberg.kidsgptlive.rest;

import java.time.Duration;
import java.util.Arrays;

import de.jeffrey_groneberg.kidsgptlive.model.Profile;
import de.jeffrey_groneberg.kidsgptlive.service.ParentAccessService;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

/** Reads and writes the cookie that keeps the parent area open, and stops everybody who has no valid one. */
@Component
class ParentDoor {
    static final String COOKIE = "parent";

    private final ParentAccessService access;

    ParentDoor(ParentAccessService access) {
        this.access = access;
    }

    boolean isOpen(HttpServletRequest request) {
        return access.isOpen(token(request));
    }

    /** @throws LockedException when the PIN was not entered */
    void mustBeOpen(HttpServletRequest request) {
        if (!isOpen(request)) {
            throw new LockedException();
        }
    }

    /** Everything that belongs to an adult needs the PIN, so that children cannot leave the strict rules. */
    void mayUse(Profile profile, HttpServletRequest request) {
        if (!profile.getAgeGroup().child()) {
            mustBeOpen(request);
        }
    }

    static String token(HttpServletRequest request) {
        return request.getCookies() == null ? null : Arrays.stream(request.getCookies())
                .filter(cookie -> COOKIE.equals(cookie.getName())).map(Cookie::getValue).findFirst().orElse(null);
    }

    static ResponseCookie cookie(String token, Duration age, HttpServletRequest request) {
        return ResponseCookie.from(COOKIE, token).httpOnly(true).secure(request.isSecure()).sameSite("Strict")
                .path("/").maxAge(age).build();
    }

    static class LockedException extends RuntimeException {
    }
}
