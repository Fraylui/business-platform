package com.businessplatform.apikey.application;

import com.businessplatform.apikey.ApiClient;
import com.businessplatform.apikey.ApiKeyAuthenticator;
import com.businessplatform.apikey.ApiScope;
import com.businessplatform.apikey.application.port.ApiKeyStore;
import com.businessplatform.apikey.application.port.ApiKeyStore.KeyView;
import com.businessplatform.apikey.domain.ApiKeyRules;
import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.Permission;
import java.security.SecureRandom;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Creating, listing and revoking a business's keys, and recognizing a key when another system presents it. */
@Service
public class ApiKeyUseCases implements ApiKeyAuthenticator {

    private final ApiKeyStore store;
    private final SecureRandom random = new SecureRandom();

    public ApiKeyUseCases(ApiKeyStore store) {
        this.store = store;
    }

    /** The new key, shown only in this answer, and its listing. */
    public record CreatedKey(KeyView key, String secret) {}

    public List<KeyView> keys(AccessContext context) {
        requireConfigure(context);
        return store.keys(context.businessId());
    }

    public CreatedKey create(AccessContext context, String name, List<ApiScope> scopes) {
        requireConfigure(context);
        var cleanName = ApiKeyRules.validatedName(name);
        var cleanScopes = ApiKeyRules.validatedScopes(scopes);
        var businessId = context.businessId();
        if (store.activeCount(businessId) >= ApiKeyRules.MAX_ACTIVE) {
            throw new DomainException(Kind.CONFLICT, "TOO_MANY_API_KEYS", "Puedes tener hasta %d llaves activas. Revoca una que no uses.".formatted(ApiKeyRules.MAX_ACTIVE));
        }
        var generated = ApiKeyRules.generate(random);
        var id = store.insert(businessId, cleanName, generated.prefix(), ApiKeyRules.hash(generated.key()), cleanScopes, context.personId());
        var view = store.keys(businessId).stream().filter(item -> item.id().equals(id)).findFirst().orElseThrow();
        return new CreatedKey(view, generated.key());
    }

    public void revoke(AccessContext context, UUID keyId) {
        requireConfigure(context);
        if (!store.revoke(context.businessId(), keyId)) {
            throw DomainException.notFound();
        }
    }

    @Override
    public Optional<ApiClient> authenticate(String presentedKey) {
        var prefix = ApiKeyRules.prefixOf(presentedKey);
        if (prefix == null) {
            return Optional.empty();
        }
        return store.findByPrefix(prefix)
                .filter(stored -> ApiKeyRules.matches(presentedKey, stored.secretHash()))
                .filter(stored -> !stored.revoked() && stored.businessActive())
                .map(stored -> {
                    store.touch(stored.id());
                    return new ApiClient(stored.id(), stored.businessId(), stored.scopes());
                });
    }

    private static void requireConfigure(AccessContext context) {
        if (!context.owner() && !context.has(Permission.BUSINESS_CONFIGURE)) {
            throw DomainException.forbidden();
        }
    }
}
