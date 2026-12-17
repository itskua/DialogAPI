package dev.kowa.oathbound.ui;

import dev.kowa.dialogapi.animation.DialogAnimations;
import dev.kowa.dialogapi.api.DialogEngine;
import dev.kowa.dialogapi.api.DialogTheme;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.canvas.PixelCanvas.Align;
import dev.kowa.dialogapi.pack.DialogFonts;
import dev.kowa.dialogapi.pack.SpriteAtlas;
import dev.kowa.oathbound.classes.*;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.*;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.*;

import java.util.*;

/** Oathbound Class Chooser UI controller backed by {@code oathbound.yml}, live Java canvas rendering, and lock-free O(1) caching. */
public final class OathboundMenu {

    public static final String MENU_ID = "oathbound";
    public static final String DEFAULT_FEEDBACK = "CLICK SELECT TO BIND YOUR SMP CLASS";
    public static final String ARMED_FEEDBACK = "CLICK AGAIN TO CONFIRM YOUR CLASS";
    private static final int PRIMARY = DialogTheme.TEXT_PRIMARY, SECONDARY = DialogTheme.TEXT_SECONDARY,
        MUTED = DialogTheme.TEXT_MUTED, DIM = DialogTheme.TEXT_DIM, POS = DialogTheme.ACCENT_GREEN,
        NEG = DialogTheme.ACCENT_RED, WARN = DialogTheme.ACCENT_GOLD, CYAN = DialogTheme.ACCENT_CYAN;
    private static final int PULSE_PERIOD = 16;

    private static final String[][] CK = keys("c", 6, "_id", "_name", "_role", "_sel", "_name_col", "_role_col"),
        PK = keys("p", 3, "_icon", "_name", "_tag", "_line"), BK = keys("b", 5, "", "_col"),
        KK = keys("k", 4, "_name", "_qty"), DK = keys("d", 6, "_txt", "_col");

    private static String[][] keys(String p, int n, String... suf) {
        String[][] out = new String[n][suf.length];
        for (int i = 0; i < n; i++) for (int j = 0; j < suf.length; j++) out[i][j] = p + i + suf[j];
        return out;
    }

    public enum ActionResult { NONE, SELECTED, TAB_CHANGED, ARMED, COOLDOWN, ALREADY_BOUND, CONFIRMED }
    public record RenderContext(String realmTitle, String realmSubtitle, String boundClassId, long cooldownSec,
                                boolean kitClaimed, int mastery, int skillPoints) {
        public RenderContext(String realmTitle, String realmSubtitle, String boundClassId, long cooldownSec,
                             boolean kitClaimed, int mastery) {
            this(realmTitle, realmSubtitle, boundClassId, cooldownSec, kitClaimed, mastery, 0);
        }
    }
    public record CacheKey(String selectedId, boolean compare, boolean armed, String feedback, int feedbackRgb, String boundId,
                           long cdBucket, boolean kitClaimed, boolean hasPack, boolean hideFooter, String realmTitle,
                           String realmSubtitle, int skillPoints) {}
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
        public void arm() { armed = true; variant = 2; feedback = ARMED_FEEDBACK; feedbackRgb = WARN; }
        public void customFeedback(String msg, int rgb) { variant = -1; feedback = msg; feedbackRgb = rgb; }
    }

    private final ClassRegistry registry;
    private final DialogEngine.IndexedCache fastCache;
    private volatile long fastGen = -1;
    private volatile String warmTitle, warmSubtitle;
    private volatile Boolean warmHideFooter;

    public OathboundMenu(ClassRegistry registry) { this.registry = registry; this.fastCache = new DialogEngine.IndexedCache(Math.max(1, registry.all().size()) * 6); }

    public static void registerAssets(DialogEngine.AssetRegistrar reg) {
        OathboundAssets.registerAll(reg);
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
            Objects.toString(ctx.realmTitle(), ""), Objects.toString(ctx.realmSubtitle(), ""), ctx.skillPoints());
    }

    public int fastSlot(Session s, RenderContext ctx, boolean hasPack) {
        if (!hasPack || s.variant < 0 || s.armed != (s.variant == 2) || registry.get(ctx.boundClassId()) != null
            || ctx.cooldownSec() > 0 || ctx.kitClaimed() || ctx.skillPoints() != 0) return -1;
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
        if ("oath:cooldown".equals(action)) { s.armed = false; s.customFeedback("COOLDOWN: " + cooldownSec + "S REMAINING", WARN); return ActionResult.COOLDOWN; }
        if ("oath:arm".equals(action) || "oath:confirm".equals(action)) {
            if (boundId != null && boundId.equals(s.selectedId)) { s.armed = false; s.customFeedback("ALREADY BOUND TO THIS CLASS", POS); return ActionResult.ALREADY_BOUND; }
            if (cooldownSec > 0) { s.armed = false; s.customFeedback("COOLDOWN ACTIVE: " + cooldownSec + "S LEFT", WARN); return ActionResult.COOLDOWN; }
            if ("oath:arm".equals(action)) { s.arm(); return ActionResult.ARMED; }
            ClassDefinition chosen = registry.get(s.selectedId); if (chosen == null) return ActionResult.NONE;
            s.armed = false; s.customFeedback("SELECTED: " + chosen.name().toUpperCase(Locale.ROOT), POS); return ActionResult.CONFIRMED;
        }
        return ActionResult.NONE;
    }

    public Map<String, Object> buildState(Session s, RenderContext ctx) {
        return buildState(s, ctx, 0L);
    }

    public Map<String, Object> buildState(Session s, RenderContext ctx, long frameTick) {
        long tick = Math.max(0L, frameTick);
        List<ClassDefinition> all = registry.all();
        ClassDefinition sel = selectedDef(s), bound = registry.get(ctx.boundClassId());
        int selIdx = registry.indexOf(sel.id());
        int accent = sel.accentRgb(), secondary = sel.secondaryRgb();
        int pulse = DialogAnimations.pulseColor(accent, secondary, tick, PULSE_PERIOD);
        Map<String, Object> st = HashMap.newHashMap(128);

        String heading = Objects.toString(ctx.realmTitle(), "").toUpperCase(Locale.ROOT);
        st.put("tick", tick);
        st.put("realm_title", heading); st.put("realm_subtitle", Objects.toString(ctx.realmSubtitle(), ""));
        st.put("sub_x", 23 + DialogFonts.measure(heading, true) + 12); st.put("has_bound", bound != null);
        if (bound != null) {
            st.put("bound_status", "CURRENT: " + bound.name().toUpperCase(Locale.ROOT));
            st.put("bound_accent", bound.accentRgb()); st.put("bound_check_x", 8 + registry.indexOf(bound.id()) * 112 + 90);
        }
        String statusText = bound != null ? "CURRENT: " + bound.name().toUpperCase(Locale.ROOT) : "CURRENT: NONE";
        int pillW = 8 + 4 + DialogFonts.measureMicro(statusText);
        int pillStartX = 494 + (154 - pillW) / 2;
        st.put("pill_icon_x", pillStartX);
        st.put("pill_text_x", pillStartX + 12);
        int boundCtaW = 8 + 4 + DialogFonts.measure("CURRENT CLASS", true);
        int boundCtaX = 414 + (244 - boundCtaW) / 2;
        st.put("bound_cta_icon_x", boundCtaX);
        st.put("bound_cta_text_x", boundCtaX + 12);
        st.put("sel_card_x", 8 + selIdx * 112); st.put("sel_crest_x", 8 + selIdx * 112 + 40);
        st.put("sel_crest", sel.crestSpriteId()); st.put("sel_accent", sel.accentRgb()); st.put("sel_upper", sel.name().toUpperCase(Locale.ROOT));
        st.put("sel_sub", sel.subtitle().toUpperCase(Locale.ROOT) + " · " + sel.roleLabel()); st.put("sel_tagline", sel.tagline());

        // Live animation state keys consumed by oathbound.yml & the Java live canvas renderer.
        st.put("sel_spark", OathboundAssets.frame(OathboundAssets.ANIM_SPARK, tick));
        st.put("sel_spark_col", pulse);
        st.put("sel_card_anim", OathboundAssets.frame(OathboundAssets.ANIM_CARD_ACTIVE, tick));
        st.put("sel_card_tint", pulse);
        st.put("sel_aura_anim", OathboundAssets.frame(OathboundAssets.ANIM_CREST_AURA, tick));
        st.put("sel_aura_tint", pulse);
        st.put("sel_stripe_anim", OathboundAssets.frame(OathboundAssets.ANIM_STRIPE, tick));
        st.put("sel_stripe_tint", pulse);
        st.put("sel_cta_anim", OathboundAssets.frame(OathboundAssets.ANIM_CTA, tick));
        st.put("sel_cta_tint", pulse);
        st.put("sel_cta_armed_tint", DialogAnimations.pulseColor(0xD99B38, DialogTheme.ACCENT_GOLD_SOFT, tick, PULSE_PERIOD));
        st.put("skilltree_pill", OathboundAssets.frame(OathboundAssets.ANIM_BTN_SKILLTREE, tick));
        st.put("skilltree_pill_tint", pulse);
        String stLabelState = ctx.skillPoints() > 0 ? "SKILLS (" + ctx.skillPoints() + ")" : "SKILL TREE";
        st.put("skilltree_label", stLabelState);
        int stWState = 8 + 4 + DialogFonts.measureMicro(stLabelState);
        int stStartXState = OathboundAssets.CLASS_SKILLTREE_BTN_X + (OathboundAssets.CLASS_SKILLTREE_BTN_W - stWState) / 2;
        st.put("skilltree_icon_x", stStartXState);
        st.put("skilltree_text_x", stStartXState + 12);
        st.put("ability_spark", OathboundAssets.frame(OathboundAssets.ANIM_SPARK, tick));
        st.put("ability_spark_col", DialogAnimations.pulseColor(accent, 0xFFFFFF, tick, PULSE_PERIOD));

        for (int i = 0; i < 5; i++) st.put("bar" + i + "_tint", pulse);
        for (int i = 0; i < 4; i++) st.put("dot" + i + "_tint", pulse);

        for (int i = 0; i < Math.min(6, all.size()); i++) {
            ClassDefinition d = all.get(i); boolean isSel = (i == selIdx);
            st.put(CK[i][0], d.id()); st.put(CK[i][1], d.name()); st.put(CK[i][2], (isSel ? "▶ " : "") + d.roleLabel());
            st.put(CK[i][3], isSel); st.put(CK[i][4], isSel ? PRIMARY : SECONDARY); st.put(CK[i][5], isSel ? d.accentRgb() : MUTED);
        }
        for (int i = 0; i < Math.min(3, sel.abilities().size()); i++) {
            ClassDefinition.Ability ab = sel.abilities().get(i);
            st.put(PK[i][0], ab.iconSpriteId()); st.put(PK[i][1], ab.name());
            st.put(PK[i][2], ab.kindTag() + " · " + ab.cooldownLabel()); st.put(PK[i][3], ab.cardLine());
        }
        st.put("tab", s.compare ? "compare" : "overview");
        st.put("tab_ov_lbl", (s.compare ? "" : "▶ ") + "OVERVIEW");
        st.put("tab_cmp_lbl", (s.compare ? "▶ " : "") + "COMPARE");
        st.put("tab_ov_col", s.compare ? MUTED : PRIMARY); st.put("tab_cmp_col", s.compare ? PRIMARY : MUTED);
        if (!s.compare) {
            int[] bars = sel.bars().asArray();
            for (int i = 0; i < 5; i++) { st.put(BK[i][0], bars[i]); st.put(BK[i][1], bars[i] >= 8 ? PRIMARY : SECONDARY); }
            st.put("kit_status", ctx.kitClaimed() ? "CLAIMED" : "1ST PICK"); st.put("kit_col", ctx.kitClaimed() ? MUTED : POS);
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
        else {
            st.put("cta_state", s.armed ? "armed" : "ready");
            st.put("cta_label", (s.armed ? "CONFIRM " + sel.name().toUpperCase(Locale.ROOT) + "!" : "SELECT " + sel.name().toUpperCase(Locale.ROOT)));
        }
        st.put("feedback", Objects.toString(s.feedback, "")); st.put("feedback_col", s.feedbackRgb & 0xFFFFFF);
        return st;
    }

    private static void putDelta(Map<String, Object> st, int idx, double from, double to, String unit) {
        double d = to - from;
        st.put(DK[idx][1], d > 0.01 ? POS : (d < -0.01 ? NEG : DIM));
        st.put(DK[idx][0], deltaText(d, unit));
    }

    private static String deltaText(double d, String unit) {
        String num = Math.abs(d - Math.rint(d)) < 0.05 ? String.valueOf((int) Math.rint(d)) : String.format(Locale.ROOT, "%.1f", d);
        return Math.abs(d) < 0.01 ? "SAME" : ((d > 0 ? "+" : "") + num + unit);
    }

    // -------------------------------------------------------------------------
    // Live Java PixelCanvas Renderer (all 8 /class live animations)
    // -------------------------------------------------------------------------

    /** Renders the full animated /class canvas directly with every live sprite strip and pulsing accent. */
    public PixelCanvas renderCanvas(SpriteAtlas atlas, Session s, RenderContext ctx, long frameTick) {
        long tick = Math.max(0L, frameTick);
        List<ClassDefinition> all = registry.all();
        ClassDefinition sel = selectedDef(s), bound = registry.get(ctx.boundClassId());
        int selIdx = registry.indexOf(sel.id());
        int accent = sel.accentRgb(), secondary = sel.secondaryRgb();
        int pulse = DialogAnimations.pulseColor(accent, secondary, tick, PULSE_PERIOD);
        PixelCanvas c = new PixelCanvas(atlas, OathboundAssets.CANVAS_WIDTH, OathboundAssets.CANVAS_HEIGHT);

        // --- Header ---
        c.drawSprite(OathboundAssets.frame(OathboundAssets.ANIM_SPARK, tick), 10, 9, pulse);
        String heading = Objects.toString(ctx.realmTitle(), "").toUpperCase(Locale.ROOT);
        c.drawText(heading, 23, 9, PRIMARY, true, true, Align.LEFT);
        c.drawMicro(Objects.toString(ctx.realmSubtitle(), ""), 23 + DialogFonts.measure(heading, true) + 12, 10, MUTED, true, Align.LEFT);

        // Animated SKILL TREE header pill (x = 392..487, flush 6px gap to pill_status at 494)
        drawIfPresent(c, atlas, OathboundAssets.BTN_SKILLTREE, OathboundAssets.CLASS_SKILLTREE_BTN_X, 4, 0xFFFFFF);
        c.drawSprite(OathboundAssets.frame(OathboundAssets.ANIM_BTN_SKILLTREE, tick), OathboundAssets.CLASS_SKILLTREE_BTN_X, 4, pulse);
        String stLabel = ctx.skillPoints() > 0 ? "SKILLS (" + ctx.skillPoints() + ")" : "SKILL TREE";
        int stW = 8 + 4 + DialogFonts.measureMicro(stLabel);
        int stStartX = OathboundAssets.CLASS_SKILLTREE_BTN_X + (OathboundAssets.CLASS_SKILLTREE_BTN_W - stW) / 2;
        c.drawSprite(OathboundAssets.ST_ICO_TREE, stStartX, 9, 0xFFFFFF);
        c.drawMicro(stLabel, stStartX + 12, 10, 0xF4F6FA, true, Align.LEFT);

        String statusText = bound != null ? "CURRENT: " + bound.name().toUpperCase(Locale.ROOT) : "CURRENT: NONE";
        int statusIconCol = bound != null ? POS : DIM;
        int statusTextCol = bound != null ? bound.accentRgb() : MUTED;
        int pillW = 8 + 4 + DialogFonts.measureMicro(statusText);
        int pillStartX = 494 + (154 - pillW) / 2;
        drawBox(c, 494, 4, 154, 18, 0x141822, 0x252C3E, atlas, "pill_status");
        c.drawSprite(bound != null ? "ico_check" : "ico_dot", pillStartX, 9, statusIconCol);
        c.drawMicro(statusText, pillStartX + 12, 10, statusTextCol, true, Align.LEFT);
        drawBox(c, 654, 4, 18, 18, 0x181D29, 0x2B3246, atlas, "btn_close");
        c.drawSprite("ico_close", 659, 9, PRIMARY);
        linearRule(c, atlas, 8, 29, 664, 0x202535);

        // --- 6-Class Selector Strip ---
        c.drawSprite(OathboundAssets.SPRITE_CARDS_ROW_IDLE, 8, OathboundAssets.CLASS_CARD_Y, 0xFFFFFF);
        c.drawSprite(OathboundAssets.frame(OathboundAssets.ANIM_CARD_ACTIVE, tick), 8 + selIdx * 112, OathboundAssets.CLASS_CARD_Y, pulse);
        c.drawSprite(OathboundAssets.frame(OathboundAssets.ANIM_CREST_AURA, tick), 8 + selIdx * 112 + 40, OathboundAssets.CLASS_CREST_CARD_Y, pulse);
        c.drawSprite(sel.crestSpriteId(), 8 + selIdx * 112 + 40, OathboundAssets.CLASS_CREST_CARD_Y, 0xFFFFFF);
        if (bound != null) {
            int bi = registry.indexOf(bound.id());
            c.drawSprite("ico_check", 8 + bi * 112 + 90, 44, POS);
        }
        for (int i = 0; i < Math.min(6, all.size()); i++) {
            ClassDefinition d = all.get(i); boolean isSel = i == selIdx;
            int cx = 60 + i * 112;
            c.drawText(d.name(), cx, 74, isSel ? PRIMARY : SECONDARY, isSel, true, Align.CENTER);
            c.drawMicro((isSel ? "▶ " : "") + d.roleLabel(), cx, 88, isSel ? d.accentRgb() : MUTED, true, Align.CENTER);
        }

        // --- Left Detail Surface ---
        c.drawSprite(OathboundAssets.SPRITE_PANEL_LEFT, 8, 114, 0xFFFFFF);
        c.drawSprite(OathboundAssets.frame(OathboundAssets.ANIM_CREST_AURA, tick), OathboundAssets.CLASS_CREST_DETAIL_X, OathboundAssets.CLASS_CREST_DETAIL_Y, pulse);
        c.drawSprite(sel.crestSpriteId(), OathboundAssets.CLASS_CREST_DETAIL_X, OathboundAssets.CLASS_CREST_DETAIL_Y, 0xFFFFFF);
        c.drawText(sel.name().toUpperCase(Locale.ROOT), 66, 125, PRIMARY, true, true, Align.LEFT);
        c.drawMicro(sel.subtitle().toUpperCase(Locale.ROOT) + " · " + sel.roleLabel(), 66, 137, accent, true, Align.LEFT);
        c.drawText(sel.tagline(), 66, 148, SECONDARY, false, true, Align.LEFT);
        c.drawMicro("ABILITIES & PERKS", 20, 175, CYAN, true, Align.LEFT);
        c.drawMicro("SHIFT+F TO CAST ACTIVE", 378, 175, MUTED, true, Align.RIGHT);
        c.drawSprite(OathboundAssets.frame(OathboundAssets.ANIM_STRIPE, tick), OathboundAssets.CLASS_STRIPE_X, OathboundAssets.CLASS_STRIPE_Y, pulse);

        int[] iconYs = {198, 245, 292}, nameYs = {194, 241, 288}, tagYs = {195, 242, 289}, lineYs = {208, 255, 302};
        for (int i = 0; i < Math.min(3, sel.abilities().size()); i++) {
            ClassDefinition.Ability ab = sel.abilities().get(i);
            c.drawSprite(ab.iconSpriteId(), 30, iconYs[i], 0xFFFFFF);
            c.drawText(ab.name(), 54, nameYs[i], PRIMARY, true, true, Align.LEFT);
            String tag = ab.kindTag() + " · " + ab.cooldownLabel();
            int tagCol = i == 0 ? accent : MUTED;
            c.drawMicro(tag, 368, tagYs[i], tagCol, true, Align.RIGHT);
            if (i == 0) {
                int sparkX = Math.max(244, 368 - DialogFonts.measureMicro(tag) - 11);
                c.drawSprite(OathboundAssets.frame(OathboundAssets.ANIM_SPARK, tick), sparkX, 194,
                    DialogAnimations.pulseColor(accent, 0xFFFFFF, tick, PULSE_PERIOD));
            }
            c.drawText(ab.cardLine(), 54, lineYs[i], SECONDARY, false, true, Align.LEFT);
        }

        // --- Right Inspector & CTA Surface ---
        c.drawSprite(s.compare ? OathboundAssets.SPRITE_PANEL_RIGHT_COMPARE : OathboundAssets.SPRITE_PANEL_RIGHT_OVERVIEW, 402, 114, 0xFFFFFF);
        drawBox(c, 414, 124, 118, 18, s.compare ? 0x181D29 : pulse, s.compare ? 0x2B3246 : 0xF5F5F5, atlas, s.compare ? "tab_idle" : "tab_active", s.compare ? 0xFFFFFF : pulse);
        c.drawMicro(s.compare ? "OVERVIEW" : "▶ OVERVIEW", 473, 130, s.compare ? MUTED : PRIMARY, true, Align.CENTER);
        drawBox(c, 540, 124, 118, 18, s.compare ? pulse : 0x181D29, s.compare ? 0xF5F5F5 : 0x2B3246, atlas, s.compare ? "tab_active" : "tab_idle", s.compare ? pulse : 0xFFFFFF);
        c.drawMicro(s.compare ? "▶ COMPARE" : "COMPARE", 599, 130, s.compare ? PRIMARY : MUTED, true, Align.CENTER);

        if (!s.compare) {
            String[] statNames = {"BUILDING", "GATHERING", "COMBAT", "SURVIVAL", "UTILITY"};
            int[] bars = sel.bars().asArray();
            for (int i = 0; i < 5; i++) {
                int y = 153 + i * 15;
                c.drawMicro(statNames[i], 416, y, MUTED, false, Align.LEFT);
                int tint = DialogAnimations.pulseColor(accent, secondary, tick + i * 2L, PULSE_PERIOD);
                c.drawBar(484, y - 1, bars[i], 10, tint);
                c.drawMicro(bars[i] + "/10", 656, y, bars[i] >= 8 ? PRIMARY : SECONDARY, false, Align.RIGHT);
            }
            c.drawMicro("STARTER GEAR", 416, 232, CYAN, true, Align.LEFT);
            c.drawMicro(ctx.kitClaimed() ? "CLAIMED" : "1ST PICK", 656, 232, ctx.kitClaimed() ? MUTED : POS, true, Align.RIGHT);
            int[] dotXs = {416, 542, 416, 542}, dotYs = {244, 244, 260, 260};
            int[] nameXs = {426, 552, 426, 552}, qtyXs = {530, 656, 530, 656}, qtyYs = {245, 245, 261, 261};
            for (int i = 0; i < Math.min(4, sel.starterKit().size()); i++) {
                int tint = DialogAnimations.pulseColor(accent, secondary, tick + i * 2L, PULSE_PERIOD);
                c.drawSprite("ico_dot", dotXs[i], dotYs[i], tint);
                String nm = DialogFonts.truncate(sel.starterKit().get(i).displayName(), 92, false);
                c.drawText(nm, nameXs[i], dotYs[i], SECONDARY, false, true, Align.LEFT);
                c.drawMicro("x" + sel.starterKit().get(i).amount(), qtyXs[i], qtyYs[i], MUTED, true, Align.RIGHT);
            }
        } else {
            c.drawMicro("STAT DELTA · " + (bound != null ? bound.shortTag() : "BASE") + " ▶ " + sel.shortTag(), 416, 150, CYAN, true, Align.LEFT);
            String[] rows = {"MAX HEALTH", "ATTACK DMG", "BASE ARMOR", "MOVE SPEED", "MINING SPD", "BLOCK REACH"};
            String[] units = {" HP", "", "", "%", "", " BLK"};
            ClassDefinition.StatBonuses cur = bound != null ? bound.bonuses() : ClassDefinition.StatBonuses.ZERO, tgt = sel.bonuses();
            double[] from = {cur.maxHealthDelta(), cur.attackDamageDelta(), cur.armorDelta(), cur.speedScalar() * 100.0, cur.miningEfficiency(), cur.blockReachDelta()};
            double[] to = {tgt.maxHealthDelta(), tgt.attackDamageDelta(), tgt.armorDelta(), tgt.speedScalar() * 100.0, tgt.miningEfficiency(), tgt.blockReachDelta()};
            for (int i = 0; i < 6; i++) {
                int y = 168 + i * 19;
                c.drawMicro(rows[i], 422, y, SECONDARY, true, Align.LEFT);
                double d = to[i] - from[i];
                int col = d > 0.01 ? POS : (d < -0.01 ? NEG : DIM);
                c.drawMicro(deltaText(d, units[i]), 650, y, col, true, Align.RIGHT);
            }
        }

        // CTA button with sweeping diagonal light-sheen
        String ctaAction;
        if (bound != null && bound.id().equals(sel.id())) {
            int boundCtaW = 8 + 4 + DialogFonts.measure("CURRENT CLASS", true);
            int boundCtaX = 414 + (244 - boundCtaW) / 2;
            drawBox(c, 414, 282, 244, 24, 0x181D29, 0x2B3246, atlas, "btn_cta_idle");
            c.drawSprite("ico_check", boundCtaX, 290, POS);
            c.drawText("CURRENT CLASS", boundCtaX + 12, 290, POS, true, true, Align.LEFT);
            ctaAction = "noop";
        } else if (ctx.cooldownSec() > 0) {
            drawBox(c, 414, 282, 244, 24, 0x181D29, 0x2B3246, atlas, "btn_cta_idle");
            c.drawText("COOLDOWN: " + formatCooldown(ctx.cooldownSec()), 536, 290, WARN, true, true, Align.CENTER);
            ctaAction = "oath:cooldown";
        } else if (s.armed) {
            int armedTint = DialogAnimations.pulseColor(0xD99B38, DialogTheme.ACCENT_GOLD_SOFT, tick, PULSE_PERIOD);
            c.drawSprite(OathboundAssets.frame(OathboundAssets.ANIM_CTA, tick), 414, 282, armedTint);
            c.drawText("CONFIRM " + sel.name().toUpperCase(Locale.ROOT) + "!", 536, 290, 0x0B0D12, true, false, Align.CENTER);
            ctaAction = "oath:confirm";
        } else {
            c.drawSprite(OathboundAssets.frame(OathboundAssets.ANIM_CTA, tick), 414, 282, pulse);
            c.drawText("SELECT " + sel.name().toUpperCase(Locale.ROOT), 536, 290, 0x0B0D12, true, false, Align.CENTER);
            ctaAction = "oath:arm";
        }
        c.drawMicro(Objects.toString(s.feedback, ""), 536, 314, s.feedbackRgb & 0xFFFFFF, true, Align.CENTER);

        // Hitboxes (namespaced ob_hit_skilltree + existing /class hitboxes)
        c.addHitbox(atlas.get("ob_hit_skilltree"), OathboundAssets.CLASS_SKILLTREE_BTN_X, OathboundAssets.CLASS_SKILLTREE_BTN_Y, "open:skilltree", null);
        c.addHitbox(atlas.get("hit_close"), 654, 4, "close", null);
        for (int i = 0; i < Math.min(6, all.size()); i++) {
            c.addHitbox(atlas.get("hit_card"), 8 + i * 112, 38, "select:" + all.get(i).id(), null);
        }
        c.addHitbox(atlas.get("hit_tab"), 414, 124, "right:overview", null);
        c.addHitbox(atlas.get("hit_tab"), 540, 124, "right:compare", null);
        c.addHitbox(atlas.get("hit_cta"), 414, 282, ctaAction, null);
        return c;
    }

    /** Alias matching the live-menu naming used by {@code OathboundPlugin}. */
    public PixelCanvas renderAnimatedCanvas(SpriteAtlas atlas, Session s, RenderContext ctx, long frameTick) {
        return renderCanvas(atlas, s, ctx, frameTick);
    }

    private static boolean drawIfPresent(PixelCanvas c, SpriteAtlas atlas, String id, int x, int y, int tint) {
        SpriteAtlas.Sprite sp = atlas.getOrNull(id);
        if (sp == null || !atlas.isBoundAtY(sp, y)) return false;
        c.drawSprite(sp, x, y, tint);
        return true;
    }

    private static void drawBox(PixelCanvas c, int x, int y, int w, int h, int fill, int border, SpriteAtlas atlas, String inlineId) {
        drawBox(c, x, y, w, h, fill, border, atlas, inlineId, 0xFFFFFF);
    }

    private static void drawBox(PixelCanvas c, int x, int y, int w, int h, int fill, int border, SpriteAtlas atlas, String inlineId, int spriteTint) {
        if (inlineId != null && drawIfPresent(c, atlas, inlineId, x, y, spriteTint)) return;
        int cols = Math.max(1, (w + 3) / 4), rows = Math.max(1, (h + 3) / 4);
        int[] outer = new int[cols * rows]; Arrays.fill(outer, border & 0xFFFFFF);
        c.drawTileGrid(x, y, cols, rows, 4, outer);
        if (cols > 2 && rows > 2) {
            int[] inner = new int[(cols - 2) * (rows - 2)]; Arrays.fill(inner, fill & 0xFFFFFF);
            c.drawTileGrid(x + 4, y + 4, cols - 2, rows - 2, 4, inner);
        }
    }

    private static void linearRule(PixelCanvas c, SpriteAtlas atlas, int x, int y, int w, int rgb) {
        if (drawIfPresent(c, atlas, "rule_header", x, y, 0xFFFFFF)) return;
        int cols = Math.max(1, w / 4);
        int[] row = new int[cols]; Arrays.fill(row, rgb);
        c.drawTileGrid(x, y, cols, 1, 4, row);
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
        btns.add(new FallbackButton(Component.text("SKILL TREE", TextColor.color(CYAN), TextDecoration.BOLD), 284,
            Component.text("Open your class skill tree"), "open:skilltree"));
        btns.add(alreadyBound ? new FallbackButton(Component.text("CURRENT CLASS", TextColor.color(POS), TextDecoration.BOLD), 284, null, "noop")
            : cd > 0 ? new FallbackButton(Component.text("COOLDOWN: " + formatCooldown(cd), TextColor.color(WARN), TextDecoration.BOLD), 284, null, "oath:cooldown")
            : new FallbackButton(Component.text((s.armed ? "CONFIRM " + sel.name().toUpperCase(Locale.ROOT) + "!" : "SELECT " + sel.name().toUpperCase(Locale.ROOT)),
                TextColor.color(s.armed ? WARN : CYAN), TextDecoration.BOLD), 284, null, s.armed ? "oath:confirm" : "oath:arm"));
        String title = (ctx != null && ctx.realmTitle() != null && !ctx.realmTitle().isBlank()) ? ctx.realmTitle() : "Oathbound - Choose Your SMP Class";
        return new FallbackModel(Component.text(title, TextColor.color(WARN), TextDecoration.BOLD), body, List.copyOf(btns));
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
