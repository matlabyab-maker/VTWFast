package com.vtwfast.editor;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;
import android.widget.MediaController;
import android.widget.GridLayout;
import android.widget.FrameLayout;
import java.util.ArrayList;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final int PICK_VIDEOS = 41;
    private final ArrayList<Uri> videos = new ArrayList<>();
    private final ArrayList<String> videoNames = new ArrayList<>();
    private VideoView player;
    private TextView status;
    private Button playButton;
    private int currentVideo = 0;
    private boolean playing = false;
    private LinearLayout storyboard;
    private int selectedFrame = -1;

    private int dp(float v) { return (int)(v * getResources().getDisplayMetrics().density + 0.5f); }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().getDecorView().setSystemUiVisibility(0);
        buildScreen();
    }

    private TextView label(String text, int size, int color) {
        TextView t = new TextView(this); t.setText(text); t.setTextSize(size); t.setTextColor(color);
        t.setGravity(Gravity.CENTER); t.setPadding(dp(3), dp(3), dp(3), dp(3)); return t;
    }

    private Button button(String text, Runnable action) {
        Button b = new Button(this); b.setText(text); b.setTextSize(12); b.setAllCaps(false);
        b.setTextColor(Color.rgb(166, 100, 35)); b.setBackgroundColor(Color.rgb(245, 244, 239));
        b.setPadding(dp(2), 0, dp(2), 0); b.setMinHeight(dp(48)); b.setMinimumHeight(dp(48));
        b.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(58), 1f);
        p.setMargins(dp(1), dp(1), dp(1), dp(1)); b.setLayoutParams(p); return b;
    }

    private LinearLayout row() {
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.HORIZONTAL);
        l.setLayoutParams(new LinearLayout.LayoutParams(-1, -2)); return l;
    }

    private void addTool(LinearLayout r, String text, Runnable action) { r.addView(button(text, action)); }

    private void buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);
        root.setPadding(0, dp(2), 0, 0);
        setContentView(root);

        // Two balanced rows keep every top tool readable on narrow phones.
        String[] topLabels = {
            "Import\nVideos", "Export\nVideos", "Delete", "On Video\nText", "Make By\nNoise / Blur",
            "Edit\nColor / Light", "Redo / Undo", "Tracks\nAudio / Subs", "Crop / Resize", "Merge / Join"
        };
        Runnable[] topActions = {
            this::pickVideos,
            () -> info("Export will be enabled in the next editing stage."),
            () -> info("Select a clip or frame first."),
            () -> info("Text overlay tool"),
            () -> info("Image effects"),
            () -> info("Color and light controls"),
            () -> info("Undo / Redo"),
            () -> info("Tracks"),
            () -> info("Crop / Resize / Ratio"),
            () -> info("Merge / Join")
        };
        GridLayout topGrid = makeToolGrid(topLabels, topActions, 5, true);
        root.addView(topGrid, new LinearLayout.LayoutParams(-1, dp(104)));

        // Player gets a dedicated, bounded area between the side controls.
        LinearLayout center = new LinearLayout(this);
        center.setOrientation(LinearLayout.HORIZONTAL);
        center.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(center, new LinearLayout.LayoutParams(-1, 0, 1.05f));

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setLayoutParams(new LinearLayout.LayoutParams(dp(62), -1));
        addSide(left, "REST", this::restartVideo);
        addSide(left, "Forward\nPlay", () -> seekBy(5000));
        addSide(left, "Repeat\nA To B", () -> info("Repeat range"));
        addSide(left, "Back\nPlay", () -> seekBy(-5000));
        addSide(left, "Next\nVideo", this::playNext);
        addSide(left, "Next\nSlide", this::nextFrame);
        addSide(left, "Cover\nFrame", () -> info("Cover frame"));
        addSide(left, "Video\nInfo", this::showVideoInfo);
        center.addView(left);

        FrameLayout playerFrame = new FrameLayout(this);
        playerFrame.setBackgroundColor(Color.BLACK);
        center.addView(playerFrame, new LinearLayout.LayoutParams(0, -1, 1f));
        player = new VideoView(this);
        player.setBackgroundColor(Color.BLACK);
        player.setKeepScreenOn(true);
        playerFrame.addView(player, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        player.setOnCompletionListener(mp -> playNext());
        player.setOnErrorListener((mp, what, extra) -> {
            playing = false;
            info("This video format is not supported by the device.");
            return true;
        });

        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setLayoutParams(new LinearLayout.LayoutParams(dp(82), -1));
        addSide(right, "Play\nPause", this::togglePlay);
        addSide(right, "Speed", () -> info("Playback speed control"));
        addSide(right, "Delete Outside\nFrames", () -> info("Select a frame range first."));
        addSide(right, "Frame\nDelete", this::deleteSelectedFrame);
        center.addView(right);

        String[] controlLabels = {
            "Move\nUp / Down", "Search\nBy Photo", "Line\nNumbers", "Time\nLines", "Select\nAll",
            "Inverse\nSelected", "Unselect\nAll", "All\nVideos", "All\nView"
        };
        Runnable[] controlActions = {
            () -> info("Move selected clip"),
            () -> info("Search by photo"),
            () -> info("Timeline numbering"),
            () -> info("Timeline markers"),
            this::selectAllFrames,
            this::inverseFrames,
            this::clearSelection,
            this::showAllVideos,
            this::showAllVideos
        };
        GridLayout controls = makeToolGrid(controlLabels, controlActions, 5, false);
        root.addView(controls, new LinearLayout.LayoutParams(-1, dp(100)));

        status = label("Import videos to begin", 12, Color.WHITE);
        status.setSingleLine(true);
        status.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        status.setBackgroundColor(Color.rgb(20, 34, 57));
        root.addView(status, new LinearLayout.LayoutParams(-1, dp(25)));

        ScrollView scroller = new ScrollView(this);
        scroller.setFillViewport(false);
        scroller.setBackgroundColor(Color.rgb(9, 22, 44));
        scroller.setVerticalScrollBarEnabled(true);
        storyboard = new LinearLayout(this);
        storyboard.setOrientation(LinearLayout.VERTICAL);
        scroller.addView(storyboard, new ScrollView.LayoutParams(-1, -2));
        root.addView(scroller, new LinearLayout.LayoutParams(-1, 0, 1.2f));
        rebuildStoryboard();
    }

    private GridLayout makeToolGrid(String[] labels, Runnable[] actions, int columns, boolean top) {
        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(columns);
        grid.setRowCount((labels.length + columns - 1) / columns);
        grid.setUseDefaultMargins(false);
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            Button b = new Button(this);
            b.setText(labels[i]);
            b.setTextSize(top ? 11 : 12);
            b.setAllCaps(false);
            b.setGravity(Gravity.CENTER);
            b.setIncludeFontPadding(false);
            b.setTextColor(Color.rgb(166, 100, 35));
            b.setBackgroundColor(Color.rgb(245, 244, 239));
            b.setPadding(dp(2), dp(2), dp(2), dp(2));
            b.setMinHeight(0);
            b.setMinimumHeight(0);
            if (top && i == 2) {
                b.setBackgroundColor(Color.rgb(225, 65, 65));
                b.setTextColor(Color.WHITE);
            }
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(
                GridLayout.spec(i / columns, 1f), GridLayout.spec(i % columns, 1f));
            lp.width = 0;
            lp.height = 0;
            lp.setMargins(dp(1), dp(1), dp(1), dp(1));
            lp.rowSpec = GridLayout.spec(i / columns, 1f);
            lp.columnSpec = GridLayout.spec(i % columns, 1f);
            b.setLayoutParams(lp);
            b.setOnClickListener(v -> actions[index].run());
            grid.addView(b);
        }
        return grid;
    }

    private void addSide(LinearLayout parent, String text, Runnable action) {
        Button b = new Button(this); b.setText(text); b.setTextSize(13); b.setAllCaps(false); b.setTextColor(Color.rgb(155,91,35));
        b.setBackgroundColor(Color.rgb(244,243,238)); b.setPadding(dp(1),dp(1),dp(1),dp(1)); b.setMinHeight(0); b.setMinimumHeight(0); b.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, 0, 1f); p.setMargins(dp(1),dp(1),dp(1),dp(1)); parent.addView(b,p); b.setOnClickListener(v -> action.run());
    }

    private void pickVideos() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT); i.setType("video/*"); i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true); i.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(i, PICK_VIDEOS);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK_VIDEOS || resultCode != RESULT_OK || data == null) return;
        videos.clear(); videoNames.clear();
        if (data.getClipData() != null) {
            for (int n=0; n<data.getClipData().getItemCount(); n++) addVideo(data.getClipData().getItemAt(n).getUri());
        } else if (data.getData() != null) addVideo(data.getData());
        if (!videos.isEmpty()) { currentVideo=0; playCurrent(); rebuildStoryboard(); updateStatus(); }
    }

    private void addVideo(Uri uri) {
        try { getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch(Exception ignored) {}
        videos.add(uri); videoNames.add(queryName(uri));
    }
    private String queryName(Uri uri) {
        String name = uri.getLastPathSegment();
        try (Cursor c=getContentResolver().query(uri,null,null,null,null)) { if(c!=null && c.moveToFirst()) { int ix=c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME); if(ix>=0) name=c.getString(ix); } } catch(Exception ignored) {}
        return name == null ? "Video" : name;
    }
    private void playCurrent() {
        if (videos.isEmpty() || player == null) return;
        playing = false;
        player.setOnPreparedListener(mp -> {
            mp.setLooping(false);
            player.seekTo(1);
            player.start();
            playing = true;
            updateStatus();
        });
        player.setVideoURI(videos.get(currentVideo));
        updateStatus();
    }
    private void togglePlay() { if(videos.isEmpty()) { pickVideos(); return; } if(player.isPlaying()) { player.pause(); playing=false; } else { if(player.getDuration()<=0) playCurrent(); else player.start(); playing=true; } updateStatus(); }
    private void playNext() { if(videos.isEmpty()) return; currentVideo=(currentVideo+1)%videos.size(); playCurrent(); }
    private void restartVideo() { if(!videos.isEmpty()) { player.seekTo(0); player.start(); playing=true; } }
    private void seekBy(int ms) { if(!videos.isEmpty()) player.seekTo(Math.max(0, player.getCurrentPosition()+ms)); }
    private void updateStatus() { if(status!=null) status.setText(videos.isEmpty()?"Import videos to begin":String.format(Locale.US,"%d / %d   •   %s",currentVideo+1,videos.size(),videoNames.get(currentVideo))); }
    private void info(String s) { Toast.makeText(this,s,Toast.LENGTH_SHORT).show(); }
    private void showVideoInfo() { if(videos.isEmpty()) return; info(videoNames.get(currentVideo)); }
    private void showAllVideos() { if(videos.isEmpty()) return; StringBuilder s=new StringBuilder(); for(int i=0;i<videoNames.size();i++) s.append(i+1).append(". ").append(videoNames.get(i)).append("\n"); new android.app.AlertDialog.Builder(this).setTitle("Videos").setMessage(s.toString()).setPositiveButton("OK",null).show(); }
    private void rebuildStoryboard() {
        if(storyboard==null) return; storyboard.removeAllViews();
        int count=Math.max(40, videos.size()*12);
        for(int base=0;base<count;base+=5) {
            LinearLayout r=row();
            for(int j=0;j<5;j++) { final int idx=base+j; if(idx>=count) break;
                TextView tile=label("▶\n"+(idx+1),22,Color.rgb(164,190,226)); tile.setBackgroundColor(idx==selectedFrame?Color.rgb(48,76,112):Color.rgb(18,39,70));
                LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(82),1f); p.setMargins(dp(1),dp(1),dp(1),dp(1)); tile.setLayoutParams(p);
                tile.setOnClickListener(v->{selectedFrame=idx; rebuildStoryboard();}); r.addView(tile);
            } storyboard.addView(r);
        }
    }
    private void selectAllFrames(){ selectedFrame=0; rebuildStoryboard(); }
    private void inverseFrames(){ selectedFrame=selectedFrame<0?0:-1; rebuildStoryboard(); }
    private void clearSelection(){ selectedFrame=-1; rebuildStoryboard(); }
    private void deleteSelectedFrame(){ if(selectedFrame>=0){ selectedFrame=-1; rebuildStoryboard(); info("Frame removed from selection (source video unchanged)."); } else info("Select a frame first."); }
    private void nextFrame(){ if(selectedFrame<0) selectedFrame=0; else selectedFrame++; rebuildStoryboard(); }
                                                            }
        
