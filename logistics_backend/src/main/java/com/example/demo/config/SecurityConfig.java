package com.example.demo.config;

import com.example.demo.security.ApiRateLimitFilter;
import com.example.demo.security.ApiRateLimitService;
import com.example.demo.security.AppSecurityProperties;
import com.example.demo.security.ClientIpResolver;
import com.example.demo.security.CustomOidcUserService;
import com.example.demo.security.JwtAuthenticationFilter;
import com.example.demo.security.JwtUtil;
import com.example.demo.security.OAuth2FailureHandler;
import com.example.demo.security.OAuth2SuccessHandler;
import com.example.demo.security.RedisOAuth2AuthorizationRequestRepository;
import com.example.demo.security.TokenRevocationService;
import com.example.demo.security.UserDetailsServiceImpl;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.actuate.autoconfigure.security.servlet.EndpointRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestRedirectFilter;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;
import org.springframework.security.web.util.matcher.DispatcherTypeRequestMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.OncePerRequestFilter;

@Slf4j
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private final JwtUtil jwtUtil;
    private final UserDetailsServiceImpl userDetailsService;
    private final List<String> allowedOrigins;
    private final Environment environment;
    private final ObjectProvider<TokenRevocationService> tokenRevocationServiceProvider;
    private final ObjectProvider<ApiRateLimitService> apiRateLimitServiceProvider;
    private final ObjectProvider<AppInfrastructureProperties> infraPropertiesProvider;
    private final ObjectProvider<ClientIpResolver> clientIpResolverProvider;
    private final ObjectProvider<CustomOidcUserService> customOidcUserServiceProvider;
    private final ObjectProvider<ClientRegistrationRepository> clientRegistrationRepositoryProvider;
    private final ObjectProvider<RedisOAuth2AuthorizationRequestRepository> authRequestRepositoryProvider;
    private final ObjectProvider<OAuth2SuccessHandler> oAuth2SuccessHandlerProvider;
    private final ObjectProvider<OAuth2FailureHandler> oAuth2FailureHandlerProvider;

    public SecurityConfig(JwtUtil jwtUtil, UserDetailsServiceImpl userDetailsService,
                          Environment environment,
                          ObjectProvider<TokenRevocationService> tokenRevocationServiceProvider,
                          ObjectProvider<ApiRateLimitService> apiRateLimitServiceProvider,
                          ObjectProvider<ProductionConfigurationValidator> productionValidatorProvider,
                          ObjectProvider<AppSecurityProperties> appSecurityPropertiesProvider,
                          ObjectProvider<AppInfrastructureProperties> infraPropertiesProvider,
                          ObjectProvider<ClientIpResolver> clientIpResolverProvider,
                          ObjectProvider<CustomOidcUserService> customOidcUserServiceProvider,
                          ObjectProvider<ClientRegistrationRepository> clientRegistrationRepositoryProvider,
                          ObjectProvider<RedisOAuth2AuthorizationRequestRepository> authRequestRepositoryProvider,
                          ObjectProvider<OAuth2SuccessHandler> oAuth2SuccessHandlerProvider,
                          ObjectProvider<OAuth2FailureHandler> oAuth2FailureHandlerProvider) {
        if (productionValidatorProvider != null) {
            productionValidatorProvider.ifAvailable(ProductionConfigurationValidator::validateNow);
        }
        this.jwtUtil = jwtUtil;
        this.userDetailsService = userDetailsService;
        this.environment = environment;
        this.tokenRevocationServiceProvider = tokenRevocationServiceProvider;
        this.apiRateLimitServiceProvider = apiRateLimitServiceProvider;
        this.infraPropertiesProvider = infraPropertiesProvider;
        this.clientIpResolverProvider = clientIpResolverProvider;
        this.customOidcUserServiceProvider = customOidcUserServiceProvider;
        this.clientRegistrationRepositoryProvider = clientRegistrationRepositoryProvider;
        this.authRequestRepositoryProvider = authRequestRepositoryProvider;
        this.oAuth2SuccessHandlerProvider = oAuth2SuccessHandlerProvider;
        this.oAuth2FailureHandlerProvider = oAuth2FailureHandlerProvider;
        this.allowedOrigins = resolveConfiguredOrigins(appSecurityPropertiesProvider, environment);
    }

    private static List<String> resolveConfiguredOrigins(
            ObjectProvider<AppSecurityProperties> appSecurityPropertiesProvider,
            Environment environment) {
        AppSecurityProperties secProps = appSecurityPropertiesProvider != null
                ? appSecurityPropertiesProvider.getIfAvailable()
                : null;
        if (secProps != null && !secProps.getEffectiveAllowedOrigins().isEmpty()) {
            return secProps.getEffectiveAllowedOrigins();
        }
        String legacyCsv = environment != null ? environment.getProperty("cors.allowed-origins", "") : "";
        if (legacyCsv == null || legacyCsv.isBlank()) {
            return List.of();
        }
        return List.of(legacyCsv.split("\\s*,\\s*"));
    }

    private String buildCspConnectSrc() {
        StringBuilder sb = new StringBuilder("'self' ws: wss:");
        for (String origin : allowedOrigins) {
            if (origin != null && !origin.isBlank() && !"*".equals(origin.trim())) {
                sb.append(' ').append(origin.trim());
            }
        }
        return sb.toString();
    }

    private JwtAuthenticationFilter buildJwtFilter() {
        return new JwtAuthenticationFilter(
                jwtUtil,
                userDetailsService,
                tokenRevocationServiceProvider.getIfAvailable());
    }

    private ApiRateLimitFilter buildApiRateLimitFilter() {
        return new ApiRateLimitFilter(
                apiRateLimitServiceProvider.getIfAvailable(),
                clientIpResolverProvider != null ? clientIpResolverProvider.getIfAvailable() : null);
    }

    /**
     * Dedicated filter chain for the isolated management port (e.g. 8081).
     * Uses AntPathRequestMatcher exclusively so it never requires root DispatcherServlet
     * registration inside Spring Boot's secondary management ServletContext.
     */
    @Bean
    @Order(1)
    public SecurityFilterChain managementPortSecurityFilterChain(HttpSecurity http) throws Exception {
        http
                .securityMatcher(this::matchesSeparateManagementPortRequest)
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                AntPathRequestMatcher.antMatcher("/actuator/health"),
                                AntPathRequestMatcher.antMatcher("/actuator/health/liveness"),
                                AntPathRequestMatcher.antMatcher("/actuator/health/readiness")
                        ).permitAll()
                        .requestMatchers(
                                AntPathRequestMatcher.antMatcher("/actuator/prometheus"),
                                AntPathRequestMatcher.antMatcher("/actuator/info")
                        ).access(internalNetworkOrAdminAuthorizationManager())
                        .requestMatchers(AntPathRequestMatcher.antMatcher("/actuator/**")).hasRole("ADMIN")
                        .anyRequest().denyAll()
                )
                .addFilterBefore(buildJwtFilter(),
                        UsernamePasswordAuthenticationFilter.class)
                .addFilterAfter(buildApiRateLimitFilter(), JwtAuthenticationFilter.class);
        return http.build();
    }

    @Bean
    @Order(2)
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .csrf(AbstractHttpConfigurer::disable)
                .headers(headers -> {
                        headers.contentTypeOptions(Customizer.withDefaults());
                        headers.frameOptions(HeadersConfigurer.FrameOptionsConfig::deny);
                        headers.referrerPolicy(referrer -> referrer
                                .policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN));
                        headers.permissionsPolicy(permissions -> permissions
                                .policy("camera=(), microphone=(), geolocation=(self)"));
                        headers.contentSecurityPolicy(csp -> csp
                                .policyDirectives(
                                        "default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; "
                                        + "img-src 'self' data: blob:; connect-src " + buildCspConnectSrc() + "; "
                                        + "frame-ancestors 'none'; object-src 'none'; base-uri 'self'"));
                })
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(ex -> ex
                        .accessDeniedHandler((request, response, accessDeniedException) -> {
                            log.warn("SECURITY_ACCESS_DENIED_403 method={} uri={} exception={} message={}",
                                    request.getMethod(),
                                    request.getRequestURI(),
                                    accessDeniedException.getClass().getSimpleName(),
                                    accessDeniedException.getMessage());
                            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                            response.setContentType("application/json");
                            response.getWriter().write("{\"status\":403,\"error\":\"Access denied\"}");
                        })
                        .authenticationEntryPoint((request, response, authException) -> {
                            log.warn("SECURITY_AUTH_ENTRYPOINT_403 method={} uri={} exception={} message={}",
                                    request.getMethod(),
                                    request.getRequestURI(),
                                    authException.getClass().getSimpleName(),
                                    authException.getMessage());
                            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                            response.setContentType("application/json");
                            response.getWriter().write("{\"status\":403,\"error\":\"Authentication required\"}");
                        })
                );

        ClientRegistrationRepository clientRegs = clientRegistrationRepositoryProvider != null
                ? clientRegistrationRepositoryProvider.getIfAvailable()
                : null;
        if (clientRegs != null) {
            RedisOAuth2AuthorizationRequestRepository authReqRepo = authRequestRepositoryProvider != null
                    ? authRequestRepositoryProvider.getIfAvailable()
                    : null;
            CustomOidcUserService oidcUserService = customOidcUserServiceProvider != null
                    ? customOidcUserServiceProvider.getIfAvailable()
                    : null;
            OAuth2SuccessHandler successHandler = oAuth2SuccessHandlerProvider != null
                    ? oAuth2SuccessHandlerProvider.getIfAvailable()
                    : null;
            OAuth2FailureHandler failureHandler = oAuth2FailureHandlerProvider != null
                    ? oAuth2FailureHandlerProvider.getIfAvailable()
                    : null;

            http.oauth2Login(oauth2 -> {
                if (authReqRepo != null) {
                    oauth2.authorizationEndpoint(endpoint -> endpoint.authorizationRequestRepository(authReqRepo));
                }
                if (oidcUserService != null) {
                    oauth2.userInfoEndpoint(endpoint -> endpoint.oidcUserService(oidcUserService));
                }
                if (successHandler != null) {
                    oauth2.successHandler(successHandler);
                }
                if (failureHandler != null) {
                    oauth2.failureHandler(failureHandler);
                }
            });
        }

        http.authorizeHttpRequests(auth -> auth
                        // Dispatcher-type matchers: permit ERROR and FORWARD dispatches so
                        // error pages and forwarded requests are never blocked by auth rules.
                        .dispatcherTypeMatchers(DispatcherType.ERROR, DispatcherType.FORWARD).permitAll()
                        // OAuth2 endpoints must be permitAll BEFORE any authenticated() matcher.
                        .requestMatchers("/oauth2/**", "/login/oauth2/**").permitAll()
                        .requestMatchers(
                                "/api/auth/login",
                                "/api/auth/register",
                                "/api/auth/refresh",
                                "/api/auth/logout",
                                "/api/auth/mfa/verify",
                                "/api/auth/oauth/exchange",
                                "/api/public/tracking/**",
                                "/api/tracking/status"
                        ).permitAll()
                        .requestMatchers(
                                "/api/auth/me",
                                "/api/auth/logout-all",
                                "/api/auth/change-password",
                                "/api/auth/set-initial-password",
                                "/api/auth/mfa/setup",
                                "/api/auth/mfa/enable",
                                "/api/auth/mfa/disable",
                                "/api/auth/mfa/status"
                        ).authenticated()
                        .requestMatchers("/ws/**", "/telemetry/**").permitAll()
                        .requestMatchers("/v3/api-docs/**", "/v3/api-docs", "/swagger-ui/**", "/swagger-ui.html", "/swagger-resources/**")
                                .hasRole("ADMIN")
                        .requestMatchers(EndpointRequest.to("health"))
                                .access(singlePortHealthAuthorizationManager())
                        .requestMatchers(EndpointRequest.to("prometheus", "info"))
                                .access(singlePortInternalAuthorizationManager())
                        .requestMatchers(EndpointRequest.toAnyEndpoint())
                                .access(singlePortAdminAuthorizationManager())
                        .requestMatchers("/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness")
                                .access(singlePortHealthAuthorizationManager())
                        .requestMatchers("/actuator/prometheus", "/actuator/info")
                                .access(singlePortInternalAuthorizationManager())
                        .requestMatchers("/actuator/**")
                                .access(singlePortAdminAuthorizationManager())
                        .requestMatchers("/api/admin/master-data/vehicles/import",
                                         "/api/admin/master-data/inventory/import")
                                .hasAnyRole("ADMIN", "OPERATOR")
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().authenticated()
                );
        JwtAuthenticationFilter jwtFilter = buildJwtFilter();
        ApiRateLimitFilter rateLimitFilter = buildApiRateLimitFilter();
        Class<? extends Filter> filterAnchor = (clientRegs != null)
                ? OAuth2AuthorizationRequestRedirectFilter.class
                : UsernamePasswordAuthenticationFilter.class;
        http
                .addFilterBefore(jwtFilter, filterAnchor)
                .addFilterAfter(rateLimitFilter, JwtAuthenticationFilter.class);
        if (clientRegs != null) {
            http.addFilterAfter(buildGoogleOAuthClientGuardFilter(clientRegs), ApiRateLimitFilter.class);
        }
        return http.build();
    }

    private boolean matchesSeparateManagementPortRequest(HttpServletRequest request) {
        Integer separateManagementPort = resolveSeparateManagementPort();
        return separateManagementPort != null && request.getLocalPort() == separateManagementPort;
    }

    private AuthorizationManager<RequestAuthorizationContext> internalNetworkOrAdminAuthorizationManager() {
        return (authenticationSupplier, context) -> {
            if (isAdmin(authenticationSupplier.get())) {
                return new AuthorizationDecision(true);
            }
            if (hasConfiguredScrapeToken()) {
                return new AuthorizationDecision(matchesScrapeToken(context.getRequest()));
            }
            return new AuthorizationDecision(isInternalIpAddress(context.getRequest().getRemoteAddr()));
        };
    }

    /**
     * When a separate management port is active, all /actuator/** traffic arriving on the public
     * API port is unconditionally denied. In single-port test contexts, probes remain permitted.
     */
    private AuthorizationManager<RequestAuthorizationContext> singlePortHealthAuthorizationManager() {
        return (authenticationSupplier, context) ->
                new AuthorizationDecision(resolveSeparateManagementPort() == null);
    }

    private AuthorizationManager<RequestAuthorizationContext> singlePortInternalAuthorizationManager() {
        return (authenticationSupplier, context) -> {
            if (resolveSeparateManagementPort() != null) {
                return new AuthorizationDecision(false);
            }
            if (isAdmin(authenticationSupplier.get())) {
                return new AuthorizationDecision(true);
            }
            if (hasConfiguredScrapeToken()) {
                return new AuthorizationDecision(matchesScrapeToken(context.getRequest()));
            }
            return new AuthorizationDecision(isInternalIpAddress(context.getRequest().getRemoteAddr()));
        };
    }

    private boolean hasConfiguredScrapeToken() {
        String configured = environment.getProperty("app.security.prometheus-scrape-token");
        return configured != null && !configured.isBlank();
    }

    private boolean matchesScrapeToken(HttpServletRequest request) {
        String configured = environment.getProperty("app.security.prometheus-scrape-token");
        if (configured == null || configured.isBlank()) {
            return false;
        }
        String candidate = request.getHeader("X-Scrape-Token");
        if (candidate == null || candidate.isBlank()) {
            String auth = request.getHeader("Authorization");
            if (auth != null && auth.startsWith("Bearer ")) {
                candidate = auth.substring(7);
            }
        }
        if (candidate == null || candidate.isBlank()) {
            return false;
        }
        return MessageDigest.isEqual(
                configured.trim().getBytes(StandardCharsets.UTF_8),
                candidate.trim().getBytes(StandardCharsets.UTF_8));
    }

    private AuthorizationManager<RequestAuthorizationContext> singlePortAdminAuthorizationManager() {
        return (authenticationSupplier, context) -> {
            if (resolveSeparateManagementPort() != null) {
                return new AuthorizationDecision(false);
            }
            return new AuthorizationDecision(isAdmin(authenticationSupplier.get()));
        };
    }

    private boolean isAdmin(Authentication auth) {
        return auth != null && auth.isAuthenticated()
                && auth.getAuthorities().stream()
                        .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }

    private Integer resolveSeparateManagementPort() {
        Integer localMgmtPort = environment.getProperty("local.management.port", Integer.class);
        Integer localServerPort = environment.getProperty("local.server.port", Integer.class);
        if (localMgmtPort != null && localMgmtPort > 0) {
            if (localServerPort != null && localMgmtPort.equals(localServerPort)) {
                return null;
            }
            return localMgmtPort;
        }

        Integer configuredMgmtPort = parsePort(environment.getProperty("management.server.port"));
        if (configuredMgmtPort != null && configuredMgmtPort > 0) {
            AppInfrastructureProperties infraProps = infraPropertiesProvider != null
                    ? infraPropertiesProvider.getIfAvailable()
                    : null;
            Integer configuredServerPort = infraProps != null && infraProps.getServerPort() != null
                    ? infraProps.getServerPort()
                    : parsePort(environment.getProperty("server.port"));
            Integer effectiveServerPort = localServerPort != null ? localServerPort : configuredServerPort;
            if (effectiveServerPort == null || !configuredMgmtPort.equals(effectiveServerPort)) {
                return configuredMgmtPort;
            }
        }
        return null;
    }

    private OncePerRequestFilter buildGoogleOAuthClientGuardFilter(ClientRegistrationRepository clientRegs) {
        return new OncePerRequestFilter() {
            @Override
            protected void doFilterInternal(
                    HttpServletRequest request,
                    HttpServletResponse response,
                    FilterChain filterChain
            ) throws ServletException, IOException {
                String path = request.getRequestURI();
                String contextPath = request.getContextPath();
                if (contextPath != null && !contextPath.isEmpty() && path != null && path.startsWith(contextPath)) {
                    path = path.substring(contextPath.length());
                }
                if ("/oauth2/authorization/google".equals(path)) {
                    ClientRegistration googleReg = clientRegs.findByRegistrationId("google");
                    String clientId = googleReg != null ? googleReg.getClientId() : null;
                    if (ProductionConfigurationValidator.isUnconfiguredOAuthValue(clientId)) {
                        log.error("GOOGLE_OAUTH_CLIENT_MISCONFIGURED: /oauth2/authorization/google triggered while "
                                + "GOOGLE_CLIENT_ID is blank, unresolved, or still a placeholder. "
                                + "Set GOOGLE_CLIENT_ID and GOOGLE_CLIENT_SECRET in logistics_backend/.env and restart.");
                        response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
                        response.setContentType("application/json");
                        response.getWriter().write(
                                "{\"status\":503,\"error\":\"Google OAuth2 client is not configured\","
                                        + "\"message\":\"GOOGLE_CLIENT_ID is missing or still a placeholder. "
                                        + "Set GOOGLE_CLIENT_ID and GOOGLE_CLIENT_SECRET in logistics_backend/.env "
                                        + "and restart the backend.\"}");
                        return;
                    }
                }
                filterChain.doFilter(request, response);
            }
        };
    }

    private Integer parsePort(String rawPort) {
        if (rawPort == null || rawPort.isBlank()) {
            return null;
        }
        try {
            return Integer.valueOf(rawPort.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private boolean isInternalIpAddress(String remoteAddr) {
        if (remoteAddr == null || remoteAddr.isBlank()) {
            return false;
        }
        try {
            InetAddress address = InetAddress.getByName(remoteAddr);
            return address.isLoopbackAddress() || address.isSiteLocalAddress();
        } catch (UnknownHostException ex) {
            return false;
        }
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        List<String> explicitOrigins = allowedOrigins.stream()
                .filter(origin -> origin != null && !origin.isBlank() && !"*".equals(origin.trim()))
                .toList();
        if (explicitOrigins.isEmpty()) {
            throw new IllegalStateException(
                    "cors.allowed-origins must specify explicit origins when credentials are enabled");
        }
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOriginPatterns(explicitOrigins);
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("*"));
        configuration.setAllowCredentials(true);
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    public AuthenticationManager authenticationManager() {
        DaoAuthenticationProvider authProvider = new DaoAuthenticationProvider();
        authProvider.setUserDetailsService(userDetailsService);
        authProvider.setPasswordEncoder(passwordEncoder());
        return new ProviderManager(authProvider);
    }
}
