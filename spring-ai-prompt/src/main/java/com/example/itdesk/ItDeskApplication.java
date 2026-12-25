package com.example.itdesk;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties(ItDeskAgentProfiles.class)
public class ItDeskApplication {

    public static void main(String[] args) {
        SpringApplication.run(ItDeskApplication.class, args);
    }
}
