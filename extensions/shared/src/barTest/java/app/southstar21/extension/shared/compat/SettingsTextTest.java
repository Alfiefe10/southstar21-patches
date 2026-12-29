package app.southstar21.extension.shared.compat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** The settings as the text Morphe Patches export: the same back, and nothing that isn't a setting. */
public class SettingsTextTest {
    private static final Set<String> LEFT_OUT = Collections.singleton("welcome_shown");

    @Test
    public void comesBackAsItWas() throws Exception {
        Map<String, Object> stored = new HashMap<>();
        stored.put("glass", false);
        stored.put("size", -3);
        stored.put("name", "Mi música & 100% = \n'true' 🎵");
        stored.put("empty", "");
        stored.put("digits", "12");
        assertEquals(stored, SettingsText.read(SettingsText.write(stored, LEFT_OUT), LEFT_OUT));
    }

    @Test
    public void leavesOutWhatIsNotASetting() throws Exception {
        Map<String, Object> stored = new HashMap<>();
        stored.put("welcome_shown", true);
        stored.put("told", Collections.singleton("clash"));
        stored.put("size", 2);
        assertEquals("v1&size=2", SettingsText.write(stored, LEFT_OUT));
        assertEquals(Collections.singletonMap("size", 2), SettingsText.read("v1&welcome_shown=true&size=2", LEFT_OUT));
    }

    @Test
    public void tellsNoneChangedFromNoText() throws Exception {
        assertEquals("v1", SettingsText.write(Collections.emptyMap(), LEFT_OUT));
        assertEquals(Collections.emptyMap(), SettingsText.read("v1", LEFT_OUT));
        assertNull(SettingsText.read("", LEFT_OUT));
        assertNull(SettingsText.read(null, LEFT_OUT));
        assertNull(SettingsText.read("v2&size=2", LEFT_OUT));
    }

    @Test
    public void skipsWhatCannotBeRead() {
        assertEquals(Collections.singletonMap("size", 2),
                SettingsText.read("v1&&=1&glass&big=99999999999&name='%zz&size=2", LEFT_OUT));
    }
}
