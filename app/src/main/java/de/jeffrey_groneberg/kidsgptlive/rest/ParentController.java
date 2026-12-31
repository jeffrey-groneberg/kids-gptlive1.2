package de.jeffrey_groneberg.kidsgptlive.rest;

import java.time.Duration;
import java.util.List;

import de.jeffrey_groneberg.kidsgptlive.dto.LimitDto;
import de.jeffrey_groneberg.kidsgptlive.dto.MessageDto;
import de.jeffrey_groneberg.kidsgptlive.dto.ParentNoteDto;
import de.jeffrey_groneberg.kidsgptlive.dto.PinDto;
import de.jeffrey_groneberg.kidsgptlive.dto.ProblemDto;
import de.jeffrey_groneberg.kidsgptlive.dto.ProfileDto;
import de.jeffrey_groneberg.kidsgptlive.dto.ProfileInputDto;
import de.jeffrey_groneberg.kidsgptlive.dto.TalkDetailsDto;
import de.jeffrey_groneberg.kidsgptlive.dto.TalkDto;
import de.jeffrey_groneberg.kidsgptlive.dto.UsageDto;
import de.jeffrey_groneberg.kidsgptlive.model.FamilySettings;
import de.jeffrey_groneberg.kidsgptlive.model.Language;
import de.jeffrey_groneberg.kidsgptlive.model.Limit;
import de.jeffrey_groneberg.kidsgptlive.model.Text;
import de.jeffrey_groneberg.kidsgptlive.service.HistoryService;
import de.jeffrey_groneberg.kidsgptlive.service.ParentAccessService;
import de.jeffrey_groneberg.kidsgptlive.service.ProfileService;
import de.jeffrey_groneberg.kidsgptlive.service.SettingsService;
import de.jeffrey_groneberg.kidsgptlive.service.UsageService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The parent area. Everything except for entering the PIN needs the PIN. */
@RestController
@RequestMapping("/api/parents")
class ParentController {
    private static final int DAYS = 14;

    private final ParentAccessService access;
    private final ParentDoor door;
    private final ProfileService profiles;
    private final SettingsService settings;
    private final HistoryService history;
    private final UsageService usage;
    private final Languages languages;

    ParentController(ParentAccessService access, ParentDoor door, ProfileService profiles, SettingsService settings,
                     HistoryService history, UsageService usage, Languages languages) {
        this.access = access;
        this.door = door;
        this.profiles = profiles;
        this.settings = settings;
        this.history = history;
        this.usage = usage;
        this.languages = languages;
    }

    /** Runs before every method below, so none of them can forget the check. */
    @ModelAttribute
    void checkDoor(HttpServletRequest request) {
        boolean entering = request.getRequestURI().endsWith("/door") && "POST".equals(request.getMethod());
        boolean firstPin = request.getRequestURI().endsWith("/pin") && !access.pinChosen();
        if (!entering && !firstPin) {
            door.mustBeOpen(request);
        }
    }

    @PostMapping("/door")
    ResponseEntity<ProblemDto> open(@RequestBody PinDto input, HttpServletRequest request) {
        return access.open(input.pin())
                .map(token -> ResponseEntity.ok()
                        .header(HttpHeaders.SET_COOKIE,
                                ParentDoor.cookie(token, ParentAccessService.OPEN_FOR, request).toString())
                        .<ProblemDto>build())
                .orElseGet(() -> ResponseEntity.status(HttpStatus.FORBIDDEN).body(new ProblemDto(
                        (access.paused() ? Text.PIN_WRONG_TOO_OFTEN : Text.PIN_WRONG).in(languages.of(request)))));
    }

    @DeleteMapping("/door")
    ResponseEntity<Void> close(HttpServletRequest request) {
        access.close(ParentDoor.token(request));
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, ParentDoor.cookie("", Duration.ZERO, request).toString()).build();
    }

    @PutMapping("/pin")
    void choosePin(@RequestBody PinDto input) {
        access.choosePin(input.pin());
    }

    @GetMapping("/settings")
    FamilySettings settings() {
        return settings.current();
    }

    @PutMapping("/settings")
    void changeSettings(@RequestBody FamilySettings changed) {
        settings.change(changed);
    }

    @GetMapping("/usage")
    UsageDto usage() {
        Limit limit = usage.limit();
        return new UsageDto(limit.cents(), limit.offToday(), usage.thisMonth(),
                usage.days(DAYS).stream().map(day -> new UsageDto.DayDto(day.date(), day.cents())).toList());
    }

    @PutMapping("/limit")
    void limit(@RequestBody LimitDto input) {
        usage.limit(input.cents());
    }

    /** Whoever knows the PIN can let everybody go on talking today. */
    @PutMapping("/limit/off-today")
    void limitOffToday() {
        usage.limitOffToday(true);
    }

    @DeleteMapping("/limit/off-today")
    void limitOnAgain() {
        usage.limitOffToday(false);
    }

    @PostMapping("/profiles")
    ProfileDto addProfile(@RequestBody ProfileInputDto input, HttpServletRequest request) {
        return ProfileDto.of(profiles.add(input.name(), input.color(), input.ageGroup()), languages.of(request));
    }

    @PutMapping("/profiles/{id}")
    ProfileDto changeProfile(@PathVariable String id, @RequestBody ProfileInputDto input, HttpServletRequest request) {
        return ProfileDto.of(profiles.change(id, input.name(), input.color(), input.ageGroup()), languages.of(request));
    }

    @DeleteMapping("/profiles/{id}")
    void removeProfile(@PathVariable String id) {
        profiles.remove(id);
    }

    @GetMapping("/notes")
    List<ParentNoteDto> notes(HttpServletRequest request) {
        Language language = languages.of(request);
        return history.notes().stream().map(note -> ParentNoteDto.of(note, language)).toList();
    }

    @GetMapping("/talks/{id}")
    TalkDetailsDto talk(@PathVariable String id) {
        return new TalkDetailsDto(TalkDto.of(history.talk(id)),
                history.messagesOf(id).stream().map(MessageDto::of).toList());
    }

    @DeleteMapping("/talks/{id}")
    void removeTalk(@PathVariable String id) {
        history.removeTalk(id);
    }
}
