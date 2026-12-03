# Branding

The decision of 3 Dec 2026 (REC-102, REC-104, REC-106): **option C** of
[logo-and-tagline-mockup.html](branding/logo-and-tagline-mockup.html), inside IntelliJ as in
[icons-mockup.html](branding/icons-mockup.html).

## The mark and the tagline

- **Mark:** the Eclipse plugin's "Runtime Trace" (the program's path, step by step: a blue step where it starts, a
  purple step for the agent's step), ending here in a round **record dot** instead of the red stop square. One family
  with the Eclipse plugin; side by side the two can be told apart. An original drawing: never JetBrains', Anthropic's
  or GitHub's marks.
- **Tagline:** **See what your AI agent did in the debugger.**
- **Name:** Agent Debug Recorder; subtitle "for IntelliJ IDEA" where the IDE has to be named (README title, social card).

## Colours

| | Light | Dark |
|---|---|---|
| Blue (steps, path) | `#2563eb` | `#60a5fa` |
| Purple (the agent's step) | `#7c3aed` | `#a78bfa` |
| Red (record dot and ring) | `#e11d48` | `#fb7185` |
| Guides | `#cbd5e1` | `#475569` |
| Tile, border | `#ffffff`, `#d5dfea` | `#152238`, `#2d3b50` |
| IntelliJ tool window and tab icons (JetBrains' greys, red status) | `#6C707E`, `#E55765` (classic UI `#6E6E6E`) | `#CED0D6`, `#DB5C5C` (classic UI `#AFB1B3`) |

## Files and where each piece goes

| Piece | File | Where it shows | Who, when |
|---|---|---|---|
| Logo, light and dark | `docs/images/logo-light.svg`, `logo-dark.svg` (96 × 96) | README header, beside the title, through `<picture>` (GitHub picks by the viewer's theme) | in the repository (step 1) |
| Social card | `docs/images/social-preview.png` (1280 × 640) | When the repository link is shared (LinkedIn, Slack, X) | **Ayan, by hand:** repository Settings > General > Social preview > Edit > Upload |
| Square logo | `docs/images/logo-square.png` (512 × 512) | Avatars, listings, slides | Ayan, when needed |
| Plugin logo | `src/main/resources/META-INF/pluginIcon.svg`, `pluginIcon_dark.svg` (40 × 40, tile 32 px) | Settings > Plugins (40 px list, 80 px details); JetBrains Marketplace later | in the plugin (step 5) |
| Tool window icon | `src/main/resources/icons/expui/toolwindow/recorder@20x20*.svg`, `recorder*.svg` (16 px); classic `icons/recorder*.svg` (13 px) | The tool window button; IntelliJ adds the green badge while recording and greys it when recording is off | in the plugin (step 5) |
| Editor tab icon | `src/main/resources/icons/recorderFile*.svg` (16 px) | The live view's editor tab | in the plugin (step 5) |
| Repository About | text below | GitHub repository page, search | **Ayan, by hand:** the ⚙ next to About |

Inside IntelliJ the SDK's rules win (Plugin Logo: 40 px, the shape within 36 px, under 2–3 kB; Icons: tool window
icons outlined in `#6C707E` / `#CED0D6` at 20 and 16 px, mapped in `AgentDebugRecorderIconMappings.json`). Tests U-63,
U-64, U-65 check sizes, colours and the dark variants.

## Repository About (to paste)

- **Description:** See what your AI agent did in the debugger. An IntelliJ IDEA plugin that records how an AI agent
  (Claude Code) debugs with IntelliJ's own debugger, as a live view and an HTML report.
- **Website:** `https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij#install`
- **Topics:** `intellij-plugin`, `intellij-idea`, `jetbrains`, `mcp`, `claude-code`, `ai-agents`, `debugging`, `java`
