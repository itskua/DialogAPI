package dev.kowa.oathbound.ui;

import dev.kowa.dialogapi.api.DialogEngine;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.pack.DialogFonts;
import dev.kowa.oathbound.classes.*;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.*;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.*;

import java.util.*;

/** Oathbound Class Chooser UI controller backed by {@code oathbound.yml}, pre-baked PNGs, and lock-free O(1) caching. */
public final class OathboundMenu {

    public static final String MENU_ID = "oathbound";
    public static final String DEFAULT_FEEDBACK = "CLICK SELECT TO BIND YOUR SMP CLASS";
    public static final String ARMED_FEEDBACK = "CLICK AGAIN TO CONFIRM YOUR CLASS";
    private static final int PRIMARY = 0xF4F6FA, SECONDARY = 0xB8C0D6, MUTED = 0x7A839E, DIM = 0x4E566E, POS = 0x52D17B, NEG = 0xE06C75;

    private static final String[][] CK = keys("c", 6, "_id", "_name", "_role", "_sel", "_name_col", "_role_col"),
        PK = keys("p", 3, "_icon", "_name", "_tag", "_line"), BK = keys("b", 5, "", "_col"),
        KK = keys("k", 4, "_name", "_qty"), DK = keys("d", 6, "_txt", "_col");

    private static String[][] keys(String p, int n, String... suf) {
        String[][] out = new String[n][suf.length];
        for (int i = 0; i < n; i++) for (int j = 0; j < suf.length; j++) out[i][j] = p + i + suf[j];
        return out;
    }

    public enum ActionResult { NONE, SELECTED, TAB_CHANGED, ARMED, COOLDOWN, ALREADY_BOUND, CONFIRMED }
    public record RenderContext(String realmTitle, String realmSubtitle, String boundClassId, long cooldownSec, boolean kitClaimed, int mastery) {}
    public record CacheKey(String selectedId, boolean compare, boolean armed, String feedback, int feedbackRgb, String boundId,
                           long cdBucket, boolean kitClaimed, boolean hasPack, boolean hideFooter, String realmTitle, String realmSubtitle) {}
    public record FallbackButton(Component label, int width, Component tooltip, String action) {}
    public record FallbackModel(Component title, Component body, List<FallbackButton> buttons) {}

    public static final class Session {
        public String selectedId, feedback = DEFAULT_FEEDBACK;
        public int selectedIndex, feedbackRgb = MUTED;
        public byte variant; // 0=init, 1=inspecting, 2=armed, -1=custom
        public boolean compare, armed;

        public Session(String id, int idx) { selectedId = id; selectedIndex = idx; }
        public void select(int idx, ClassDefinition def) {
            selectedId = def.id(); selectedIndex = idx; armed = false; variant = 1;
            feedback = "INSPECTING " + def.name().toUpperCase(Locale.ROOT) + " · " + def.roleLabel(); feedbackRgb = def.accentRgb();
        }
        public void arm() { armed = true; variant = 2; feedback = ARMED_FEEDBACK; feedbackRgb = 0xE8A855; }
        public void customFeedback(String msg, int rgb) { variant = -1; feedback = msg; feedbackRgb = rgb; }
    }

    private final ClassRegistry registry;
    private final DialogEngine.IndexedCache fastCache;
    private volatile long fastGen = -1;
    private volatile String warmTitle, warmSubtitle;
    private volatile Boolean warmHideFooter;

    public OathboundMenu(ClassRegistry registry) { this.registry = registry; this.fastCache = new DialogEngine.IndexedCache(Math.max(1, registry.all().size()) * 6); }

    public static void registerAssets(DialogEngine.AssetRegistrar reg) {
        reg.iconSheet(OathboundMenu.class, "/assets/crests.png", 24, 24, "crest_builder", "crest_miner", "crest_farmer", "crest_armorer", "crest_trapper", "crest_normal")
           .iconSheet(OathboundMenu.class, "/assets/perks.png", 16, 16,
               "perk_builder_active", "perk_miner_active", "perk_farmer_active", "perk_armorer_active", "perk_trapper_active", "perk_normal_active",
               "perk_builder_passive", "perk_miner_passive", "perk_farmer_passive", "perk_armorer_passive", "perk_trapper_passive", "perk_normal_passive",
               "perk_builder_smp", "perk_miner_smp", "perk_farmer_smp", "perk_armorer_smp", "perk_trapper_smp", "perk_normal_smp")
           .iconYs(9, 44, 45, 130, 198, 245, 292, 244, 260, 290)
           .standalonePng(OathboundMenu.class, "/assets/cards_row_idle.png", "cards_row_idle", 38).standalonePng(OathboundMenu.class, "/assets/card_active.png", "card_active", 38)
           .standalonePng(OathboundMenu.class, "/assets/panel_left.png", "panel_left", 114)
           .standalonePng(OathboundMenu.class, "/assets/panel_right_overview.png", "panel_right_overview", 114).standalonePng(OathboundMenu.class, "/assets/panel_right_compare.png", "panel_right_compare", 114);
    }

    public Session newSession(String initialId) { ClassDefinition d = Optional.ofNullable(registry.get(initialId)).orElse(registry.first()); return new Session(d.id(), registry.indexOf(d.id())); }
    public static long cooldownBucket(long sec) { return sec <= 0 ? 0L : (sec < 60 ? sec : 60L + (sec + 59L) / 60L); }
    public static String formatCooldown(long sec) { long c = Math.max(1L, sec); return c < 60 ? c + "S" : ((c + 59L) / 60L) + "M"; }

    private ClassDefinition selectedDef(Session s) {
        ClassDefinition byId = registry.get(s.selectedId);
        return byId != null ? byId : registry.all().get(Math.clamp(s.selectedIndex, 0, registry.all().size() - 1));
    }

    public CacheKey cacheKey(Session s, RenderContext ctx, boolean hasPack, boolean hideFooter) {
        ClassDefinition sel = selectedDef(s), bound = registry.get(ctx.boundClassId());
        return new CacheKey(sel.id(), s.compare, s.armed, Objects.toString(s.feedback, ""), s.feedbackRgb & 0xFFFFFF,
            bound != null ? bound.id() : null, cooldownBucket(ctx.cooldownSec()), ctx.kitClaimed(), hasPack, hideFooter,
            Objects.toString(ctx.realmTitle(), ""), Objects.toString(ctx.realmSubtitle(), ""));
    }

    public int fastSlot(Session s, RenderContext ctx, boolean hasPack) {
        if (!hasPack || s.variant < 0 || s.armed != (s.variant == 2) || registry.get(ctx.boundClassId()) != null || ctx.cooldownSec() > 0 || ctx.kitClaimed()) return -1;
        if (warmTitle != null && (!warmTitle.equals(ctx.realmTitle()) || !Objects.equals(warmSubtitle, ctx.realmSubtitle()))) return -1;
        return (s.selectedIndex * 2 + (s.compare ? 1 : 0)) * 3 + s.variant;
    }

    public void prewarm(DialogEngine engine, String title, String subtitle) {
        fastCache.clear(); boolean hideFooter = engine.hideFooterEnabled();
        warmTitle = title; warmSubtitle = subtitle; warmHideFooter = hideFooter; fastGen = engine.packGeneration();
        RenderContext base = new RenderContext(title, subtitle, null, 0, false, 0);
        List<ClassDefinition> all = registry.all();
        for (int i = 0; i < all.size(); i++) for (boolean cmp : new boolean[]{false, true}) for (int v = 0; v < 3; v++) {
            ClassDefinition def = all.get(i); Session s = new Session(def.id(), i); s.compare = cmp;
            if (v == 1) s.select(i, def); else if (v == 2) s.arm();
            fastCache.put(fastSlot(s, base, true), engine.compileCanvas(engine.renderYamlMenu(MENU_ID, buildState(s, base)), hideFooter));
        }
    }

    public Dialog resolveDialog(DialogEngine engine, Session s, RenderContext ctx, boolean hasPack) {
        boolean hideFooter = engine.hideFooterEnabled();
        boolean fastMatch = fastGen == engine.packGeneration() && (warmHideFooter == null || warmHideFooter == hideFooter);
        int slot = fastMatch ? fastSlot(s, ctx, hasPack) : -1;
        if (slot >= 0) {
            Dialog d = fastCache.get(slot);
            if (d != null) { engine.recordCacheHit(true); return d; }
            engine.recordCacheHit(false);
            d = engine.compileCanvas(engine.renderYamlMenu(MENU_ID, buildState(s, ctx)), hideFooter);
            fastCache.put(slot, d); return d;
        }
        return engine.getOrCompile(cacheKey(s, ctx, hasPack, hideFooter),
            () -> hasPack ? engine.compileCanvas(engine.renderYamlMenu(MENU_ID, buildState(s, ctx)), hideFooter) : buildNativeFallback(s, ctx));
    }

    public ActionResult applyAction(Session s, String action, String boundId, long cooldownSec) {
        if (s == null || action == null) return ActionResult.NONE;
        if (action.startsWith("select:")) {
            ClassDefinition def = registry.get(action.substring(7)); if (def == null) return ActionResult.NONE;
            s.select(registry.indexOf(def.id()), def); return ActionResult.SELECTED;
        }
        if ("right:overview".equals(action) || "right:compare".equals(action)) { s.compare = "right:compare".equals(action); return ActionResult.TAB_CHANGED; }
        if ("oath:cooldown".equals(action)) { s.armed = false; s.customFeedback("COOLDOWN: " + cooldownSec + "S REMAINING", 0xE8A855); return ActionResult.COOLDOWN; }
        if ("oath:arm".equals(action) || "oath:confirm".equals(action)) {
            if (boundId != null && boundId.equals(s.selectedId)) { s.armed = false; s.customFeedback("ALREADY BOUND TO THIS CLASS", POS); return ActionResult.ALREADY_BOUND; }
            if (cooldownSec > 0) { s.armed = false; s.customFeedback("COOLDOWN ACTIVE: " + cooldownSec + "S LEFT", 0xE8A855); return ActionResult.COOLDOWN; }
            if ("oath:arm".equals(action)) { s.arm(); return ActionResult.ARMED; }
            ClassDefinition chosen = registry.get(s.selectedId); if (chosen == null) return ActionResult.NONE;
            s.armed = false; s.customFeedback("SELECTED: " + chosen.name().toUpperCase(Locale.ROOT), POS); return ActionResult.CONFIRMED;
        }
        return ActionResult.NONE;
    }

    public Map<String, Object> buildState(Session s, RenderContext ctx) {
        List<ClassDefinition> all = registry.all();
        ClassDefinition sel = selectedDef(s), bound = registry.get(ctx.boundClassId());
        int selIdx = registry.indexOf(sel.id());
        Map<String, Object> st = HashMap.newHashMap(96);

        String heading = Objects.toString(ctx.realmTitle(), "").toUpperCase(Locale.ROOT);
        st.put("realm_title", heading); st.put("realm_subtitle", Objects.toString(ctx.realmSubtitle(), ""));
        st.put("sub_x", 23 + DialogFonts.measure(heading, true) + 12); st.put("has_bound", bound != null);
        if (bound != null) {
            st.put("bound_status", "CURRENT: " + bound.name().toUpperCase(Locale.ROOT));
            st.put("bound_accent", bound.accentRgb()); st.put("bound_check_x", 8 + registry.indexOf(bound.id()) * 112 + 90);
        }
        st.put("sel_card_x", 8 + selIdx * 112); st.put("sel_crest_x", 8 + selIdx * 112 + 40);
        st.put("sel_crest", sel.crestSpriteId()); st.put("sel_accent", sel.accentRgb()); st.put("sel_upper", sel.name().toUpperCase(Locale.ROOT));
        st.put("sel_sub", sel.subtitle().toUpperCase(Locale.ROOT) + " · " + sel.roleLabel()); st.put("sel_tagline", sel.tagline());

        for (int i = 0; i < Math.min(6, all.size()); i++) {
            ClassDefinition d = all.get(i); boolean isSel = (i == selIdx);
            st.put(CK[i][0], d.id()); st.put(CK[i][1], d.name()); st.put(CK[i][2], d.roleLabel());
            st.put(CK[i][3], isSel); st.put(CK[i][4], isSel ? PRIMARY : SECONDARY); st.put(CK[i][5], isSel ? d.accentRgb() : DIM);
        }
        for (int i = 0; i < Math.min(3, sel.abilities().size()); i++) {
            ClassDefinition.Ability ab = sel.abilities().get(i);
            st.put(PK[i][0], ab.iconSpriteId()); st.put(PK[i][1], ab.name());
            st.put(PK[i][2], ab.kindTag() + " · " + ab.cooldownLabel()); st.put(PK[i][3], ab.cardLine());
        }
        st.put("tab", s.compare ? "compare" : "overview");
        st.put("tab_ov_col", s.compare ? MUTED : PRIMARY); st.put("tab_cmp_col", s.compare ? PRIMARY : MUTED);
        if (!s.compare) {
            int[] bars = sel.bars().asArray();
            for (int i = 0; i < 5; i++) { st.put(BK[i][0], bars[i]); st.put(BK[i][1], bars[i] >= 8 ? PRIMARY : MUTED); }
            st.put("kit_status", ctx.kitClaimed() ? "CLAIMED" : "1ST PICK"); st.put("kit_col", ctx.kitClaimed() ? DIM : POS);
            for (int i = 0; i < Math.min(4, sel.starterKit().size()); i++) {
                st.put(KK[i][0], sel.starterKit().get(i).displayName()); st.put(KK[i][1], "x" + sel.starterKit().get(i).amount());
            }
        } else {
            st.put("cmp_header", "STAT DELTA · " + (bound != null ? bound.shortTag() : "BASE") + " ▶ " + sel.shortTag());
            ClassDefinition.StatBonuses cur = bound != null ? bound.bonuses() : ClassDefinition.StatBonuses.ZERO, tgt = sel.bonuses();
            putDelta(st, 0, cur.maxHealthDelta(), tgt.maxHealthDelta(), " HP"); putDelta(st, 1, cur.attackDamageDelta(), tgt.attackDamageDelta(), "");
            putDelta(st, 2, cur.armorDelta(), tgt.armorDelta(), ""); putDelta(st, 3, cur.speedScalar() * 100.0, tgt.speedScalar() * 100.0, "%");
            putDelta(st, 4, cur.miningEfficiency(), tgt.miningEfficiency(), ""); putDelta(st, 5, cur.blockReachDelta(), tgt.blockReachDelta(), " BLK");
        }
        if (bound != null && bound.id().equals(sel.id())) st.put("cta_state", "bound");
        else if (ctx.cooldownSec() > 0) { st.put("cta_state", "cooldown"); st.put("cta_label", "COOLDOWN: " + formatCooldown(ctx.cooldownSec())); }
        else { st.put("cta_state", s.armed ? "armed" : "ready"); st.put("cta_label", (s.armed ? "CONFIRM " : "SELECT ") + sel.name().toUpperCase(Locale.ROOT)); }
        st.put("feedback", Objects.toString(s.feedback, "")); st.put("feedback_col", s.feedbackRgb & 0xFFFFFF);
        return st;
    }

    private static void putDelta(Map<String, Object> st, int idx, double from, double to, String unit) {
        double d = to - from;
        st.put(DK[idx][1], d > 0.01 ? POS : (d < -0.01 ? NEG : DIM));
        String num = Math.abs(d - Math.rint(d)) < 0.05 ? String.valueOf((int) Math.rint(d)) : String.format(Locale.ROOT, "%.1f", d);
        st.put(DK[idx][0], Math.abs(d) < 0.01 ? "-" : ((d > 0 ? "+" : "") + num + unit));
    }

    public FallbackModel buildFallbackModel(Session s, RenderContext ctx) {
        ClassDefinition sel = selectedDef(s);
        boolean alreadyBound = ctx != null && sel.id().equals(ctx.boundClassId());
        long cd = ctx != null ? Math.max(0L, ctx.cooldownSec()) : 0L;
        Component body = Component.text(sel.name() + " - " + sel.subtitle(), TextColor.color(sel.accentRgb()), TextDecoration.BOLD)
            .appendNewline().append(Component.text(sel.tagline(), NamedTextColor.GRAY)).appendNewline().appendNewline()
            .append(Component.text("Role: " + sel.roleLabel() + "   Active (Shift+F): ", NamedTextColor.GOLD))
            .append(Component.text(sel.abilities().getFirst().name(), TextColor.color(sel.secondaryRgb())))
            .appendNewline().append(Component.text(sel.abilities().getFirst().summary(), NamedTextColor.GRAY))
            .appendNewline().appendNewline().append(Component.text(Objects.toString(s.feedback, ""), TextColor.color(s.feedbackRgb & 0xFFFFFF)));
        List<FallbackButton> btns = new ArrayList<>();
        for (ClassDefinition d : registry.all()) {
            boolean isSel = d.id().equals(sel.id());
            btns.add(new FallbackButton(Component.text((isSel ? "▶ " : "") + d.name(), TextColor.color(d.accentRgb()), isSel ? TextDecoration.BOLD : TextDecoration.ITALIC),
                140, Component.text(d.roleLabel() + " · " + d.tagline(), NamedTextColor.GRAY), "select:" + d.id()));
        }
        btns.add(alreadyBound ? new FallbackButton(Component.text("CURRENT CLASS", NamedTextColor.GREEN, TextDecoration.BOLD), 284, null, "noop")
            : cd > 0 ? new FallbackButton(Component.text("COOLDOWN: " + formatCooldown(cd), TextColor.color(0xE8A855), TextDecoration.BOLD), 284, null, "oath:cooldown")
            : new FallbackButton(Component.text((s.armed ? "CONFIRM " : "SELECT ") + sel.name().toUpperCase(Locale.ROOT),
                s.armed ? NamedTextColor.GOLD : NamedTextColor.GREEN, TextDecoration.BOLD), 284, null, s.armed ? "oath:confirm" : "oath:arm"));
        String title = (ctx != null && ctx.realmTitle() != null && !ctx.realmTitle().isBlank()) ? ctx.realmTitle() : "Oathbound - Choose Your SMP Class";
        return new FallbackModel(Component.text(title, TextColor.color(0xF4CE6A), TextDecoration.BOLD), body, List.copyOf(btns));
    }

    public Dialog buildNativeFallback(Session s, RenderContext ctx) {
        FallbackModel m = buildFallbackModel(s, ctx);
        List<ActionButton> btns = m.buttons().stream().map(b -> btn(b.label(), b.width(), b.tooltip(), b.action())).toList();
        DialogBase base = DialogBase.builder(m.title()).canCloseWithEscape(true).pause(false).afterAction(DialogBase.DialogAfterAction.NONE).body(List.of(DialogBody.plainMessage(m.body(), 320))).build();
        return Dialog.create(f -> f.empty().base(base).type(DialogType.multiAction(btns).columns(2).exitAction(btn(Component.text("Close"), 120, null, "close")).build()));
    }

    private static ActionButton btn(Component label, int width, Component tip, String action) {
        ActionButton.Builder b = ActionButton.builder(label).width(width)
            .action(DialogAction.customClick(PixelCanvas.CLICK_ACTION_KEY, PixelCanvas.actionTag(action)));
        return (tip != null ? b.tooltip(tip) : b).build();
    }
}
