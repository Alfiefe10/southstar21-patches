package app.southstar21.extension.instagram.download;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import app.southstar21.extension.instagram.preview.Scene;
import app.southstar21.extension.instagram.settings.BooleanSetting;
import app.southstar21.extension.instagram.settings.Setting;
import app.southstar21.extension.shared.settings.Tr;

/**
 * A post or a reel with the button: a finger taps it and the photo is saved. While it's
 * switched off there is no button.
 */
final class DownloadScene extends Scene {
    private static final long TAP_MS = 4200;

    private DownloadScene(Activity activity, Setting focus) {
        super(activity, DownloadPatch.SETTINGS, focus);
    }

    static View create(Activity activity, Setting focus) {
        return new DownloadScene(activity, focus);
    }

    @Override
    protected String word(BooleanSetting s, boolean on) {
        return on ? "Shown" : "Hidden";
    }

    @Override
    protected void paintScene(Canvas c) {
        if (focus == DownloadPatch.IN_REELS) reel(c);
        else post(c);
    }

    private void post(Canvas c) {
        boolean on = on(DownloadPatch.IN_FEED) || focus == patch.enabled && patchOn();
        avatar(c, 24f, 24f, 12f, 0, true);
        words(c, 44f, 20f, 70f, 8f, ink);
        float bottom = h - 52f;
        photo(c, 0f, 46f, w, bottom - 46f, 1, 0f);
        float y = bottom + 24f;
        icon(c, "heart", 24f, y, 24f, ink, 2f, 255);
        icon(c, "comment", 62f, y, 24f, ink, 2f, 255);
        icon(c, "message", 100f, y, 24f, ink, 2f, 255);
        // Save: a bookmark.
        float x = w - 24f;
        path.reset();
        path.moveTo(x - 7f, y - 10f);
        path.lineTo(x + 7f, y - 10f);
        path.lineTo(x + 7f, y + 10f);
        path.lineTo(x, y + 3f);
        path.lineTo(x - 7f, y + 10f);
        path.close();
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2f);
        paint.setColor(ink);
        c.drawPath(path, paint);
        paint.setStyle(Paint.Style.FILL);
        button(c, on, w - 62f, y, ink);
    }

    private void reel(Canvas c) {
        photo(c, 0f, 0f, w, h, 2, 0f);
        String[] icons = {"heart", "comment", "message"};
        float x = w - 28f, y = h - 34f;
        for (int i = 0; i < 3; i++) icon(c, icons[2 - i], x, y - i * 42f, 25f, 0xFFFFFFFF, 2.1f, 255);
        avatar(c, 28f, h - 40f, 13f, 3, false);
        words(c, 50f, h - 44f, 80f, 8f, 0xFFFFFFFF);
        button(c, on(DownloadPatch.IN_REELS), x, y - 3 * 42f, 0xFFFFFFFF);
    }

    /** The button, the tap on it, and what Instagram says once the file is there. */
    private void button(Canvas c, boolean on, float x, float y, int color) {
        if (!on) return;
        long t = resting() ? 0 : beat(TAP_MS);
        icon(c, "download", x, y, 25f, color, 2.2f, 255);
        if (resting()) return;
        float press = t < 700 ? 0f : t < 1050 ? 1f : 1f - span(t, 1050, 1300);
        finger(c, x, y, press);
        float said = span(t, 1500, 1750) * (1f - span(t, 3500, 3800));
        if (said <= 0f) return;
        String done = Tr.t("Saved to the gallery");
        float tw = measure(done, 13f, false) + 32f, cy = h / 2f;
        rect.set(w / 2f - tw / 2f, cy - 18f, w / 2f + tw / 2f, cy + 18f);
        paint.setShader(null);
        paint.setColor(withAlpha(0xF2303030, said));
        c.drawRoundRect(rect, 18f, 18f, paint);
        sayCentered(c, done, w / 2f, cy + 4.6f, 13f, withAlpha(0xFFFFFFFF, said), false);
    }
}
