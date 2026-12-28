package com.example.itdesk;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.server.ResponseStatusException;

record ConversationOwner(String tenantId, String userId) {

    static final String TENANT_METADATA = "tenant_id";

    static ConversationOwner from(Authentication authentication) {
        return new ConversationOwner(attribute(authentication, "TENANT_"), attribute(authentication, "USER_"));
    }

    private static String attribute(Authentication authentication, String prefix) {
        var values = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(authority -> authority.startsWith(prefix))
                .map(authority -> authority.substring(prefix.length()))
                .toList();
        if (values.size() != 1 || values.getFirst().isBlank()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "登录身份缺少有效的租户或用户标识。");
        }
        return values.getFirst();
    }
}
