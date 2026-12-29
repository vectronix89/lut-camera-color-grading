# DESIGN.md: LUT Camera Darkroom Studio

## Design Read
Reading this as: mobile cinema color-grading studio app for photographers and mobile filmmakers, in a darkroom monitor style, dial ENERGY 2 / RHYTHM 2 / MOTION 1.

## Identity and Mood
- **Theme:** Fixed darkroom neutral dark theme (preferredColorScheme `.dark`). Neutral near-black surfaces prevent surrounding screen glare from distorting color perception while evaluating 3D LUT color shifts (R-21).
- **Personality:** Tactile, calibrated, quiet. Feels like a handheld field monitor and darkroom loupe rather than a generic utility form.
- **Identity Motif:** Calibrated monitor readout bar (tabular numeric readouts for LUT cube size, intensity, resolution, and timecode) paired with crisp hairline dividers and a single warm amber cinema accent.

## Palette (WCAG AA Verified)
Three neutral darkroom surfaces + one deliberate cinema amber accent (R-29):
- **Canvas (`bgCanvas`):** `#0E0F12` (primary darkroom ground)
- **Surface (`bgSurface`):** `#17191E` (toolbars, control panels, cards)
- **Raised Control (`bgRaised`):** `#22252D` (inactive chips, segmented tracks, secondary actions)
- **Interactive Border (`borderStrong`):** `#788194` (3.92:1 to 4.90:1 non-text contrast against all surfaces; never used for body text)
- **Primary Text (`textPrimary`):** `#F3F4F6` (13.92:1 to 17.41:1 on all surfaces)
- **Secondary Text (`textSecondary`):** `#B0B6C3` (7.53:1 to 9.42:1 on all surfaces)
- **Primary Accent (`accentAmber`):** `#E5A03B` (6.88:1 to 8.60:1 on dark surfaces; dark ink `#0E0F12` on amber CTA is 8.60:1)
- **Semantic Recording / Error:** `#C81E1E` button fill with `#FFFFFF` text (5.74:1); `#F87171` error text on `#17191E` (6.36:1)
- **Semantic Success:** `#34D399` on `#17191E` (9.15:1)

## Typography (R-06)
- **UI Headings & Labels:** System sans (`SF Pro`) with deliberate weight contrast: semibold for screen titles and focal actions, medium for control labels.
- **Technical Readouts:** `.monospacedDigit()` on percentages (`85%`), timecodes (`0:04 / 0:18`), resolution tags (`1080p`, `4K`), and cube dimensions (`33^3`) so numbers never jitter during scrubbing or recording.
- No large decorative monospace headings and no wide-tracked uppercase labels.

## Icons (R-04)
- **Icon Library:** `https://github.com/godwin159/icons-d2` (`SolarIcons` Linear & Bold via SwiftPM on iOS; `com.github.godwin159:icons-d2` on Android).
- **Static & Animated Usage:** Use crisp static `SolarIconView` vectors for navigation, mode tiles, and transport buttons; apply subtle `icons-d2` micro-animations (gear turn on config toggle, spin on camera switch, subtle downward nudge on save) gated by `accessibilityReduceMotion`.
- **Attribution:** Solar icons by 480 Design (CC BY 4.0) via `godwin159/icons-d2`.

## Radius, Elevation, and Motion (R-10, R-11, R-12, R-13, R-19)
- **Radius scale:** `16pt` for the media monitor viewport, `12pt` for studio cards and primary buttons, `8pt` for LUT chips and segmented controls. No uniform pill-everything styling.
- **Elevation:** Flat surface contrast separates groups; selective subtle shadow only on the before/after split handle over bright images. No glowing cards or glassmorphism stacks.
- **Motion (Dial 1):** Subtle opacity/ease transitions (`0.18s`) on mode changes and recording state, disabled automatically when `@Environment(\.accessibilityReduceMotion)` is enabled.

## Information Architecture (4 Screens)
1. **Beranda (Landing Page):** Focal studio entry with 3 icon actions (`icons-d2`): featured **Live Camera** tile on top and a 2-column row for **Gambar** and **Video** below (reflowing into a balanced multi-column studio layout in landscape and iPad).
2. **Live Camera (Fullscreen Portrait & Landscape):** Edge-to-edge Metal live viewfinder with dynamic portrait/landscape orientation and 4 primary studio controls (`Photo`, `Video`, `Capture` toggle for snap/record+save, and `Gear` to show/hide the floating configuration panel containing `720p - 8K` resolution, bundled/local `.cube` LUTs, and intensity).
3. **Gambar (Photo Grading):** Honest empty state when no photo is loaded, gallery picker, Before/After split monitor with accessible labels and 44pt thumb handle, sample + local `.cube` LUT picker, intensity slider, and Save to Photos (no video-only resolution controls).
4. **Video (Video Grading):** Honest empty state when no video is loaded, gallery picker, Before/After split monitor, standard transport buttons (Awal, Putar/Jeda, Akhir), draggable duration timeline with live timecode, sample + local `.cube` LUT picker, intensity slider, `720p - 8K` export resolution selector, progress bar, and Save `.mp4` to Photos.
