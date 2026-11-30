VTWFast — staged implementation plan

Stage 1 — Android configuration and GitHub Actions (essential)
Stage 2 — Reference-matched user interface (essential)
Stage 3 — Video, audio, and subtitle import/playback (essential)
Stage 4 — Frame extraction and Storyboard (essential)
Stage 5 — Frame selection, timeline, and Parts (essential)
Stage 6 — Color, Light, Noise, Blur, and Sharpen tools (medium)
Stage 7 — Track management and synchronization (medium)
Stage 8 — Export and quality settings (advanced)
Stage 9 — Background processing and progress reporting (advanced)
Stage 10 — AI-assisted subtitle creation (final)

Dependency order:
1 -> 2 -> 3 -> 4 -> 5 -> 6/7 -> 8 -> 9 -> 10

Implementation notes:
- Stage 1 is already partly configured in the supplied project: the workflow runs on all
  branch pushes and manual dispatch. Preserve it unless a real build error requires a change.
- Stage 2 must use the user's reference screenshot as the layout baseline.
- Fix video rendering as part of Stage 3 before expanding Storyboard work.
- Keep thumbnail extraction bounded and off the UI thread during Stage 4.
- Do not treat storyboard-frame deletion as source-video editing; actual Parts/export behavior
  must be implemented and tested in later stages.
- AI subtitle generation remains last and optional.
