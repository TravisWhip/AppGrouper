package appgrouper;

import static org.junit.jupiter.api.Assertions.*;

import appgrouper.core.StateStore;
import appgrouper.core.StateStore.*;
import appgrouper.core.TemplateLauncher;
import appgrouper.model.*;
import appgrouper.model.LayoutNode.*;
import appgrouper.win32.WindowInfo;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.*;
import java.util.List;
import java.util.Set;

class StateStoreTest {
    @TempDir Path dir;
    static final AppSpec CHROME = new AppSpec("chrome.exe", List.of("chrome.exe", "${folder}"), null);

    @Test void stateRoundTrip() throws Exception {
        Member m = new Member("C:\\x\\chrome.exe", "Docs – été", CHROME);
        m.hwnd = 0x1_2345_6789L; m.pid = 42; m.processStart = 99;
        Pane tabs = new Pane(m, new Member(null, "b", CHROME));
        tabs.active = 1;
        Node layout = StateStore.toNode(new Split(false, 0.3, tabs, new Pane()), false);
        State s = new State(List.of(new SavedGroup("Task", "C:\\w", new Rect(1, 2, 3, 4), true, layout)), new Rect(5, 6, 7, 8));
        new StateStore(dir).saveState(s);
        State back = new StateStore(dir).loadState();
        assertEquals(s, back);
        Split tree = (Split) StateStore.fromNode(back.groups().getFirst().layout());
        assertFalse(tree.sideBySide);
        assertEquals(1, ((Pane) tree.first).active);
        assertEquals(m.hwnd, ((Pane) tree.first).tabs.getFirst().hwnd);
    }

    @Test void readsStateFromBeforeTheMainWindow() throws Exception {
        Files.writeString(dir.resolve("state.json"),
                "{\"groups\":[{\"name\":\"A\",\"maximized\":false}],\"sidebarRight\":false,\"sidebarScreen\":0}");
        State s = new StateStore(dir).loadState();
        assertEquals("A", s.groups().getFirst().name());
        assertNull(s.window());
    }

    @Test void templatesLeaveOutWindowIdentity() throws Exception {
        Member m = new Member("x", "secret title", CHROME);
        m.hwnd = 5;
        StateStore store = new StateStore(dir);
        store.saveTemplate(new Template("Mine", StateStore.toNode(new Pane(m), true)));
        assertEquals(2, store.loadTemplates().size()); // starter + ours
        assertFalse(Files.readString(store.templatesFile()).contains("secret"));
        Member opened = ((Pane) StateStore.fromNode(store.loadTemplates().getLast().layout())).tabs.getFirst();
        assertFalse(opened.open());
        assertEquals(List.of("chrome.exe", "C:\\w"), opened.app.commandFor("C:\\w"));
    }

    @Test void corruptFileIsSetAside() throws Exception {
        Files.writeString(dir.resolve("state.json"), "{oops");
        assertTrue(new StateStore(dir).loadState().groups().isEmpty());
        assertTrue(Files.exists(dir.resolve("state.json.bad")));
    }

    @Test void claimsOnlyNewMatchingWindows() {
        AppSpec explorer = new AppSpec("explorer.exe", List.of("explorer.exe"), "CabinetWClass");
        WindowInfo old = new WindowInfo(1, 1, "C:\\Windows\\explorer.exe", "CabinetWClass", "old");
        WindowInfo other = new WindowInfo(2, 1, "C:\\Windows\\explorer.exe", "Dialog", "copying");
        WindowInfo slack = new WindowInfo(3, 2, "C:\\slack.exe", "CabinetWClass", "slack");
        WindowInfo fresh = new WindowInfo(4, 1, "C:\\Windows\\Explorer.EXE", "CabinetWClass", "new");
        assertTrue(TemplateLauncher.pickNew(explorer, Set.of(1L), List.of(old, other, slack)).isEmpty());
        assertEquals(4, TemplateLauncher.pickNew(explorer, Set.of(1L), List.of(old, other, slack, fresh)).orElseThrow().hwnd());
    }
}
