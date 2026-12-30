package app.southstar21.extension.instagram.download;

import java.util.ArrayList;
import java.util.List;

/** One photo or video to save. */
final class Item {
    /** The photo, or the video as one ready file. */
    final Rendition file;
    final boolean video;
    /** The video's separate picture and sound, when they are sharper than {@link #file}. */
    final Dash streams;

    private Item(Rendition file, boolean video, Dash streams) {
        this.file = file;
        this.video = video;
        this.streams = streams;
    }

    /**
     * What to save of one photo or video. {@code videos} is empty for a photo. Null if there's
     * nothing to load.
     */
    static Item of(List<Rendition> images, List<Rendition> videos, String manifest) {
        if (videos.isEmpty() && manifest == null) {
            Rendition image = Rendition.best(images);
            return image == null ? null : new Item(image, false, null);
        }
        Rendition ready = Rendition.best(videos);
        Dash streams = Dash.parse(manifest);
        if (streams != null && ready != null && streams.video.pixels() <= ready.pixels()) streams = null;
        if (ready == null && streams == null) return null;
        return new Item(ready, true, streams);
    }

    /** The file's name without its ending, e.g. "mira_C8xY2_3": who posted it, the post, and the page. */
    static String name(String user, String code, int page, int pages) {
        List<String> parts = new ArrayList<>();
        parts.add(clean(user, "instagram"));
        parts.add(clean(code, String.valueOf(System.currentTimeMillis())));
        if (pages > 1) parts.add(String.valueOf(page));
        return String.join("_", parts);
    }

    private static String clean(String s, String otherwise) {
        if (s == null) return otherwise;
        String cleaned = s.replaceAll("[^A-Za-z0-9._-]", "_");
        // A name that starts with a dot is hidden from the gallery.
        while (cleaned.startsWith(".")) cleaned = cleaned.substring(1);
        if (cleaned.length() > 60) cleaned = cleaned.substring(0, 60);
        return cleaned.isEmpty() ? otherwise : cleaned;
    }

    /** The ending for a photo of this type. Null for a type that isn't a photo. */
    static String imageEnding(String mime) {
        if (mime == null) return null;
        switch (mime) {
            case "image/jpeg":
            case "image/jpg":
                return "jpg";
            case "image/webp":
                return "webp";
            case "image/png":
                return "png";
            case "image/heic":
            case "image/heif":
                return "heic";
            case "image/avif":
                return "avif";
            case "image/gif":
                return "gif";
            default:
                return null;
        }
    }
}
