package com.budsbaz;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Import;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/** Boots the whole app against PostGIS: migrations run, seed data exists, security defaults hold. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("local")
class ApplicationSmokeTest {

    @Autowired
    TestRestTemplate http;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void healthIsUp() {
        ResponseEntity<String> response = http.getForEntity("/actuator/health", String.class);
        assertThat(response.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(response.getBody()).contains("UP");
    }

    @Test
    void migrationsSeedLaunchBrandsAndAreas() {
        Integer brands = jdbc.queryForObject("select count(*) from brands", Integer.class);
        Integer areas = jdbc.queryForObject("select count(*) from areas where name = 'Koramangala'", Integer.class);
        assertThat(brands).isEqualTo(8);
        assertThat(areas).isEqualTo(1);
    }

    @Test
    void postgisAndTrigramExtensionsAreInstalled() {
        Integer extensions = jdbc.queryForObject(
                "select count(*) from pg_extension where extname in ('postgis', 'pg_trgm')", Integer.class);
        assertThat(extensions).isEqualTo(2);
    }

    @Test
    void unknownApiPathsAreRefusedUntilAuthExists() {
        ResponseEntity<String> response = http.getForEntity("/api/v1/anything", String.class);
        assertThat(response.getStatusCode().is4xxClientError()).isTrue();
    }
}
