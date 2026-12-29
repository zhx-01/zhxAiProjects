package com.example.itdesk.sso;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

// 每次请求独立创建。只在教学环境返回检索明细。
public final class Trace {
    public String rewritten = "", code = "", filter = "";
    public List<String> pdf = List.of(), queries = List.of(), bm25 = List.of(), keywords = List.of(), ranked = List.of();
    // 引用只包含回答实际使用的手册。耗时覆盖同步 Advisor 链。
    public Map<String, String> references = Map.of();
    public long elapsedMs;
    public final List<String> events = new ArrayList<>();
    // 扩展后的查询可能并发完成。键是检索句，值是该路按相似度排列的 ID。
    public final Map<String,List<String>> vector = new ConcurrentHashMap<>();
    // join 完成后按融合名次写入，重排时沿用这个次序。
    public final Map<String,Double> fused = new LinkedHashMap<>();
}
