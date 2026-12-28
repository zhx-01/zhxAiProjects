package com.example.itdesk;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;

@Configuration(proxyBeanMethods = false)
class DemoSecurity {

    @Bean
    InMemoryUserDetailsManager demoUsers() {
        return new InMemoryUserDetailsManager(
                demoUser("alice", "it", "alice"),
                demoUser("bob", "it", "bob"),
                demoUser("ops-alice", "ops", "alice"));
    }

    private UserDetails demoUser(String login, String tenantId, String userId) {
        return User.withUsername(login).password("{noop}demo-" + login)
                .authorities("ROLE_EMPLOYEE", "TENANT_" + tenantId, "USER_" + userId).build();
    }

    @Bean
    SecurityFilterChain security(HttpSecurity http) throws Exception {
        return http.authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
                .formLogin(login -> login.defaultSuccessUrl("/", true).permitAll())
                .httpBasic(Customizer.withDefaults())
                .build();
    }
}
