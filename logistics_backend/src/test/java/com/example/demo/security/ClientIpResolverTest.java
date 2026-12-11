package com.example.demo.security;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ClientIpResolverTest {

    @Test
    void ignoresXForwardedForWhenRemoteAddrIsNotTrustedProxy() {
        ClientIpResolver resolver = new ClientIpResolver(List.of("172.28.0.10"));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("198.51.100.42");
        request.addHeader("X-Forwarded-For", "10.0.0.1, 127.0.0.1");

        assertThat(resolver.resolveClientIp(request)).isEqualTo("198.51.100.42");
    }

    @Test
    void walksRightToLeftAndReturnsFirstUntrustedClientIpFromTrustedIngressProxy() {
        ClientIpResolver resolver = new ClientIpResolver(List.of("172.28.0.10", "10.20.0.0/16"));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("172.28.0.10");
        request.addHeader("X-Forwarded-For", "203.0.113.9, 10.20.5.4");

        assertThat(resolver.resolveClientIp(request)).isEqualTo("203.0.113.9");
    }

    @Test
    void preventsSpoofedLeftmostXffHopWhenCallerPrependsFakeHeaderBeforeIngress() {
        ClientIpResolver resolver = new ClientIpResolver(List.of("172.28.0.10"));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("172.28.0.10");
        // Client spoofed 127.0.0.1 before real client IP + ingress added 198.51.100.77
        request.addHeader("X-Forwarded-For", "127.0.0.1, 198.51.100.77");

        assertThat(resolver.resolveClientIp(request)).isEqualTo("198.51.100.77");
    }

    @Test
    void rejectsWildcardTrustedProxyDefinitions() {
        assertThatThrownBy(() -> new ClientIpResolver(List.of("*")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Wildcard");
        assertThatThrownBy(() -> new ClientIpResolver(List.of("0.0.0.0/0")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Wildcard");
    }
}
