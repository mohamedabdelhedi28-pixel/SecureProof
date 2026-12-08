package tn.supcom.secureproof.iam.store;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.Initialized;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

/**
 * Creates the initial administrator when the application starts (and not lazily on the
 * first request), through the transactional {@link IdentityStore#seedInitialAdmin()}.
 */
@ApplicationScoped
public class InitialAdminSeeder {

    @Inject
    IdentityStore identityStore;

    void onStartup(@Observes @Initialized(ApplicationScoped.class) Object ignored) {
        identityStore.seedInitialAdmin();
    }
}
