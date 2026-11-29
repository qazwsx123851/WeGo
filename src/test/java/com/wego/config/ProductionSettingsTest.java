package com.wego.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What application-prod.yml says, checked against what the server really does. Production's
 * profile is not started by any test, so a setting that stops matching goes unnoticed: the
 * list of compressed types named application/javascript, and the scripts went out
 * uncompressed once Spring called them text/javascript (Spring Framework 6.2).
 *
 * @contract
 *   - every kind of text file the site serves is in the list of compressed types, under
 *     the content type Spring gives it
 *   - the database schema is validated, never changed
 *   - the default error answer says nothing about the failure
 */
@DisplayName("Production settings")
class ProductionSettingsTest {

    private static final PropertySource<?> PRODUCTION = load();

    private static PropertySource<?> load() {
        try {
            return new YamlPropertySourceLoader()
                    .load("production", new ClassPathResource("application-prod.yml")).get(0);
        } catch (IOException e) {
            throw new IllegalStateException("application-prod.yml cannot be read", e);
        }
    }

    private static List<String> compressedTypes() {
        List<String> types = new ArrayList<>();
        for (int i = 0; PRODUCTION.containsProperty("server.compression.mime-types[" + i + "]"); i++) {
            types.add(String.valueOf(PRODUCTION.getProperty("server.compression.mime-types[" + i + "]")));
        }
        return types;
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"app.js", "styles.css", "icons.svg", "manifest.json"})
    @DisplayName("a static text file is compressed: its content type is in the list")
    void staticFiles_areCompressed(String file) {
        MediaType type = MediaTypeFactory.getMediaType(file).orElseThrow();

        assertThat(PRODUCTION.getProperty("server.compression.enabled")).isEqualTo(true);
        assertThat(compressedTypes()).as("the content type of %s", file).contains(type.toString());
    }

    @Test
    @DisplayName("pages are compressed")
    void pages_areCompressed() {
        assertThat(compressedTypes()).contains(MediaType.TEXT_HTML_VALUE);
    }

    @Test
    @DisplayName("the schema is validated, not changed")
    void schema_isValidated() {
        assertThat(PRODUCTION.getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");
    }

    @Test
    @DisplayName("the default error answer gives nothing away, under the names Spring Boot 4 reads")
    void errorAnswer_saysNothing() {
        assertThat(PRODUCTION.getProperty("spring.web.error.include-message")).isEqualTo("never");
        assertThat(PRODUCTION.getProperty("spring.web.error.include-binding-errors")).isEqualTo("never");
        assertThat(PRODUCTION.getProperty("spring.web.error.include-stacktrace")).isEqualTo("never");
        assertThat(PRODUCTION.containsProperty("server.error.include-message")).isFalse();
    }
}
