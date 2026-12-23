package dev.tcgshop.shop;

/**
 * 1.5.0: distance level of detail of the shop displays (pure logic, so the "render_caches" selftest can check it on a
 * dedicated server). The renderer measures the squared distance from the camera to the display's master block once
 * per frame and asks for the level:
 * <ul>
 *   <li>{@link #NEAR} (within {@link #DETAIL} blocks): everything, exactly as before;</li>
 *   <li>{@link #MID} (beyond {@link #DETAIL}): no paper price tags, glows, flashes, sparkles or placement hints;</li>
 *   <li>{@link #FAR} (beyond {@link #EXTRAS}): also no stacked extras or stand feet, ungraded cards as one flat quad,
 *       one light lookup for the whole fixture;</li>
 *   <li>{@link #SEALED} (beyond {@link #SEALED_ONLY}): only sealed product (boxes, packs, other items), no cards.</li>
 * </ul>
 * Fixed in blocks (not scaled by the render distance): nothing may ever be hidden within {@link #DETAIL} blocks.
 */
public final class DisplayLod {
    private DisplayLod() {}

    public static final int NEAR = 0, MID = 1, FAR = 2, SEALED = 3;
    /** Distances in blocks where each level starts. */
    public static final double DETAIL = 16, EXTRAS = 32, SEALED_ONLY = 48;
    private static final double DETAIL2 = DETAIL * DETAIL, EXTRAS2 = EXTRAS * EXTRAS, SEALED2 = SEALED_ONLY * SEALED_ONLY;

    /** Level for a squared camera distance (NaN or negative counts as near: never hide by mistake). */
    public static int level(double dist2) {
        if (!(dist2 > DETAIL2)) return NEAR;
        if (dist2 <= EXTRAS2) return MID;
        if (dist2 <= SEALED2) return FAR;
        return SEALED;
    }
}
