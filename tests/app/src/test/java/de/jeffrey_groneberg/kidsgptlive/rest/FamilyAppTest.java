package de.jeffrey_groneberg.kidsgptlive.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Path;
import java.time.ZoneId;
import java.util.List;

import de.jeffrey_groneberg.kidsgptlive.dao.DailyExpenseDao;
import de.jeffrey_groneberg.kidsgptlive.dao.LearnedShapeDao;
import de.jeffrey_groneberg.kidsgptlive.dao.PictureFileDao;
import de.jeffrey_groneberg.kidsgptlive.model.AgeGroup;
import de.jeffrey_groneberg.kidsgptlive.model.Budget;
import de.jeffrey_groneberg.kidsgptlive.model.DailyExpense;
import de.jeffrey_groneberg.kidsgptlive.model.FamilySettings;
import de.jeffrey_groneberg.kidsgptlive.model.Language;
import de.jeffrey_groneberg.kidsgptlive.model.Limit;
import de.jeffrey_groneberg.kidsgptlive.model.PictureKind;
import de.jeffrey_groneberg.kidsgptlive.model.Profile;
import de.jeffrey_groneberg.kidsgptlive.model.Purpose;
import de.jeffrey_groneberg.kidsgptlive.model.ScreenColor;
import de.jeffrey_groneberg.kidsgptlive.model.Speaker;
import de.jeffrey_groneberg.kidsgptlive.model.Talk;
import de.jeffrey_groneberg.kidsgptlive.model.scene.StageSize;
import de.jeffrey_groneberg.kidsgptlive.model.shape.KnownShape;
import de.jeffrey_groneberg.kidsgptlive.model.shape.LearnedShape;
import de.jeffrey_groneberg.kidsgptlive.service.HistoryService;
import de.jeffrey_groneberg.kidsgptlive.service.LiveTalkService;
import de.jeffrey_groneberg.kidsgptlive.service.ProfileService;
import de.jeffrey_groneberg.kidsgptlive.service.SettingsService;
import de.jeffrey_groneberg.kidsgptlive.service.TalkScreen;
import de.jeffrey_groneberg.kidsgptlive.service.UsageService;
import de.jeffrey_groneberg.kidsgptlive.service.port.ExpenseBook;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

/** The whole program with a real database, but without the cloud: nothing in here starts a talk. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@AutoConfigureMockMvc
@DirtiesContext
class FamilyAppTest {
    @TempDir
    static Path data;

    @Autowired
    private MockMvc web;
    @Autowired
    private ProfileService profiles;
    @Autowired
    private SettingsService settings;
    @Autowired
    private HistoryService history;
    @Autowired
    private UsageService usage;
    @Autowired
    private ExpenseBook book;
    @Autowired
    private DailyExpenseDao expenses;
    @Autowired
    private LiveTalkService talks;
    @Autowired
    private PictureFileDao files;
    @Autowired
    private LearnedShapeDao shapes;

    @DynamicPropertySource
    static void folder(DynamicPropertyRegistry registry) {
        registry.add("ASSIST_DATA_DIR", data::toString);
    }

    @Test
    void parentsProtectAdultsAndSettingsWithThePin() throws Exception {
        web.perform(get("/api/parents/settings")).andExpect(status().isUnauthorized());
        web.perform(get("/api/parents/usage")).andExpect(status().isUnauthorized());
        web.perform(put("/api/parents/pin").contentType(MediaType.APPLICATION_JSON).content("{\"pin\":\"2468\"}"))
                .andExpect(status().isOk());
        // Once there is a PIN, nobody can replace it without knowing it.
        web.perform(put("/api/parents/pin").contentType(MediaType.APPLICATION_JSON).content("{\"pin\":\"1111\"}"))
                .andExpect(status().isUnauthorized());
        web.perform(post("/api/parents/door").contentType(MediaType.APPLICATION_JSON).content("{\"pin\":\"1111\"}"))
                .andExpect(status().isForbidden());

        Cookie door = web.perform(post("/api/parents/door").contentType(MediaType.APPLICATION_JSON)
                .content("{\"pin\":\"2468\"}")).andExpect(status().isOk()).andReturn().getResponse().getCookie("parent");

        web.perform(get("/api/parents/settings").cookie(door)).andExpect(jsonPath("$.assistantName").value("Blubb"));
        web.perform(put("/api/parents/settings").cookie(door).header("Accept-Language", "de").contentType(MediaType.APPLICATION_JSON).content("""
                        {"assistantName":"Blubb","homeworkHints":true,"keepDays":30,"webSearch":true,
                        "blockedSites":["geo.de/geolino"]}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Bitte nur ganze Webseiten wie beispiel.de eintragen: geo.de/geolino"));

        Profile adult = profiles.add("Papa", ScreenColor.BLUE, AgeGroup.ADULT);
        web.perform(get("/api/profiles/" + adult.getId() + "/talks")).andExpect(status().isUnauthorized());
        web.perform(get("/api/profiles/" + adult.getId() + "/talks").cookie(door)).andExpect(status().isOk());
        web.perform(delete("/api/parents/profiles/" + Profile.EVERYBODY).cookie(door)).andExpect(status().isBadRequest());
    }

    @Test
    void theLanguageIsTheOneOfTheBrowserUntilTheParentsChooseOne() throws Exception {
        web.perform(get("/api/family").header("Accept-Language", "de-AT,de;q=0.9,en;q=0.8")).andExpect(jsonPath("$.language").value("DE"))
                .andExpect(jsonPath("$.profiles[0].name").value("Alle zusammen"));
        web.perform(get("/api/family").header("Accept-Language", "fr-FR,fr;q=0.9")).andExpect(jsonPath("$.language").value("EN"))
                .andExpect(jsonPath("$.profiles[0].name").value("Everybody"));

        settings.change(new FamilySettings(Language.EN, "Blubb", true, 30, true, List.of()));
        try {
            web.perform(get("/api/family").header("Accept-Language", "de")).andExpect(jsonPath("$.language").value("EN"));
            web.perform(get("/api/pictures/unknown").header("Accept-Language", "de")).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.message").value("This picture doesn’t exist any more."));
        } finally {
            settings.change(FamilySettings.DEFAULT);
        }
    }

    /** The form of the parents sends the name back that it has shown. That is no decision for one language. */
    @Test
    void theProfileForEverybodyKeepsItsNameInEveryLanguage() {
        profiles.change(Profile.EVERYBODY, "Alle zusammen", ScreenColor.FOREST, AgeGroup.KID);
        assertThat(profiles.get(Profile.EVERYBODY).nameIn(Language.EN)).isEqualTo("Everybody");

        profiles.change(Profile.EVERYBODY, "Die Bande", ScreenColor.NIGHT, AgeGroup.SMALL_KID);
        assertThat(profiles.get(Profile.EVERYBODY).nameIn(Language.EN)).isEqualTo("Die Bande");
        profiles.change(Profile.EVERYBODY, "Everybody", ScreenColor.NIGHT, AgeGroup.SMALL_KID);
    }

    @Test
    void theBudgetKnowsWhatWasSpentAtOnceAndAfterARestart() throws Exception {
        book.spent(Purpose.TALKING, 20);
        book.spent(Purpose.PAINTING, 1.5);
        assertThat(usage.budget().spent()).as("not written down yet").isEqualTo(21.5);
        assertThat(usage.budget().isUsedUp()).as("there is no limit").isFalse();

        ReflectionTestUtils.invokeMethod(usage, "writeDown");
        book.spent(Purpose.TALKING, 2);
        ReflectionTestUtils.invokeMethod(usage, "writeDown");
        assertThat(expenses.findAll()).extracting(DailyExpense::getCents).containsExactlyInAnyOrder(22.0, 1.5);
        assertThat(usage.budget().spent()).as("nothing is counted twice").isEqualTo(23.5);
        assertThat(usage.days(14)).hasSize(14).last().satisfies(today -> assertThat(today.cents()).containsEntry(Purpose.TALKING, 22.0));

        usage.limit(25);
        assertThat(usage.budget()).returns(false, Budget::isUsedUp).returns(true, Budget::isNearlyUsedUp);
        book.spent(Purpose.SHOWING, 1.5);
        assertThat(usage.budget().isUsedUp()).isTrue();
        TalkScreen screen = mock(TalkScreen.class);
        assertThat(talks.begin(new LiveTalkService.Visitor(Profile.EVERYBODY, null, new StageSize(1, 1), Language.DE, ZoneId.of("Europe/Berlin")), screen)).isEmpty();
        verify(screen).usedUp(contains("Morgen"));

        usage.limitOffToday(true);
        assertThat(usage.budget().isUsedUp()).as("today is an exception").isFalse();
        assertThat(usage.limit()).isEqualTo(new Limit(25, true));
        usage.limitOffToday(false);
        assertThat(usage.budget().isUsedUp()).isTrue();

        usage.limit(0);
        assertThat(usage.budget().isUsedUp()).isFalse();
    }

    @Test
    void aTalkIsRememberedAndRemovedCompletely() throws Exception {
        Profile child = profiles.add("Kind", ScreenColor.FOREST, AgeGroup.KID);
        Talk talk = history.startTalk(child.getId(), "Neu");
        assertThat(history.talksOf(child.getId())).as("nothing was said yet").isEmpty();

        history.addMessage(talk.getId(), Speaker.PERSON, "Mal mir einen Drachen", java.time.Instant.now());
        String picture = history.addPicture(talk.getId(), PictureKind.PAINTED, "Ein Drache", new byte[] {1, 2}).getId();
        history.describe(talk.getId(), "Drachen", "Es ging um Drachen.", "dragon");

        web.perform(get("/api/profiles/" + child.getId() + "/talks")).andExpect(jsonPath("$[0].title").value("Drachen"));
        web.perform(get("/api/profiles/" + child.getId() + "/pictures")).andExpect(jsonPath("$[0].id").value(picture));
        web.perform(get("/api/pictures/" + picture)).andExpect(status().isOk()).andExpect(content().bytes(new byte[] {1, 2}));
        assertThat(history.messagesOf(talk.getId())).hasSize(2);

        profiles.remove(child.getId());

        web.perform(get("/api/pictures/" + picture)).andExpect(status().isNotFound());
        assertThat(files.findById(picture)).as("its file is gone as well").isEmpty();
        assertThat(history.messagesOf(talk.getId())).isEmpty();
    }

    @Test
    void aSculptureIsKeptWithItsPicture() {
        shapes.save(new LearnedShape("platypus", "a platypus", new byte[] {1, 2, 3}));

        assertThat(shapes.findKnown()).containsExactly(new KnownShape("platypus", "a platypus"));
        assertThat(shapes.findById("platypus")).hasValueSatisfying(shape -> assertThat(shape.getPicture()).containsExactly(1, 2, 3));
    }
}
