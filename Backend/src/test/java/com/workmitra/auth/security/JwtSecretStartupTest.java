package com.workmitra.auth.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.StandardEnvironment;

class JwtSecretStartupTest {
    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withInitializer(application -> {
                var sources = application.getEnvironment().getPropertySources();
                sources.remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
                sources.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
            })
            .withUserConfiguration(JwtTokens.class);

    @Test
    void failsStartupWhenSecretIsMissing() {
        context.run(app -> assertThat(app.getStartupFailure()).hasRootCauseMessage("JWT_SECRET is required"));
    }

    @Test
    void failsStartupWhenSecretIsNotBase64() {
        context.withPropertyValues("JWT_SECRET=not/base64!")
                .run(app -> assertThat(app.getStartupFailure()).hasRootCauseMessage("JWT_SECRET must be valid Base64"));
    }

    @Test
    void failsStartupWhenSecretIsTooShort() {
        String key = Base64.getEncoder().encodeToString(new byte[31]);
        context.withPropertyValues("JWT_SECRET=" + key)
                .run(app -> assertThat(app.getStartupFailure())
                        .hasRootCauseMessage("JWT_SECRET must decode to at least 32 bytes"));
    }
}
