package com.vtwfast.editor;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int PICK_VIDEOS = 41;
    private static final int COLUMNS = 5;
    private final ArrayList<Uri> videos = new ArrayList<>();
    private final ArrayList<String> videoNames = new ArrayList<>();
    private final ArrayList<Long> videoDurations = new ArrayList<>();
    private final ArrayList<FrameItem> frames = new ArrayList<>();
    private final ArrayList<Bitmap> thumbnailCache = new ArrayList<>();
    private final Set<Integer> pendingThumbnails = new HashSet<>();
    private final Set<Integer> selectedFrames = new HashSet<>();
    private final ExecutorService thumbnailExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private VideoView player;
    private TextView status;
    private LinearLayout storyboard;
    private ScrollView storyboardScroll;
    private int currentVideo = 0;
    private int currentFrame = -1;
    private boolean prepared = false;
    private boolean playing = false;

    private static class FrameItem {
        int videoIndex;
        long timeMs;
        FrameItem(int videoIndex, long timeMs) { this.videoIndex = videoIndex; this.timeMs = timeMs; }
    }

    private int dp(float v) { return (int)(v * getResources().getDisplayMetrics().density + 0.5f); }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().getDecorView().setSystemUiVisibility(0);
        buildScreen();
    }

    private TextView text(String value, int size, int color) {
        TextView t = new TextView(this);
        t.setText(value); t.setTextSize(size); t.setTextColor(color);
        t.setGravity(Gravity.CENTER); t.setPadding(dp(2), dp(2), dp(2), dp(2));
        return t;
    }

    private Button makeButton(String title, Runnable action, boolean danger) {
        Button b = new Button(this);
        b.setText(title); b.setTextSize(11); b.setAllCaps(false); b.setGravity(Gravity.CENTER);
        b.setIncludeFontPadding(false); b.setSingleLine(false); b.setMaxLines(3);
        b.setTextColor(danger ? Color.WHITE : Color.rgb(166, 91, 27));
        b.setBackgroundColor(danger ? Color.rgb(225, 62, 62) : Color.rgb(245, 244, 239));
        b.setPadding(dp(1), dp(1), dp(1), dp(1));
        b.setMinHeight(0); b.setMinimumHeight(0);
        b.setOnClickListener(v -> action.run());
        return b;
    }

    private LinearLayout.LayoutParams cellParams(int height) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(height), 1f);
        p.setMargins(dp(1), dp(1), dp(1), dp(1));
        return p;
    }

    private void buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);
        root.setPadding(0, dp(1), 0, 0);
        setContentView(root);

        // Keep the original reference layout: one compact top strip.
        String[] top = {"Import\nVideos", "Export\nVideos", "Delete", "On Video\nText", "Make By\nNoise / Blur", "Edit\nColor / Light", "ReDo\nUnDo", "Tracks\nVideos / Voices", "Crop\nResize / Ratio", "Merge\nJoin"};
        Runnable[] topActions = {this::pickVideos, () -> info("Export is not implemented yet."), () -> info("Select a video or frame first."), () -> info("Video text tool"), () -> info("Noise / Blur tool"), () -> info("Color / Light tool"), () -> info("Undo / Redo"), () -> info("Tracks"), () -> info("Crop / Resize / Ratio"), () -> info("Merge / Join")};
        GridLayout topGrid = createGrid(top, topActions, 10, 50, true);
        root.addView(topGrid, new LinearLayout.LayoutParams(-1, dp(50)));

        // Side controls and player share one bounded row; player cannot slide below storyboard.
        LinearLayout middle = new LinearLayout(this);
        middle.setOrientation(LinearLayout.HORIZONTAL);
        middle.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(middle, new LinearLayout.LayoutParams(-1, 0, 1.0f));

        GridLayout left = new GridLayout(this);
        left.setColumnCount(2); left.setRowCount(4); left.setUseDefaultMargins(false);
        String[] leftLabels = {"REST", "Forward\nPlay", "Repeat\nA To B", "Back\nPlay", "Next\nVideo", "Next\nSlide", "Cover\nFrame", "Video\nInfo"};
        Runnable[] leftActions = {this::restartVideo, () -> seekBy(5000), () -> info("Repeat A to B"), () -> seekBy(-5000), this::playNext, this::nextFrame, () -> info("Cover frame"), this::showVideoInfo};
        addGridButtons(left, leftLabels, leftActions, 2, 4, 12);
        middle.addView(left, new LinearLayout.LayoutParams(dp(92), -1));

        FrameLayout playerFrame = new FrameLayout(this);
        playerFrame.setBackgroundColor(Color.BLACK);
        middle.addView(playerFrame, new LinearLayout.LayoutParams(0, -1, 1f));
        player = new VideoView(this);
        player.setBackgroundColor(Color.BLACK);
        player.setKeepScreenOn(true);
        FrameLayout.LayoutParams videoParams = new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER);
        playerFrame.addView(player, videoParams);
        player.setOnPreparedListener(mp -> {
            prepared = true;
            try { mp.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT); } catch (Exception ignored) {}
            mp.setLooping(false);
            player.start();
            playing = true;
            updateStatus();
        });
        player.setOnCompletionListener(mp -> playNext());
        player.setOnErrorListener((mp, what, extra) -> {
            prepared = false; playing = false;
            info("Could not display this video. Try a format supported by this Android device.");
            return true;
        });

        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        middle.addView(right, new LinearLayout.LayoutParams(dp(92), -1));
        addSide(right, "Play\nPause", this::togglePlay);
        addSide(right, "Speed", () -> info("Speed control"));
        addSide(right, "Delete\nOutside Frames", () -> info("Select a frame range first."));
        addSide(right, "Frame\nDelete", this::deleteSelectedFrames);

        // Original single-row storyboard controls.
        String[] controls = {"Up\nBetween\nDown", "Search By\nPhoto", "Lines\nNumbers", "Time\nLines", "Select\nAll", "Inverse\nSelected", "Unselect\nAll", "All\nVideos", "All\nView"};
        Runnable[] controlActions = {() -> info("Move selected frames"), () -> info("Search by photo"), () -> info("Line numbers"), () -> info("Time lines"), this::selectAllFrames, this::inverseSelection, this::clearSelection, this::showAllVideos, this::showAllVideos};
        GridLayout controlGrid = createGrid(controls, controlActions, 9, 40, false);
        root.addView(controlGrid, new LinearLayout.LayoutParams(-1, dp(40)));

        storyboardScroll = new ScrollView(this);
        storyboardScroll.setFillViewport(false);
        storyboardScroll.setBackgroundColor(Color.rgb(8, 21, 42));
        storyboardScroll.setVerticalScrollBarEnabled(true);
        storyboard = new LinearLayout(this); storyboard.setOrientation(LinearLayout.VERTICAL);
        storyboardScroll.addView(storyboard, new ScrollView.LayoutParams(-1, -2));
        root.addView(storyboardScroll, new LinearLayout.LayoutParams(-1, 0, 3.0f));
        rebuildStoryboard();
    }

    private GridLayout createGrid(String[] labels, Runnable[] actions, int columns, int height, boolean top) {
        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(columns); grid.setRowCount(1); grid.setUseDefaultMargins(false);
        addGridButtons(grid, labels, actions, columns, 1, top ? 11 : 11);
        return grid;
    }

    private void addGridButtons(GridLayout grid, String[] labels, Runnable[] actions, int columns, int rows, int size) {
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            Button b = makeButton(labels[i], actions[i], grid.getColumnCount() == 10 && i == 2);
            b.setTextSize(size);
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(GridLayout.spec(i / columns, 1f), GridLayout.spec(i % columns, 1f));
            lp.width = 0; lp.height = 0;
            lp.setMargins(dp(1), dp(1), dp(1), dp(1));
            b.setLayoutParams(lp);
            grid.addView(b);
        }
    }

    private void addSide(LinearLayout parent, String title, Runnable action) {
        Button b = makeButton(title, action, false);
        b.setTextSize(14);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, 0, 1f);
        p.setMargins(dp(1), dp(1), dp(1), dp(1));
        parent.addView(b, p);
    }

    private void pickVideos() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.setType("video/*"); i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(i, PICK_VIDEOS);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK_VIDEOS || resultCode != RESULT_OK || data == null) return;
        videos.clear(); videoNames.clear(); videoDurations.clear(); selectedFrames.clear(); currentFrame = -1;
        if (data.getClipData() != null) {
            for (int n = 0; n < data.getClipData().getItemCount(); n++) addVideo(data.getClipData().getItemAt(n).getUri(), data.getFlags());
        } else if (data.getData() != null) addVideo(data.getData(), data.getFlags());
        if (!videos.isEmpty()) {
            currentVideo = 0;
            buildFrameList();
            playCurrent();
            rebuildStoryboard();
            updateStatus();
        }
    }

    private void addVideo(Uri uri, int flags) {
        try { getContentResolver().takePersistableUriPermission(uri, flags & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION)); } catch (Exception ignored) {}
        videos.add(uri); videoNames.add(queryName(uri));
        long duration = 0;
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try { retriever.setDataSource(this, uri); String d = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION); if (d != null) duration = Long.parseLong(d); }
        catch (Exception ignored) {} finally { try { retriever.release(); } catch (Exception ignored) {} }
        videoDurations.add(Math.max(1000L, duration));
    }

    private String queryName(Uri uri) {
        String name = uri.getLastPathSegment();
        try (Cursor c = getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) { int ix = c.getColumnIndex(OpenableColumns.DISPLAY_NAME); if (ix >= 0) name = c.getString(ix); }
        } catch (Exception ignored) {}
        return name == null ? "Video" : name;
    }

    private void buildFrameList() {
        frames.clear();
        if (videos.isEmpty()) return;
        thumbnailCache.clear(); pendingThumbnails.clear();
        for (int v = 0; v < videos.size(); v++) {
            long duration = videoDurations.get(v);
            int perVideo = Math.max(12, 120 / videos.size());
            for (int f = 0; f < perVideo; f++) {
                long time = Math.min(Math.max(0, duration - 250), (duration * f) / perVideo);
                frames.add(new FrameItem(v, time));
                thumbnailCache.add(null);
            }
        }
    }

    private void playCurrent() { playCurrentAt(0); }

    private void playCurrentAt(long seekTimeMs) {
        if (videos.isEmpty() || player == null) return;
        prepared = false; playing = false;
        try { player.stopPlayback(); } catch (Exception ignored) {}
        player.setOnPreparedListener(mp -> {
            prepared = true;
            try { mp.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT); } catch (Exception ignored) {}
            mp.setLooping(false);
            if (seekTimeMs > 0) player.seekTo((int) seekTimeMs);
            player.start(); playing = true; updateStatus();
        });
        player.setVideoURI(videos.get(currentVideo));
        updateStatus();
    }

    private void togglePlay() {
        if (videos.isEmpty()) { pickVideos(); return; }
        if (!prepared) { playCurrent(); return; }
        if (player.isPlaying()) { player.pause(); playing = false; }
        else { player.start(); playing = true; }
        updateStatus();
    }

    private void playNext() {
        if (videos.isEmpty()) return;
        currentVideo = (currentVideo + 1) % videos.size();
        playCurrent();
    }

    private void restartVideo() { if (prepared) { player.seekTo(0); player.start(); playing = true; } }
    private void seekBy(int millis) { if (prepared) player.seekTo(Math.max(0, player.getCurrentPosition() + millis)); }
    private void info(String message) { Toast.makeText(this, message, Toast.LENGTH_SHORT).show(); }
    private void updateStatus() {
        if (status == null) return;
        status.setText(videos.isEmpty() ? "Import videos to begin" : String.format(Locale.US, "%d / %d  •  %s", currentVideo + 1, videos.size(), videoNames.get(currentVideo)));
    }
    private void showVideoInfo() { if (!videos.isEmpty()) info(videoNames.get(currentVideo)); }
    private void showAllVideos() {
        if (videos.isEmpty()) return;
        StringBuilder list = new StringBuilder();
        for (int i = 0; i < videoNames.size(); i++) list.append(i + 1).append(". ").append(videoNames.get(i)).append('\n');
        new AlertDialog.Builder(this).setTitle("Videos").setMessage(list.toString()).setPositiveButton("OK", null).show();
    }

    private void rebuildStoryboard() {
        if (storyboard == null) return;
        storyboard.removeAllViews();
        if (videos.isEmpty()) {
            for (int base = 0; base < 40; base += COLUMNS) addPlaceholderRow(base);
            return;
        }
        for (int base = 0; base < frames.size(); base += COLUMNS) {
            LinearLayout row = new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL);
            for (int j = 0; j < COLUMNS && base + j < frames.size(); j++) {
                final int index = base + j;
                FrameLayout tile = new FrameLayout(this);
                tile.setBackgroundColor(selectedFrames.contains(index) ? Color.rgb(50, 80, 119) : Color.rgb(18, 39, 70));
                ImageView image = new ImageView(this); image.setScaleType(ImageView.ScaleType.FIT_CENTER);
                tile.addView(image, new FrameLayout.LayoutParams(-1, -1));
                TextView number = text(String.valueOf(index + 1), 11, Color.WHITE);
                number.setGravity(Gravity.BOTTOM | Gravity.LEFT);
                number.setBackgroundColor(Color.argb(110, 0, 0, 0));
                FrameLayout.LayoutParams numberParams = new FrameLayout.LayoutParams(dp(30), dp(20), Gravity.BOTTOM | Gravity.LEFT);
                tile.addView(number, numberParams);
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(70), 1f);
                p.setMargins(dp(1), dp(1), dp(1), dp(1)); row.addView(tile, p);
                tile.setOnClickListener(v -> selectFrame(index));
                loadThumbnail(index, image, number);
            }
            storyboard.addView(row);
        }
    }

    private void addPlaceholderRow(int base) {
        LinearLayout row = new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL);
        for (int j = 0; j < COLUMNS && base + j < 40; j++) {
            TextView tile = text("▶\n" + (base + j + 1), 20, Color.rgb(164, 190, 226));
            tile.setBackgroundColor(Color.rgb(18, 39, 70));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(70), 1f);
            p.setMargins(dp(1), dp(1), dp(1), dp(1)); row.addView(tile, p);
        }
        storyboard.addView(row);
    }

    private void loadThumbnail(int index, ImageView target, TextView fallback) {
        Bitmap cached = thumbnailCache.get(index);
        if (cached != null) { target.setImageBitmap(cached); fallback.setVisibility(View.GONE); return; }
        if (pendingThumbnails.contains(index)) return;
        pendingThumbnails.add(index);
        FrameItem frame = frames.get(index);
        Uri uri = videos.get(frame.videoIndex);
        thumbnailExecutor.execute(() -> {
            Bitmap bitmap = null;
            MediaMetadataRetriever retriever = new MediaMetadataRetriever();
            try { retriever.setDataSource(this, uri); bitmap = retriever.getFrameAtTime(frame.timeMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC); }
            catch (Exception ignored) {} finally { try { retriever.release(); } catch (Exception ignored) {} }
            final Bitmap result = bitmap;
            mainHandler.post(() -> {
                pendingThumbnails.remove(index);
                if (result != null) thumbnailCache.set(index, result);
                if (result != null && target.getParent() != null) { target.setImageBitmap(result); fallback.setVisibility(View.GONE); }
            });
        });
    }

    private void selectFrame(int index) {
        if (index < 0 || index >= frames.size()) return;
        currentFrame = index;
        if (selectedFrames.contains(index)) selectedFrames.remove(index); else selectedFrames.add(index);
        FrameItem frame = frames.get(index);
        currentVideo = frame.videoIndex;
        playCurrentAt(frame.timeMs);
        rebuildStoryboard();
        updateStatus();
    }

    private void selectAllFrames() { selectedFrames.clear(); for (int i = 0; i < frames.size(); i++) selectedFrames.add(i); rebuildStoryboard(); }
    private void inverseSelection() { for (int i = 0; i < frames.size(); i++) { if (!selectedFrames.contains(i)) selectedFrames.add(i); else selectedFrames.remove(i); } rebuildStoryboard(); }
    private void clearSelection() { selectedFrames.clear(); rebuildStoryboard(); }
    private void deleteSelectedFrames() {
        if (selectedFrames.isEmpty()) { info("Select one or more frames first."); return; }
        info("Selected storyboard frames cleared. Original video files are unchanged.");
        selectedFrames.clear(); currentFrame = -1; rebuildStoryboard();
    }
    private void nextFrame() {
        if (frames.isEmpty()) return;
        int next = currentFrame < 0 ? 0 : (currentFrame + 1) % frames.size();
        selectFrame(next);
        if (storyboardScroll != null) storyboardScroll.post(() -> storyboardScroll.smoothScrollTo(0, Math.max(0, (next / COLUMNS) * dp(70))));
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        thumbnailExecutor.shutdownNow();
    }
    }
