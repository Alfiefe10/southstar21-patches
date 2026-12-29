package app.southstar21.extension.shared.compat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;

import java.util.Collections;
import java.util.Set;

import app.morphe.extension.shared.settings.Setting;
import app.southstar21.extension.shared.bar.TestPreferences;

/** Our settings in Morphe Patches' export and back, against stand-ins for their classes. */
public class MorpheExportTest {
    private static final Set<String> LEFT_OUT = Collections.singleton("welcome_shown");

    @After
    public void uninstall() {
        TestPreferences.uninstall();
    }

    /** One test: it starts once per app. */
    @Test
    public void followsChangesAndImports() {
        TestPreferences ours = TestPreferences.install();
        ours.putRaw("glass", false);
        ours.putRaw("welcome_shown", true);

        MorpheExport.start(Setting.class.getName(), ours, LEFT_OUT);
        MorpheExport.start(Setting.class.getName(), ours, LEFT_OUT);
        assertEquals(1, Setting.ALL.size());
        Setting theirs = Setting.ALL.get(0);
        assertEquals("southstar21_patches", theirs.key);
        assertEquals("v1&glass=false", theirs.get());

        ours.edit().putInt("size", 3).apply();
        assertEquals("v1&glass=false&size=3", theirs.get());

        theirs.save("v1&glass=true&name='Mine");
        Setting.CALLBACKS.get(0).settingsImported(null);
        assertTrue(ours.getBoolean("glass", false));
        assertEquals("Mine", ours.getString("name", ""));
        assertFalse(ours.contains("size"));
        assertTrue(ours.contains("welcome_shown"));

        // An export from before this has no such key, which resets it: ours stay, and go in again.
        theirs.resetToDefault();
        Setting.CALLBACKS.get(0).settingsImported(null);
        assertTrue(ours.getBoolean("glass", false));
        assertEquals("v1&glass=true&name='Mine", theirs.get());
    }
}
