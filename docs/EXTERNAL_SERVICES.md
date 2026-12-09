# CrickBro — External Services & Infrastructure Evaluation

All external provider credentials remain strictly on the Spring Boot backend (never bundled into React client assets).

---

## 1. Live Cricket Data Provider (Phase 1 / Existing)

### CricketData.org (CricAPI v1) — Selected
- **Endpoints Used:** `/currentMatches`, `/matches`, `/match_info`, `/match_scorecard`, `/match_bbb`, `/match_squad`
- **Free / Dev Usage:** 100 hits/day free tier with response telemetry (`hitsToday`, `hitsLimit`).
- **Pricing / Scaling:** Paid tiers required for frequent automated live polling across concurrent matches.
- **Coverage & Licensing Assessment for A2 (Player-vs-Player Historical Stats):**
  - CricAPI v1 standard endpoints expose player career summaries (`/players_info`), NOT granular delivery-by-delivery batter-vs-bowler historical matchups across seasons/competitions.
  - Commercial sports data providers (Sportradar, Opta/StatsPerform, Roanuz) offer deeper historical feeds under enterprise/commercial licensing fees unsuitable for self-hosted/open dev usage.
  - **Architecture Decision:** CrickBro computes authentic batter-vs-bowler and tactical-decision analytics directly from persisted **Cricsheet** (`https://cricsheet.org/`) ball-by-ball JSON archives stored in PostgreSQL under Cricsheet's Open Data attribution terms.

---

## 2. AI Cricket Companion — LLM & Speech Providers (Phase 2 — Module D)

| Service Role | Candidate Options | Evaluation Notes |
|---|---|---|
| **LLM with Tool Calling** | OpenAI (`gpt-4o-mini` / `gpt-4.1-mini`), Anthropic (`claude-haiku`/`sonnet`), Google Gemini | Requires strict JSON schema function/tool calling so the model **must** query CrickBro backend tools (`get_current_match_state`, `get_player_matchup_stats`, etc.) and never invent stats. API key stored only in backend `.env`. |
| **Speech-to-Text (STT)** | Web Speech API (browser fallback where available) / OpenAI Whisper API / Deepgram | Server-proxied Whisper/Deepgram gives consistent cross-browser accuracy (Firefox/Safari lack uniform Web Speech Recognition). |
| **Text-to-Speech (TTS)** | Browser `speechSynthesis` (zero-cost baseline) / OpenAI `tts-1` / ElevenLabs | `speechSynthesis` provides zero-latency free baseline with stop/interruption (`speechSynthesis.cancel()`), upgradable via server-side TTS audio streaming. |

---

## 3. Live Creator Streaming Providers (Phase 3 — Module B)

| Provider | Free / Dev Tier | Pricing Model | Latency & Transport | React SDK | Java / Spring Boot Integration | Recording | Selected? |
|---|---|---|---|---|---|---|---|
| **LiveKit (Cloud / Open Source SFU)** | Generous free Cloud dev tier (50 GB / 100 participant-hrs/mo) + free self-host Docker binary | Usage-based Cloud or self-hosted infra | Sub-500ms WebRTC SFU | Official `@livekit/components-react` + `livekit-client` | Official `io.livekit:livekit-server-sdk` (Maven) for JWT room/publish/subscribe tokens | Egress recording to S3/GCS | **Recommended** |
| **Agora** | 10,000 free minutes/month | Per-minute audio/video billing | Sub-500ms SD-RTN WebRTC | `agora-rtc-react` | Server token builder (AccessToken2) | Cloud Recording add-on | Viable alternative |
| **Mux** | Dev test streams (short TTL, watermarked/limited) | Per-minute ingest + encoding + delivery | LL-HLS (2–5s latency, higher than WebRTC) | `<mux-player-react>` | REST API via `RestClient` | Automatic VOD asset retention | Better for 1-to-many VOD/HLS, higher latency |
| **AWS IVS** | No always-free streaming tier (pay per ingest/viewer hour) | AWS per-hour channel + viewer delivery | 2–5s LL-HLS or Real-Time stages | `amazon-ivs-web-broadcast` | AWS SDK for Java v2 | Auto-record to S3 | Higher AWS setup overhead |

**Selection:** **LiveKit** is recommended for Phase 3 due to sub-second WebRTC latency, open-source self-hostable SFU option for zero-cost local dev, official Java server SDK (`livekit-server-sdk`), and React SDK (`@livekit/components-react`). Creators host commentary/watch-along discussions only (never unauthorized copyrighted broadcast retransmission).

---

## 4. Random Fan Connections Infrastructure (Phase 4 — Module C)

| Component | Technology | Role & Notes |
|---|---|---|
| **Signaling** | Spring WebSocket (`spring-boot-starter-websocket`) | Authentic bidirectional SDP offer/answer & ICE candidate exchange, queue heartbeats, skip/block signals. |
| **Presence & Queue** | Redis (`spring-boot-starter-data-redis`) | Atomic distributed matching queue (`LPOP`/Lua script), active session locks, online user presence TTLs, rate limiting. |
| **Media Transport** | Peer-to-Peer WebRTC (`RTCPeerConnection`) | Direct encrypted audio/video between matched fans; never routed through PostgreSQL. |
| **NAT Traversal** | Public STUN + Self-hosted/Managed TURN (`coturn` / Metered/Cloudflare Calls TURN) | STUN alone fails on symmetric NATs/corporate firewalls (~15–20% of peers); production requires TURN credentials issued server-side with short-lived HMAC secrets. |
