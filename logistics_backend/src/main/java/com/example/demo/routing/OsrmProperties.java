package com.example.demo.routing;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Data
@Configuration
@ConfigurationProperties(prefix = "osrm")
public class OsrmProperties {

    private String baseUrl = "https://router.project-osrm.org";
    private int connectTimeoutMs = 3000;
    private int readTimeoutMs = 10000;
}
