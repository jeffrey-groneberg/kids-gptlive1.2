package de.jeffrey_groneberg.kidsgptlive.service.shape;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.within;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

import de.jeffrey_groneberg.kidsgptlive.model.shape.ShapeSpec;
import de.jeffrey_groneberg.kidsgptlive.model.shape.ShapeSpec.Function.Form;
import de.jeffrey_groneberg.kidsgptlive.model.shape.ShapeSpec.Part;
import de.jeffrey_groneberg.kidsgptlive.model.shape.ShapeSpec.Point;
import org.junit.jupiter.api.Test;

/** Every kind of shape ends in the same three layers. */
class ShapeBakerTest {
    private static final int SIZE = ShapeBaker.SIZE;
    private final ShapeRenderer renderer = new ShapeRenderer();

    @Test
    void aCircleHasTheRightDistancesAndIsHighestInTheMiddle() {
        Layers circle = bake(renderer.function(new ShapeSpec.Function(Form.AREA, "1 - x^2 - y^2", 1)));

        double radius = 0.43 * SIZE;
        assertThat(circle.distance(SIZE / 2, SIZE / 2)).isEqualTo(-ShapeBaker.FARTHEST, within(0.5));
        assertThat(circle.distance((int) (SIZE / 2 + radius), SIZE / 2)).isEqualTo(0, within(1.5));
        assertThat(circle.distance(SIZE / 2 + (int) radius + 10, SIZE / 2)).isEqualTo(10, within(1.5));
        assertThat(circle.height(SIZE / 2, SIZE / 2)).isGreaterThan(0.98);
        assertThat(circle.height(4, 4)).isZero();
    }

    @Test
    void theQuartersOfACircleFitTogether() {
        Layers quarter = bake(renderer.function(new ShapeSpec.Function(Form.AREA, "min(1 - x^2 - y^2, min(x, y))", 1)));

        // Its corner stays where the middle of the whole circle is, and it is as large as in the whole circle.
        assertThat(quarter.distance(SIZE / 2 + 3, SIZE / 2 - 4)).isNegative();
        assertThat(quarter.distance(SIZE / 2 - 4, SIZE / 2 - 4)).isPositive();
        assertThat(quarter.distance(SIZE / 2 + (int) (0.43 * SIZE) - 3, SIZE / 2 - 6)).isNegative();
    }

    @Test
    void whatIsTooLargeIsNotCutOff() {
        Layers tooLarge = bake(renderer.function(new ShapeSpec.Function(Form.POLAR, "1.15", 1)));

        assertThat(tooLarge.distance(SIZE / 2 + (int) (0.43 * SIZE), SIZE / 2)).isEqualTo(0, within(2.0));
    }

    @Test
    void aLetterHasHoles() {
        Layers letter = bake(renderer.text(new ShapeSpec.Text("O")));

        assertThat(letter.distance(SIZE / 2, SIZE / 2)).isPositive();
    }

    @Test
    void aModelKeepsItsDepth() {
        Point none = new Point(0, 0, 0);
        Layers model = bake(renderer.model(new ShapeSpec.Model(List.of(
                new Part(Part.Form.BALL, new Point(-0.6, 0, 0.5), none, new Point(0.3, 0.3, 0.3), 0, false),
                new Part(Part.Form.BALL, new Point(0.6, 0, -0.5), none, new Point(0.3, 0.3, 0.3), 0, false)), 0.05)));

        assertThat(model.height(SIZE / 5, SIZE / 2)).isGreaterThan(model.height(SIZE * 4 / 5, SIZE / 2) + 0.4);
    }

    @Test
    void anEmptyShapeIsRefused() {
        assertThatIllegalArgumentException().isThrownBy(() ->
                bake(renderer.function(new ShapeSpec.Function(Form.AREA, "0 - 1", 1))));
    }

    private static Layers bake(Relief relief) {
        return new Layers(ByteBuffer.wrap(ShapeBaker.bake(relief)).order(ByteOrder.LITTLE_ENDIAN));
    }

    private record Layers(ByteBuffer file) {
        double distance(int x, int y) {
            return file.getShort((y * SIZE + x) * 2) / 32767.0 * ShapeBaker.FARTHEST;
        }

        double height(int x, int y) {
            return (file.getShort(SIZE * SIZE * 2 + (y * SIZE + x) * 2) & 0xffff) / 65535.0;
        }
    }
}
