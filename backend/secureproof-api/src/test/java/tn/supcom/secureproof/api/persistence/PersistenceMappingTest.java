package tn.supcom.secureproof.api.persistence;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The entities, the SQL schema and persistence.xml must agree, otherwise WildFly refuses
 * to deploy (hbm2ddl=validate). This test catches it at build time, without a server.
 */
class PersistenceMappingTest {

    private static final Path PERSISTENCE_XML = Path.of("src", "main", "resources", "META-INF", "persistence.xml");

    @Test
    void productionSchemaScript_matchesTheEntities() {
        assertDoesNotThrow(() -> {
            try (JpaTestSupport ignored = new JpaTestSupport()) {
                // building the factory with hbm2ddl=validate is the assertion
            }
        });
    }

    @Test
    void persistenceXml_listsExactlyTheEntities() throws Exception {
        String xml = Files.readString(PERSISTENCE_XML);
        Set<String> listed = Pattern.compile("<class>\\s*([\\w.]+)\\s*</class>").matcher(xml).results()
                .map(m -> m.group(1)).collect(Collectors.toSet());
        Set<String> expected = JpaTestSupport.ENTITIES.stream().map(Class::getName).collect(Collectors.toSet());
        assertEquals(expected, listed);
        assertTrue(xml.contains("<exclude-unlisted-classes>true</exclude-unlisted-classes>"));
    }

    @Test
    void persistenceXml_neverLetsHibernateChangeTheSchema() throws Exception {
        String xml = Files.readString(PERSISTENCE_XML);
        assertTrue(xml.contains("name=\"hibernate.hbm2ddl.auto\" value=\"validate\""));
        assertTrue(xml.contains("name=\"jakarta.persistence.schema-generation.database.action\" value=\"none\""));
        assertFalse(xml.matches("(?s).*<property name=\"(hibernate|jakarta\\.persistence)\\.jdbc\\.(url|user|password)\".*"),
                "connection details belong to the WildFly datasource, not to the application");
        assertTrue(xml.contains("<jta-data-source>java:jboss/datasources/SecureProofDS</jta-data-source>"));
    }
}
