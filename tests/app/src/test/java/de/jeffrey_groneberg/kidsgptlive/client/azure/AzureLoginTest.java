package de.jeffrey_groneberg.kidsgptlive.client.azure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

import com.azure.core.credential.AccessToken;
import com.azure.core.credential.TokenCredential;
import de.jeffrey_groneberg.kidsgptlive.service.port.ModelException;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Mono;

class AzureLoginTest {
    private final Deque<Mono<AccessToken>> answers = new ArrayDeque<>();
    private final TokenCredential azure = request -> {
        assertThat(request.getScopes()).containsExactly("https://cognitiveservices.azure.com/.default");
        return answers.remove();
    };
    private final AzureLogin login = new AzureLogin(azure);

    @Test
    void asksAzureOnlyOnceBecauseOnALaptopEveryQuestionStartsAProgram() {
        answers.add(token("first", Duration.ofHours(1)));

        assertThat(List.of(login.bearer(), login.bearer(), login.token())).containsExactly("Bearer first", "Bearer first", "first");
    }

    @Test
    void getsANewTokenBeforeTheOldOneExpires() {
        answers.add(token("nearly over", Duration.ofMinutes(4)));
        answers.add(token("new", Duration.ofHours(1)));

        assertThat(login.token()).isEqualTo("nearly over");
        assertThat(login.token()).isEqualTo("new");
    }

    @Test
    void worksAsSoonAsSomebodyHasSignedIn() {
        answers.add(Mono.error(new IllegalStateException("Please run 'az login'")));
        answers.add(token("after az login", Duration.ofHours(1)));

        assertThatThrownBy(login::token).isInstanceOf(ModelException.class).hasMessageContaining("Nobody is signed in to Azure");
        assertThat(login.token()).isEqualTo("after az login");
    }

    private static Mono<AccessToken> token(String text, Duration valid) {
        return Mono.just(new AccessToken(text, OffsetDateTime.now().plus(valid)));
    }
}
