package com.example.demo.security;

import jakarta.servlet.http.HttpServletRequest;
import java.math.BigInteger;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Resolves the authoritative client IP address while trusting X-Forwarded-For ONLY when the
 * direct TCP peer (remoteAddr) matches an explicitly configured ingress proxy IP or CIDR block.
 */
@Component
public class ClientIpResolver {

    private final List<CidrMatcher> trustedProxies;

    public ClientIpResolver() {
        this(List.of());
    }

    public ClientIpResolver(List<String> trustedProxyEntries) {
        List<CidrMatcher> parsed = new ArrayList<>();
        if (trustedProxyEntries != null) {
            for (String entry : trustedProxyEntries) {
                if (entry != null && !entry.isBlank()) {
                    parsed.add(CidrMatcher.parse(entry.trim()));
                }
            }
        }
        this.trustedProxies = List.copyOf(parsed);
    }

    @Autowired
    public ClientIpResolver(ObjectProvider<AppSecurityProperties> securityPropertiesProvider) {
        this(securityPropertiesProvider != null && securityPropertiesProvider.getIfAvailable() != null
                ? securityPropertiesProvider.getIfAvailable().getTrustedProxies()
                : List.of());
    }

    public static ClientIpResolver defaultUntrusted() {
        return new ClientIpResolver(List.of());
    }

    public String resolveClientIp(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String remoteAddr = normalizeIpLiteral(request.getRemoteAddr());
        if (remoteAddr == null) {
            return null;
        }
        if (!isTrustedProxy(remoteAddr)) {
            // Untrusted direct peer: ignore caller-supplied X-Forwarded-For completely to prevent spoofing.
            return remoteAddr;
        }

        String forwardedFor = request.getHeader("X-Forwarded-For");
        if (forwardedFor == null || forwardedFor.isBlank()) {
            return remoteAddr;
        }

        String[] rawHops = forwardedFor.split(",");
        List<String> validHops = new ArrayList<>(rawHops.length);
        for (String hop : rawHops) {
            String normalized = normalizeIpLiteral(hop);
            if (normalized != null) {
                validHops.add(normalized);
            }
        }
        if (validHops.isEmpty()) {
            return remoteAddr;
        }

        // Walk right-to-left: strip known trusted proxies added at the edge and return the first untrusted client IP.
        for (int i = validHops.size() - 1; i >= 0; i--) {
            String candidate = validHops.get(i);
            if (!isTrustedProxy(candidate)) {
                return candidate;
            }
        }
        return validHops.get(0);
    }

    public boolean isTrustedProxy(String ipAddress) {
        if (ipAddress == null || ipAddress.isBlank() || trustedProxies.isEmpty()) {
            return false;
        }
        InetAddress parsed = parseInetAddress(ipAddress);
        if (parsed == null) {
            return false;
        }
        for (CidrMatcher matcher : trustedProxies) {
            if (matcher.matches(parsed)) {
                return true;
            }
        }
        return false;
    }

    private static String normalizeIpLiteral(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
            trimmed = trimmed.substring(1, trimmed.length() - 1);
        }
        InetAddress addr = parseInetAddress(trimmed);
        return addr != null ? addr.getHostAddress() : null;
    }

    private static InetAddress parseInetAddress(String ipLiteral) {
        if (ipLiteral == null || ipLiteral.isBlank()) {
            return null;
        }
        // Reject DNS names to prevent accidental resolution lookups during HTTP filtering.
        String s = ipLiteral.trim();
        boolean looksLikeIp = s.indexOf(':') >= 0 || s.matches("^[0-9.]+$");
        if (!looksLikeIp) {
            return null;
        }
        try {
            return InetAddress.getByName(s);
        } catch (UnknownHostException ex) {
            return null;
        }
    }

    private static final class CidrMatcher {
        private final byte[] networkBytes;
        private final int prefixLength;

        private CidrMatcher(byte[] networkBytes, int prefixLength) {
            this.networkBytes = networkBytes;
            this.prefixLength = prefixLength;
        }

        static CidrMatcher parse(String spec) {
            if ("*".equals(spec) || "0.0.0.0/0".equals(spec) || "::/0".equals(spec)) {
                throw new IllegalArgumentException("Wildcard trusted proxy entry is forbidden: " + spec);
            }
            int slashIdx = spec.indexOf('/');
            String ipPart = slashIdx >= 0 ? spec.substring(0, slashIdx).trim() : spec;
            InetAddress addr = parseInetAddress(ipPart);
            if (addr == null) {
                throw new IllegalArgumentException("Invalid trusted proxy IP/CIDR: " + spec);
            }
            byte[] bytes = addr.getAddress();
            int maxBits = bytes.length * 8;
            int prefix = maxBits;
            if (slashIdx >= 0) {
                prefix = Integer.parseInt(spec.substring(slashIdx + 1).trim());
                if (prefix < 1 || prefix > maxBits) {
                    throw new IllegalArgumentException("Invalid CIDR prefix length in trusted proxy: " + spec);
                }
            }
            return new CidrMatcher(bytes, prefix);
        }

        boolean matches(InetAddress candidate) {
            byte[] candidateBytes = candidate.getAddress();
            if (candidateBytes.length != networkBytes.length) {
                return false;
            }
            BigInteger mask = BigInteger.ONE.shiftLeft(networkBytes.length * 8).subtract(BigInteger.ONE);
            int shift = networkBytes.length * 8 - prefixLength;
            BigInteger effectiveMask = mask.shiftRight(shift).shiftLeft(shift);
            BigInteger net = new BigInteger(1, networkBytes).and(effectiveMask);
            BigInteger cand = new BigInteger(1, candidateBytes).and(effectiveMask);
            return net.equals(cand);
        }
    }
}
