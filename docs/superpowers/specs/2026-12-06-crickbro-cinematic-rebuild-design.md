# CrickBro — "Feel Every Ball." Cinematic Rebuild Design & Phase Plan

**Branch:** `feat/cinematic-rebuild`
**Stack:** Vite 6 + React 19 + TypeScript (strict) + Tailwind CSS 3 + Spring Boot 3.4.3 backend (`src/api/client.ts` preserved)
**Tagline:** `Feel Every Ball.`

---

## 1. Creative Direction (`unslop` + Stadium at Night)
- **Product:** Live cricket intelligence & match-day cinema platform for passionate fans.
- **Character:** Tense, tactile, nocturnal, disciplined.
- **World:** Packed cricket stadium at night under four floodlight towers — dark wet turf, crimson leather, chalk dust, broadcast glass.
- **Moments:** (1) 12–15s 3D leather-ball & floodlight ignition opening scene; (2) Match Day Cockpit live trajectory & win-probability momentum river.
- **Signature:** Glowing hand-stitched red leather seam (cursor trail, spinning ball loader, DRS status, active nav cue).

---

## 2. Design Tokens (`src/styles/tokens.ts`)
- **Surfaces (60%):** Night Pitch `#05080A`, Night Turf `#0B1410`, Card `#0C1215`, Raised `#121B1D`, Elevated `#182426`
- **Turf & Secondary (30%):** Turf Dark `#0F3D2A`, Turf Mid `#1F7A4D`, Turf Live `#38B87C`
- **Floodlight Text:** Primary `#F5F3EA`, Secondary `#A4ADA6`, Muted `#727D76`, Hairline `rgba(245, 243, 234, 0.10)`
- **High-Meaning Accents (10%):** Leather Red `#B3121E`, Gold Trophy `#E8B84A`, Electric Cyan `#3DF0FF`, Haze `rgba(255, 240, 200, 0.08)`
- **Typography:** Display `Bebas Neue` (`letter-spacing: 0.02em`), Body `Inter` (`400/500/600`), Telemetry `JetBrains Mono` (`tabular-nums`)
- **Spacing & Radii:** 4px/8px grid (`4, 8, 12, 16, 20, 24, 32, 48, 64, 80, 96`), radii `control: 8px`, `card: 12px`, `panel: 16px`
- **Motion:** `cubic-bezier(0.22, 1, 0.36, 1)` (`micro: 260ms`, `standard: 420ms`, `hero: 850ms`, `epic: 1250ms`)

---

## 3. Target Folder Structure (`frontend/src/`)
```text
frontend/
├── public/audio/README.md             # Exact drop-in MP3 manifest for soundEngine
└── src/
    ├── api/client.ts                  # Preserved Spring Boot API client
    ├── audio/soundEngine.ts           # Hybrid Web Audio API foley + /public/audio loader
    ├── data/mockCricketData.ts        # Typed simulation layer + automatic backend fallback
    ├── experience/                    # Phase 2, 4, 8 Three.js/R3F 3D scenes
    ├── motion/
    │   ├── easings.ts                 # Canonical cinematic curves & durations
    │   ├── lenis.tsx                  # Inertial smooth scrolling (reduced-motion aware)
    │   └── variants.ts                # Camera-pan & scene entrance choreography
    ├── store/useCrickBroStore.ts      # Zustand preferences, audio, fallback & intro state
    ├── styles/tokens.ts               # Single source of truth for design tokens
    ├── components/
    │   ├── icons/CricketIcons.tsx     # Custom 1.5px SVG cricket icon set
    │   ├── CustomCursor.tsx           # Seam-trail cricket ball cursor & bat-swing arc
    │   ├── Layout.tsx / Navbar.tsx / Footer.tsx
    │   ├── MagneticButton.tsx / StumpToggle.tsx / StateFeedback.tsx
    │   └── ...                        # Feature components added per phase
    └── pages/                         # Preserved routes + Phase 6-8 showcase routes
```

---

## 4. Nine-Phase Delivery Roadmap & Verification Plan

| Phase | Scope & Incremental Packages | What to Test After Phase |
|---|---|---|
| **1. Foundation & Shell** | Design tokens, `Bebas Neue`/`Inter`/`JetBrains Mono`, dark night-pitch CSS, Lenis (`lenis`), Zustand (`zustand`), Web Audio placeholder `soundEngine` + `/public/audio/README.md`, typed `mockCricketData` auto-fallback, custom seam cursor, `StumpToggle`, `MagneticButton`, `Navbar`/`Footer`/`StateFeedback`. | Verify dark stadium shell renders, mute toggle unlocks audio, stump feed toggle triggers `"Simulated feed"` badge, `CustomCursor` tracks with seam sparks on desktop & hides on touch, `npm test` + `npm run build` pass. |
| **2. Opening Scene** | Install `gsap`, `three`, `@react-three/fiber`, `@react-three/drei`, `@react-three/postprocessing`. Build 12–15s 3D leather-ball & 4-bank floodlight ignition, GSAP master timeline synced to audio, `"Tap to enter the stadium"` unlock gate, 2s-delayed `Skip`, `CRICKBRO — Feel Every Ball.` title reveal, replay hook. | Verify 12–15s timeline + audio sync, `Skip` appears after 2s and persists, Navbar `Intro` replays cleanly, `prefers-reduced-motion` shows instant accessible title card. |
| **3. Tunnel Home** | Install `framer-motion`. Redesign `/` ("The Tunnel") with parallax stadium backdrop, movie-poster live/next match hero, SplitText-style line reveals, horizontal scroll rails (Live Now, Highlights, Trending Moments, Stories), and `/matches` discovery grid. | Verify backend-on vs backend-off fallback badge, keyboard-accessible horizontal rails, route transitions (`camera pan`), and `LiveDiscoveryPage` tests. |
| **4. Match Day Cockpit** | Install `@tanstack/react-query` (and `d3`/`visx` or custom Canvas/SVG telemetry). Rebuild `/live/:matchId` with animated ball-by-ball shockwaves (DOT/FOUR/SIX/WICKET), interactive 2D/3D wagon wheel + pitch map, living win-probability momentum river, rolling-digit scoreboard, and last-5-overs Pressure Mode. | Trigger simulated FOUR, SIX (shake + roar), and WICKET (stump shatter + desaturate), toggle Pressure Mode, verify `aria-live` score announcements & `LiveMatchCentrePage` tests. |
| **5. War Room** | Elevate `/intelligence`, `/scenarios`, `/simulation`, `/matches/:matchId`, `/replay` into "The War Room" dark command center with split-screen head-to-head VS slam intro, animated quota/key-over charts, and Cricsheet replay choreography. | Verify scenario search, custom match ball scoring, Cricsheet step/fast/full replay, and all existing backend integration Vitest suites. |
| **6. Player Biopic** | Add `/players/:playerId` scroll-driven film chapters ("Chapter I: The Rise"), pinned scenes, self-drawing career curve, scroll-filled shot map, and gold milestone cards. | Verify scroll choreography at desktop & mobile widths, reduced-motion static chapter fallback. |
| **7. Highlights & Reels** | Add `/reels` vertical snap-scroll video/canvas reel player with custom ball-by-ball scrubber markers (jump to wicket/boundary), slow-mo toggle, tap-to-react bat/ball bursts, and clip share sheet. | Verify vertical snap scroll, keyboard scrubber navigation, caption visibility, and zero layout shift. |
| **8. Bro Zone & Trophy Cabinet** | Add `/bro-zone` (live wave reactions, bat-swing "call your shot" prediction reveal, polls) and `/cabinet` (3D R3F trophy cabinet with golden badge unlock stingers). | Verify bat-swing prediction gesture, 3D trophy inspection & low-power 2D fallback, Web Audio chime on unlock. |
| **9. Polish, A11y, Low-Power & PWA** | Code-splitting/lazy-loading for R3F/audio, PWA manifest + offline shell, Lighthouse performance (<2.5s LCP, 60fps check), WCAG AA contrast & full keyboard audit. | Run `npm run build` bundle inspection, full Vitest suite, keyboard-only walkthrough, and low-power/reduced-motion audit. |
