001 | package com.vtwfast.editor;
002 | 
003 | import android.app.Activity;
004 | import android.app.AlertDialog;
005 | import android.content.Intent;
006 | import android.database.Cursor;
007 | import android.graphics.Bitmap;
008 | import android.graphics.Color;
009 | import android.media.MediaMetadataRetriever;
010 | import android.media.MediaPlayer;
011 | import android.net.Uri;
012 | import android.os.Bundle;
013 | import android.os.Handler;
014 | import android.os.Looper;
015 | import android.provider.OpenableColumns;
016 | import android.text.TextUtils;
017 | import android.view.Gravity;
018 | import android.view.View;
019 | import android.view.ViewGroup;
020 | import android.widget.Button;
021 | import android.widget.FrameLayout;
022 | import android.widget.GridLayout;
023 | import android.widget.ImageView;
024 | import android.widget.LinearLayout;
025 | import android.widget.ScrollView;
026 | import android.widget.TextView;
027 | import android.widget.Toast;
028 | import android.widget.VideoView;
029 | import java.util.ArrayList;
030 | import java.util.HashSet;
031 | import java.util.Locale;
032 | import java.util.Set;
033 | import java.util.concurrent.ExecutorService;
034 | import java.util.concurrent.Executors;
035 | 
036 | public class MainActivity extends Activity {
037 |     private static final int PICK_VIDEOS = 41;
038 |     private static final int COLUMNS = 5;
039 |     private final ArrayList<Uri> videos = new ArrayList<>();
040 |     private final ArrayList<String> videoNames = new ArrayList<>();
041 |     private final ArrayList<Long> videoDurations = new ArrayList<>();
042 |     private final ArrayList<FrameItem> frames = new ArrayList<>();
043 |     private final ArrayList<Bitmap> thumbnailCache = new ArrayList<>();
044 |     private final Set<Integer> pendingThumbnails = new HashSet<>();
045 |     private final Set<Integer> selectedFrames = new HashSet<>();
046 |     private final ExecutorService thumbnailExecutor = Executors.newSingleThreadExecutor();
047 |     private final Handler mainHandler = new Handler(Looper.getMainLooper());
048 |     private VideoView player;
049 |     private TextView status;
050 |     private LinearLayout storyboard;
051 |     private ScrollView storyboardScroll;
052 |     private int currentVideo = 0;
053 |     private int currentFrame = -1;
054 |     private boolean prepared = false;
055 |     private boolean playing = false;
056 | 
057 |     private static class FrameItem {
058 |         int videoIndex;
059 |         long timeMs;
060 |         FrameItem(int videoIndex, long timeMs) { this.videoIndex = videoIndex; this.timeMs = timeMs; }
061 |     }
062 | 
063 |     private int dp(float v) { return (int)(v * getResources().getDisplayMetrics().density + 0.5f); }
064 | 
065 |     @Override public void onCreate(Bundle state) {
066 |         super.onCreate(state);
067 |         getWindow().getDecorView().setSystemUiVisibility(0);
068 |         buildScreen();
069 |     }
070 | 
071 |     private TextView text(String value, int size, int color) {
072 |         TextView t = new TextView(this);
073 |         t.setText(value); t.setTextSize(size); t.setTextColor(color);
074 |         t.setGravity(Gravity.CENTER); t.setPadding(dp(2), dp(2), dp(2), dp(2));
075 |         return t;
076 |     }
077 | 
078 |     private Button makeButton(String title, Runnable action, boolean danger) {
079 |         Button b = new Button(this);
080 |         b.setText(title); b.setTextSize(11); b.setAllCaps(false); b.setGravity(Gravity.CENTER);
081 |         b.setIncludeFontPadding(false); b.setSingleLine(false); b.setMaxLines(3);
082 |         b.setTextColor(danger ? Color.WHITE : Color.rgb(166, 91, 27));
083 |         b.setBackgroundColor(danger ? Color.rgb(225, 62, 62) : Color.rgb(245, 244, 239));
084 |         b.setPadding(dp(1), dp(1), dp(1), dp(1));
085 |         b.setMinHeight(0); b.setMinimumHeight(0);
086 |         b.setOnClickListener(v -> action.run());
087 |         return b;
088 |     }
089 | 
090 |     private LinearLayout.LayoutParams cellParams(int height) {
091 |         LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(height), 1f);
092 |         p.setMargins(dp(1), dp(1), dp(1), dp(1));
093 |         return p;
094 |     }
095 | 
096 |     private void buildScreen() {
097 |         LinearLayout root = new LinearLayout(this);
098 |         root.setOrientation(LinearLayout.VERTICAL);
099 |         root.setBackgroundColor(Color.BLACK);
100 |         root.setPadding(0, dp(1), 0, 0);
101 |         setContentView(root);
102 | 
103 |         // Keep the original reference layout: one compact top strip.
104 |         String[] top = {"Import\nVideos", "Export\nVideos", "Delete", "On Video\nText", "Make By\nNoise / Blur", "Edit\nColor / Light", "ReDo\nUnDo", "Tracks\nVideos / Voices", "Crop\nResize / Ratio", "Merge\nJoin"};
105 |         Runnable[] topActions = {this::pickVideos, () -> info("Export is not implemented yet."), () -> info("Select a video or frame first."), () -> info("Video text tool"), () -> info("Noise / Blur tool"), () -> info("Color / Light tool"), () -> info("Undo / Redo"), () -> info("Tracks"), () -> info("Crop / Resize / Ratio"), () -> info("Merge / Join")};
106 |         GridLayout topGrid = createGrid(top, topActions, 10, 50, true);
107 |         root.addView(topGrid, new LinearLayout.LayoutParams(-1, dp(50)));
108 | 
109 |         // Side controls and player share one bounded row; player cannot slide below storyboard.
110 |         LinearLayout middle = new LinearLayout(this);
111 |         middle.setOrientation(LinearLayout.HORIZONTAL);
112 |         middle.setGravity(Gravity.CENTER_VERTICAL);
113 |         root.addView(middle, new LinearLayout.LayoutParams(-1, 0, 1.0f));
114 | 
115 |         GridLayout left = new GridLayout(this);
116 |         left.setColumnCount(2); left.setRowCount(4); left.setUseDefaultMargins(false);
117 |         String[] leftLabels = {"REST", "Forward\nPlay", "Repeat\nA To B", "Back\nPlay", "Next\nVideo", "Next\nSlide", "Cover\nFrame", "Video\nInfo"};
118 |         Runnable[] leftActions = {this::restartVideo, () -> seekBy(5000), () -> info("Repeat A to B"), () -> seekBy(-5000), this::playNext, this::nextFrame, () -> info("Cover frame"), this::showVideoInfo};
119 |         addGridButtons(left, leftLabels, leftActions, 2, 4, 12);
120 |         middle.addView(left, new LinearLayout.LayoutParams(dp(92), -1));
121 | 
122 |         FrameLayout playerFrame = new FrameLayout(this);
123 |         playerFrame.setBackgroundColor(Color.BLACK);
124 |         middle.addView(playerFrame, new LinearLayout.LayoutParams(0, -1, 1f));
125 |         player = new VideoView(this);
126 |         player.setBackgroundColor(Color.BLACK);
127 |         player.setKeepScreenOn(true);
128 |         FrameLayout.LayoutParams videoParams = new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER);
129 |         playerFrame.addView(player, videoParams);
130 |         player.setOnPreparedListener(mp -> {
131 |             prepared = true;
132 |             try { mp.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT); } catch (Exception ignored) {}
133 |             mp.setLooping(false);
134 |             player.start();
135 |             playing = true;
136 |             updateStatus();
137 |         });
138 |         player.setOnCompletionListener(mp -> playNext());
139 |         player.setOnErrorListener((mp, what, extra) -> {
140 |             prepared = false; playing = false;
141 |             info("Could not display this video. Try a format supported by this Android device.");
142 |             return true;
143 |         });
144 | 
145 |         LinearLayout right = new LinearLayout(this);
146 |         right.setOrientation(LinearLayout.VERTICAL);
147 |         middle.addView(right, new LinearLayout.LayoutParams(dp(92), -1));
148 |         addSide(right, "Play\nPause", this::togglePlay);
149 |         addSide(right, "Speed", () -> info("Speed control"));
150 |         addSide(right, "Delete\nOutside Frames", () -> info("Select a frame range first."));
151 |         addSide(right, "Frame\nDelete", this::deleteSelectedFrames);
152 | 
153 |         // Original single-row storyboard controls.
154 |         String[] controls = {"Up\nBetween\nDown", "Search By\nPhoto", "Lines\nNumbers", "Time\nLines", "Select\nAll", "Inverse\nSelected", "Unselect\nAll", "All\nVideos", "All\nView"};
155 |         Runnable[] controlActions = {() -> info("Move selected frames"), () -> info("Search by photo"), () -> info("Line numbers"), () -> info("Time lines"), this::selectAllFrames, this::inverseSelection, this::clearSelection, this::showAllVideos, this::showAllVideos};
156 |         GridLayout controlGrid = createGrid(controls, controlActions, 9, 40, false);
157 |         root.addView(controlGrid, new LinearLayout.LayoutParams(-1, dp(40)));
158 | 
159 |         storyboardScroll = new ScrollView(this);
160 |         storyboardScroll.setFillViewport(false);
161 |         storyboardScroll.setBackgroundColor(Color.rgb(8, 21, 42));
162 |         storyboardScroll.setVerticalScrollBarEnabled(true);
163 |         storyboard = new LinearLayout(this); storyboard.setOrientation(LinearLayout.VERTICAL);
164 |         storyboardScroll.addView(storyboard, new ScrollView.LayoutParams(-1, -2));
165 |         root.addView(storyboardScroll, new LinearLayout.LayoutParams(-1, 0, 3.0f));
166 |         rebuildStoryboard();
167 |     }
168 | 
169 |     private GridLayout createGrid(String[] labels, Runnable[] actions, int columns, int height, boolean top) {
170 |         GridLayout grid = new GridLayout(this);
171 |         grid.setColumnCount(columns); grid.setRowCount(1); grid.setUseDefaultMargins(false);
172 |         addGridButtons(grid, labels, actions, columns, 1, top ? 11 : 11);
173 |         return grid;
174 |     }
175 | 
176 |     private void addGridButtons(GridLayout grid, String[] labels, Runnable[] actions, int columns, int rows, int size) {
177 |         for (int i = 0; i < labels.length; i++) {
178 |             final int index = i;
179 |             Button b = makeButton(labels[i], actions[i], grid.getColumnCount() == 10 && i == 2);
180 |             b.setTextSize(size);
181 |             GridLayout.LayoutParams lp = new GridLayout.LayoutParams(GridLayout.spec(i / columns, 1f), GridLayout.spec(i % columns, 1f));
182 |             lp.width = 0; lp.height = 0;
183 |             lp.setMargins(dp(1), dp(1), dp(1), dp(1));
184 |             b.setLayoutParams(lp);
185 |             grid.addView(b);
186 |         }
187 |     }
188 | 
189 |     private void addSide(LinearLayout parent, String title, Runnable action) {
190 |         Button b = makeButton(title, action, false);
191 |         b.setTextSize(14);
192 |         LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, 0, 1f);
193 |         p.setMargins(dp(1), dp(1), dp(1), dp(1));
194 |         parent.addView(b, p);
195 |     }
196 | 
197 |     private void pickVideos() {
198 |         Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
199 |         i.setType("video/*"); i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
200 |         i.addCategory(Intent.CATEGORY_OPENABLE);
201 |         i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
202 |         startActivityForResult(i, PICK_VIDEOS);
203 |     }
204 | 
205 |     @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
206 |         super.onActivityResult(requestCode, resultCode, data);
207 |         if (requestCode != PICK_VIDEOS || resultCode != RESULT_OK || data == null) return;
208 |         videos.clear(); videoNames.clear(); videoDurations.clear(); selectedFrames.clear(); currentFrame = -1;
209 |         if (data.getClipData() != null) {
210 |             for (int n = 0; n < data.getClipData().getItemCount(); n++) addVideo(data.getClipData().getItemAt(n).getUri(), data.getFlags());
211 |         } else if (data.getData() != null) addVideo(data.getData(), data.getFlags());
212 |         if (!videos.isEmpty()) {
213 |             currentVideo = 0;
214 |             buildFrameList();
215 |             playCurrent();
216 |             rebuildStoryboard();
217 |             updateStatus();
218 |         }
219 |     }
220 | 
221 |     private void addVideo(Uri uri, int flags) {
222 |         try { getContentResolver().takePersistableUriPermission(uri, flags & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION)); } catch (Exception ignored) {}
223 |         videos.add(uri); videoNames.add(queryName(uri));
224 |         long duration = 0;
225 |         MediaMetadataRetriever retriever = new MediaMetadataRetriever();
226 |         try { retriever.setDataSource(this, uri); String d = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION); if (d != null) duration = Long.parseLong(d); }
227 |         catch (Exception ignored) {} finally { try { retriever.release(); } catch (Exception ignored) {} }
228 |         videoDurations.add(Math.max(1000L, duration));
229 |     }
230 | 
231 |     private String queryName(Uri uri) {
232 |         String name = uri.getLastPathSegment();
233 |         try (Cursor c = getContentResolver().query(uri, null, null, null, null)) {
234 |             if (c != null && c.moveToFirst()) { int ix = c.getColumnIndex(OpenableColumns.DISPLAY_NAME); if (ix >= 0) name = c.getString(ix); }
235 |         } catch (Exception ignored) {}
236 |         return name == null ? "Video" : name;
237 |     }
238 | 
239 |     private void buildFrameList() {
240 |         frames.clear();
241 |         if (videos.isEmpty()) return;
242 |         thumbnailCache.clear(); pendingThumbnails.clear();
243 |         for (int v = 0; v < videos.size(); v++) {
244 |             long duration = videoDurations.get(v);
245 |             int perVideo = Math.max(12, 120 / videos.size());
246 |             for (int f = 0; f < perVideo; f++) {
247 |                 long time = Math.min(Math.max(0, duration - 250), (duration * f) / perVideo);
248 |                 frames.add(new FrameItem(v, time));
249 |                 thumbnailCache.add(null);
250 |             }
251 |         }
252 |     }
253 | 
254 |     private void playCurrent() { playCurrentAt(0); }
255 | 
256 |     private void playCurrentAt(long seekTimeMs) {
257 |         if (videos.isEmpty() || player == null) return;
258 |         prepared = false; playing = false;
259 |         try { player.stopPlayback(); } catch (Exception ignored) {}
260 |         player.setOnPreparedListener(mp -> {
261 |             prepared = true;
262 |             try { mp.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT); } catch (Exception ignored) {}
263 |             mp.setLooping(false);
264 |             if (seekTimeMs > 0) player.seekTo((int) seekTimeMs);
265 |             player.start(); playing = true; updateStatus();
266 |         });
267 |         player.setVideoURI(videos.get(currentVideo));
268 |         updateStatus();
269 |     }
270 | 
271 |     private void togglePlay() {
272 |         if (videos.isEmpty()) { pickVideos(); return; }
273 |         if (!prepared) { playCurrent(); return; }
274 |         if (player.isPlaying()) { player.pause(); playing = false; }
275 |         else { player.start(); playing = true; }
276 |         updateStatus();
277 |     }
278 | 
279 |     private void playNext() {
280 |         if (videos.isEmpty()) return;
281 |         currentVideo = (currentVideo + 1) % videos.size();
282 |         playCurrent();
283 |     }
284 | 
285 |     private void restartVideo() { if (prepared) { player.seekTo(0); player.start(); playing = true; } }
286 |     private void seekBy(int millis) { if (prepared) player.seekTo(Math.max(0, player.getCurrentPosition() + millis)); }
287 |     private void info(String message) { Toast.makeText(this, message, Toast.LENGTH_SHORT).show(); }
288 |     private void updateStatus() {
289 |         if (status == null) return;
290 |         status.setText(videos.isEmpty() ? "Import videos to begin" : String.format(Locale.US, "%d / %d  •  %s", currentVideo + 1, videos.size(), videoNames.get(currentVideo)));
291 |     }
292 |     private void showVideoInfo() { if (!videos.isEmpty()) info(videoNames.get(currentVideo)); }
293 |     private void showAllVideos() {
294 |         if (videos.isEmpty()) return;
295 |         StringBuilder list = new StringBuilder();
296 |         for (int i = 0; i < videoNames.size(); i++) list.append(i + 1).append(". ").append(videoNames.get(i)).append('\n');
297 |         new AlertDialog.Builder(this).setTitle("Videos").setMessage(list.toString()).setPositiveButton("OK", null).show();
298 |     }
299 | 
300 |     private void rebuildStoryboard() {
301 |         if (storyboard == null) return;
302 |         storyboard.removeAllViews();
303 |         if (videos.isEmpty()) {
304 |             for (int base = 0; base < 40; base += COLUMNS) addPlaceholderRow(base);
305 |             return;
306 |         }
307 |         for (int base = 0; base < frames.size(); base += COLUMNS) {
308 |             LinearLayout row = new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL);
309 |             for (int j = 0; j < COLUMNS && base + j < frames.size(); j++) {
310 |                 final int index = base + j;
311 |                 FrameLayout tile = new FrameLayout(this);
312 |                 tile.setBackgroundColor(selectedFrames.contains(index) ? Color.rgb(50, 80, 119) : Color.rgb(18, 39, 70));
313 |                 ImageView image = new ImageView(this); image.setScaleType(ImageView.ScaleType.FIT_CENTER);
314 |                 tile.addView(image, new FrameLayout.LayoutParams(-1, -1));
315 |                 TextView number = text(String.valueOf(index + 1), 11, Color.WHITE);
316 |                 number.setGravity(Gravity.BOTTOM | Gravity.LEFT);
317 |                 number.setBackgroundColor(Color.argb(110, 0, 0, 0));
318 |                 FrameLayout.LayoutParams numberParams = new FrameLayout.LayoutParams(dp(30), dp(20), Gravity.BOTTOM | Gravity.LEFT);
319 |                 tile.addView(number, numberParams);
320 |                 LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(70), 1f);
321 |                 p.setMargins(dp(1), dp(1), dp(1), dp(1)); row.addView(tile, p);
322 |                 tile.setOnClickListener(v -> selectFrame(index));
323 |                 loadThumbnail(index, image, number);
324 |             }
325 |             storyboard.addView(row);
326 |         }
327 |     }
328 | 
329 |     private void addPlaceholderRow(int base) {
330 |         LinearLayout row = new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL);
331 |         for (int j = 0; j < COLUMNS && base + j < 40; j++) {
332 |             TextView tile = text("▶\n" + (base + j + 1), 20, Color.rgb(164, 190, 226));
333 |             tile.setBackgroundColor(Color.rgb(18, 39, 70));
334 |             LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(70), 1f);
335 |             p.setMargins(dp(1), dp(1), dp(1), dp(1)); row.addView(tile, p);
336 |         }
337 |         storyboard.addView(row);
338 |     }
339 | 
340 |     private void loadThumbnail(int index, ImageView target, TextView fallback) {
341 |         Bitmap cached = thumbnailCache.get(index);
342 |         if (cached != null) { target.setImageBitmap(cached); fallback.setVisibility(View.GONE); return; }
343 |         if (pendingThumbnails.contains(index)) return;
344 |         pendingThumbnails.add(index);
345 |         FrameItem frame = frames.get(index);
346 |         Uri uri = videos.get(frame.videoIndex);
347 |         thumbnailExecutor.execute(() -> {
348 |             Bitmap bitmap = null;
349 |             MediaMetadataRetriever retriever = new MediaMetadataRetriever();
350 |             try { retriever.setDataSource(this, uri); bitmap = retriever.getFrameAtTime(frame.timeMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC); }
351 |             catch (Exception ignored) {} finally { try { retriever.release(); } catch (Exception ignored) {} }
352 |             final Bitmap result = bitmap;
353 |             mainHandler.post(() -> {
354 |                 pendingThumbnails.remove(index);
355 |                 if (result != null) thumbnailCache.set(index, result);
356 |                 if (result != null && target.getParent() != null) { target.setImageBitmap(result); fallback.setVisibility(View.GONE); }
357 |             });
358 |         });
359 |     }
360 | 
361 |     private void selectFrame(int index) {
362 |         if (index < 0 || index >= frames.size()) return;
363 |         currentFrame = index;
364 |         if (selectedFrames.contains(index)) selectedFrames.remove(index); else selectedFrames.add(index);
365 |         FrameItem frame = frames.get(index);
366 |         currentVideo = frame.videoIndex;
367 |         playCurrentAt(frame.timeMs);
368 |         rebuildStoryboard();
369 |         updateStatus();
370 |     }
371 | 
372 |     private void selectAllFrames() { selectedFrames.clear(); for (int i = 0; i < frames.size(); i++) selectedFrames.add(i); rebuildStoryboard(); }
373 |     private void inverseSelection() { for (int i = 0; i < frames.size(); i++) { if (!selectedFrames.contains(i)) selectedFrames.add(i); else selectedFrames.remove(i); } rebuildStoryboard(); }
374 |     private void clearSelection() { selectedFrames.clear(); rebuildStoryboard(); }
375 |     private void deleteSelectedFrames() {
376 |         if (selectedFrames.isEmpty()) { info("Select one or more frames first."); return; }
377 |         info("Selected storyboard frames cleared. Original video files are unchanged.");
378 |         selectedFrames.clear(); currentFrame = -1; rebuildStoryboard();
379 |     }
380 |     private void nextFrame() {
381 |         if (frames.isEmpty()) return;
382 |         int next = currentFrame < 0 ? 0 : (currentFrame + 1) % frames.size();
383 |         selectFrame(next);
384 |         if (storyboardScroll != null) storyboardScroll.post(() -> storyboardScroll.smoothScrollTo(0, Math.max(0, (next / COLUMNS) * dp(70))));
385 |     }
386 | 
387 |     @Override protected void onDestroy() {
388 |         super.onDestroy();
389 |         thumbnailExecutor.shutdownNow();
390 |     }
391 |     }
