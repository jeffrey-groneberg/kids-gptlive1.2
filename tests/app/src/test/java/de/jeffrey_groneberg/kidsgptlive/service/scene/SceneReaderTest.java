package de.jeffrey_groneberg.kidsgptlive.service.scene;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

import de.jeffrey_groneberg.kidsgptlive.model.scene.SceneElement;
import de.jeffrey_groneberg.kidsgptlive.model.scene.SceneElement.Place;
import de.jeffrey_groneberg.kidsgptlive.model.scene.SceneElement.Spot;
import de.jeffrey_groneberg.kidsgptlive.model.shape.ShapeSpec;
import de.jeffrey_groneberg.kidsgptlive.service.ShapeService.Form;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.json.JsonMapper;

/** Many lines are taken from real scenes of GPT-6.2 Sol. */
class SceneReaderTest {
    private static final List<String> SCULPTURES = List.of("earth", "moon", "whale", "bus", "sun", "cloud", "balloon", "caterpillar",
            "butterfly", "shark", "house");

    private final List<ShapeSpec> prepared = new ArrayList<>();
    private final SceneReader reader = new SceneReader(new SceneReader.Forms() {
        @Override
        public Form prepare(ShapeSpec form) {
            prepared.add(form);
            return new Form("address", switch (form) {
                case ShapeSpec.Known known -> List.of(new Spot("mouth", 0, null, 0.5, 0));
                case ShapeSpec.Model model -> model.parts().stream().map(part -> part.look().name()).filter(Objects::nonNull)
                        .map(name -> new Spot(name, 1, null, 0, 0)).toList();
                default -> List.of();
            });
        }

        @Override
        public Collection<String> names() {
            return SCULPTURES;
        }
    });

    static Stream<String> examplesOfTheDirector() {
        return Stream.concat(Grammar.elements().values().stream().map(Grammar.Element::example), Script.EXAMPLES.stream().map(Script.Example::lines));
    }

    /** The director learns the language from these examples, so not even a small correction may be necessary. */
    @ParameterizedTest
    @MethodSource("examplesOfTheDirector")
    void everyExampleOfTheDirectorIsCorrect(String lines) {
        boolean complete = lines.lines().count() > 1;
        List<String> refused = new ArrayList<>();
        for (String line : lines.lines().filter(line -> !line.contains("\"idea\"") && !line.contains("\"keep\"") && !line.contains("\"none\"")).toList()) {
            try {
                read(line);
            } catch (IllegalArgumentException e) {
                refused.add(e.getMessage());
            }
        }
        reader.finish();

        assertThat(reader.takeNotes()).filteredOn(note -> !note.contains("has no point")).isEmpty();
        if (complete) {
            assertThat(refused).isEmpty();
            assertThat(reader.withoutTarget()).isEmpty();
        }
    }

    @Test
    void aThingCanMoveWithAFormula() {
        SceneElement.Thing thing = (SceneElement.Thing) read("""
                {"thing":"Erde","form":"earth","x":0.28,"size":0.37,"turn":"30*t","label":"Erde"}""");

        assertThat(prepared).containsExactly(new ShapeSpec.Known("earth"));
        assertThat(thing.x().steps()).containsExactly(0.28);
        assertThat(thing.turn().steps()).containsExactly(30.0, "t", "*");
        assertThat(thing.timing().until()).isNull();
    }

    @Test
    void aSlipIsCorrectedAndReported() {
        SceneElement.Thing thing = (SceneElement.Thing) read("""
                {"thing":"Mond","form":"Moon","colour":"grey","liquid":"cleer","does":["dance","float"],"size":0.2}""");

        assertThat(thing.paint()).isEqualTo(new SceneElement.Paint("#a2a8b3", "clear"));
        assertThat(reader.takeNotes()).hasSize(3).anyMatch(note -> note.contains("\"colour\" was read as \"color\""));
    }

    @Test
    void theNameOfAFormMayBeMisspelledButNothingIsGuessed() {
        read("{\"thing\":\"a\",\"form\":\"catterpillar\"}");
        read("{\"thing\":\"b\",\"form\":\"xylophone\"}");

        assertThat(prepared.getFirst()).isEqualTo(new ShapeSpec.Known("caterpillar"));
        assertThat(reader.takeSculpture()).as("an artist makes what is missing").contains(new SceneReader.Sculpture("xylophone", "xylophone"));
    }

    @Test
    void whatPointsToNothingIsReportedAtTheEnd() {
        read("{\"thing\":\"Hai\",\"form\":\"shark\"}");
        read("{\"thing\":\"Zahn\",\"form\":\"cone\",\"at\":[\"mouth\",\"hai\"]}");
        String wrong = "{\"label\":\"Herz\",\"of\":\"Herz\"}";
        read(wrong);

        assertThat(reader.withoutTarget()).containsOnlyKeys(wrong);
    }

    @Test
    void aNamedPointIsFoundAndAWrongOneBecomesTheMiddle() {
        read("{\"thing\":\"Hai\",\"form\":\"shark\"}");

        assertThat(((SceneElement.Label) read("{\"label\":\"Maul\",\"of\":[\"mouth\",\"Hai\"]}")).of()).isEqualTo(new Place("mouth", "Hai", 0, 0));
        assertThat(((SceneElement.Label) read("{\"label\":\"Ohr\",\"of\":[\"ear\",\"Hai\"]}")).of()).isEqualTo(new Place("in", "Hai", 0, 0));
        assertThat(reader.takeNotes()).hasSize(1);
    }

    @Test
    void aThingOpensWhenAllItsLayersAreKnown() {
        read("{\"thing\":\"Erde\",\"form\":\"earth\",\"real\":12742,\"open\":\"quarter\"}");
        assertThat(all("{\"layer\":\"Kruste\",\"in\":\"Erde\",\"thickness\":35,\"color\":\"brown\"}")).isEmpty();
        assertThat(all("{\"layer\":\"Mantel\",\"in\":\"Erde\",\"thickness\":2865,\"when\":\"Mantel\"}")).isEmpty();
        assertThat(all("{\"layer\":\"Kern\",\"in\":\"Erde\"}")).isEmpty();

        List<SceneElement> elements = all("{\"label\":\"Kern\",\"of\":\"Kern\"}");

        assertThat(elements).hasSize(2);
        assertThat(((SceneElement.Opened) elements.getFirst()).layers()).extracting(SceneElement.Layer::name).containsExactly("Kruste", "Mantel", "Kern");
        List<ShapeSpec.Layer> layers = ((ShapeSpec.Opened) prepared.getLast()).layers();
        assertThat(layers.get(0).thickness()).as("thin, but it can still be seen").isEqualTo(0.04);
        assertThat(layers.get(1).thickness()).as("kilometres from the outside").isCloseTo(2865 / 6371.0, within(0.001));
        assertThat(layers.get(2).thickness()).as("the rest").isCloseTo(3471 / 6371.0, within(0.001));
        assertThat(reader.withoutTarget()).isEmpty();
    }

    @Test
    void aCakeCanBeCutWithoutSayingWhatIsInside() {
        read("{\"thing\":\"Hai\",\"form\":\"shark\",\"open\":\"half\"}");

        assertThat(reader.finish()).singleElement().isInstanceOf(SceneElement.Opened.class);
        assertThat(reader.finish()).as("only once").isEmpty();
    }

    @Test
    void newThingsCanBeBuiltFromParts() {
        read("""
                {"thing":"Blume","form":{"parts":[{"form":"ball","size":0.2,"color":"yellow","name":"Mitte"},
                 {"form":"ball","at":[0,0.5,0],"size":[0.15,0.3,0.05],"repeat":6},{"form":"ball","at":[0.1,0,0.2],"size":0.03,"mirror":true}]}}""");

        List<ShapeSpec.Part> parts = ((ShapeSpec.Model) prepared.getFirst()).parts();
        assertThat(parts).hasSize(1 + 6 + 2);
        assertThat(parts.get(4).position().y()).as("the fourth petal is opposite of the first").isCloseTo(-0.5, within(1e-9));
        assertThat(parts.getFirst().look()).isEqualTo(new ShapeSpec.Look("Mitte", 0xffd44b, null));
    }

    @Test
    void curvesAreForms() {
        read("{\"thing\":\"welle\",\"form\":{\"curve\":\"sin(x)\",\"range\":6.3}}");

        assertThat(prepared).containsExactly(new ShapeSpec.Function(ShapeSpec.Function.Form.GRAPH, "sin(x)", 6.3));
    }

    @Test
    void aSculptureIsRoughUntilItIsFinished() {
        SceneElement.Thing rough = (SceneElement.Thing) read("""
                {"thing":"tier","form":{"sculpture":"axolotl","look":"an axolotl","parts":[{"form":"ball","size":0.5}]}}""");

        assertThat(rough.rough()).isTrue();
        assertThat(reader.takeSculpture()).contains(new SceneReader.Sculpture("axolotl", "an axolotl"));
        assertThat(rough.finished("axolotl", List.of())).returns("axolotl", SceneElement.Thing::address)
                .returns(false, SceneElement.Thing::rough);
    }

    @Test
    void severalTextsArePlacedLikeCopies() {
        SceneElement.Text days = (SceneElement.Text) read("{\"text\":[\"26\",\"27\"],\"x\":\"0.3*i\"}");

        assertThat(days.texts()).containsExactly("26", "27");
        assertThat(days.x().steps()).contains("i");
        assertThat(SceneReader.wordsOf(days)).as("all of them are checked").isEqualTo("26, 27");
    }

    @Test
    void onlyAListWithAnOrderIsNumbered() {
        assertThat(((SceneElement.Items) read("{\"list\":[\"Mehl\",\"Eier\"],\"until\":5}")).numbered()).isFalse();
        assertThat(((SceneElement.Items) read("{\"title\":\"Schritte\",\"list\":[\"rühren\",\"backen\"],\"numbered\":true}")).numbered()).isTrue();
    }

    @Test
    void longTextsAreShortened() {
        assertThat(((SceneElement.Text) read("{\"text\":\"" + "a".repeat(200) + "\"}")).texts().getFirst()).hasSize(70);
    }

    @Test
    void aWeakDisplayIsNotFlooded() {
        read("{\"thing\":\"Teller\",\"form\":\"ball\",\"copies\":10}");
        SceneElement.Thing many = (SceneElement.Thing) read("{\"thing\":\"Erdbeeren\",\"form\":\"ball\",\"copies\":8,\"each\":true,\"at\":[\"on\",\"Teller\"]}");

        assertThat(many.copies()).as("a number is never changed").isEqualTo(8);
        assertThatThrownBy(() -> read("{\"thing\":\"noch mehr\",\"form\":\"ball\",\"copies\":71}")).as("10 + 80 + 71 are too many")
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theSecondTimeOnlyTheDifferenceIsWritten() {
        read("{\"thing\":\"Brot\",\"form\":\"house\",\"size\":0.2,\"color\":\"yellow\",\"x\":0.1,\"y\":0.4,\"does\":\"float\",\"until\":9}");
        SceneElement.Thing brown = (SceneElement.Thing) read("{\"thing\":\"Brot\",\"color\":\"brown\",\"after\":4}");
        SceneElement.Thing higher = (SceneElement.Thing) read("{\"thing\":\"Brot\",\"y\":0.8,\"after\":7}");
        read("{\"thing\":\"Teller\",\"form\":\"ball\"}");
        SceneElement.Thing served = (SceneElement.Thing) read("{\"thing\":\"Brot\",\"at\":[\"on\",\"Teller\"],\"after\":8}");

        assertThat(prepared.get(1)).isEqualTo(new ShapeSpec.Known("house"));
        assertThat(brown.paint().color()).isNotNull().isNotEqualTo(Palette.color("yellow"));
        assertThat(brown.size().steps()).containsExactly(0.2);
        assertThat(brown.does()).isNotNull();
        assertThat(brown.timing().until()).isNull();
        assertThat(List.of(higher.x().steps().getFirst(), higher.y().steps().getFirst())).containsExactly(0.1, 0.8);
        assertThat(higher.paint()).isEqualTo(brown.paint());
        assertThat(higher.does()).as("it has arrived").isNull();
        assertThat(served.x()).as("the place is only described by \"at\"").isNull();
    }

    @Test
    void withANewFormAThingIsDescribedFromTheBeginningButStaysWhereItIs() {
        read("{\"thing\":\"Tier\",\"form\":\"caterpillar\",\"size\":0.4,\"color\":\"green\",\"copies\":3,\"x\":0.5,\"label\":\"Raupe\"}");
        SceneElement.Thing changed = (SceneElement.Thing) read("{\"thing\":\"Tier\",\"form\":\"butterfly\",\"once\":\"Tier\"}");

        assertThat(changed.x().steps()).containsExactly(0.5);
        assertThat(changed.size().steps()).containsExactly(0.4);
        assertThat(changed.copies()).isEqualTo(1);
        assertThat(changed.paint().color()).isEqualTo(Palette.color("green"));
        assertThat(changed.label()).isNull();
        assertThat(changed.timing().once()).containsExactly("Tier");
    }

    @Test
    void aNewThingNeedsAFormButAPartCanGetAName() {
        read("{\"thing\":\"Turm\",\"form\":{\"parts\":[{\"form\":\"cone\",\"size\":0.3,\"name\":\"Dach\"}]}}");

        assertThat(read("{\"thing\":\"Dach\",\"label\":\"Spitze\"}")).isInstanceOf(SceneElement.Label.class);
        assertThatThrownBy(() -> read("{\"thing\":\"Dach\",\"color\":\"red\"}")).hasMessageContaining("part of another thing");
        assertThatThrownBy(() -> read("{\"thing\":\"Tor\",\"color\":\"red\"}")).hasMessageContaining("form");
    }

    @Test
    void aPersonIsDrawnByThePageAndIsNeverCutOpen() {
        SceneElement.Thing child = (SceneElement.Thing) read("{\"thing\":\"Kind\",\"form\":{\"figure\":\"child\",\"mood\":\"sad\",\"pose\":\"reaches\",\"looks\":\"Apfel\"},\"open\":\"half\"}");
        read("{\"thing\":\"Apfel\",\"form\":\"ball\",\"at\":[\"Hand\",\"Kind\"]}");

        assertThat(child.figure()).isEqualTo(new SceneElement.Figure("child", "sad", "reaches", "Apfel", null));
        assertThat(prepared).hasSize(1);
        assertThat(reader.takeNotes()).singleElement().asString().contains("never cut open");
        assertThatThrownBy(() -> read("{\"layer\":\"Herz\",\"in\":\"Kind\"}")).hasMessageContaining("never cut open");
        assertThat(reader.withoutTarget()).isEmpty();
    }

    @Test
    void aJointIsOneOfTheEndsOrANamedPart() {
        SceneElement.Thing arm = (SceneElement.Thing) read("{\"thing\":\"Oberarm\",\"form\":\"bar\",\"pivot\":\"left\"}");
        SceneElement.Thing forearm = (SceneElement.Thing) read("{\"thing\":\"Unterarm\",\"form\":\"bar\",\"pivot\":\"left end\",\"at\":[\"right end\",\"Oberarm\"]}");
        SceneElement.Thing door = (SceneElement.Thing) read("{\"thing\":\"Tür\",\"form\":\"box\",\"pivot\":\"Klinke\"}");

        assertThat(arm.pivot()).isEqualTo("left end");
        assertThat(forearm.at()).isEqualTo(new Place("right end", "Oberarm", 0, 0));
        assertThat(door.pivot()).isNull();
        assertThat(reader.takeNotes()).singleElement().asString().contains("pivot");
    }

    @Test
    void codeIsNoFormula() {
        assertThatThrownBy(() -> read("{\"thing\":\"böse\",\"x\":\"alert(1)\"}")).isInstanceOf(IllegalArgumentException.class);
    }

    private List<SceneElement> all(String line) {
        return reader.read(JsonMapper.shared().readTree(line));
    }

    private SceneElement read(String line) {
        List<SceneElement> elements = all(line);
        return elements.isEmpty() ? null : elements.getLast();
    }
}
