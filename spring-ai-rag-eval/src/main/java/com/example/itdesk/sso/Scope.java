package com.example.itdesk.sso;

import org.springframework.ai.document.Document;

enum Scope {
    EMPLOYEE, ADMIN;
    String filter() {
        // 每次都带齐业务域与有效状态，管理员也不能检索废弃文档。
        String base = "category == 'SSO' && state == 'ACTIVE'";
        return base + (this == ADMIN
            ? " && audience in ['EMPLOYEE','ADMIN']"
            : " && audience == 'EMPLOYEE'");
    }

    boolean allows(Document d) {
        // 内存检索不会执行 Milvus 的表达式，需在这里应用同样的规则。
        var m = d.getMetadata();
        return "SSO".equals(m.get("category")) && "ACTIVE".equals(m.get("state"))
            && ("EMPLOYEE".equals(m.get("audience"))
                || this == ADMIN && "ADMIN".equals(m.get("audience")));
    }
}
