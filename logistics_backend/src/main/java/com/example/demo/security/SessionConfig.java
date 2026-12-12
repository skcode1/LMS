package com.example.demo.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.session.data.redis.config.annotation.web.http.EnableRedisHttpSession;
import org.springframework.session.web.http.DefaultCookieSerializer;

/**
 * Spring Session backed by Redis (activated when spring.session.store-type=redis).
 */
@Configuration
@ConditionalOnProperty(name = "spring.session.store-type", havingValue = "redis")
@EnableRedisHttpSession(redisNamespace = "virex_logi:session")
public class SessionConfig {

    @Bean
    public DefaultCookieSerializer defaultCookieSerializer(
            @Value("${app.security.cookie.secure:false}") boolean secure
    ) {
        DefaultCookieSerializer cookieSerializer = new DefaultCookieSerializer();
        cookieSerializer.setCookieName("VIREX_SID");
        cookieSerializer.setUseHttpOnlyCookie(true);
        cookieSerializer.setUseSecureCookie(secure);
        cookieSerializer.setSameSite("Lax");
        cookieSerializer.setCookiePath("/");
        cookieSerializer.setDomainName(null);
        return cookieSerializer;
    }
}
