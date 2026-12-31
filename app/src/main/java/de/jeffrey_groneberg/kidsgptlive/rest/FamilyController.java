package de.jeffrey_groneberg.kidsgptlive.rest;

import java.util.List;

import de.jeffrey_groneberg.kidsgptlive.dto.FamilyDto;
import de.jeffrey_groneberg.kidsgptlive.dto.PictureDto;
import de.jeffrey_groneberg.kidsgptlive.dto.ProfileDto;
import de.jeffrey_groneberg.kidsgptlive.dto.TalkDto;
import de.jeffrey_groneberg.kidsgptlive.model.Language;
import de.jeffrey_groneberg.kidsgptlive.service.HistoryService;
import de.jeffrey_groneberg.kidsgptlive.service.ParentAccessService;
import de.jeffrey_groneberg.kidsgptlive.service.ProfileService;
import de.jeffrey_groneberg.kidsgptlive.service.SettingsService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** Who lives here, and what each person has talked about and painted. */
@RestController
class FamilyController {
    private final ProfileService profiles;
    private final HistoryService history;
    private final SettingsService settings;
    private final ParentAccessService access;
    private final ParentDoor door;
    private final Languages languages;

    FamilyController(ProfileService profiles, HistoryService history, SettingsService settings,
                     ParentAccessService access, ParentDoor door, Languages languages) {
        this.profiles = profiles;
        this.history = history;
        this.settings = settings;
        this.access = access;
        this.door = door;
        this.languages = languages;
    }

    @GetMapping("/api/family")
    FamilyDto family(HttpServletRequest request) {
        Language language = languages.of(request);
        return new FamilyDto(language, settings.current().assistantName(),
                profiles.all().stream().map(profile -> ProfileDto.of(profile, language)).toList(), access.pinChosen(), door.isOpen(request));
    }

    @GetMapping("/api/profiles/{id}/talks")
    List<TalkDto> talks(@PathVariable String id, HttpServletRequest request) {
        door.mayUse(profiles.get(id), request);
        return history.talksOf(id).stream().map(TalkDto::of).toList();
    }

    @GetMapping("/api/profiles/{id}/pictures")
    List<PictureDto> pictures(@PathVariable String id, HttpServletRequest request) {
        door.mayUse(profiles.get(id), request);
        return history.paintingsOf(id).stream().map(PictureDto::of).toList();
    }
}
