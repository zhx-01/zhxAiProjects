package com.example.itdesk.sso;

import java.util.*;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static com.example.itdesk.sso.Eval.*;

class RegressionTest {
    @Test void oneHitDoesNotMeanFullRecall() {
        var m = retrieval(List.of("a","c"), Set.of("a","b"));
        assertEquals(1, m.hit());
        assertEquals(0.5, m.recall());
        assertEquals(0.5, m.precision());
        assertEquals(0.5, m.f1());
        assertEquals(1.0, m.rr());
    }

    @Test void rankAndDuplicateIds() {
        var gold = Set.of("a","b");
        assertEquals(0.5, retrieval(List.of("a","a"),gold).recall());
        assertEquals(0.5, retrieval(List.of("x","b"),gold).rr());
        assertEquals(0.0, retrieval(List.of("x","y","a"),gold).hit());
        assertEquals(0.0, retrieval(List.of(),gold).f1());
        assertEquals(0.5, retrieval(List.of("a"),gold).precision());
        assertThrows(IllegalArgumentException.class, () -> retrieval(List.of(),Set.of()));
    }

    @Test void negativeInstructionDoesNotCountAsChangingPassword() {
        var sample = cases().getLast();
        assertFalse(facts(sample, "登录失效时重新登录即可，无需重置密码。"));
        assertTrue(facts(sample, sample.expected()));
    }

    @Test void nearestRank() {
        assertEquals(19, p95(LongStream.rangeClosed(1,20).toArray()));
        assertEquals(43, p95(LongStream.rangeClosed(1,45).toArray()));
        assertEquals("N/A", ratio(0,0));
        assertEquals("70.0%", ratio(7,10));
    }

    @Test void labelsAreIndependentOfPredictions() {
        var all = cases();
        assertEquals(10, all.size());
        assertEquals(3, all.stream().filter(c -> c.docs().isEmpty()).count());
        assertEquals(2, all.getLast().docs().size());
        assertEquals(10, all.stream().map(Case::id).distinct().count());
        for (Case c : all) for (String id : c.docs()) {
            assertNotNull(getClass().getResource("/kb/sso-"+id+".md"));
        }
    }

    @Test void onlyExplicitAbstentionCounts() {
        assertEquals("no_evidence", Desk.emptyStatus("NO_EVIDENCE"));
        assertEquals("invalid_citation", Desk.emptyStatus(""));
        assertEquals("invalid_citation", Desk.emptyStatus(null));
        assertEquals("invalid_citation", Desk.emptyStatus("NO_EVIDENCE [x]"));
    }

    @Test void summarySeparatesPositiveAndNegativeDenominators() {
        // 这里只测试统计函数，使用抽象的计数输入，不生成任何模型回答或向量。
        var r = new Ranking(1,0.5,0.5,0.5,1.0);
        assertEquals("0.500", Report.avg(List.of(r),Ranking::recall));
        assertEquals("N/A", Report.avg(List.of(),Ranking::recall));
        assertEquals("71.4%", ratio(5,7));
        assertEquals("80.0%", ratio(8,10));
    }

    @Test void tableKeepsModeOrderAndMissingDenominators() {
        var groups = new LinkedHashMap<String,List<Row>>();
        // 只构造统计输入，校验列顺序和单题分母。无需任何模型回答。
        for (String mode : List.of("chat", "basic", "off")) {
            var rank = switch (mode) {
                case "basic" -> retrieval(List.of("a","z"), Set.of("a","b"));
                case "off" -> retrieval(List.of("a","b"), Set.of("a","b"));
                default -> retrieval(List.of("z"), Set.of("a","b"));
            };
            var score = new Score(rank,true,false,0,0,true,false,false);
            var row = new Row(1,mode,cases().getLast(),
                new Desk.Reply("no_evidence","",List.of(),new Trace()),score,new ModelCalls.Counts(0,0));
            groups.put(mode, List.of(row));
        }
        String text = Report.table(groups);
        assertTrue(text.contains("| Recall@2 召回率 | 0.500 | 1.000 | 0.000 |"));
        assertTrue(text.contains("| 正确拒答率 | N/A | N/A | N/A |"));
        assertTrue(text.contains("| 引用正确率 | N/A | N/A | N/A |"));
        assertEquals(18, text.lines().count());
    }
}
