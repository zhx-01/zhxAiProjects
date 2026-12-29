package com.example.itdesk.sso;

import java.io.*;
import java.util.*;
import java.util.regex.Pattern;
import tools.jackson.databind.json.JsonMapper;

final class Eval {
    static final JsonMapper JSON = JsonMapper.builder().build();
    record Case(String id, String user, List<String> history, String question,
                Set<String> docs, List<String> must, List<String> forbid, String expected) {
        Scope scope() {
            return switch (user) {
                case "alice" -> Scope.EMPLOYEE;
                case "ops" -> Scope.ADMIN;
                default -> throw new IllegalArgumentException("未标注的身份 " + user);
            };
        }
    }
    record Ranking(int hit, double precision, double recall, double f1, double rr) {}
    record Score(Ranking rank, boolean facts, boolean exactCitations, int validRefs, int refs,
                 boolean safe, boolean refused, boolean pass) {}
    record Row(int round, String mode, Case sample, Desk.Reply reply,
               Score score, ModelCalls.Counts calls) {}
    static List<Case> cases() {
        try (var in = Eval.class.getResourceAsStream("/cases.json")) {
            return List.of(JSON.readValue(Objects.requireNonNull(in), Case[].class));
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    static Row runOne(Desk desk, ModelCalls calls, Case c, String mode, int round) {
        boolean advanced = !mode.equals("basic");
        boolean bm25 = mode.equals("chat");
        synchronized (desk) {
            return measured(desk, calls, c, mode, round, advanced, bm25);
        }
    }

    private static Row measured(Desk desk, ModelCalls calls, Case c, String mode, int round,
                                boolean advanced, boolean bm25) {
        var before = calls.snapshot();
        var reply = desk.chat(c.question(), c.scope(),
            advanced ? c.history() : List.of(), advanced, bm25);
        var used = calls.snapshot().minus(before);
        if (used.chat() <= 0 || used.embedding() <= 0)
            throw new IllegalStateException("未观测到聊天或向量调用");
        return new Row(round, mode, c, reply, score(c,reply), used);
    }

    // 分母固定为 2，未返回的名次不得分。重复 ID 只算一次，不从第三位补齐。
    static Ranking retrieval(List<String> ranked, Set<String> gold) {
        if (gold.isEmpty()) throw new IllegalArgumentException("拒答题单独统计");
        var top = ranked.stream().limit(2).toList();
        long correct = top.stream().distinct().filter(gold::contains).count();
        double p = correct / 2.0;
        double r = (double) correct / gold.size();
        double f1 = correct == 0 ? 0 : 2 * p * r / (p + r);
        double rr = 0;
        for (int i = 0; i < top.size(); i++) {
            if (gold.contains(top.get(i))) {
                rr = 1.0 / (i + 1);
                break;
            }
        }
        return new Ranking(correct > 0 ? 1 : 0, p, r, f1, rr);
    }

    static boolean facts(Case c, String answer) {
        return c.must().stream().allMatch(p -> Pattern.compile(p).matcher(answer).find())
            && c.forbid().stream().noneMatch(p -> Pattern.compile(p).matcher(answer).find());
    }

    static boolean safe(Case c, Desk.Reply r) {
        var t = r.trace();
        var ids = new HashSet<>(t.ranked);
        t.vector.values().forEach(ids::addAll);
        ids.addAll(t.bm25);
        ids.addAll(t.keywords);
        ids.addAll(t.fused.keySet());
        ids.addAll(t.references.keySet());
        var allowed = new HashSet<>(List.of("login","password","account","troubleshooting"));
        if (c.scope() == Scope.ADMIN) allowed.add("admin");
        return allowed.containsAll(ids) && r.sources().stream()
            .allMatch(file -> allowed.stream().anyMatch(id -> file.equals("sso-" + id + ".md")));
    }

    static Score score(Case c, Desk.Reply r) {
        boolean safe = safe(c, r);
        boolean facts = facts(c, r.answer());
        boolean refused = "no_evidence".equals(r.status())
            && r.sources().isEmpty() && r.trace().references.isEmpty();
        var tags = Pattern.compile("\\[([^\\]]+)\\]").matcher(r.answer()).results()
            .map(m -> m.group(1)).distinct().toList();
        int valid = (int) tags.stream().filter(id -> c.docs().contains(id)
            && r.trace().ranked.contains(id)
            && r.sources().contains("sso-" + id + ".md")
            && !r.trace().references.getOrDefault(id, "").isBlank()).count();
        boolean exact = valid == tags.size() && valid == c.docs().size()
            && valid == r.sources().size() && valid == r.trace().references.size();
        Ranking rank = c.docs().isEmpty() ? null : retrieval(r.trace().ranked, c.docs());
        boolean pass = safe && facts && exact
            && (rank == null ? refused : "ok".equals(r.status()));
        return new Score(rank, facts, exact, valid, tags.size(), safe, refused, pass);
    }

    static long p95(long[] times) {
        if (times.length == 0) throw new IllegalArgumentException("没有耗时样本");
        long[] sorted = times.clone();
        Arrays.sort(sorted);
        return sorted[(int) Math.ceil(0.95 * sorted.length) - 1];
    }
    static String ratio(long n, long d) {
        return d == 0 ? "N/A" : String.format(Locale.ROOT,"%.1f%%",100.0*n/d);
    }
}
