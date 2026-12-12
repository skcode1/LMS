package com.example.demo.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.session.data.redis.config.annotation.web.http.EnableRedisHttpSession;
import org.springframework.session.web.http.DefaultCookieSerializer;

/**
 * Spring Session backed by Redis.
 *
 * Session cookie named VIREX_SID with HttpOnly, Secure (prod), SameSite=Lax.
 * Lax SameSite is resilient across top-level Google OAuth redirects and
 * Firefox Enhanced Tracking Protection.
 */
@Configuration
@EnableRedisHttpSession(redisNamespace = "virex_logi:session")
public class SessionConfig {

    @Bean
    public DefaultCookieSerializer defaultCookieSerializer(
            @Value("${app.security.cookie.secure:false}") boolean secure
    ) {
        DefaultCookieSerializer cookieSerializer = new DefaultCookieSerializer();
        cookieSerializer.setCookieName("VIREX_SID");
        cookieSerializer.setUseHttpOnly(true);
        cookieSerializer.setUseSecureCookie(secure);
        cookieSerializer.setSameSite("Lax");
        cookieSerializer.setCookiePath("/");
        cookieSerializer.setDomainName(null); // no domain restriction by default
        return cookieSerializer;
    }
}
