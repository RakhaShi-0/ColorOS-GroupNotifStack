# ColorOS-GroupNotifStack (GNStack)

## What it does

By default, ColorOS / OxygenOS / realme UI renders collapsed notification groups as a single tall flat card with multiple lines jammed together. **GNStack** transforms grouped notifications into clean, layered **3D stacked cards** — showing only the latest notification (2-line Title + Description) on the parent card, with 1 or 2 narrower live-blurred child cards neatly stacked behind it.

When you collapse an expanded notification group, the expanded notification cards smoothly morph in real time (shrinking from their actual variable heights and widths) right back into their stacked slots behind the parent card.

## Screenshots

<p align="center">
  <img src="https://github.com/user-attachments/assets/4174e615-3bd6-45ac-ab99-98a6a86c73f2" width="300" alt="GNStack Preview 1" />
</p>

<p align="center">
  <img src="https://github.com/user-attachments/assets/e11d5abd-2e1f-4852-b215-debb1a65acb2" width="300" alt="GNStack Preview 2" />
</p>

## Requirements

- Root (Magisk, KernelSU, KernelSU-Next, or APatch)
- LSPosed (Scope: **System UI** / `com.android.systemui`)
- Restart SystemUI after enabling.

## Tested on

- ColorOS 16.0.7
- KernelSU-Next
- LSPosed 2.2.1

It should work across ColorOS 16 / OxygenOS 16 / realme UI 7 devices of any screen resolution, DPI, or font scale. All dimensions scale dynamically from `DisplayMetrics.density`, `Configuration.fontScale`, and live notification card width (`cardW`), so it adapts to HD+, FHD+, QHD+, Portrait, and Landscape without hardcoded pixel assumptions.

If a device or ROM does not expose Oplus `PlatformBlurDrawable`, the hook gracefully falls back to a clean translucent card fill rather than crashing SystemUI.

## How it works

1. **Reserved Stack Space & Exact Parent Height:** Hooks `ExpandableNotificationRow.getCollapsedHeight()` and `getIntrinsicHeight()` to reserve native space below collapsed group cards (`+16dp` for 2 notifications, `+26dp` for 3+) and keep the parent card locked to a crisp 2-line height (`64dp`, auto-scaled with `fontScale`).
2. **Single-Notification Parent Layout:** Hooks `NotificationChildrenContainer.getMaxAllowedVisibleChildren` to return `1` when collapsed, and adjusts `HybridNotificationView.bind` to separate Title and Description cleanly onto 2 vertical lines (automatically reverting to default horizontal layout if disabled live).
3. **Attached RenderNode Stacking:** Hooks `ExpandableNotificationRow.dispatchDraw(Canvas)` to draw the 1 to 3 narrower stacked child layers (configurable) directly inside the row's own RenderNode — reusing the parent's cached native `PlatformBlurDrawable` with `clipOutPath` isolation (zero double-blur GPU overdraw, 100% attached during hover/press scale, scrolling, Lockscreen, Capsule transitions, and shade dismiss).
4. **Card-to-Stack Collapse Morphing:** Captures the live geometry (`top`, `actualHeight`, `scaleX`, `alpha`, `clipBottom`) of expanded child rows right before `setChildrenExpanded(false)` and smoothly interpolates them into their final stacked slots using equal-alpha cross-dissolve and a cached `PathInterpolator(0.25, 0.92, 0.30, 1.0)`, synced with both ColorOS's `rowH` collapse and bottom-of-shade stacking shelf.

## Settings (in the GNStack app)
- **Live Stack Preview** - real-time preview of stack layers, parent height, stack depth, veil, and blur opacity.
- **Enable stacked group cards** - master switch (collapse morph animation is always active when enabled).
- **Show on lockscreen** - apply stacked group cards on lockscreen notifications.
- **Child blur** - live native blur on stacked child layers.
- **Stack layers** (`1–3`) - visible child layers behind the parent card (3 requires 4+ notifications).
- **Parent height** (`62–76 dp`) - collapsed parent card height.
- **Stack depth** (`Compact` / `Normal` / `Deep`) - vertical spacing between stacked child layers.
- **Veil strength** (`0–200%`) and **Child blur opacity** (`40–100%`).
- **Reset defaults** & **Check updates** - one-tap reset and in-app changelog/release dialog.

Hook health is reported live in the app header (`Hooks OK`, `Pending`, `X hook warn`, or `Inactive`), and any failed hook logs `HOOK FAILED [name]` in LSPosed.

## License

Licensed under **GPL-3.0-or-later**. See [LICENSE](LICENSE) for details.
