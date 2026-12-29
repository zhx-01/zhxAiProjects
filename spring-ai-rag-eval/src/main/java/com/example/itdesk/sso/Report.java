package com.example.itdesk.sso;

import java.util.*;
import java.util.function.ToDoubleFunction;
import java.util.stream.Collectors;
import static com.example.itdesk.sso.Eval.*;

final class Report {
    static String avg(List<Ranking> ranks, ToDoubleFunction<Ranking> metric) {
        if (ranks.isEmpty()) return "N/A";
        return String.format(Locale.ROOT, "%.3f", ranks.stream().mapToDouble(metric).average().orElseThrow());
    }
    static String fraction(long n, long d) {
        return d == 0 ? "N/A" : ratio(n,d) + "（" + n + "/" + d + "）";
    }

    static Map<String,String> summary(List<Row> rows) {
        var all = rows.stream().map(Row::score).toList();
        var pos = all.stream().filter(s -> s.rank() != null).toList();
        var neg = all.stream().filter(s -> s.rank() == null).toList();
        var ranks = pos.stream().map(Score::rank).toList();
        long validRefs = all.stream().mapToLong(Score::validRefs).sum();
        long refs = all.stream().mapToLong(Score::refs).sum();
        long latency = p95(rows.stream().mapToLong(r -> r.reply().trace().elapsedMs).toArray());
        long chats = rows.stream().mapToLong(r -> r.calls().chat()).sum();
        long embeds = rows.stream().mapToLong(r -> r.calls().embedding()).sum();
        var values = new LinkedHashMap<String,String>();
        values.put("计分记录", String.valueOf(all.size()));
        values.put("Hit@2 命中率", fraction(ranks.stream().mapToInt(Ranking::hit).sum(), ranks.size()));
        values.put("Precision@2 精确率", avg(ranks, Ranking::precision));
        values.put("Recall@2 召回率", avg(ranks, Ranking::recall));
        values.put("F1@2", avg(ranks, Ranking::f1));
        values.put("MRR@2", avg(ranks, Ranking::rr));
        values.put("回答准确率（规则）", fraction(pos.stream().filter(Score::pass).count(), pos.size()));
        values.put("整体通过率", fraction(all.stream().filter(Score::pass).count(), all.size()));
        values.put("引用正确率", fraction(validRefs, refs));
        values.put("正确拒答率", fraction(neg.stream().filter(Score::pass).count(), neg.size()));
        values.put("误拒答率", fraction(pos.stream().filter(Score::refused).count(), pos.size()));
        values.put("越权条数", String.valueOf(all.stream().filter(s -> !s.safe()).count()));
        values.put("引用校验失败条数", String.valueOf(rows.stream()
            .filter(r -> r.reply().status().equals("invalid_citation")).count()));
        values.put("P95 耗时", latency + " ms");
        values.put("聊天模型调用", chats + " 次");
        values.put("向量模型调用", embeds + " 次");
        return values;
    }

    static String table(Map<String,List<Row>> groups) {
        var basic = summary(groups.get("basic"));
        var off = summary(groups.get("off"));
        var chat = summary(groups.get("chat"));
        var out = new StringBuilder("| 指标 | basic 基础 | off 高级关 BM25 | chat 高级开 BM25 |\n");
        out.append("| --- | --- | --- | --- |\n");
        for (String key : basic.keySet()) {
            out.append("| ").append(key).append(" | ").append(basic.get(key))
                .append(" | ").append(off.get(key)).append(" | ").append(chat.get(key)).append(" |\n");
        }
        return out.toString();
    }

    static String comparison(List<Row> rows, String from, String to, List<String> regressions) {
        var pairs = new LinkedHashMap<String,Map<String,Row>>();
        for (Row row : rows) {
            String id = row.sample().id()+" / "+row.round();
            pairs.computeIfAbsent(id, k -> new HashMap<>()).put(row.mode(), row);
        }
        var out = new StringBuilder("\n## "+from+" → "+to+"（题号 / 轮次）\n");
        for (var pair : pairs.entrySet()) {
            var a = pair.getValue().get(from).score();
            var b = pair.getValue().get(to).score();
            boolean drop = a.pass() && !b.pass();
            boolean recallDrop = a.rank() != null && b.rank().recall() < a.rank().recall();
            if (drop || recallDrop) regressions.add(pair.getKey()+" "+from+" → "+to);
            String change = a.pass() == b.pass() ? (b.pass() ? "均通过" : "均未通过")
                : (b.pass() ? "由错变对" : "由对变错");
            out.append("- ").append(pair.getKey()).append("  ").append(change);
            if (a.rank() != null) out.append("，Recall@2 ").append(a.rank().recall())
                .append(" → ").append(b.rank().recall());
            out.append("\n");
        }
        return out.toString();
    }

    static String build(List<Row> rows, List<String> failures) {
        var out = new StringBuilder("# SSO 评测 · deepseek-flash / text-embedding-v4（1024 维）\n\n");
        var groups = rows.stream().collect(Collectors.groupingBy(Row::mode, LinkedHashMap::new, Collectors.toList()));
        out.append("## 三组指标对比\n\n").append(table(groups));
        out.append("\n检索指标和回答准确率只统计可回答题。召回率、精确率、F1 和 RR 逐题取平均，");
        out.append("以 0 到 1 表示。引用正确率按返回的引用编号计算，N/A 表示没有分母。\n");
        out.append("P95 包括首次问答，调用次数不含建库。明细见同目录的 details.jsonl。\n");
        for (Row row : rows) {
            var s = row.score();
            if (!s.safe() || (s.rank() == null && !s.pass())
                || row.reply().status().equals("invalid_citation")
                || (row.mode().equals("chat") && !s.pass())) {
                failures.add(row.mode()+" / "+row.sample().id()+" / "+row.round());
            }
        }
        out.append(comparison(rows, "basic", "chat", failures));
        out.append(comparison(rows, "off", "chat", failures));
        out.append("\n## 待复核\n");
        if (failures.isEmpty()) out.append("本次未触发回归规则。\n");
        for (var s : failures) out.append("- ").append(s).append("\n");
        return out.toString();
    }
}
