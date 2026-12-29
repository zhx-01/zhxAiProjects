package com.example.itdesk.sso;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;

@SpringBootApplication
public class SsoApplication {
    public static void main(String[] args) {
        SpringApplication.run(SsoApplication.class, args);
    }

    // 只用于本机演示。生产中由认证系统提供用户与角色。
    @Bean InMemoryUserDetailsManager users() {
        return new InMemoryUserDetailsManager(
            User.withUsername("alice").password("{noop}demo-alice").roles("EMPLOYEE").build(),
            User.withUsername("ops").password("{noop}demo-ops").roles("ADMIN").build());
    }

    @Bean SecurityFilterChain security(HttpSecurity http) throws Exception {
        return http.authorizeHttpRequests(r -> r.anyRequest().authenticated())
            .httpBasic(Customizer.withDefaults()).build();
    }
}
