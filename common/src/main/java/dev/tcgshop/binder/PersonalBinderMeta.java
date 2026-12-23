package dev.tcgshop.binder;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * 2.0.0: Personal Binder page layout and page names (item data component {@code tcgshop:personal_binder_meta}, see
 * {@link BinderComponents#META}). The pockets stay one flat list in {@link PersonalBinderData}; the layout only changes
 * how that list is cut into pages (4, 9 or 12 pockets per page). Page names are keyed by the first pocket index of the
 * page (as a string), so a name stays with its cards when the layout changes and the page boundary still matches.
 */
public record PersonalBinderMeta(int layout, Map<String, String> pageNames) {
    public static final PersonalBinderMeta DEFAULT = new PersonalBinderMeta(9, Map.of());
    public static final int MAX_NAME = 24;
    /** 2.0.0: at most this many named pages per binder (MAX_SLOTS / 4 pages = 450 is the theoretical max). */
    public static final int MAX_NAMES = 450;
    public static final int[] LAYOUTS = {4, 9, 12};

    public PersonalBinderMeta {
        layout = validLayout(layout);
        pageNames = pageNames == null || pageNames.isEmpty() ? Map.of() : Map.copyOf(pageNames);
    }

    public static final Codec<PersonalBinderMeta> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.optionalFieldOf("layout", 9).forGetter(PersonalBinderMeta::layout),
            Codec.unboundedMap(Codec.STRING, Codec.STRING).optionalFieldOf("page_names", Map.of()).forGetter(PersonalBinderMeta::pageNames)
    ).apply(i, PersonalBinderMeta::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, PersonalBinderMeta> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, PersonalBinderMeta::layout,
            ByteBufCodecs.<RegistryFriendlyByteBuf, String, String, Map<String, String>>map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.STRING_UTF8),
            PersonalBinderMeta::pageNames,
            PersonalBinderMeta::new);

    /** 4, 9 or 12 (anything else = 9). */
    public static int validLayout(int layout) {
        return layout == 4 || layout == 12 ? layout : 9;
    }

    public static int layoutOf(@Nullable PersonalBinderMeta m) {
        return m == null ? 9 : m.layout;
    }

    /** Name of the page starting at that pocket, or "". */
    public String pageName(int firstSlot) {
        String n = pageNames.get(String.valueOf(firstSlot));
        return n == null ? "" : n;
    }

    public PersonalBinderMeta withLayout(int newLayout) {
        return new PersonalBinderMeta(newLayout, pageNames);
    }

    /** Sets (or with a blank name clears) the name of the page starting at firstSlot. Names are trimmed and cut to MAX_NAME. */
    public PersonalBinderMeta withPageName(int firstSlot, String name) {
        Map<String, String> m = new HashMap<>(pageNames);
        String clean = cleanName(name);
        if (clean.isEmpty()) m.remove(String.valueOf(firstSlot));
        else {
            if (!m.containsKey(String.valueOf(firstSlot)) && m.size() >= MAX_NAMES) return this;
            m.put(String.valueOf(firstSlot), clean);
        }
        return new PersonalBinderMeta(layout, m);
    }

    /** Trimmed, control characters and section signs removed, at most MAX_NAME characters. */
    public static String cleanName(@Nullable String name) {
        if (name == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < name.length() && sb.length() < MAX_NAME; i++) {
            char c = name.charAt(i);
            if (c < 32 || c == 127 || c == '§') continue;
            sb.append(c);
        }
        return sb.toString().trim();
    }
}
