package de.jeffrey_groneberg.kidsgptlive.client.azure;

import com.azure.core.credential.AccessToken;
import com.azure.core.credential.TokenCredential;
import com.azure.core.credential.TokenRequestContext;

import java.time.OffsetDateTime;

import de.jeffrey_groneberg.kidsgptlive.service.port.ModelException;
import org.springframework.stereotype.Component;

/**
 * Gives out the token for the models in Foundry. Who signs in is decided by the Azure starter: the managed identity on App Service, and
 * the account of {@code az login} on a laptop. Azure's own clients keep their token themselves. We talk to the models without them, so
 * we keep it here.
 */
@Component
public class AzureLogin {
    private static final TokenRequestContext FOUNDRY = new TokenRequestContext().addScopes("https://cognitiveservices.azure.com/.default");

    private final TokenCredential credential;
    private AccessToken token;

    AzureLogin(TokenCredential credential) {
        this.credential = credential;
    }

    /**
     * The same token until shortly before it expires.
     *
     * @throws ModelException when nobody is signed in
     */
    public synchronized String token() {
        if (token == null || token.getExpiresAt().isBefore(OffsetDateTime.now().plusMinutes(5))) {
            token = request();
        }
        return token.getToken();
    }

    /** The value for the HTTP header "Authorization". */
    public String bearer() {
        return "Bearer " + token();
    }

    private AccessToken request() {
        try {
            return credential.getTokenSync(FOUNDRY);
        } catch (RuntimeException e) {
            throw new ModelException("Nobody is signed in to Azure", e);
        }
    }
}
