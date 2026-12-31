package de.jeffrey_groneberg.kidsgptlive.service.impl;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

import de.jeffrey_groneberg.kidsgptlive.dao.SettingDao;
import de.jeffrey_groneberg.kidsgptlive.model.InvalidInputException;
import de.jeffrey_groneberg.kidsgptlive.model.Setting;
import de.jeffrey_groneberg.kidsgptlive.model.Text;
import de.jeffrey_groneberg.kidsgptlive.service.ParentAccessService;
import org.springframework.stereotype.Service;

/** Tokens live in memory only, so a restart closes the parent area. */
@Service
class ParentAccessServiceImpl implements ParentAccessService {
    private static final Duration PAUSE_AFTER_MISTAKES = Duration.ofMinutes(5);
    private static final int MISTAKES_ALLOWED = 5;
    private static final String NAME = "pin";

    private final SettingDao settings;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, Instant> tokens = new ConcurrentHashMap<>();
    private int mistakes;
    private Instant pausedUntil = Instant.MIN;

    ParentAccessServiceImpl(SettingDao settings, Clock clock) {
        this.settings = settings;
        this.clock = clock;
    }

    @Override
    public boolean pinChosen() {
        return settings.existsById(NAME);
    }

    @Override
    public void choosePin(String pin) {
        if (pin == null || !pin.matches("\\d{4,8}")) {
            throw new InvalidInputException(Text.PIN_LENGTH);
        }
        byte[] salt = new byte[16];
        random.nextBytes(salt);
        settings.save(new Setting(NAME, HexFormat.of().formatHex(salt) + ":" + scrambled(pin, salt)));
        tokens.clear();
    }

    @Override
    public synchronized Optional<String> open(String pin) {
        Setting saved = settings.findById(NAME).orElse(null);
        if (saved == null || pin == null || paused()) {
            return Optional.empty();
        }
        String[] saltAndPin = saved.getValue().split(":");
        String given = scrambled(pin, HexFormat.of().parseHex(saltAndPin[0]));
        // isEqual always takes the same time, so nobody can learn from how fast it answers.
        if (!MessageDigest.isEqual(given.getBytes(), saltAndPin[1].getBytes())) {
            if (++mistakes >= MISTAKES_ALLOWED) {
                mistakes = 0;
                pausedUntil = clock.instant().plus(PAUSE_AFTER_MISTAKES);
            }
            return Optional.empty();
        }
        mistakes = 0;
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = HexFormat.of().formatHex(bytes);
        tokens.put(token, clock.instant().plus(OPEN_FOR));
        return Optional.of(token);
    }

    @Override
    public boolean paused() {
        return clock.instant().isBefore(pausedUntil);
    }

    @Override
    public boolean isOpen(String token) {
        Instant end = token == null ? null : tokens.get(token);
        if (end == null) {
            return false;
        }
        if (clock.instant().isAfter(end)) {
            tokens.remove(token);
            return false;
        }
        return true;
    }

    @Override
    public void close(String token) {
        if (token != null) {
            tokens.remove(token);
        }
    }

    /** A short PIN is easy to guess from a stolen file, so guessing is made as slow as possible. */
    private static String scrambled(String pin, byte[] salt) {
        try {
            PBEKeySpec key = new PBEKeySpec(pin.toCharArray(), salt, 310_000, 256);
            return HexFormat.of().formatHex(
                    SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(key).getEncoded());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
