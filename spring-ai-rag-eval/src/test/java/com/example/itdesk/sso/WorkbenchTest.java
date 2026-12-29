package com.example.itdesk.sso;

import java.util.*;
import java.nio.file.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class WorkbenchTest {
    @TempDir Path temp;
    private Workbench open(){
        return new Workbench(temp, (c, mode, r) -> { throw new IllegalStateException("unavailable"); }, true);
    }

    @Test void editsPersistAndNeverOverwriteANewerVersion() throws Exception {
        var wb = open();
        var old = wb.dataset();
        assertEquals(10, old.items().size());
        assertFalse(old.items().getFirst().expected().isBlank());
        var next = wb.save(new Workbench.Dataset(old.version(),old.items().subList(1,10)));
        assertEquals(9, open().dataset().items().size());
        assertNotEquals(old.version(),next.version());
        assertThrows(IllegalArgumentException.class, () -> wb.save(old));
        assertThrows(IllegalArgumentException.class, () -> wb.save(new Workbench.Dataset(
            next.version(),List.of(old.items().getFirst(),old.items().getFirst()))));
    }

    @Test void failedProviderDoesNotProduceAnAnswerOrAPassingReport() throws Exception {
        var wb = open();
        var request = new Workbench.Start("预检",wb.dataset().version(),List.of("Q02"),1);
        var task = wb.start(request);
        for(int i=0; i<100 && wb.get(task.id()).state().equals("running"); i++) Thread.sleep(20);
        var end = open().get(task.id());
        assertEquals("error",end.state());
        assertEquals(0,end.done());
        assertTrue(end.metrics().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> wb.start(
            new Workbench.Start("未知",request.version(),List.of("Q00"),1)));
        assertThrows(IllegalArgumentException.class, () -> wb.get("../secret"));
    }
}
