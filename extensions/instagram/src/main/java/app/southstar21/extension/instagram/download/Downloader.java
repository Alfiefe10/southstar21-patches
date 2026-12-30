package app.southstar21.extension.instagram.download;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Log;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import app.southstar21.extension.instagram.Health;
import app.southstar21.extension.shared.Background;
import app.southstar21.extension.shared.settings.Tr;

/**
 * Loads a post's photos and videos and puts them in the gallery, off the main thread. Says when it
 * starts, and when it's done or didn't work. Nothing half loaded is left behind.
 */
final class Downloader {
    private static final String TAG = "southstar21/Download";
    private static final Health.Feature SAVING = Health.feature("Download button", "Saving");
    private static final int CONNECT_MS = 15_000, READ_MS = 30_000, TRIES = 2;
    /** More than any video Instagram takes, so a server that never stops can't fill the phone. */
    private static final long MAX_BYTES = 4L * 1024 * 1024 * 1024;

    /** The posts being saved right now, so a second tap doesn't save one twice. */
    private static final Set<String> running = Collections.synchronizedSet(new HashSet<>());

    private Downloader() {
    }

    /**
     * Saves {@code items}, the photos and videos of one post. {@code id} is the post, {@code names}
     * the files' names without their endings, {@code pages} how many the post has: one that can't be read
     * isn't in {@code items}.
     */
    static void save(Context context, String id, List<Item> items, List<String> names, int pages) {
        Context app = context.getApplicationContext();
        if (!running.add(id)) {
            say(app, Tr.t("Already downloading"));
            return;
        }
        say(app, items.size() == 1 ? Tr.t("Downloading") : Tr.f("Downloading %d files", items.size()));
        Background.runLong(() -> {
            int saved = 0;
            Throwable why = null;
            try {
                for (int i = 0; i < items.size(); i++) {
                    try {
                        one(app, items.get(i), names.get(i));
                        saved++;
                    } catch (Throwable t) {
                        why = t;
                        Log.w(TAG, "Couldn't save " + (i + 1) + " of " + items.size(), t);
                    }
                }
            } finally {
                running.remove(id);
            }
            // A lost connection isn't a fault of the patch.
            if (why != null && !(why instanceof IOException)) Health.report(SAVING, why);
            say(app, result(saved, pages));
        });
    }

    static String result(int saved, int all) {
        if (saved == all) return Tr.t("Saved to the gallery");
        if (saved == 0) return Tr.t("Couldn't download. Check your connection and try again.");
        return Tr.f("Saved %1$d of %2$d. Try again for the rest.", saved, all);
    }

    static void say(Context app, String text) {
        Background.post(() -> Toast.makeText(app, text, Toast.LENGTH_SHORT).show());
    }

    private static void one(Context app, Item item, String name) throws Exception {
        if (!item.video) {
            HttpURLConnection c = open(item.file.url);
            try {
                String mime = type(c), ending = Item.imageEnding(mime);
                if (ending == null) throw new IOException("Not a photo: " + mime);
                write(app, name + "." + ending, mime, false, out -> copy(c, out));
            } finally {
                c.disconnect();
            }
            return;
        }
        if (item.streams != null) {
            try {
                File joined = join(app, item.streams);
                try {
                    write(app, name + ".mp4", "video/mp4", true, out -> copy(joined, out));
                } finally {
                    delete(joined);
                }
                return;
            } catch (Exception e) {
                if (item.file == null) throw e;
                Log.w(TAG, "The sharper version didn't work, saving the ordinary one", e);
            }
        }
        HttpURLConnection c = open(item.file.url);
        try {
            String mime = type(c);
            if (mime != null && (mime.startsWith("text/") || mime.startsWith("image/"))) {
                throw new IOException("Not a video: " + mime);
            }
            write(app, name + ".mp4", "video/mp4", true, out -> copy(c, out));
        } finally {
            c.disconnect();
        }
    }

    // region Loading

    private static HttpURLConnection open(String address) throws IOException {
        IOException last = null;
        for (int i = 0; i < TRIES; i++) {
            HttpURLConnection c = (HttpURLConnection) new URL(address).openConnection();
            try {
                c.setConnectTimeout(CONNECT_MS);
                c.setReadTimeout(READ_MS);
                // Without this the length isn't known, so a cut off file would look whole.
                c.setRequestProperty("Accept-Encoding", "identity");
                int code = c.getResponseCode();
                if (code == HttpURLConnection.HTTP_OK) return c;
                throw new IOException("Server said " + code);
            } catch (IOException e) {
                c.disconnect();
                last = e;
            }
        }
        throw last;
    }

    private static String type(HttpURLConnection c) {
        String type = c.getContentType();
        if (type == null) return null;
        int end = type.indexOf(';');
        return (end < 0 ? type : type.substring(0, end)).trim().toLowerCase(Locale.ROOT);
    }

    private static void copy(HttpURLConnection from, OutputStream to) throws IOException {
        try (InputStream in = from.getInputStream()) {
            copy(in, to, from.getContentLengthLong());
        }
    }

    private static void copy(File from, OutputStream to) throws IOException {
        try (InputStream in = new FileInputStream(from)) {
            copy(in, to, from.length());
        }
    }

    /** Copies everything. {@code length} is how much there should be, or below 0 if that's not known. */
    static void copy(InputStream in, OutputStream out, long length) throws IOException {
        byte[] buffer = new byte[64 * 1024];
        long total = 0;
        for (int n; (n = in.read(buffer)) >= 0; ) {
            total += n;
            if (total > MAX_BYTES) throw new IOException("Too large");
            out.write(buffer, 0, n);
        }
        if (total == 0) throw new IOException("Empty");
        if (length >= 0 && total != length) throw new IOException("Cut off at " + total + " of " + length);
    }

    // endregion

    // region Joining picture and sound

    private static File temporary(Context app, String ending) throws IOException {
        File dir = new File(app.getCacheDir(), "southstar21_download");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Can't create " + dir);
        return File.createTempFile("part", ending, dir);
    }

    private static void delete(File file) {
        if (file != null && file.exists() && !file.delete()) Log.w(TAG, "Couldn't delete a temporary file");
    }

    private static File fetch(Context app, String address) throws IOException {
        File file = temporary(app, ".mp4");
        HttpURLConnection c = null;
        boolean done = false;
        try {
            c = open(address);
            try (OutputStream out = new FileOutputStream(file)) {
                copy(c, out);
            }
            done = true;
            return file;
        } finally {
            if (c != null) c.disconnect();
            if (!done) delete(file);
        }
    }

    private static File join(Context app, Dash streams) throws Exception {
        File video = null, audio = null, out = null;
        boolean done = false;
        try {
            video = fetch(app, streams.video.url);
            audio = streams.audio == null ? null : fetch(app, streams.audio);
            out = temporary(app, ".mp4");
            mux(video, audio, out);
            done = true;
            return out;
        } finally {
            delete(video);
            delete(audio);
            if (!done) delete(out);
        }
    }

    /** Puts the picture of {@code video} and the sound of {@code audio} into one file, as they are. */
    static void mux(File video, File audio, File out) throws IOException {
        MediaExtractor picture = new MediaExtractor(), sound = audio == null ? null : new MediaExtractor();
        MediaMuxer muxer = null;
        boolean started = false;
        try {
            MediaFormat pictureFormat = select(picture, video, "video/");
            MediaFormat soundFormat = sound == null ? null : select(sound, audio, "audio/");
            muxer = new MediaMuxer(out.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int pictureTrack = muxer.addTrack(pictureFormat);
            int soundTrack = soundFormat == null ? -1 : muxer.addTrack(soundFormat);
            muxer.start();
            started = true;
            ByteBuffer buffer = ByteBuffer.allocateDirect(Math.max(size(pictureFormat), size(soundFormat)));
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean morePicture = true, moreSound = sound != null;
            // Whichever comes first in time, so the file plays without jumping around in it.
            while (morePicture || moreSound) {
                boolean takePicture = morePicture
                        && (!moreSound || picture.getSampleTime() <= sound.getSampleTime());
                boolean more = sample(takePicture ? picture : sound, muxer, takePicture ? pictureTrack : soundTrack,
                        buffer, info);
                if (takePicture) morePicture = more;
                else moreSound = more;
            }
            started = false;
            muxer.stop();
        } finally {
            picture.release();
            if (sound != null) sound.release();
            if (muxer != null) {
                try {
                    if (started) muxer.stop();
                } catch (RuntimeException ignored) {
                    // Already failing: the file is thrown away.
                }
                muxer.release();
            }
        }
    }

    private static MediaFormat select(MediaExtractor extractor, File file, String kind) throws IOException {
        extractor.setDataSource(file.getAbsolutePath());
        for (int i = 0; i < extractor.getTrackCount(); i++) {
            MediaFormat format = extractor.getTrackFormat(i);
            String mime = format.getString(MediaFormat.KEY_MIME);
            if (mime == null || !mime.startsWith(kind)) continue;
            extractor.selectTrack(i);
            if (extractor.getSampleTime() < 0) throw new IOException("Nothing in the " + kind + " stream");
            return format;
        }
        throw new IOException("No " + kind + " stream");
    }

    private static int size(MediaFormat format) {
        int least = 4 * 1024 * 1024;
        if (format == null || !format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) return least;
        return Math.max(least, format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE));
    }

    /** Moves one piece over. False once there are no more. */
    private static boolean sample(MediaExtractor from, MediaMuxer to, int track, ByteBuffer buffer,
                                  MediaCodec.BufferInfo info) {
        int n = from.readSampleData(buffer, 0);
        if (n < 0) return false;
        boolean key = (from.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0;
        info.set(0, n, from.getSampleTime(), key ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0);
        to.writeSampleData(track, buffer, info);
        return from.advance();
    }

    // endregion

    // region The gallery

    private interface Content {
        void write(OutputStream out) throws IOException;
    }

    private static void write(Context app, String name, String mime, boolean video, Content content) throws IOException {
        String folder = video ? Environment.DIRECTORY_MOVIES : Environment.DIRECTORY_PICTURES;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            writeFile(app, folder, name, mime, content);
            return;
        }
        ContentResolver resolver = app.getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        values.put(MediaStore.MediaColumns.MIME_TYPE, mime);
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, folder + "/Instagram");
        values.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri uri = resolver.insert(video
                ? MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                : MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values);
        if (uri == null) throw new IOException("The gallery refused the file");
        boolean done = false;
        try {
            try (OutputStream out = resolver.openOutputStream(uri)) {
                if (out == null) throw new IOException("The gallery gave no file");
                content.write(out);
            }
            values.clear();
            values.put(MediaStore.MediaColumns.IS_PENDING, 0);
            resolver.update(uri, values, null, null);
            done = true;
        } finally {
            if (!done) resolver.delete(uri, null, null);
        }
    }

    /** Android 9 has no gallery that takes files itself: the file is written next to the others. */
    private static void writeFile(Context app, String folder, String name, String mime, Content content)
            throws IOException {
        File dir = new File(Environment.getExternalStoragePublicDirectory(folder), "Instagram");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Can't create " + dir);
        File file = free(dir, name);
        boolean done = false;
        try {
            try (OutputStream out = new FileOutputStream(file)) {
                content.write(out);
            }
            done = true;
        } finally {
            if (!done) delete(file);
        }
        MediaScannerConnection.scanFile(app, new String[]{file.getAbsolutePath()}, new String[]{mime}, null);
    }

    /** A file in {@code dir} that doesn't exist yet: "name.jpg", then "name (1).jpg" and so on. */
    static File free(File dir, String name) {
        File file = new File(dir, name);
        int dot = name.lastIndexOf('.');
        for (int i = 1; file.exists(); i++) {
            file = new File(dir, name.substring(0, dot) + " (" + i + ")" + name.substring(dot));
        }
        return file;
    }

    // endregion
}
