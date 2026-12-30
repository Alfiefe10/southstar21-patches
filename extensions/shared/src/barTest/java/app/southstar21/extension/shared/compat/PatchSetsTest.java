package app.southstar21.extension.shared.compat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class PatchSetsTest {
    private static final List<String> APPS = Arrays.asList("x", "reddit", "youtube", "music", "instagram", "pinterest");

    @Test
    public void everySetIsListedOnceWithWhatItsPageSays() {
        for (String app : APPS) {
            Set<String> names = new HashSet<>();
            assertFalse(app, PatchSets.of(app).isEmpty());
            for (PatchSet one : PatchSets.of(app)) {
                assertTrue(app + " " + one.name, names.add(one.name));
                assertTrue(one.name, one.repo.matches("[\\w.-]+/[\\w.-]+"));
                assertTrue(one.name, one.count > 0);
                assertTrue(one.name, one.patches.length == 0 || one.patches.length == one.count);
                if (one.builtOn != null) assertNotNull(one.name, PatchSets.of(app, one.builtOn));
            }
        }
    }

    @Test
    public void noneIsInstalledHere() {
        for (String app : APPS) for (PatchSet one : PatchSets.of(app)) assertFalse(one.name, one.installed());
        assertTrue(new PatchSet("One", "One", "one/one", 0).told("java.lang.String").installed());
        assertFalse(new PatchSet("One", "One", "one/one", 0).tells());
    }

    @Test
    public void unknownAppsHaveNone() {
        assertEquals(0, PatchSets.of("").size());
        assertFalse(PatchSets.installed("x", "Not there"));
    }
}
