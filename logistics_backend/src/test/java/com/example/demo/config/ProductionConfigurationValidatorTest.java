package com.example.demo.config;

import com.example.demo.routing.AppRoutingProperties;
import com.example.demo.routing.OsrmProperties;
import com.example.demo.security.AppSecurityProperties;
import com.example.demo.security.JwtProperties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

class ProductionConfigurationValidatorTest {

    private static final String VALID_JWT_SECRET =
            "base64:dGhpc19pc19hX3N0cm9uZ19yYW5kb21fNDhfYnl0ZV9qd3Rfa2V5X2Zvcl9wcm9kXzIwMjY=";
    private static final String VALID_MFA_KEY =
            "base64:u7F2qK9xP4mW8zR1tY6vB3nM5cQ0wE9rT2yU4iO6pA8=";

    private final ApplicationContextRunner baseRunner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withInitializer(context -> {
                var sources = context.getEnvironment().getPropertySources();
                java.util.List<String> envSources = new java.util.ArrayList<>();
                sources.forEach(ps -> {
                    if (ps.getName().contains(".env")) {
                        envSources.add(ps.getName());
                    }
                });
                envSources.forEach(sources::remove);
            })
            .withUserConfiguration(ValidatorTestConfig.class)
            .withBean(ProductionConfigurationValidator.class);

    @Configuration
    @EnableConfigurationProperties({
            JwtProperties.class,
            AppSecurityProperties.class,
            OsrmProperties.class,
            AppInfrastructureProperties.class,
            AppRoutingProperties.class
    })
    static class ValidatorTestConfig {
    }

    @Test
    void prodProfileRejectsMissingOrPlaceholderOrShortJwtSecret() {
        // Missing / empty JWT_SECRET
        baseRunner
                .withPropertyValues(validProdPropertiesWithoutJwt())
                .withPropertyValues("spring.profiles.active=prod", "jwt.secret=")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .isInstanceOf(IllegalStateException.class)
                            .hasMessageContaining("JWT_SECRET");
                });

        // Known placeholder JWT secret
        baseRunner
                .withPropertyValues(validProdPropertiesWithoutJwt())
                .withPropertyValues(
                        "spring.profiles.active=prod",
                        "jwt.secret=change-me-in-production-min-32-chars")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .isInstanceOf(IllegalStateException.class)
                            .hasMessageContaining("placeholder");
                });

        // Under 32 bytes JWT secret
        baseRunner
                .withPropertyValues(validProdPropertiesWithoutJwt())
                .withPropertyValues(
                        "spring.profiles.active=prod",
                        "jwt.secret=short-key-under-32-bytes!")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .isInstanceOf(IllegalStateException.class)
                            .hasMessageContaining("at least 32 bytes");
                });
    }

    @Test
    void prodProfileCollectsAllViolationsIncludingDbCorsOsrmCookieMfaAndSeedCredentials() {
        baseRunner
                .withPropertyValues(
                        "spring.profiles.active=prod",
                        "jwt.secret=change-me-in-production-min-32-chars",
                        "app.security.mfa-encryption-key=too-short",
                        "spring.datasource.url=jdbc:mysql://db.internal:3306/logistics",
                        "spring.datasource.username=logistics",
                        "spring.datasource.password=",
                        "cors.allowed-origins=http://localhost:5173",
                        "osrm.base-url=http://router.project-osrm.org",
                        "app.security.cookie.secure=false",
                        "jwt.cookie.secure=false",
                        "app.seed.admin-email=admin@acme.com",
                        "app.seed.admin-password=weak",
                        "app.seed.operator-email=operator@acme.com",
                        "app.seed.operator-password=ValidOper!Pass#2026"
                )
                .run(context -> {
                    assertThat(context).hasFailed();
                    Throwable failure = context.getStartupFailure();
                    assertThat(failure).isInstanceOf(IllegalStateException.class);
                    String msg = failure.getMessage();
                    assertThat(msg)
                            .contains("JWT_SECRET")
                            .contains("MFA_ENCRYPTION_KEY")
                            .contains("DB_PASSWORD")
                            .contains("CORS_ALLOWED_ORIGINS")
                            .contains("OSRM_BASE_URL")
                            .contains("SEED_ADMIN_PASSWORD")
                            .contains("cookie.secure");
                    // Must never leak raw secret strings in failure message
                    assertThat(msg).doesNotContain("change-me-in-production-min-32-chars");
                });
    }

    @Test
    void prodProfileSucceedsWithValidSecretsHttpsOriginsAndPrivateOrHttpsOsrm() {
        baseRunner
                .withPropertyValues(validProdPropertiesWithoutJwt())
                .withPropertyValues(
                        "spring.profiles.active=prod",
                        "jwt.secret=" + VALID_JWT_SECRET)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(ProductionConfigurationValidator.class);
                });
    }

    @Test
    void devProfileLoadsLocalDefaultsCleanlyWithoutProductionSecrets() {
        baseRunner
                .withPropertyValues("spring.profiles.active=dev")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getEnvironment().getProperty("cors.allowed-origins"))
                            .isEqualTo("http://localhost:5173");
                    assertThat(context.getEnvironment().getProperty("osrm.base-url"))
                            .isEqualTo("http://localhost:5000");
                    assertThat(context.getEnvironment().getProperty("app.infra.redis.host"))
                            .isEqualTo("localhost");
                    assertThat(context.getEnvironment().getProperty("app.infra.redis.port"))
                            .isEqualTo("6379");
                    assertThat(context.getEnvironment().getProperty("app.routing.speed.default-fallback-kmh"))
                            .isEqualTo("50.0");
                });
    }

    @Test
    void prodProfileRejectsSwaggerUnlessExplicitlyAllowedForAdmin() {
        baseRunner
                .withPropertyValues(validProdPropertiesWithoutJwt())
                .withPropertyValues(
                        "spring.profiles.active=prod",
                        "jwt.secret=" + VALID_JWT_SECRET,
                        "springdoc.swagger-ui.enabled=true",
                        "springdoc.api-docs.enabled=true")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .isInstanceOf(IllegalStateException.class)
                            .hasMessageContaining("springdoc.swagger-ui.enabled");
                });

        baseRunner
                .withPropertyValues(validProdPropertiesWithoutJwt())
                .withPropertyValues(
                        "spring.profiles.active=prod",
                        "jwt.secret=" + VALID_JWT_SECRET,
                        "springdoc.swagger-ui.enabled=true",
                        "springdoc.api-docs.enabled=true",
                        "app.security.allow-admin-swagger=true")
                .run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    void prodProfileRejectsHealthShowDetailsAlwaysDangerousExposureAndSharedManagementPort() {
        baseRunner
                .withPropertyValues(validProdPropertiesWithoutJwt())
                .withPropertyValues(
                        "spring.profiles.active=prod",
                        "jwt.secret=" + VALID_JWT_SECRET,
                        "server.port=8080",
                        "app.infra.server-port=8080",
                        "management.server.port=8080",
                        "management.endpoint.health.show-details=always",
                        "management.endpoints.web.exposure.include=health,env,heapdump")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .isInstanceOf(IllegalStateException.class)
                            .hasMessageContaining("management.server.port")
                            .hasMessageContaining("management.endpoint.health.show-details")
                            .hasMessageContaining("env, heapdump");
                });
    }

    @Test
    void prodProfileRejectsInsecureRedisMissingServerPortLocalhostOsrmAndOutOfRangeSpeed() {
        baseRunner
                .withPropertyValues(validProdPropertiesWithoutJwt())
                .withPropertyValues(
                        "spring.profiles.active=prod",
                        "jwt.secret=" + VALID_JWT_SECRET,
                        "server.port=",
                        "app.infra.server-port=",
                        "app.infra.redis.host=localhost",
                        "app.infra.redis.password=",
                        "app.routing.osrm.base-url=http://localhost:5000",
                        "osrm.base-url=http://localhost:5000",
                        "app.routing.speed.default-fallback-kmh=250.0")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .isInstanceOf(IllegalStateException.class)
                            .hasMessageContaining("SERVER_PORT")
                            .hasMessageContaining("REDIS_HOST")
                            .hasMessageContaining("REDIS_PASSWORD")
                            .hasMessageContaining("OSRM_BASE_URL")
                            .hasMessageContaining("ROUTING_DEFAULT_SPEED_KMH");
                });
    }

    @Test
    void prodProfileRejectsDemoSeedEnabledOrDevSeedFlywayLocation() {
        baseRunner
                .withPropertyValues(validProdPropertiesWithoutJwt())
                .withPropertyValues(
                        "spring.profiles.active=prod",
                        "jwt.secret=" + VALID_JWT_SECRET,
                        "app.seed.load-demo-data=true",
                        "spring.flyway.locations=classpath:db/migration,classpath:db/dev-seed")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .isInstanceOf(IllegalStateException.class)
                            .hasMessageContaining("app.seed.load-demo-data")
                            .hasMessageContaining("dev-seed");
                });
    }

    @Test
    void prodProfileRejectsInsecureTlsMysqlSslRedisTlsFailOpenRevocationAndWildcardProxy() {
        baseRunner
                .withPropertyValues(validProdPropertiesWithoutJwt())
                .withPropertyValues(
                        "spring.profiles.active=prod",
                        "jwt.secret=" + VALID_JWT_SECRET,
                        "server.ssl.enabled=false",
                        "spring.datasource.url=jdbc:mysql://mysql.internal:3306/logistics?useSSL=false&allowPublicKeyRetrieval=true",
                        "app.infra.redis.ssl-enabled=false",
                        "app.security.revocation.fail-closed=false",
                        "app.security.trusted-proxies=*"
                )
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .isInstanceOf(IllegalStateException.class)
                            .hasMessageContaining("SERVER_SSL_ENABLED")
                            .hasMessageContaining("MySQL SSL")
                            .hasMessageContaining("allowPublicKeyRetrieval=true")
                            .hasMessageContaining("REDIS_SSL_ENABLED")
                            .hasMessageContaining("revocation.fail-closed")
                            .hasMessageContaining("wildcard");
                });
    }

    @Test
    void prodProfileRejectsBlankOrPlaceholderGoogleOAuthCredentials() {
        baseRunner
                .withPropertyValues(validProdPropertiesWithoutJwt())
                .withPropertyValues(
                        "spring.profiles.active=prod",
                        "jwt.secret=" + VALID_JWT_SECRET,
                        "GOOGLE_CLIENT_ID=placeholder-google-client-id",
                        "GOOGLE_CLIENT_SECRET=<PASTE_YOUR_GOOGLE_CLIENT_SECRET_HERE>"
                )
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .isInstanceOf(IllegalStateException.class)
                            .hasMessageContaining("GOOGLE_CLIENT_ID")
                            .hasMessageContaining("GOOGLE_CLIENT_SECRET");
                });
    }

    private String[] validProdPropertiesWithoutJwt() {
        return new String[]{
                "server.port=8080",
                "server.ssl.enabled=true",
                "server.ssl.key-store=classpath:keystore.p12",
                "server.ssl.key-store-password=StrongKeystore#2026!",
                "app.infra.server-port=8080",
                "app.infra.redis.host=redis.internal",
                "app.infra.redis.port=6379",
                "app.infra.redis.password=Str0ngRedis!Pass#2026",
                "app.infra.redis.ssl-enabled=true",
                "app.infra.redis.verify-peer=true",
                "GOOGLE_CLIENT_ID=prod-google-client-id",
                "GOOGLE_CLIENT_SECRET=prod-google-client-secret",
                "app.security.revocation.fail-closed=true",
                "app.security.trusted-proxies=172.28.0.10",
                "app.security.mfa-encryption-key=" + VALID_MFA_KEY,
                "spring.datasource.url=jdbc:mysql://mysql.internal:3306/logistics?useSSL=true",
                "spring.datasource.username=logistics_app",
                "spring.datasource.password=Str0ngDb!Pass#2026",
                "cors.allowed-origins=https://app.northstar-freight.com",
                "osrm.base-url=http://osrm:5000",
                "app.routing.osrm.base-url=http://osrm:5000",
                "app.routing.speed.default-fallback-kmh=55.0",
                "app.security.cookie.secure=true",
                "jwt.cookie.secure=true",
                "app.seed.admin-email=admin@northstar-freight.com",
                "app.seed.admin-password=Adm!nBoot#2026$Strong",
                "app.seed.operator-email=operator@northstar-freight.com",
                "app.seed.operator-password=Op3rBoot#2026$Strong!"
        };
    }
}
