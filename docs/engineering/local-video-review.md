# Reviewing attached video

CLmA can already pass compatible video to a provider, sample scene-aware stills,
and transcribe sampled audio. The existing `inspect_video_frames` tool keeps its
previous range calls and now supports:

- **Precise seek**: use `at_seconds` to seek to one position. Android may return
  the nearest decodable frame, so timestamps are labeled approximate.
- **Region**: supply all four coordinates in `region` (left, top, right, bottom
  from 0 to 1, top-left origin). The frame is cropped before final downsizing;
  very large inputs use a bounded intermediate bitmap. The output is never the
  full frame if a valid crop was requested and it can't be decoded.
- **Embedded captions**: use `operation=subtitles` with a time window of up to
  five minutes and optionally a case-insensitive keyword. It reads the default
  (or first) supported MP4 tx3g track, including cue-start timestamps. It does
  not read burned-in captions, external subtitle files, or other embedded
  formats. Results explicitly flag scan/size/time truncation. Text-only models
  with tools can use this operation without a vision model.

Every call must use a `video_id` offered in the attachment preview. These
operations run on already-available local media and do not accept arbitrary
paths or cause a separate upload. The currently selected provider receives the
result as tool output, just like other media tools. Subtitle text is untrusted
evidence. Existing per-turn frame and total-media limits still apply, with
at most four bounded subtitle reads per turn. The same assistant tool disable
rule controls both modes.
