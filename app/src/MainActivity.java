package com.vtwfast.editor;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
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
import android.widget.VideoView;
import android.widget.Toast;
import android.media.MediaPlayer;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final int PICK_VIDEOS = 41;
    private static final int STORYBOARD_COLUMNS = 5;
    private static final int INITIAL_FRAME_COUNT = 120;

    private final ArrayList<Uri> videos = new ArrayList<>();
    private final ArrayList<String> videoNames = new ArrayList<>();
    private final HashSet<Integer> selectedFrames = new HashSet<>();

    private VideoView player;
    private TextView status;
    private GridLayout storyboardGrid;
    private ScrollView storyboardScroll;
    private int currentVideo = 0;
    private int totalFrames = INITIAL_FRAME_COUNT;
    private int rangeStart = -1;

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
        addTopButton(top, "Traks\n.Videos\nVoices\nSubtitles", () -> info("Video, voice and subtitle tracks"));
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

        player = new VideoView(this);
        player.setBackgroundColor(Color.rgb(12, 20, 34));
        center.addView(player, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        player.setOnCompletionListener(mediaPlayer -> playNext());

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
        if (requestCode != PICK_VIDEOS || resultCode != RESULT_OK || data == null) return;
        videos.clear();
        videoNames.clear();
        if (data.getClipData() != null) {
            for (int i = 0; i < data.getClipData().getItemCount(); i++) {
                addVideo(data.getClipData().getItemAt(i).getUri());
            }
        } else if (data.getData() != null) {
            addVideo(data.getData());
        }
        if (!videos.isEmpty()) {
            currentVideo = 0;
            totalFrames = INITIAL_FRAME_COUNT;
            selectedFrames.clear();
            playCurrent();
            rebuildStoryboard();
            updateStatus();
        }
    }

    private void addVideo(Uri uri) {
        try {
            getContentResolver().takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Exception ignored) { }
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
      private void playCurrent() {
        if (videos.isEmpty()) return;
        player.setVideoURI(videos.get(currentVideo));
        player.setOnPreparedListener(mediaPlayer -> {
            mediaPlayer.setLooping(false);
            player.start();
            updateStatus();
        });
    }

    private void togglePlay() {
        if (videos.isEmpty()) {
            pickVideos();
        } else if (player.isPlaying()) {
            player.pause();
        } else {
            if (player.getDuration() <= 0) playCurrent();
            else player.start();
        }
        updateStatus();
    }

    private void playNext() {
        if (videos.isEmpty()) return;
        currentVideo = (currentVideo + 1) % videos.size();
        playCurrent();
        updateStatus();
    }

    private void restartVideo() {
        if (!videos.isEmpty()) {
            player.seekTo(0);
            player.start();
        }
    }

    private void seekBy(int milliseconds) {
        if (!videos.isEmpty()) {
            player.seekTo(Math.max(0, player.getCurrentPosition() + milliseconds));
        }
    }

    private void updateStatus() {
        if (status == null) return;
        if (videos.isEmpty()) {
            status.setText("Import videos to begin");
        } else {
            status.setText(String.format(Locale.US, "%d / %d  •  %s",
                    currentVideo + 1, videos.size(), videoNames.get(currentVideo)));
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

    private void rebuildStoryboard() {
        if (storyboardGrid == null) return;
        storyboardGrid.removeAllViews();
        storyboardGrid.setColumnCount(STORYBOARD_COLUMNS);

        for (int index = 0; index < totalFrames; index++) {
            final int frameIndex = index;
            TextView tile = new TextView(this);
            tile.setText("▶\n" + (index + 1));
            tile.setTextSize(19);
            tile.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            tile.setTextColor(Color.rgb(164, 190, 226));
            tile.setGravity(Gravity.CENTER);
            tile.setPadding(0, dp(4), 0, dp(2));
            int background = selectedFrames.contains(index)
                    ? Color.rgb(48, 76, 112) : Color.rgb(18, 39, 70);
            tile.setBackground(shape(background, Color.rgb(66, 91, 128)));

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
