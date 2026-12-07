# Home artwork

Current home background: `yellow-landscape.png` (852 × 1846), supplied by the user on 2026-12-02. The previous `sunlit-living-room.png` is retained. Render edge-to-edge with `object-fit: cover` and bottom-center alignment. Preserve the original colors; the earlier zoom/gradient overlays are removed. Next Image provides responsive image optimization.

## Earlier Figma artwork

Source: the user-provided Figma file `LRReRltHxTKQURnYxXUPOx`, frame `455:164` (393 × 852).

| Asset | Figma layer | Placement at reference size | Used by |
| --- | --- | --- | --- |
| `sunlit-background.png` | `455:378` | x -95, y -24, 583 × 1036 | Retained original; replaced on the home by `yellow-landscape.png` |
| `main-cat.png` | `455:204` | x -188, y 251, 770 × 420; transparent original asset | `Drawer.tsx` (cat behind the open menu), and `CatArtwork` for the 2.4-second yawn before voice opens. Not drawn on the resting home. |
| `menu.svg` | `455:772` | 28 × 28, inside the 48 × 48 menu button at x 16, y 67 | Unused. Kept as the Figma original. |
| `chat.svg` | `455:782` | 24 × 24, inside the 48 × 48 button at x 257, y 748 | Unused. Kept as the Figma original. |
| `microphone.svg` | `455:778` | 24 × 24, inside the 48 × 48 button at x 321, y 748 | Unused. Kept as the Figma original. |

`main-cat.png` remains in the voice-start yawn and behind the open menu. The home now uses the user-supplied yellow landscape artwork described above.

The home buttons (menu, text chat, microphone, send, end call) use the shared `Icon` from `src/app/art.tsx` (`framework7-icons`) instead of the three SVGs above, and keep their existing handlers and accessible names. Controls continue using the shared Framework7 components.

The cat and button layout follow the earlier home, not this frame. The cat is `PoseCat` (`src/app/PoseCat.tsx`): the `Buddy` base sits still in place (the sideways stroll was removed on 2026-11-15), and swaps to pose clips and stills for taps and idle reactions (rules in `src/lib/cat-poses.ts`, timers in `src/app/use-cat-reactions.ts`). During text and voice conversation it stays on the existing `Buddy` states. Before voice opens, `PoseCat` shows the dev #39 yawn: for 2.4 seconds it hides the `Buddy` base and overlays `CatArtwork` (the same cat art from `main-cat.png`) at the identical geometry, without enlarging the cat. With reduced motion, the yawn and the looping pose clips are skipped.

Per the user's follow-up, the decorative status bar and white home indicator from Figma are omitted. Do not add them back.

## Calm tone draft (`?tone=calm`, `?tone=calm-b`)

UT on 2026-12-07 found the home "too bouncy for deep worries". The calm draft lives in `src/app/home-scene.css` and only applies with the URL parameter. Without it the home is unchanged.

- `calm` uses the cream `#FCEFC9`, `calm-b` uses `#FFF5DC` (`--home-bg`). A veil of that cream (`--home-veil`) and `saturate(.65)` sit on the landscape. During a voice call the world blurs 7px, the veil thickens, and the cat settles to 0.9× instead of growing.
- The yellow, the purple hills and the orange bushes are one painted image, so code can only lower the contrast. Assets still needed for the real version:
  - `yellow-landscape.png` repainted in a butter/cream tone: sky near `#FCEFC9`, hills tone-on-tone near `#F3DDA8`, bushes near `#EBC67E`, same size (852 × 1846) and ground line.
  - A relaxed listening face for the cat: eyes comfortably open (not the half-closed lids), optionally a faint smile, in the same front view and geometry as `black-cat-final.png`, so `CatFace` can use it as the default.
