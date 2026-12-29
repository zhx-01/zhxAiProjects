package com.example.itdesk.sso;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestExecutionListeners;
import org.springframework.test.context.support.DependencyInjectionTestExecutionListener;
import static org.junit.jupiter.api.Assertions.*;

// 管理模式必须能在无模型、无检索服务时启动，且不能提交收费任务。
@SpringBootTest(properties="eval.directory=target/manage-test-${random.uuid}")
@ActiveProfiles("manage")
@TestExecutionListeners(DependencyInjectionTestExecutionListener.class)
class ManageModeTest {
    @Test void availableWithoutProvidersAndRejectsLiveJobs(@Autowired Workbench board) throws Exception {
        var original = board.dataset();
        assertEquals(10, original.items().size());
        var edited = board.save(original);
        assertEquals(2, edited.version());
        var request = new Workbench.Start("预检", edited.version(), List.of("Q10"), 1);
        assertThrows(IllegalArgumentException.class, () -> board.start(request));
        assertTrue(board.list().isEmpty());
    }
}
