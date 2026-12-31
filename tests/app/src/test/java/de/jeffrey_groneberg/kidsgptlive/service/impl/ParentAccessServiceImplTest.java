package de.jeffrey_groneberg.kidsgptlive.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Optional;

import de.jeffrey_groneberg.kidsgptlive.dao.SettingDao;
import de.jeffrey_groneberg.kidsgptlive.model.Setting;
import de.jeffrey_groneberg.kidsgptlive.service.ParentAccessService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ParentAccessServiceImplTest {
    private final SettingDao settings = mock(SettingDao.class);
    private final MovableClock clock = new MovableClock();
    private final ParentAccessServiceImpl access = new ParentAccessServiceImpl(settings, clock);

    @BeforeEach
    void choosePin() {
        when(settings.save(any(Setting.class))).thenAnswer(call -> {
            when(settings.findById("pin")).thenReturn(Optional.of(call.getArgument(0)));
            return call.getArgument(0);
        });
        access.choosePin("2468");
    }

    @Test
    void theRightPinOpensForAWhile() {
        String token = access.open("2468").orElseThrow();
        assertThat(access.isOpen(token)).isTrue();

        clock.now = clock.now.plus(ParentAccessService.OPEN_FOR).plusSeconds(1);

        assertThat(access.isOpen(token)).isFalse();
    }

    @Test
    void afterFiveMistakesEvenTheRightPinHasToWait() {
        for (int i = 0; i < 5; i++) {
            assertThat(access.open("0000")).isEmpty();
        }
        assertThat(access.open("2468")).isEmpty();

        clock.now = clock.now.plus(Duration.ofMinutes(5)).plusSeconds(1);

        assertThat(access.open("2468")).isPresent();
    }

    @Test
    void aNewPinClosesEverything() {
        String token = access.open("2468").orElseThrow();
        access.choosePin("1357");
        assertThat(access.isOpen(token)).isFalse();
        assertThat(access.isOpen("invented")).isFalse();
    }

    @Test
    void thePinNeedsDigits() {
        assertThatIllegalArgumentException().isThrownBy(() -> access.choosePin("12a4"));
    }

    private static final class MovableClock extends Clock {
        private Instant now = Instant.parse("2026-12-24T18:00:00Z");

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }
}
