package com.vtwfast.editor;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Bitmap;
import android.graphics.SurfaceTexture;
import android.view.Surface;
import android.media.MediaMetadataRetriever;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.ImageView;
import android.widget.Toast;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int PICK_VIDEOS = 41;
    private static final int PICK_AUDIO = 42;
    private static final int PICK_SUBTITLE = 43;
    private static final int STORYBOARD_COLUMNS = 5;
    private static final int INITIAL_FRAME_COUNT = 120;

    private final ArrayList<Uri> videos = new ArrayList<>();
    private final ArrayList<String> videoNames = new ArrayList<>();
    private Uri audioUri;
    private String audioName = "";
    private MediaPlayer audioPlayer;
    private TextView subtitleView;
    private final Handler subtitleHandler = new Handler(Looper.getMainLooper());
    private final ArrayList<SubtitleCue> subtitleCues = new ArrayList<>();
    private Runnable subtitleTicker;
    private final HashSet<Integer> selectedFrames = new HashSet<>();

    private MediaPlayer player;
    private android.view.TextureView videoSurfaceView;
    private Surface videoSurface;
    private boolean surfaceAvailable = false;
    private final ExecutorService thumbnailExecutor = Executors.newSingleThreadExecutor();
    private final ArrayList<Bitmap> frameBitmaps = new ArrayList<>();
    private final ArrayList<ImageView> storyboardImages = new ArrayList<>();
    private int thumbnailGeneration = 0;
    private TextView status;
    private GridLayout storyboardGrid;
    private ScrollView storyboardScroll;
    private int currentVideo = 0;
    private int totalFrames = INITIAL_FRAME_COUNT;
    private int rangeStart = -1;

    private static class SubtitleCue {
        final long start;
        final long end;
        final String text;
        SubtitleCue(long start, long end, String text) {
            this.start = start; this.end = end; this.text = text;
        }
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().getDecorView().setSystemUiVisibility(0);
        buildScreen();
    }

    private GradientDrawable shape(int color, int strokeColor) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setStroke(dp(1), strokeColor);
        drawable.setCornerRadius(dp(1));
        return drawable;
    }

    private LinearLayout row() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        layout.setGravity(Gravity.CENTER);
        return layout;
    }

    private Button makeButton(String text, Runnable action, boolean side) {
        Button button = new Button(this);
        button.setText(text);
        button.setTextSize(side ? 12 : 10);
        button.setAllCaps(false);
        button.setIncludeFontPadding(true);
        button.setGravity(Gravity.CENTER);
        button.setTextColor(Color.rgb(166, 100, 35));
        button.setBackground(shape(Color.rgb(246, 245, 240), Color.BLACK));
        button.setPadding(dp(1), 0, dp(1), 0);
        button.setMinHeight(0);
        button.setMinimumHeight(0);
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private void addTopButton(LinearLayout parent, String text, Runnable action) {
        Button button = makeButton(text, action, false);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(59), 1f);
        params.setMargins(dp(1), dp(1), dp(1), dp(1));
        parent.addView(button, params);
    }

    private void addControlButton(LinearLayout parent, String text, Runnable action) {
        Button button = makeButton(text, action, false);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(47), 1f);
        params.setMargins(dp(1), dp(1), dp(1), dp(1));
        parent.addView(button, params);
    }

    private void addSideButton(LinearLayout parent, String text, Runnable action, float weight) {
        Button button = makeButton(text, action, true);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, weight);
        params.setMargins(dp(1), dp(1), dp(1), dp(1));
        parent.addView(button, params);
    }

    private void buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);
        setContentView(root);

        LinearLayout top = row();
        addTopButton(top, "Import\n.Videos", this::pickVideos);
        addTopButton(top, "Export\n.Videos", () -> info("Export will be added in the export stage."));
        Button delete = makeButton("Delete", () -> info("Select a clip or frame first."), false);
        delete.setTextColor(Color.WHITE);
        delete.setBackground(shape(Color.rgb(225, 65, 65), Color.BLACK));
        top.addView(delete, new LinearLayout.LayoutParams(0, dp(59), 1f));
        addTopButton(top, "On Video\n.Text\n.Videos", () -> info("On-video text"));
        addTopButton(top, "Make By\n.Noise\n.Blur\n.Sharpen", () -> info("Noise, blur and sharpen"));
        addTopButton(top, "Edit\n.Color\n.Light", () -> info("Color and light"));
        addTopButton(top, "ReDo\nUnDo", () -> info("Undo / redo"));
        addTopButton(top, "Traks\n.Videos\nVoices\nSubtitles", this::showTrackMenu);
        addTopButton(top, ".Crop\n.Resize\n.Ratio", () -> info("Crop, resize and ratio"));
        addTopButton(top, ".Merge\n.Join", () -> info("Merge / join"));
        root.addView(top);

        LinearLayout center = new LinearLayout(this);
        center.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams centerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.12f);
        root.addView(center, centerParams);

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        center.addView(left, new LinearLayout.LayoutParams(dp(68),
                ViewGroup.LayoutParams.MATCH_PARENT));
        addSideButton(left, "REST", this::restartVideo, 1f);
        addSideButton(left, "Forward\nPlay", () -> seekBy(5000), 1f);
        addSideButton(left, "Repeat\nA to B", () -> info("Repeat range is not set yet."), 1f);
        addSideButton(left, "Back\nPlay", () -> seekBy(-5000), 1f);
        addSideButton(left, "Next\nVideo", this::playNext, 1f);
        addSideButton(left, "Next\nSlide", this::nextFrame, 1f);
        addSideButton(left, "Cover\nFrame", () -> info("Cover frame"), 1f);
        addSideButton(left, "Video\nInfo", this::showVideoInfo, 1f);

        FrameLayout playerFrame = new FrameLayout(this);
        center.addView(playerFrame, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        videoSurfaceView = new android.view.TextureView(this);
        videoSurfaceView.setOpaque(true);
        videoSurfaceView.setBackgroundColor(Color.BLACK);
        videoSurfaceView.setSurfaceTextureListener(new android.view.TextureView.SurfaceTextureListener() {
            @Override public void onSurfaceTextureAvailable(SurfaceTexture texture, int width, int height) {
                surfaceAvailable = true;
                if (videoSurface != null) videoSurface.release();
                videoSurface = new Surface(texture);
                if (!videos.isEmpty()) playCurrent();
            }
            @Override public void onSurfaceTextureSizeChanged(SurfaceTexture texture, int width, int height) {
                if (player != null) player.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT);
            }
            @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture texture) {
                surfaceAvailable = false;
                if (player != null) {
                    try { player.setSurface(null); } catch (Exception ignored) { }
                }
                if (videoSurface != null) {
                    videoSurface.release();
                    videoSurface = null;
                }
                return true;
            }
            @Override public void onSurfaceTextureUpdated(SurfaceTexture texture) { }
        });
        videoSurfaceView.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        playerFrame.setBackgroundColor(Color.BLACK);
        playerFrame.addView(videoSurfaceView);
        subtitleView = new TextView(this);
        subtitleView.setTextColor(Color.WHITE);
        subtitleView.setTextSize(17);
        subtitleView.setGravity(Gravity.CENTER);
        subtitleView.setShadowLayer(4f, 2f, 2f, Color.BLACK);
        subtitleView.setPadding(dp(8), dp(4), dp(8), dp(8));
        FrameLayout.LayoutParams subtitleParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        playerFrame.addView(subtitleView, subtitleParams);


        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        center.addView(right, new LinearLayout.LayoutParams(dp(94),
                ViewGroup.LayoutParams.MATCH_PARENT));
        addSideButton(right, "Play\nPause", this::togglePlay, 1.35f);
        addSideButton(right, "Speed", () -> info("Playback speed control"), 1f);
        addSideButton(right, "Delete\nOutside\nFrames", this::deleteOutsideFrames, 1f);
        addSideButton(right, "Frame\nDelete", this::deleteSelectedFrames, 1f);

        LinearLayout controls = row();
        addControlButton(controls, ".Up\n.Between\n.Down", () -> info("Move selected frames"));
        addControlButton(controls, "Search 🔎\nBy\nPhoto", () -> info("Search by photo"));
        addControlButton(controls, ".Lines\nNumbers", () -> info("Line numbers"));
        addControlButton(controls, "Time\nLines", () -> info("Timeline markers"));
        addControlButton(controls, "Select\nAll", this::selectAllFrames);
        addControlButton(controls, "Inverse\nSelected", this::inverseSelection);
        addControlButton(controls, "Unselect\nAll", this::clearSelection);
        addControlButton(controls, "All\nVideos", this::showAllVideos);
        addControlButton(controls, "All\nView", this::showAllVideos);
        root.addView(controls);

        status = new TextView(this);
        status.setText("Import videos to begin");
        status.setTextColor(Color.WHITE);
        status.setTextSize(10);
        status.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        status.setPadding(dp(5), 0, dp(5), 0);
        status.setBackgroundColor(Color.rgb(20, 34, 57));
        root.addView(status, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(18)));

        FrameLayout storyboardArea = new FrameLayout(this);
        storyboardArea.setBackgroundColor(Color.rgb(9, 22, 44));
        root.addView(storyboardArea, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.42f));

        storyboardScroll = new ScrollView(this);
        storyboardScroll.setFillViewport(false);
        storyboardScroll.setVerticalScrollBarEnabled(true);
        storyboardScroll.setScrollbarFadingEnabled(false);
        storyboardScroll.setScrollBarStyle(View.SCROLLBARS_INSIDE_OVERLAY);
        storyboardArea.addView(storyboardScroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        storyboardGrid = new GridLayout(this);
        storyboardGrid.setColumnCount(STORYBOARD_COLUMNS);
        storyboardGrid.setAlignmentMode(GridLayout.ALIGN_BOUNDS);
        storyboardGrid.setUseDefaultMargins(false);
        storyboardScroll.addView(storyboardGrid);
        rebuildStoryboard();
    }

    private void pickVideos() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType("video/*");
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(intent, PICK_VIDEOS);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null) return;
        Uri uri = data.getData();
        if (requestCode == PICK_VIDEOS) {
            releaseVideoPlayer();
            releaseAudio();
            videos.clear();
            videoNames.clear();
            thumbnailGeneration++;
            for (Bitmap bitmap : frameBitmaps) { if (bitmap != null && !bitmap.isRecycled()) bitmap.recycle(); }
            frameBitmaps.clear();
            if (data.getClipData() != null) {
                for (int i = 0; i < data.getClipData().getItemCount(); i++) {
                    addVideo(data.getClipData().getItemAt(i).getUri());
                }
            } else addVideo(uri);
            if (!videos.isEmpty()) {
                currentVideo = 0;
                totalFrames = INITIAL_FRAME_COUNT;
                selectedFrames.clear();
                playCurrent();
                rebuildStoryboard();
                generateStoryboardFrames();
                updateStatus();
            }
        } else if (requestCode == PICK_AUDIO) {
            persistReadPermission(uri);
            audioUri = uri;
            audioName = queryName(uri);
            startAudio();
            updateStatus();
            info("Audio loaded: " + audioName);
        } else if (requestCode == PICK_SUBTITLE) {
            persistReadPermission(uri);
            loadSubtitles(uri);
        }
    }

    private void showTrackMenu() {
        String[] choices = {"Import video(s)", "Import audio", "Import subtitles (.srt)", "Remove audio", "Remove subtitles"};
        new android.app.AlertDialog.Builder(this)
                .setTitle("Tracks")
                .setItems(choices, (dialog, which) -> {
                    if (which == 0) pickVideos();
                    else if (which == 1) pickAudio();
                    else if (which == 2) pickSubtitle();
                    else if (which == 3) { releaseAudio(); audioUri = null; audioName = ""; updateStatus(); }
                    else { subtitleCues.clear(); subtitleView.setText(""); info("Subtitles removed."); }
                }).show();
    }

    private void pickAudio() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType("audio/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(intent, PICK_AUDIO);
    }

    private void pickSubtitle() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType("*/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(intent, PICK_SUBTITLE);
    }

    private void persistReadPermission(Uri uri) {
        try {
            getContentResolver().takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Exception ignored) { }
    }

    private void addVideo(Uri uri) {
        persistReadPermission(uri);
        videos.add(uri);
        videoNames.add(queryName(uri));
    }

    private String queryName(Uri uri) {
        String name = uri.getLastPathSegment();
        try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (index >= 0) name = cursor.getString(index);
            }
        } catch (Exception ignored) { }
        return name == null ? "Video" : name;
    }
    
    private void releaseVideoPlayer() {
        if (player != null) {
            try { player.setOnCompletionListener(null); } catch (Exception ignored) { }
            try { player.stop(); } catch (Exception ignored) { }
            try { player.reset(); } catch (Exception ignored) { }
            try { player.release(); } catch (Exception ignored) { }
            player = null;
        }
    }

    private void playCurrent() {
        if (videos.isEmpty() || !surfaceAvailable || videoSurface == null) return;
        releaseAudio();
        releaseVideoPlayer();
        subtitleView.setText("");
        try {
            player = new MediaPlayer();
            player.setAudioStreamType(android.media.AudioManager.STREAM_MUSIC);
            player.setSurface(videoSurface);
            player.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT);
            player.setOnPreparedListener(mediaPlayer -> {
                mediaPlayer.setLooping(false);
                mediaPlayer.start();
                startAudio();
                startSubtitleTicker();
                updateStatus();
            });
            player.setOnCompletionListener(mediaPlayer -> playNext());
            player.setOnErrorListener((mp, what, extra) -> {
                info("This video format or codec is not supported by this device.");
                return true;
            });
            player.setDataSource(this, videos.get(currentVideo));
            player.prepareAsync();
            updateStatus();
        } catch (Exception e) {
            releaseVideoPlayer();
            info("Could not open this video.");
        }
    }

    private void togglePlay() {
        if (videos.isEmpty()) {
            pickVideos();
        } else if (player != null && player.isPlaying()) {
            player.pause();
            if (audioPlayer != null && audioPlayer.isPlaying()) audioPlayer.pause();
        } else {
            if (player == null || player.getDuration() <= 0) playCurrent();
            else {
                player.start();
                if (audioPlayer != null) {
                    try { audioPlayer.start(); } catch (IllegalStateException ignored) { }
                }
            }
        }
        updateStatus();
    }

    private void playNext() {
        if (videos.isEmpty()) return;
        currentVideo = (currentVideo + 1) % videos.size();
        playCurrent();
        rebuildStoryboard();
        generateStoryboardFrames();
        updateStatus();
    }

    private void startAudio() {
        if (audioUri == null) return;
        releaseAudio();
        try {
            audioPlayer = new MediaPlayer();
            audioPlayer.setDataSource(this, audioUri);
            audioPlayer.setOnPreparedListener(mp -> {
                
                if (player != null) {
                    try { mp.seekTo(player.getCurrentPosition()); }
          catch (Exception ignored) { }
                    if (player.isPlaying()) mp.start();
                }
            });
            audioPlayer.setOnErrorListener((mp, what, extra) -> {
                info("The selected audio could not be played.");
                releaseAudio();
                return true;
            });
            audioPlayer.prepareAsync();
        } catch (Exception e) {
            releaseAudio();
            info("Could not open the audio file.");
        }
    }

    private void releaseAudio() {
        if (audioPlayer != null) {
            try { audioPlayer.stop(); } catch (Exception ignored) { }
            try { audioPlayer.release(); } catch (Exception ignored) { }
            audioPlayer = null;
        }
    }

    private void loadSubtitles(Uri uri) {
        subtitleCues.clear();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                getContentResolver().openInputStream(uri), StandardCharsets.UTF_8))) {
            String line;
            long start = -1, end = -1;
            StringBuilder caption = new StringBuilder();
            while ((line = reader.readLine()) != null) {
                String value = line.trim();
                if (value.contains("-->")) {
                    if (start >= 0 && caption.length() > 0)
                        subtitleCues.add(new SubtitleCue(start, end, caption.toString().trim()));
                    String[] times = value.split("-->");
                    start = parseSubtitleTime(times[0].trim());
                    end = times.length > 1 ? parseSubtitleTime(times[1].trim().split(" ")[0]) : -1;
                    caption.setLength(0);
                } else if (value.isEmpty()) {
                    if (start >= 0 && caption.length() > 0)
                        subtitleCues.add(new SubtitleCue(start, end, caption.toString().trim()));
                    start = -1; end = -1; caption.setLength(0);
                } else if (!value.matches("\\d+")) {
                    if (caption.length() > 0) caption.append("\n");
                    caption.append(value);
                }
            }
            if (start >= 0 && caption.length() > 0)
                subtitleCues.add(new SubtitleCue(start, end, caption.toString().trim()));
            info("Subtitles loaded: " + subtitleCues.size() + " cues");
            startSubtitleTicker();
        } catch (Exception e) {
            subtitleCues.clear();
            info("Could not read subtitles. Please choose an SRT file.");
        }
    }

    private long parseSubtitleTime(String value) {
        try {
            String normalized = value.replace(',', '.');
            String[] parts = normalized.split(":");
            double seconds = Double.parseDouble(parts[2]);
            return (long) ((Integer.parseInt(parts[0]) * 3600L
                    + Integer.parseInt(parts[1]) * 60L + seconds) * 1000L);
        } catch (Exception e) { return -1; }
    }

    private void startSubtitleTicker() {
        if (subtitleTicker != null) subtitleHandler.removeCallbacks(subtitleTicker);
        subtitleTicker = new Runnable() {
            @Override public void run() {
                if (player != null && player.isPlaying() && !subtitleCues.isEmpty()) {
                    long position = player.getCurrentPosition();
                    String visible = "";
                    for (SubtitleCue cue : subtitleCues) {
                        if (position >= cue.start && position <= cue.end) {
                            visible = cue.text; break;
                        }
                    }
                    subtitleView.setText(visible);
                }
                subtitleHandler.postDelayed(this, 250);
            }
        };
        subtitleHandler.post(subtitleTicker);
    }

    private void restartVideo() {
        if (!videos.isEmpty()) {
            player.seekTo(0);
            player.start();
            if (audioPlayer != null) {
                try { audioPlayer.seekTo(0); audioPlayer.start(); } catch (Exception ignored) { }
            }
        }
    }

    private void seekBy(int milliseconds) {
        if (!videos.isEmpty()) {
            int target = Math.max(0, player.getCurrentPosition() + milliseconds);
            player.seekTo(target);
            if (audioPlayer != null) {
                try { audioPlayer.seekTo(target); } catch (Exception ignored) { }
            }
        }
    }

    private void updateStatus() {
        if (status == null) return;
        if (videos.isEmpty()) {
            status.setText("Import videos to begin");
        } else {
            String label = String.format(Locale.US, "%d / %d  •  %s",
                    currentVideo + 1, videos.size(), videoNames.get(currentVideo));
            if (audioUri != null) label += "  | Audio: " + audioName;
            if (!subtitleCues.isEmpty()) label += "  | Subtitles: ON";
            status.setText(label);
        }
    }

    private void info(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private void showVideoInfo() {
        if (videos.isEmpty()) info("No video loaded.");
        else info(videoNames.get(currentVideo));
    }

    private void showAllVideos() {
        if (videos.isEmpty()) return;
        StringBuilder message = new StringBuilder();
        for (int i = 0; i < videoNames.size(); i++) {
            message.append(i + 1).append(". ").append(videoNames.get(i)).append("\n");
        }
        new android.app.AlertDialog.Builder(this)
                .setTitle("Videos")
                .setMessage(message.toString())
                .setPositiveButton("OK", null)
                .show();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (player != null && player.isPlaying()) player.pause();
        if (audioPlayer != null && audioPlayer.isPlaying()) audioPlayer.pause();
    }

    @Override
    protected void onDestroy() {
        if (subtitleTicker != null) subtitleHandler.removeCallbacks(subtitleTicker);
        releaseAudio();
        releaseVideoPlayer();
        if (videoSurface != null) { videoSurface.release(); videoSurface = null; }
        thumbnailExecutor.shutdownNow();
        super.onDestroy();
    }

    private void rebuildStoryboard() {
        if (storyboardGrid == null) return;
        storyboardGrid.removeAllViews();
        storyboardImages.clear();
        storyboardGrid.setColumnCount(STORYBOARD_COLUMNS);

        for (int index = 0; index < totalFrames; index++) {
            final int frameIndex = index;
            FrameLayout tile = new FrameLayout(this);
            tile.setBackground(shape(selectedFrames.contains(index)
                    ? Color.rgb(48, 76, 112) : Color.rgb(18, 39, 70),
                    Color.rgb(66, 91, 128)));

            ImageView image = new ImageView(this);
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            image.setBackgroundColor(Color.rgb(18, 39, 70));
            FrameLayout.LayoutParams imageParams = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            tile.addView(image, imageParams);
            storyboardImages.add(image);

            TextView placeholder = new TextView(this);
            placeholder.setText("▶");
            placeholder.setTextSize(28);
            placeholder.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            placeholder.setTextColor(Color.rgb(164, 190, 226));
            placeholder.setGravity(Gravity.CENTER);
            tile.addView(placeholder, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            image.setTag(placeholder);

            TextView number = new TextView(this);
            number.setText(String.valueOf(index + 1));
            number.setTextSize(9);
            number.setTextColor(Color.WHITE);
            number.setGravity(Gravity.BOTTOM | Gravity.LEFT);
            number.setPadding(dp(2), 0, 0, dp(1));
            FrameLayout.LayoutParams numberParams = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM | Gravity.LEFT);
            tile.addView(number, numberParams);

            Bitmap existing = index < frameBitmaps.size() ? frameBitmaps.get(index) : null;
            if (existing != null) {
                image.setImageBitmap(existing);
                placeholder.setVisibility(View.GONE);
            }

            GridLayout.LayoutParams params = new GridLayout.LayoutParams(
                    GridLayout.spec(GridLayout.UNDEFINED, 1f),
                    GridLayout.spec(GridLayout.UNDEFINED, 1f));
            params.width = 0;
            params.height = dp(79);
            params.setMargins(dp(1), dp(1), dp(1), dp(1));
            tile.setLayoutParams(params);

            tile.setOnTouchListener((view, event) -> {
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    if (rangeStart < 0) rangeStart = frameIndex;
                    return true;
                }
                if (event.getAction() == MotionEvent.ACTION_UP) {
                    int end = frameIndex;
                    int start = rangeStart;
                    if (start >= 0 && start != end) {
                        int low = Math.min(start, end);
                        int high = Math.max(start, end);
                        for (int i = low; i <= high; i++) selectedFrames.add(i);
                    } else {
                        if (selectedFrames.contains(frameIndex)) selectedFrames.remove(frameIndex);
                        else selectedFrames.add(frameIndex);
                    }
                    rangeStart = -1;
                    rebuildStoryboard();
                    return true;
                }
                if (event.getAction() == MotionEvent.ACTION_CANCEL) {
                    rangeStart = -1;
                    return true;
                }
                return true;
            });
            storyboardGrid.addView(tile);
        }
    }

    private void generateStoryboardFrames() {
        if (videos.isEmpty()) return;
        final int generation = ++thumbnailGeneration;
        final Uri source = videos.get(currentVideo);
        final int count = totalFrames;
        thumbnailExecutor.execute(() -> {
            MediaMetadataRetriever retriever = new MediaMetadataRetriever();
            ArrayList<Bitmap> generated = new ArrayList<>();
            try {
                retriever.setDataSource(this, source);
                String durationValue = retriever.extractMetadata(
                        MediaMetadataRetriever.METADATA_KEY_DURATION);
                long durationMs = durationValue == null ? 0 : Long.parseLong(durationValue);
                if (durationMs <= 0) durationMs = 1;
                for (int i = 0; i < count; i++) {
                    long timeUs = count <= 1 ? 0
                            : (durationMs * 1000L * i) / count;
                    Bitmap frame = null;
                    try {
                        if (android.os.Build.VERSION.SDK_INT >= 27) {
                            frame = retriever.getScaledFrameAtTime(timeUs,
                                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                                    dp(145), dp(76));
                        } else {
                            Bitmap raw = retriever.getFrameAtTime(timeUs,
                                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                            if (raw != null) {
                                float scale = Math.min((float) dp(145) / raw.getWidth(),
                                        (float) dp(76) / raw.getHeight());
                                frame = Bitmap.createScaledBitmap(raw,
                                        Math.max(1, (int) (raw.getWidth() * scale)),
                                        Math.max(1, (int) (raw.getHeight() * scale)), true);
                                if (frame != raw) raw.recycle();
                            }
                        }
                    } catch (Exception ignored) { }
                    generated.add(frame);
                    final int frameIndex = i;
                    final Bitmap result = frame;
                    runOnUiThread(() -> {
                        if (generation != thumbnailGeneration || isFinishing()) return;
                        if (result != null && frameIndex < storyboardImages.size()) {
                            ImageView target = storyboardImages.get(frameIndex);
                            target.setImageBitmap(result);
                            Object tag = target.getTag();
                            if (tag instanceof View) ((View) tag).setVisibility(View.GONE);
                        }
                    });
                }
            } catch (Exception ignored) {
                runOnUiThread(() -> {
                    if (generation == thumbnailGeneration)
                        info("Could not extract storyboard frames from this video.");
                });
            } finally {
                try { retriever.release(); } catch (Exception ignored) { }
            }
            runOnUiThread(() -> {
                if (generation != thumbnailGeneration || isFinishing()) {
                    for (Bitmap bitmap : generated) if (bitmap != null && !bitmap.isRecycled()) bitmap.recycle();
                    return;
                }
                for (Bitmap bitmap : frameBitmaps) {
                    if (bitmap != null && !bitmap.isRecycled()) bitmap.recycle();
                }
                frameBitmaps.clear();
                frameBitmaps.addAll(generated);
            });
        });
    }

    private void selectAllFrames() {
        selectedFrames.clear();
        for (int i = 0; i < totalFrames; i++) selectedFrames.add(i);
        rebuildStoryboard();
    }

    private void inverseSelection() {
        HashSet<Integer> inverse = new HashSet<>();
        for (int i = 0; i < totalFrames; i++) {
            if (!selectedFrames.contains(i)) inverse.add(i);
        }
        selectedFrames.clear();
        selectedFrames.addAll(inverse);
        rebuildStoryboard();
    }

    private void clearSelection() {
        selectedFrames.clear();
        rebuildStoryboard();
    }

    private void deleteSelectedFrames() {
        if (selectedFrames.isEmpty()) {
            info("Select frame(s) first.");
            return;
        }
        info("Frame removal from the source video will be implemented in the editing stage.");
    }

    private void deleteOutsideFrames() {
        if (selectedFrames.isEmpty()) {
            info("Select the frame range to keep first.");
            return;
        }
        info("Outside-frame removal will be implemented in the editing stage.");
    }

    private void nextFrame() {
        int next = selectedFrames.isEmpty() ? 0 : selectedFrames.iterator().next() + 1;
        if (next >= totalFrames) next = 0;
        selectedFrames.clear();
        selectedFrames.add(next);
        rebuildStoryboard();
        storyboardScroll.smoothScrollTo(0, Math.max(0, (next / STORYBOARD_COLUMNS) * dp(81)));
    }
            }
                                                        
Fttf           
