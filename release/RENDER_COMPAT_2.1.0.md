# 2.1.0 render compatibility: Sodium / Embeddium / Iris / Oculus

Smoke-test plan and known risks for the mod's block entity renderers (BERs) and entity renderers with the common
rendering mods. Nothing here changes code: it is the checklist for the end-of-release test pass, plus what to look at
first if a report comes in.

## Where to test

| Loader | Instance | Render mods present |
|---|---|---|
| Fabric | COBBLEVERSE (1) | sodium-fabric 0.6.13 / 0.8.x, iris-fabric 1.8.x, ImmediatelyFast, sodium-extra, reese's-sodium-options |
| NeoForge | ATMons 2.2.1 / Cobblemon Official | sodium-neoforge 0.6.13 / 0.8.13, iris-neoforge 1.8.12+, ImmediatelyFast |
| NeoForge | any 1.21.1 pack with **Embeddium** 1.0.15 + **Oculus/neoculus** 1.8.7 | the Forge-side fork pair |

Run each with shaders OFF first, then with a common shader pack ON (Complementary Reimagined or BSL; one is enough).
Use the test world from Phase 1 (3 shops) plus a village with a card shop, the TCG Tower and a gym.

## What the mod renders (and how)

| Renderer | Registered in | Technique | Shader-pack risk |
|---|---|---|---|
| `ShopRenderers.DisplayRenderer` (`TcgBlocks.DISPLAY_BE`) | `ShopClient.init` | Card/pack quads (`entityCutout` with API card textures), cardboard/plastic boxes, paper tags, glow (`entityTranslucentEmissive`), sparkles, LOD by distance | **Medium**: batched through `ShopBuffers` fixed buffers |
| `ShopRenderers.BoxRenderer` / `DecorRenderer` (`BOX_BE`, `DECOR_BE`) | `ShopClient.init` | Same batched types | Medium (same) |
| `RgbLights` (RGB displays, LED strips) | display renderer | Emissive translucent quads, animated per frame | Medium: emissive alpha under shaders |
| Sealed products (`SealedProducts.BE`) | sealed client | Boxes, shrink wrap (translucent) | Low-medium |
| Posters (`PosterBlocks.BE`) | `PosterClient.init` | `DynamicTexture` atlas pages (`PosterAtlas`), player PNGs, live Cobblemon model within 8 blocks | Medium: dynamic textures, model render |
| Wall of Fame (`CardItems.WALL_OF_FAME_BE`) | late game client | Emissive frame + card quads | Medium |
| Hall of Fame / Giant card statues (`PeakBlocks.*`) | late game client | Item/model render (`renderStatic`) | Low |
| Park core, casino machines, cleaning robot, tower prize, shop doors | various | Plain cutout geometry | Low |
| NPCs (`TcgNpcRenderer`, `CustomerNpcRenderer`), drone | `TcgShopClient.init` | Player-model humanoids with skin textures, name/role text, speech bubbles | Low |
| Pokémon trader / statues (Cobblemon models) | `MonClient.init` | Cobblemon's own model renderer | Low (Cobblemon's risk, not ours) |
| GUI (phone, binder, duel screen) | screens | `drawManaged` batching, `StyleBake` `TextureTarget` bakes, `Card3D`/`Coin3D` with `Tesselator` | Low: GUI is not touched by shader packs; ImmediatelyFast is the one to watch |

Mixins that touch rendering (all `require = 0`, so they fail soft):
- `LevelRendererMixin` (`renderLevel`, before `OutlineBufferSource.endOutlineBatch`) ends the `ShopBuffers` fixed batches.
- `ItemRendererMixin` (`ItemRenderer.render`) for card items; `BufferUploaderMixin` / `RenderSystemFrameMixin` are debug counters.

## Smoke-test checklist (each loader, shaders off and on)

1. **Displays:** a shop with every display kind (case, stand, pedestal, showcase, home displays, RGB displays). Cards face
   the right way, the back face only shows from behind, prices/tags readable, glow present. Walk away to 16 / 32 / 48
   blocks: LOD steps happen without popping wrong geometry.
2. **Draw order:** look at displays through glass panes and through water. Cards must not show *through* glass or be
   hidden *behind* water (this is what the `ShopBuffers` hook protects).
3. **RGB / emissive:** RGB displays in each mode, LED strips, Wall of Fame frame. Under shaders: they glow, no black
   squares, no full-white boxes, no flicker.
4. **Posters:** pack poster, Pokémon poster (portrait from far, live model under 8 blocks), PNG poster, every frame and
   finish, a 3x3 poster. Check the portrait atlas after F3+T (resource reload) and after a dimension change.
5. **Sealed products:** booster boxes, ETBs, shrink wrap translucency over other translucent blocks.
6. **NPCs:** customers, guards (uniform + weapon), village shopkeeper, tower NPCs, gym leaders; role text and speech
   bubbles readable; the drone.
7. **Pokémon:** Pokémon trader, hall of fame statues, poster live models.
8. **GUI:** phone home (wallpaper bake), binder, duel screen with 3D cards/coin, pack opening animation, toasts. Run
   `/tcgshop debug drawcalls` on the phone home (Phase 1 gate: under 400).
9. **Shadows (shaders on):** cards and posters cast/receive shadows sensibly; nothing renders only in the shadow pass.
10. **Performance:** a full shop with shaders on: compare FPS with the shop in view vs. out of view; no stutter when
    cards first appear (`CardTextures` uploads are capped at about 8 per frame).

## Known risks and what to look at

- **Iris/Oculus and `ShopBuffers`.** Iris wraps the main buffer source; our fixed buffers are added to vanilla's map on
  the first frame. If Iris swapped the map, `ShopBuffers` stays unregistered and everything renders unbatched (correct but
  slower). If it *is* registered under Iris and draw order looks wrong in the shadow or translucent pass, the fix is to
  skip registration when `iris`/`oculus` is loaded with a shader pack active (keep unbatched there).
- **`entityTranslucentEmissive` under shader packs.** Packs treat it as emissive entity geometry; some packs blow it out
  to white or ignore alpha. Acceptable unless it hides the cards; if so, lower the glow alpha when a shader pack is on.
- **Dynamic textures (posters, Wall of Fame portraits, duel backgrounds).** Must be re-uploaded after a resource reload;
  shader packs do not change this, but Oculus on NeoForge has had bugs with `DynamicTexture` mipmaps (blurry or black).
- **Sodium/Embeddium BE culling.** Sodium culls block entities by their render bounding box. Large renderers (3x3
  posters, giant card statues, the Wall of Fame) must return a big enough `getRenderBoundingBox` or they vanish at screen
  edges. Check by turning the camera so only an edge of the block is visible.
- **Embeddium (NeoForge) vs. Sodium (NeoForge).** Different code bases: test both. Embeddium + Oculus is the common
  pair in older NeoForge packs.
- **ImmediatelyFast.** Batches GUI and text: it hides our Phase 1 GUI gains (measure on NeoForge without it) and has
  broken scissor in custom GUIs before. Check the phone's scrolling lists.
- **Terrain is untouched.** The mod has no custom block models outside vanilla JSON and no chunk-mesh hooks, so Sodium's
  terrain renderer needs no compat.

## Result table (fill in during the test pass)

| Check | Fabric Sodium | Fabric Sodium+Iris | Neo Sodium | Neo Sodium+Iris | Neo Embeddium | Neo Embeddium+Oculus |
|---|---|---|---|---|---|---|
| 1 Displays / LOD | | | | | | |
| 2 Draw order | | | | | | |
| 3 RGB / emissive | | | | | | |
| 4 Posters | | | | | | |
| 5 Sealed | | | | | | |
| 6 NPCs | | | | | | |
| 7 Pokémon | | | | | | |
| 8 GUI | | | | | | |
| 9 Shadows | n/a | | n/a | | n/a | |
| 10 Performance | | | | | | |
