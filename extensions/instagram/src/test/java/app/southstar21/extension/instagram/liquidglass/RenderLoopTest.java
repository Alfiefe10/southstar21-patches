package app.southstar21.extension.instagram.liquidglass;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.view.View;

import org.junit.Before;
import org.junit.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Which recordings would draw themselves, and that recording the same views again costs nothing. */
public class RenderLoopTest {
    /** A view in a window. It has no parent: only itself is inside it. */
    private static final class Shown extends View {
        Shown() {
            super(null);
        }

        @Override
        public boolean isAttachedToWindow() {
            return true;
        }

        @Override
        public View getRootView() {
            return ROOT;
        }
    }

    private static final View ROOT = new View(null);

    /** The window counts as watched already: there is no observer to listen to here. */
    @Before
    @SuppressWarnings("unchecked")
    public void setUp() throws Exception {
        Field watched = RenderLoop.class.getDeclaredField("WATCHED");
        watched.setAccessible(true);
        ((Set<View>) watched.get(null)).add(ROOT);
    }

    private static void record(RenderLoop.Recording recording, View... views) {
        recording.begin();
        for (View v : views) RenderLoop.recorded(v);
        recording.end();
    }

    @SuppressWarnings("unchecked")
    private static List<Object> kept(RenderLoop.Recording recording) throws Exception {
        Field views = RenderLoop.Recording.class.getDeclaredField("views");
        views.setAccessible(true);
        return new ArrayList<>((List<Object>) views.get(recording));
    }

    @Test
    public void aRecordingOfItsOwnHostIsALoop() {
        RenderLoop.Recording recording = new RenderLoop.Recording("own host");
        View host = new Shown();
        record(recording, new Shown());
        assertTrue(recording.drawIn(host));
        record(recording, new Shown(), host);
        assertFalse(recording.drawIn(host));
        assertTrue("dropped, so drawn plain", recording.drawIn(host));
    }

    @Test
    public void twoRecordingsOfEachOtherAreALoop() {
        RenderLoop.Recording a = new RenderLoop.Recording("a"), b = new RenderLoop.Recording("b");
        View hostA = new Shown(), hostB = new Shown();
        record(a, hostB);
        assertTrue(a.drawIn(hostA));
        record(b, hostA);
        assertFalse(b.drawIn(hostB));
    }

    @Test
    public void whatALongerRecordingHeldNoLongerCounts() {
        RenderLoop.Recording recording = new RenderLoop.Recording("shorter");
        View host = new Shown(), other = new Shown();
        record(recording, other, host);
        record(recording, other);
        assertTrue(recording.drawIn(host));
    }

    @Test
    public void theSameViewsKeepTheirReferences() throws Exception {
        RenderLoop.Recording recording = new RenderLoop.Recording("again");
        View one = new Shown(), two = new Shown();
        record(recording, one, two, one);
        List<Object> first = kept(recording);
        assertEquals("each view once", 2, first.size());
        record(recording, one, two);
        List<Object> second = kept(recording);
        for (int i = 0; i < 2; i++) assertSame(first.get(i), second.get(i));
    }
}
