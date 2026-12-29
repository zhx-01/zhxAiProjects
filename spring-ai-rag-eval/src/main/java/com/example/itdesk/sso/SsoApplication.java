package com.example.itdesk.sso;

import java.util.*;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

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
        return http.authorizeHttpRequests(r -> r
            .requestMatchers("/api/eval", "/api/eval/**").hasRole("ADMIN")
            .anyRequest().authenticated())
            .httpBasic(Customizer.withDefaults()).build();
    }
}

@RestController
@RequestMapping("/api/sso")
class SsoController {
    private final Optional<Desk> desk;
    private final Environment env;

    SsoController(Optional<Desk> desk, Environment env) {
        this.desk = desk;
        this.env = env;
    }
    record Ask(@NotBlank @Size(max=300) String question) {}

    // 身份始终由 Spring Security 提供，前端切换账号也需要重新认证。
    private Scope scopeOf(Authentication auth) {
        boolean isAdmin = auth.getAuthorities().stream()
            .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        return isAdmin ? Scope.ADMIN : Scope.EMPLOYEE;
    }

    private String historyKey(Authentication auth) {
        return "questions:" + auth.getName() + ":" + scopeOf(auth);
    }

    @GetMapping("/csrf")
    Map<String, Object> csrf(CsrfToken token, Authentication auth, HttpSession session) {
        Object past = session.getAttribute(historyKey(auth));
        return Map.of("token", token.getToken(), "username", auth.getName(),
            "role", scopeOf(auth), "historySize", past instanceof List<?> list ? list.size() : 0,
            "managementOnly", desk.isEmpty(), "bm25", env.getProperty("sso.es.enabled", Boolean.class, true));
    }

    @PostMapping("/reset")
    Map<String, Boolean> reset(HttpSession session, Authentication auth) {
        // 仅清除当前登录用户的历史，不影响该浏览器内的其他演示身份。
        session.removeAttribute(historyKey(auth));
        return Map.of("reset", true);
    }

    @PostMapping({"/chat", "/basic"})
    Desk.Reply ask(@Valid @RequestBody Ask ask, HttpSession session, Authentication auth,
                   jakarta.servlet.http.HttpServletRequest request) {
        boolean advanced = request.getServletPath().equals("/api/sso/chat");
        Scope scope = scopeOf(auth);
        String key = historyKey(auth);
        @SuppressWarnings("unchecked")
        List<String> past = (List<String>) session.getAttribute(key);
        if (past == null || !advanced) {
            past = List.of();
        }
        var service = desk.orElseThrow(() -> new org.springframework.web.server.ResponseStatusException(
            org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "管理模式未启用问答"));
        var reply = service.chat(ask.question(), scope, past, advanced);
        // 只记成功的用户原话，避免把改写结果或模型的猜测带进下一轮。
        if (advanced && reply.status().equals("ok")) {
            var next = new ArrayList<>(past);
            next.add(ask.question());
            if (next.size() > 3) {
                next.removeFirst();
            }
            session.setAttribute(key, List.copyOf(next));
        }
        return reply;
    }
}
