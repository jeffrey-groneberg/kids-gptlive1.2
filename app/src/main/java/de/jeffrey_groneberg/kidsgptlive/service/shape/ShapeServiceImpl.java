package de.jeffrey_groneberg.kidsgptlive.service.shape;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Supplier;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import de.jeffrey_groneberg.kidsgptlive.model.AgeGroup;
import de.jeffrey_groneberg.kidsgptlive.model.scene.SceneElement.Spot;
import de.jeffrey_groneberg.kidsgptlive.model.Objection;
import de.jeffrey_groneberg.kidsgptlive.model.shape.KnownShape;
import de.jeffrey_groneberg.kidsgptlive.model.shape.ShapeSpec;
import de.jeffrey_groneberg.kidsgptlive.model.shape.ShapeSpec.Cut;
import de.jeffrey_groneberg.kidsgptlive.service.SafetyService;
import de.jeffrey_groneberg.kidsgptlive.service.ShapeService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

@Service
class ShapeServiceImpl implements ShapeService {
    private static final Logger log = LoggerFactory.getLogger(ShapeServiceImpl.class);
    private static final int MOST_KEPT = 400;
    /** Four rays for each point of the picture make smooth edges between the layers. */
    private static final int FINE = 2 * ShapeBaker.DETAIL_SIZE;
    /** Shorter texts are numbers and single letters. They cannot hurt anybody. */
    private static final int SHORTEST_WORD = 3;

    private final ShapeLibrary library;
    private final ShapeRenderer renderer;
    private final Sculptor sculptor;
    private final SafetyService safety;

    private record Ready(byte[] layers, Form form) {
    }

    /** Prepared shapes by address. The one that was not used for the longest time leaves first. */
    private final Map<String, Ready> ready = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Ready> eldest) {
            return size() > MOST_KEPT;
        }
    };

    ShapeServiceImpl(ShapeLibrary library, ShapeRenderer renderer, Sculptor sculptor, SafetyService safety) {
        this.library = library;
        this.renderer = renderer;
        this.sculptor = sculptor;
        this.safety = safety;
    }

    /** Prepares the library while nobody waits for it. Afterwards every sculpture is there at once. */
    @EventListener(ApplicationReadyEvent.class)
    void prepareLibrary() {
        // This calculates for a minute. A virtual thread would block one of the few places that all talks share for so long.
        Thread.ofPlatform().daemon().name("shapes").priority(Thread.MIN_PRIORITY).start(() -> {
            for (KnownShape shape : library.all()) {
                try {
                    known(shape.id());
                } catch (RuntimeException e) {
                    log.warn("The shape {} cannot be used: {}", shape.id(), e.getMessage());
                }
            }
            log.info("The shapes are ready");
        });
    }

    @Override
    public List<KnownShape> builtIn() {
        return library.builtIn();
    }

    @Override
    public List<KnownShape> library() {
        return library.all();
    }

    @Override
    public Optional<byte[]> picture(String id) {
        return library.byId(id).map(shape -> {
            try {
                return library.picture(shape.id());
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }

    @Override
    public Form prepare(ShapeSpec spec, AgeGroup age) {
        if (spec instanceof ShapeSpec.Text text) {
            allowed(text, age);
        }
        if (spec instanceof ShapeSpec.Known known) {
            return known(known.id());
        }
        return calculated(spec, () -> relief(spec));
    }

    private Relief relief(ShapeSpec spec) {
        return switch (spec) {
            case ShapeSpec.Text text -> renderer.text(text);
            case ShapeSpec.Function function -> renderer.function(function);
            case ShapeSpec.Model model -> renderer.model(model);
            case ShapeSpec.Known known -> sculpture(known.id());
            case ShapeSpec.Opened opened -> opened(opened);
        };
    }

    private Relief opened(ShapeSpec.Opened opened) {
        Volume volume = volume(opened.outside());
        // A sculpture only has a front, so it cannot be seen from above and is hardly turned.
        boolean isFlat = volume instanceof ReliefVolume;
        Cut cut = isFlat && opened.cut() == Cut.TOP ? Cut.HALF : opened.cut();
        ShapeSpec.View view = switch (cut) {
            case QUARTER -> isFlat ? new ShapeSpec.View(9, 7) : new ShapeSpec.View(28, 22);
            case HALF -> isFlat ? new ShapeSpec.View(7, 5) : new ShapeSpec.View(18, 12);
            case TOP -> new ShapeSpec.View(0, 42);
        };
        return ModelSculptor.sculpt(new OpenedVolume(volume, cut, opened.layers()), view, FINE);
    }

    private Volume volume(ShapeSpec spec) {
        return switch (spec) {
            case ShapeSpec.Model model -> ShapeRenderer.volume(model);
            case ShapeSpec.Known known -> new ReliefVolume(sculpture(known.id()));
            case ShapeSpec.Text text -> new ReliefVolume(renderer.text(text));
            case ShapeSpec.Function function -> new ReliefVolume(renderer.function(function));
            case ShapeSpec.Opened opened -> throw new IllegalArgumentException("It is already open");
        };
    }

    private Relief sculpture(String id) {
        KnownShape entry = library.byId(id).orElseThrow(() -> new IllegalArgumentException("There is no finished sculpture \"" + id + "\"."));
        try {
            return renderer.picture(library.picture(entry.id()));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public Form sculpt(String name, String look, AgeGroup age) {
        String id = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        if (id.isEmpty()) {
            throw new IllegalArgumentException("The sculpture has no name");
        }
        if (library.byId(id).isPresent()) {
            return known(id);
        }
        safety.objectionTo(name + ". " + look, age).ifPresent(ShapeServiceImpl::refuse);
        byte[] png = sculptor.sculpt(look);
        safety.objectionToPicture(png, age).ifPresent(ShapeServiceImpl::refuse);
        // Before it is learned: a drawing without a clear outline would fail here.
        Form form = keep(id, renderer.picture(png));
        library.learn(id, look, png);
        return form;
    }

    @Override
    public Optional<byte[]> layers(String address) {
        synchronized (ready) {
            Ready known = ready.get(address);
            if (known != null) {
                return Optional.of(known.layers());
            }
        }
        return library.byId(address).map(entry -> {
            known(entry.id());
            synchronized (ready) {
                return ready.get(address).layers();
            }
        });
    }

    private Form known(String id) {
        return kept(id).orElseGet(() -> keep(id, sculpture(id)));
    }

    private Form calculated(ShapeSpec spec, Supplier<Relief> relief) {
        String address = "c-" + fingerprint(spec.toString());
        return kept(address).orElseGet(() -> keep(address, relief.get()));
    }

    private Optional<Form> kept(String address) {
        synchronized (ready) {
            return Optional.ofNullable(ready.get(address)).map(Ready::form);
        }
    }

    private ShapeSpec.Text allowed(ShapeSpec.Text text, AgeGroup age) {
        if (text.text().chars().filter(Character::isLetter).count() >= SHORTEST_WORD) {
            safety.objectionTo(text.text(), age).ifPresent(ShapeServiceImpl::refuse);
        }
        return text;
    }

    private static void refuse(Objection objection) {
        throw new IllegalArgumentException("It must not be shown: " + objection);
    }

    private Form keep(String address, Relief relief) {
        byte[] layers = ShapeBaker.bake(relief);
        List<Spot> spots = new ArrayList<>();
        if (relief.looks() != null) {
            for (Relief.Seen seen : relief.fitted(ShapeBaker.DETAIL_SIZE).looks().seen()) {
                spots.add(new Spot(seen.look().name() == null ? "" : seen.look().name(), spots.size() + 1, seen.look().liquid(), seen.x(), seen.y()));
            }
        }
        library.byId(address).ifPresent(shape -> shape.points().forEach((name, at) ->
                spots.add(new Spot(name, 0, null, at.getFirst(), at.getLast()))));
        Form form = new Form(address, List.copyOf(spots));
        synchronized (ready) {
            ready.put(address, new Ready(layers, form));
        }
        return form;
    }

    private static String fingerprint(String text) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash, 0, 8);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
