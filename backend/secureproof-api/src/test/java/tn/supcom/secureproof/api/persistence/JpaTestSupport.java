package tn.supcom.secureproof.api.persistence;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.EntityTransaction;
import jakarta.persistence.PersistenceConfiguration;
import jakarta.persistence.PersistenceUnitTransactionType;
import tn.supcom.secureproof.api.store.DistributionEntity;
import tn.supcom.secureproof.api.store.DocumentEntity;
import tn.supcom.secureproof.api.store.DownloadEntity;
import tn.supcom.secureproof.api.store.VerificationEntity;
import tn.supcom.secureproof.audit.AuditEntryEntity;
import tn.supcom.secureproof.iam.session.LoginLockEntity;
import tn.supcom.secureproof.iam.session.RevokedSessionEntity;
import tn.supcom.secureproof.iam.store.UserEntity;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;

/**
 * Real Hibernate on an in-memory H2 database (MySQL mode) loaded with the production
 * schema scripts (backend/db/schema.sql then the numbered migrations), with the same
 * settings as persistence.xml —
 * in particular hibernate.hbm2ddl.auto=validate: if an entity and the script disagree,
 * creating the factory fails.
 */
public final class JpaTestSupport implements AutoCloseable {

    public static final List<Class<?>> ENTITIES = List.of(
            UserEntity.class, RevokedSessionEntity.class, LoginLockEntity.class,
            AuditEntryEntity.class, DocumentEntity.class, VerificationEntity.class,
            DistributionEntity.class, DownloadEntity.class,
            tn.supcom.secureproof.api.store.AnalysisEntity.class);

    /** The DBA scripts, in the order they are applied in production. */
    public static final List<Path> SCRIPTS = List.of(
            Path.of("..", "db", "schema.sql"),
            Path.of("..", "db", "002_document_protection.sql"),
            Path.of("..", "db", "003_distributions.sql"),
            Path.of("..", "db", "004_analyses.sql"));

    public final String jdbcUrl;
    public final EntityManagerFactory emf;
    public final EntityManager em;
    /**
     * Connection that ran the schema script, kept open until close(): H2 evaluates CHECK
     * constraints with the session that created them ("database has been closed" otherwise).
     */
    private final Connection schemaConnection;

    public JpaTestSupport() {
        jdbcUrl = "jdbc:h2:mem:sp" + UUID.randomUUID().toString().replace("-", "")
                + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";
        schemaConnection = runSchemaScript();
        PersistenceConfiguration cfg = new PersistenceConfiguration("secureproof-test")
                .transactionType(PersistenceUnitTransactionType.RESOURCE_LOCAL)
                .property(PersistenceConfiguration.JDBC_URL, jdbcUrl)
                .property(PersistenceConfiguration.JDBC_USER, "sa")
                .property(PersistenceConfiguration.JDBC_PASSWORD, "")
                .property("hibernate.hbm2ddl.auto", "validate")
                .property("hibernate.jdbc.time_zone", "UTC")
                .property("hibernate.type.preferred_instant_jdbc_type", "TIMESTAMP");
        ENTITIES.forEach(cfg::managedClass);
        emf = cfg.createEntityManagerFactory();
        em = emf.createEntityManager();
    }

    private Connection runSchemaScript() {
        Connection c;
        try {
            c = DriverManager.getConnection(jdbcUrl, "sa", "");
        } catch (SQLException e) {
            throw new IllegalStateException("Cannot open the H2 test database", e);
        }
        for (Path script : SCRIPTS) {
            if (!Files.isRegularFile(script)) {
                throw new IllegalStateException("Schema script not found: " + script.toAbsolutePath());
            }
            try (Statement st = c.createStatement()) {
                st.execute("RUNSCRIPT FROM '" + script.toAbsolutePath().normalize().toString().replace('\\', '/') + "'");
            } catch (SQLException e) {
                throw new IllegalStateException(script.getFileName() + " does not run on H2 (MySQL mode)", e);
            }
        }
        return c;
    }

    /** Plain JDBC, to play an attacker or a DBA looking at the raw rows. */
    public Connection jdbc() throws SQLException {
        return DriverManager.getConnection(jdbcUrl, "sa", "");
    }

    /**
     * Wraps every interface call in its own transaction and then clears the persistence
     * context — what @Transactional + a transaction-scoped EntityManager do in WildFly.
     * Reads after a write therefore really come from the database.
     */
    @SuppressWarnings("unchecked")
    public <T> T transactional(Class<T> iface, T target) {
        return (T) Proxy.newProxyInstance(iface.getClassLoader(), new Class<?>[]{iface}, (proxy, method, args) -> {
            EntityTransaction tx = em.getTransaction();
            tx.begin();
            try {
                Object result = method.invoke(target, args);
                tx.commit();
                return result;
            } catch (InvocationTargetException e) {
                if (tx.isActive()) tx.rollback();
                throw e.getCause();
            } catch (RuntimeException e) {
                if (tx.isActive()) tx.rollback();
                throw e;
            } finally {
                em.clear();
            }
        });
    }

    @Override
    public void close() {
        em.close();
        emf.close();
        try {
            schemaConnection.close();
        } catch (SQLException ignored) {
            // in-memory database, nothing to recover
        }
    }
}
