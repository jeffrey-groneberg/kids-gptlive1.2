package de.jeffrey_groneberg.kidsgptlive.rest;

import java.util.Collections;

import de.jeffrey_groneberg.kidsgptlive.model.Language;
import de.jeffrey_groneberg.kidsgptlive.service.SettingsService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;

/** The only place that decides about the language: the parents have chosen one, or it is the one of the browser. */
@Component
class Languages {
    private final SettingsService settings;

    Languages(SettingsService settings) {
        this.settings = settings;
    }

    Language of(HttpServletRequest request) {
        Language chosen = settings.current().language();
        return chosen != null ? chosen : Language.of(Collections.list(request.getLocales()));
    }
}
