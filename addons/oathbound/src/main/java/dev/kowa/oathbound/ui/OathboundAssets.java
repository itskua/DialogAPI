package dev.kowa.oathbound.ui;

import dev.kowa.dialogapi.api.DialogEngine;
import dev.kowa.dialogapi.api.DialogTheme;
import dev.kowa.dialogapi.pack.SpriteAtlas;
import dev.kowa.oathbound.skilltree.SkillNode;
import dev.kowa.oathbound.skilltree.SkillTreeDefinition;
import dev.kowa.oathbound.skilltree.SkillTreeRegistry;

import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Locale;

/**
 * Central sprite registry, animation strip contract, and pixel-exact layout coordinates for
 * Oathbound's animated {@code /class} chooser and branching 6-class {@code /skilltree} constellation UI.
 *
 * <p>All standalone PNGs obey the Mojang &amp; Nexo {@code <= 256px} height limit (wide panels such as
 * {@code 664x28} and {@code 448x252} are automatically horizontally sliced into {@code <= 256px} glyph cells
 * by {@link SpriteAtlas}). All new {@code /class} animated assets are prefixed with {@code ob_anim_*} /
 * {@code ob_btn_skilltree*} and all {@code /skilltree} assets with {@code st_*}.
 */
public final class OathboundAssets {

    private OathboundAssets() {}

    // -------------------------------------------------------------------------
    // Shared Canvas, Animation, & Obsidian Palette Constants
    // -------------------------------------------------------------------------

    /** Full-screen DialogAPI canvas dimensions shared by {@code /class} and {@code /skilltree}. */
    public static final int CANVAS_WIDTH = 680;
    public static final int CANVAS_HEIGHT = 340;

    /** Standard frame count for all Oathbound 4-frame animated sprite strips ({@code <prefix>_0..3}). */
    public static final int ANIM_FRAMES = 4;

    /** Shared Oathbound obsidian UI palette (RGB), aligned with {@link DialogTheme}. */
    public static final int RGB_BG = DialogTheme.BG;
    public static final int RGB_PANEL = DialogTheme.SURFACE;
    public static final int RGB_RECESS = DialogTheme.SURFACE_RECESS;
    public static final int RGB_BORDER = DialogTheme.BORDER;
    public static final int RGB_TEXT_PRIMARY = DialogTheme.TEXT_PRIMARY;
    public static final int RGB_TEXT_SECONDARY = DialogTheme.TEXT_SECONDARY;
    public static final int RGB_TEXT_MUTED = DialogTheme.TEXT_MUTED;
    public static final int RGB_TEXT_DIM = DialogTheme.TEXT_DIM;
    public static final int RGB_POSITIVE = DialogTheme.ACCENT_GREEN;
    public static final int RGB_NEGATIVE = DialogTheme.ACCENT_RED;
    public static final int RGB_WARNING = DialogTheme.ACCENT_GOLD;
    public static final int RGB_ACCENT_CYAN = DialogTheme.ACCENT_CYAN;

    /** Canonical 6-class accent RGBs for tinting grayscale sprites &amp; animated strips. */
    public static final int ACCENT_BUILDER = 0xE8A855;
    public static final int ACCENT_MINER = 0x4CC9F0;
    public static final int ACCENT_FARMER = 0x52D17B;
    public static final int ACCENT_ARMORER = 0xE06C75;
    public static final int ACCENT_TRAPPER = 0xA77BFF;
    public static final int ACCENT_NORMAL = 0xC8D0E0;

    // -------------------------------------------------------------------------
    // Part A: Existing /class Assets + New /class Live Animation Strips
    // -------------------------------------------------------------------------

    public static final String SPRITE_CARDS_ROW_IDLE = "cards_row_idle";
    public static final String SPRITE_CARD_ACTIVE = "card_active";
    public static final String SPRITE_PANEL_LEFT = "panel_left";
    public static final String SPRITE_PANEL_RIGHT_OVERVIEW = "panel_right_overview";
    public static final String SPRITE_PANEL_RIGHT_COMPARE = "panel_right_compare";

    /** Tintable 4-frame active class card overlay ({@code 104x66}, bound at {@code y = 38}). */
    public static final String ANIM_CARD_ACTIVE = "ob_anim_card_active";
    /** Tintable 4-frame sweeping-gleam CTA button ({@code 244x24}, bound at {@code y = 282}). */
    public static final String ANIM_CTA = "ob_anim_cta";
    /** Tintable 4-frame ornate halo aura behind class crest ({@code 24x24} icon, transparent center; works at {@code y = 45} &amp; {@code 130}). */
    public static final String ANIM_CREST_AURA = "ob_anim_crest_aura";
    /** Tintable 4-frame twinkling 4-point star glint ({@code 8x8} icon; works at header {@code y = 9}, ability {@code y = 198}, and skilltree). */
    public static final String ANIM_SPARK = "ob_anim_spark";
    /** Tintable 4-frame vertical energy pulse bar for active ability card ({@code 8x27}, bound at {@code y = 193}). */
    public static final String ANIM_STRIPE = "ob_anim_stripe";
    /** Static obsidian header pill on {@code /class} to open {@code /skilltree} ({@code 96x18}, bound at {@code y = 4}). */
    public static final String BTN_SKILLTREE = "ob_btn_skilltree";
    /** Tintable 4-frame shimmering header pill on {@code /class} ({@code 96x18}, bound at {@code y = 4}). */
    public static final String ANIM_BTN_SKILLTREE = "ob_btn_skilltree_anim";

    /** Pixel-exact coordinates for animated overlays &amp; Skill Tree pill on {@code /class}. */
    public static final int CLASS_SKILLTREE_BTN_X = 392;
    public static final int CLASS_SKILLTREE_BTN_Y = 4;
    public static final int CLASS_SKILLTREE_BTN_W = 96;
    public static final int CLASS_SKILLTREE_BTN_H = 18;
    public static final int CLASS_CARD_Y = 38;
    public static final int CLASS_CARD_W = 104;
    public static final int CLASS_CARD_H = 66;
    public static final int CLASS_CREST_CARD_Y = 45;
    public static final int CLASS_CREST_DETAIL_X = 26;
    public static final int CLASS_CREST_DETAIL_Y = 130;
    public static final int CLASS_STRIPE_X = 22;
    public static final int CLASS_STRIPE_Y = 193;
    public static final int CLASS_STRIPE_W = 8;
    public static final int CLASS_STRIPE_H = 27;
    public static final int CLASS_CTA_X = 414;
    public static final int CLASS_CTA_Y = 282;
    public static final int CLASS_CTA_W = 244;
    public static final int CLASS_CTA_H = 24;

    // -------------------------------------------------------------------------
    // Part B: /skilltree Panels, Buttons, & Layout Coordinates (680x340)
    // -------------------------------------------------------------------------

    /** Top sculpted header bar ({@code 664x28} at {@code x = 8, y = 4}). */
    public static final String ST_HEADER = "st_header";
    /** 3-path specialization summary bar ({@code 664x32} at {@code x = 8, y = 36}). */
    public static final String ST_BRANCH_BAR = "st_branch_bar";
    /** Tintable active specialization bay overlay ({@code 212x28} at {@code x = 14 / 234 / 454, y = 38}). */
    public static final String ST_BRANCH_ACTIVE = "st_branch_active";
    /** Constellation graph obsidian canvas ({@code 448x252} at {@code x = 8, y = 74}). */
    public static final String ST_GRAPH_PANEL = "st_graph_panel";
    /** Right-hand node inspector surface ({@code 208x252} at {@code x = 464, y = 74}). */
    public static final String ST_INSPECTOR_PANEL = "st_inspector_panel";
    /** Skill-points header badge pill ({@code 116x18} at {@code x = 374, y = 9}). */
    public static final String ST_PILL_POINTS = "st_pill_points";
    /** Header action button for CLASS / RESPEC ({@code 70x18} at {@code x = 496 / 572, y = 9}). */
    public static final String ST_BTN_SM = "st_btn_sm";
    /** Muted/locked/unlocked inspector CTA button ({@code 184x24} at {@code x = 476, y = 286}). */
    public static final String ST_BTN_CTA_IDLE = "st_btn_cta_idle";
    /** Tintable 4-frame gleaming UNLOCK NODE CTA button ({@code 184x24} at {@code x = 476, y = 286}). */
    public static final String ST_BTN_CTA_ANIM = "st_btn_cta_anim";

    // Header layout coordinates
    public static final int ST_HEADER_X = 8;
    public static final int ST_HEADER_Y = 4;
    public static final int ST_HEADER_W = 664;
    public static final int ST_HEADER_H = 28;
    public static final int ST_HEADER_CREST_X = 13;
    public static final int ST_HEADER_CREST_Y = 6;
    public static final int ST_HEADER_TITLE_X = 48;
    public static final int ST_HEADER_TITLE_Y = 14;
    public static final int ST_POINTS_X = 374;
    public static final int ST_POINTS_Y = 9;
    public static final int ST_POINTS_W = 116;
    public static final int ST_POINTS_H = 18;
    public static final int ST_BTN_CLASS_X = 496;
    public static final int ST_BTN_RESPEC_X = 572;
    public static final int ST_BTN_SM_Y = 9;
    public static final int ST_BTN_SM_W = 70;
    public static final int ST_BTN_SM_H = 18;
    public static final int ST_BTN_CLOSE_X = 648;
    public static final int ST_BTN_CLOSE_Y = 9;
    public static final int ST_BTN_CLOSE_SIZE = 18;

    // 3-Path Branch Bar layout coordinates
    public static final int ST_BRANCH_BAR_X = 8;
    public static final int ST_BRANCH_BAR_Y = 36;
    public static final int ST_BRANCH_BAR_W = 664;
    public static final int ST_BRANCH_BAR_H = 32;
    public static final int ST_BRANCH_BAY_Y = 38;
    public static final int ST_BRANCH_BAY_W = 212;
    public static final int ST_BRANCH_BAY_H = 28;
    public static final int ST_BRANCH_BAY_0_X = 14;
    public static final int ST_BRANCH_BAY_1_X = 234;
    public static final int ST_BRANCH_BAY_2_X = 454;
    /** Offset from a branch bay's top-left to center a 16x16 skill icon inside its 20x20 socket (canvas y = 44). */
    public static final int ST_BRANCH_ICON_OFFSET_X = 7;
    public static final int ST_BRANCH_ICON_OFFSET_Y = 6;
    /** Branch progress bar pips inside each bay (6 pips of 24x4 spaced by 30px at canvas y = 56). */
    public static final int ST_BRANCH_PIP_OFFSET_X = 31;
    public static final int ST_BRANCH_PIP_Y = 56;
    public static final int ST_BRANCH_PIP_STEP = 30;
    public static final int ST_BRANCH_PIP_W = 24;

    // Constellation Graph Panel layout coordinates (448x252 at x=8, y=74)
    public static final int ST_GRAPH_X = 8;
    public static final int ST_GRAPH_Y = 74;
    public static final int ST_GRAPH_W = 448;
    public static final int ST_GRAPH_H = 252;
    public static final int ST_ICON_Y_MIN = 74;
    public static final int ST_ICON_Y_MAX = 326;
    public static final int ST_TIER_HEADER_Y = 82;
    /** Center X coordinates for the 5 constellation columns: ROOT, T1, T2, T3, KEYSTONE. */
    public static final int ST_TIER_0_CENTER_X = 56;
    public static final int ST_TIER_1_CENTER_X = 144;
    public static final int ST_TIER_2_CENTER_X = 232;
    public static final int ST_TIER_3_CENTER_X = 320;
    public static final int ST_TIER_4_CENTER_X = 408;
    /** Center Y coordinates for the 3 horizontal branch lanes: Lane A (top), Lane B (mid/root), Lane C (bottom). */
    public static final int ST_LANE_A_CENTER_Y = 132;
    public static final int ST_LANE_B_CENTER_Y = 207;
    public static final int ST_LANE_C_CENTER_Y = 282;
    /** Vertical offset (+/-) from lane center when a tier splits into upper &amp; lower sub-nodes (36px spacing). */
    public static final int ST_LANE_SPLIT_OFFSET_Y = 18;
    public static final int ST_NODE_SIZE = 24;
    public static final int ST_SKILL_ICON_SIZE = 16;
    public static final int ST_SKILL_ICON_OFFSET = 4;

    // Right Inspector Panel layout coordinates (208x252 at x=464, y=74)
    public static final int ST_INSPECTOR_X = 464;
    public static final int ST_INSPECTOR_Y = 74;
    public static final int ST_INSPECTOR_W = 208;
    public static final int ST_INSPECTOR_H = 252;
    public static final int ST_INSP_CREST_BOX_X = 476;
    public static final int ST_INSP_CREST_BOX_Y = 86;
    public static final int ST_INSP_CREST_BOX_SIZE = 36;
    public static final int ST_INSP_NODE_FRAME_X = 482;
    public static final int ST_INSP_NODE_FRAME_Y = 92;
    public static final int ST_INSP_NODE_ICON_X = 486;
    public static final int ST_INSP_NODE_ICON_Y = 96;
    public static final int ST_INSP_TITLE_X = 518;
    public static final int ST_INSP_TITLE_Y = 92;
    public static final int ST_INSP_SUBTITLE_Y = 106;
    public static final int ST_INSP_BADGE_X = 476;
    public static final int ST_INSP_BADGE_Y = 128;
    public static final int ST_INSP_BADGE_W = 184;
    public static final int ST_INSP_BADGE_H = 18;
    public static final int ST_INSP_EFFECT_X = 476;
    public static final int ST_INSP_EFFECT_Y = 156;
    public static final int ST_INSP_EFFECT_W = 184;
    public static final int ST_INSP_EFFECT_H = 76;
    public static final int ST_INSP_PREREQ_X = 476;
    public static final int ST_INSP_PREREQ_Y = 237;
    public static final int ST_INSP_PREREQ_W = 184;
    public static final int ST_INSP_PREREQ_H = 44;
    public static final int ST_INSP_CTA_X = 476;
    public static final int ST_INSP_CTA_Y = 286;
    public static final int ST_INSP_CTA_W = 184;
    public static final int ST_INSP_CTA_H = 24;
    public static final int ST_INSP_FEEDBACK_X = 568;
    public static final int ST_INSP_FEEDBACK_Y = 315;
    public static final int ST_INSP_FEEDBACK_W = 184;

    // -------------------------------------------------------------------------
    // Part B: 24x24 Skill Node & Keystone Frames (usable at any Y in 74..326)
    // -------------------------------------------------------------------------

    public static final String ST_NODE_LOCKED = "st_node_locked";
    public static final String ST_NODE_BLOCKED = "st_node_blocked";
    public static final String ST_KEYSTONE_LOCKED = "st_keystone_locked";
    public static final String ST_KEYSTONE_BLOCKED = "st_keystone_blocked";

    /** Tintable 4-frame softly pulsing octagon frame for unlockable nodes ({@code st_node_avail_anim_0..3}). */
    public static final String ST_NODE_AVAIL_ANIM = "st_node_avail_anim";
    /** Tintable 4-frame glowing energized octagon with orbiting shimmer ({@code st_node_unlocked_anim_0..3}). */
    public static final String ST_NODE_UNLOCKED_ANIM = "st_node_unlocked_anim";
    /** Tintable 4-frame transparent-center selection corner brackets ({@code st_node_selected_anim_0..3}). */
    public static final String ST_NODE_SELECTED_ANIM = "st_node_selected_anim";
    /** Tintable 4-frame pulsing crowned keystone frame for unlockable keystones ({@code st_keystone_avail_anim_0..3}). */
    public static final String ST_KEYSTONE_AVAIL_ANIM = "st_keystone_avail_anim";
    /** Tintable 4-frame radiant animated keystone frame ({@code st_keystone_unlocked_anim_0..3}). */
    public static final String ST_KEYSTONE_UNLOCKED_ANIM = "st_keystone_unlocked_anim";

    // -------------------------------------------------------------------------
    // Part B: 8x8 Micro UI Icons & Animated Connector Beads
    // -------------------------------------------------------------------------

    /** Crisp white/silver tintable 8x8 UI micro icons. */
    public static final String ST_ICO_LOCK = "st_ico_lock";
    public static final String ST_ICO_CHECK = "st_ico_check";
    public static final String ST_ICO_STAR = "st_ico_star";
    public static final String ST_ICO_CROWN = "st_ico_crown";
    public static final String ST_ICO_RESPEC = "st_ico_respec";
    public static final String ST_ICO_TREE = "st_ico_tree";
    public static final String ST_ICO_ARROW = "st_ico_arrow";
    public static final String ST_ICO_BLOCKED = "st_ico_blocked";
    /** Static 8x8 constellation connector beads (tintable grayscale). */
    public static final String ST_LINK_LOCKED = "st_link_locked";
    public static final String ST_LINK_AVAIL = "st_link_avail";
    public static final String ST_LINK_BLOCKED = "st_link_blocked";
    /** Tintable 4-frame flowing energy pulse bead ({@code st_link_active_anim_0..3}). */
    public static final String ST_LINK_ACTIVE_ANIM = "st_link_active_anim";

    // -------------------------------------------------------------------------
    // Part B: 36 Hand-Crafted 16x16 Class Skill Icons (6 per class)
    // -------------------------------------------------------------------------

    // Builder (6)
    public static final String ST_ICO_B_CORE = "st_ico_b_core";
    public static final String ST_ICO_B_SKY = "st_ico_b_sky";
    public static final String ST_ICO_B_MASON = "st_ico_b_mason";
    public static final String ST_ICO_B_FORT = "st_ico_b_fort";
    public static final String ST_ICO_B_REACH = "st_ico_b_reach";
    public static final String ST_ICO_B_CROWN = "st_ico_b_crown";

    // Miner (6)
    public static final String ST_ICO_M_CORE = "st_ico_m_core";
    public static final String ST_ICO_M_VEIN = "st_ico_m_vein";
    public static final String ST_ICO_M_DEEP = "st_ico_m_deep";
    public static final String ST_ICO_M_GEO = "st_ico_m_geo";
    public static final String ST_ICO_M_BLAST = "st_ico_m_blast";
    public static final String ST_ICO_M_CROWN = "st_ico_m_crown";

    // Farmer (6)
    public static final String ST_ICO_F_CORE = "st_ico_f_core";
    public static final String ST_ICO_F_BLOOM = "st_ico_f_bloom";
    public static final String ST_ICO_F_HARVEST = "st_ico_f_harvest";
    public static final String ST_ICO_F_SHEPHERD = "st_ico_f_shepherd";
    public static final String ST_ICO_F_RAIN = "st_ico_f_rain";
    public static final String ST_ICO_F_CROWN = "st_ico_f_crown";

    // Armorer (6)
    public static final String ST_ICO_A_CORE = "st_ico_a_core";
    public static final String ST_ICO_A_JUGG = "st_ico_a_jugg";
    public static final String ST_ICO_A_SMITH = "st_ico_a_smith";
    public static final String ST_ICO_A_SENT = "st_ico_a_sent";
    public static final String ST_ICO_A_HEART = "st_ico_a_heart";
    public static final String ST_ICO_A_CROWN = "st_ico_a_crown";

    // Trapper (6)
    public static final String ST_ICO_T_CORE = "st_ico_t_core";
    public static final String ST_ICO_T_SHADOW = "st_ico_t_shadow";
    public static final String ST_ICO_T_TINKER = "st_ico_t_tinker";
    public static final String ST_ICO_T_SABO = "st_ico_t_sabo";
    public static final String ST_ICO_T_WEB = "st_ico_t_web";
    public static final String ST_ICO_T_CROWN = "st_ico_t_crown";

    // Normal (6)
    public static final String ST_ICO_N_CORE = "st_ico_n_core";
    public static final String ST_ICO_N_PATH = "st_ico_n_path";
    public static final String ST_ICO_N_SCHOLAR = "st_ico_n_scholar";
    public static final String ST_ICO_N_SURV = "st_ico_n_surv";
    public static final String ST_ICO_N_LUCK = "st_ico_n_luck";
    public static final String ST_ICO_N_CROWN = "st_ico_n_crown";

    public static final List<String> BUILDER_SKILL_ICONS = List.of(
        ST_ICO_B_CORE, ST_ICO_B_SKY, ST_ICO_B_MASON, ST_ICO_B_FORT, ST_ICO_B_REACH, ST_ICO_B_CROWN);
    public static final List<String> MINER_SKILL_ICONS = List.of(
        ST_ICO_M_CORE, ST_ICO_M_VEIN, ST_ICO_M_DEEP, ST_ICO_M_GEO, ST_ICO_M_BLAST, ST_ICO_M_CROWN);
    public static final List<String> FARMER_SKILL_ICONS = List.of(
        ST_ICO_F_CORE, ST_ICO_F_BLOOM, ST_ICO_F_HARVEST, ST_ICO_F_SHEPHERD, ST_ICO_F_RAIN, ST_ICO_F_CROWN);
    public static final List<String> ARMORER_SKILL_ICONS = List.of(
        ST_ICO_A_CORE, ST_ICO_A_JUGG, ST_ICO_A_SMITH, ST_ICO_A_SENT, ST_ICO_A_HEART, ST_ICO_A_CROWN);
    public static final List<String> TRAPPER_SKILL_ICONS = List.of(
        ST_ICO_T_CORE, ST_ICO_T_SHADOW, ST_ICO_T_TINKER, ST_ICO_T_SABO, ST_ICO_T_WEB, ST_ICO_T_CROWN);
    public static final List<String> NORMAL_SKILL_ICONS = List.of(
        ST_ICO_N_CORE, ST_ICO_N_PATH, ST_ICO_N_SCHOLAR, ST_ICO_N_SURV, ST_ICO_N_LUCK, ST_ICO_N_CROWN);

    public static final List<String> ALL_SKILL_ICONS = List.of(
        ST_ICO_B_CORE, ST_ICO_B_SKY, ST_ICO_B_MASON, ST_ICO_B_FORT, ST_ICO_B_REACH, ST_ICO_B_CROWN,
        ST_ICO_M_CORE, ST_ICO_M_VEIN, ST_ICO_M_DEEP, ST_ICO_M_GEO, ST_ICO_M_BLAST, ST_ICO_M_CROWN,
        ST_ICO_F_CORE, ST_ICO_F_BLOOM, ST_ICO_F_HARVEST, ST_ICO_F_SHEPHERD, ST_ICO_F_RAIN, ST_ICO_F_CROWN,
        ST_ICO_A_CORE, ST_ICO_A_JUGG, ST_ICO_A_SMITH, ST_ICO_A_SENT, ST_ICO_A_HEART, ST_ICO_A_CROWN,
        ST_ICO_T_CORE, ST_ICO_T_SHADOW, ST_ICO_T_TINKER, ST_ICO_T_SABO, ST_ICO_T_WEB, ST_ICO_T_CROWN,
        ST_ICO_N_CORE, ST_ICO_N_PATH, ST_ICO_N_SCHOLAR, ST_ICO_N_SURV, ST_ICO_N_LUCK, ST_ICO_N_CROWN
    );

    public static final List<String> ST_MICRO_ICONS = List.of(
        ST_ICO_LOCK, ST_ICO_CHECK, ST_ICO_STAR, ST_ICO_CROWN, ST_ICO_RESPEC,
        ST_ICO_TREE, ST_ICO_ARROW, ST_ICO_BLOCKED, ST_LINK_LOCKED, ST_LINK_AVAIL, ST_LINK_BLOCKED
    );

    public static final List<String> ST_STATIC_NODE_FRAMES = List.of(
        ST_NODE_LOCKED, ST_NODE_BLOCKED, ST_KEYSTONE_LOCKED, ST_KEYSTONE_BLOCKED
    );

    private static final int[] BRANCH_BAY_XS = {ST_BRANCH_BAY_0_X, ST_BRANCH_BAY_1_X, ST_BRANCH_BAY_2_X};
    private static final int[] TIER_CENTER_XS = {
        ST_TIER_0_CENTER_X, ST_TIER_1_CENTER_X, ST_TIER_2_CENTER_X, ST_TIER_3_CENTER_X, ST_TIER_4_CENTER_X
    };
    private static final int[] LANE_CENTER_YS = {ST_LANE_A_CENTER_Y, ST_LANE_B_CENTER_Y, ST_LANE_C_CENTER_Y};

    // -------------------------------------------------------------------------
    // Helper Accessors
    // -------------------------------------------------------------------------

    /** Returns the sprite ID for frame {@code index % ANIM_FRAMES} of an animated strip prefix. */
    public static String frame(String prefix, long index) {
        return prefix + "_" + Math.floorMod(index, ANIM_FRAMES);
    }

    /** Returns all 4 frame sprite IDs ({@code <prefix>_0..3}) in order. */
    public static List<String> frames(String prefix) {
        return List.of(prefix + "_0", prefix + "_1", prefix + "_2", prefix + "_3");
    }

    /** Returns the top-left X coordinate for branch specialization bay {@code 0..2}. */
    public static int branchBayX(int branchIndex) {
        return BRANCH_BAY_XS[Math.clamp(branchIndex, 0, BRANCH_BAY_XS.length - 1)];
    }

    /** Returns the center X coordinate for constellation tier column {@code 0..4} (ROOT..KEYSTONE). */
    public static int tierCenterX(int tierIndex) {
        return TIER_CENTER_XS[Math.clamp(tierIndex, 0, TIER_CENTER_XS.length - 1)];
    }

    /** Returns the center Y coordinate for constellation branch lane {@code 0..2} (A/B/C). */
    public static int laneCenterY(int laneIndex) {
        return LANE_CENTER_YS[Math.clamp(laneIndex, 0, LANE_CENTER_YS.length - 1)];
    }

    /** Returns the 6 dedicated 16x16 skill icon sprite IDs for the given class ID. */
    public static List<String> skillIconsForClass(String classId) {
        if (classId == null) return NORMAL_SKILL_ICONS;
        return switch (classId.toLowerCase(Locale.ROOT)) {
            case "builder" -> BUILDER_SKILL_ICONS;
            case "miner" -> MINER_SKILL_ICONS;
            case "farmer" -> FARMER_SKILL_ICONS;
            case "armorer" -> ARMORER_SKILL_ICONS;
            case "trapper" -> TRAPPER_SKILL_ICONS;
            default -> NORMAL_SKILL_ICONS;
        };
    }

    // -------------------------------------------------------------------------
    // Unified Asset Registration (called automatically by OathboundMenu.registerAssets)
    // -------------------------------------------------------------------------

    /**
     * Registers all Oathbound assets into DialogAPI's unified resource pack atlas:
     * existing {@code /class} assets, new {@code ob_anim_*} live animation strips &amp; Skill Tree pill,
     * and the complete {@code st_*} {@code /skilltree} panel, node frame, micro icon, and 36-icon skill suite.
     */
    public static void registerAll(DialogEngine.AssetRegistrar reg) {
        Class<?> anchor = OathboundAssets.class;
        SpriteAtlas atlas = reg.atlas();

        // 1. Existing /class icons & standalone panels (100% backward compatible)
        reg.iconSheet(anchor, "/assets/crests.png", 24, 24,
                "crest_builder", "crest_miner", "crest_farmer", "crest_armorer", "crest_trapper", "crest_normal")
            .iconSheet(anchor, "/assets/perks.png", 16, 16,
                "perk_builder_active", "perk_miner_active", "perk_farmer_active", "perk_armorer_active", "perk_trapper_active", "perk_normal_active",
                "perk_builder_passive", "perk_miner_passive", "perk_farmer_passive", "perk_armorer_passive", "perk_trapper_passive", "perk_normal_passive",
                "perk_builder_smp", "perk_miner_smp", "perk_farmer_smp", "perk_armorer_smp", "perk_trapper_smp", "perk_normal_smp")
            .standalonePng(anchor, "/assets/cards_row_idle.png", SPRITE_CARDS_ROW_IDLE, CLASS_CARD_Y)
            .standalonePng(anchor, "/assets/card_active.png", SPRITE_CARD_ACTIVE, CLASS_CARD_Y)
            .standalonePng(anchor, "/assets/panel_left.png", SPRITE_PANEL_LEFT, 114)
            .standalonePng(anchor, "/assets/panel_right_overview.png", SPRITE_PANEL_RIGHT_OVERVIEW, 114)
            .standalonePng(anchor, "/assets/panel_right_compare.png", SPRITE_PANEL_RIGHT_COMPARE, 114);

        // 2. Part A: /class Live Animation Strips & Skill Tree Header Pill
        reg.animatedStrip(ANIM_CARD_ACTIVE, anchor, "/assets/ob_anim_card_active.png", CLASS_CARD_W, CLASS_CARD_H)
            .animatedStrip(ANIM_CTA, anchor, "/assets/ob_anim_cta.png", CLASS_CTA_W, CLASS_CTA_H)
            .animatedStrip(ANIM_CREST_AURA, anchor, "/assets/ob_anim_crest_aura.png", 24, 24)
            .animatedStrip(ANIM_SPARK, anchor, "/assets/ob_anim_spark.png", 8, 8)
            .animatedStrip(ANIM_STRIPE, anchor, "/assets/ob_anim_stripe.png", CLASS_STRIPE_W, CLASS_STRIPE_H)
            .standalonePng(anchor, "/assets/ob_btn_skilltree.png", BTN_SKILLTREE, CLASS_SKILLTREE_BTN_Y)
            .animatedStrip(ANIM_BTN_SKILLTREE, anchor, "/assets/ob_btn_skilltree_anim.png", CLASS_SKILLTREE_BTN_W, CLASS_SKILLTREE_BTN_H);

        // Explicit Y bindings for every standalone /class animated strip
        bindStripAtY(atlas, ANIM_CARD_ACTIVE, ANIM_FRAMES, CLASS_CARD_Y);
        bindStripAtY(atlas, ANIM_CTA, ANIM_FRAMES, CLASS_CTA_Y);
        bindStripAtY(atlas, ANIM_STRIPE, ANIM_FRAMES, CLASS_STRIPE_Y);
        bindStripAtY(atlas, ANIM_BTN_SKILLTREE, ANIM_FRAMES, CLASS_SKILLTREE_BTN_Y);

        // 3. Part B: /skilltree Sculpted Obsidian Panels & Buttons (all heights <= 252px <= 256px)
        reg.standalonePng(anchor, "/assets/skilltree/st_header.png", ST_HEADER, ST_HEADER_Y)
            .standalonePng(anchor, "/assets/skilltree/st_branch_bar.png", ST_BRANCH_BAR, ST_BRANCH_BAR_Y)
            .standalonePng(anchor, "/assets/skilltree/st_branch_active.png", ST_BRANCH_ACTIVE, ST_BRANCH_BAY_Y)
            .standalonePng(anchor, "/assets/skilltree/st_graph_panel.png", ST_GRAPH_PANEL, ST_GRAPH_Y)
            .standalonePng(anchor, "/assets/skilltree/st_inspector_panel.png", ST_INSPECTOR_PANEL, ST_INSPECTOR_Y)
            .standalonePng(anchor, "/assets/skilltree/st_pill_points.png", ST_PILL_POINTS, ST_POINTS_Y)
            .standalonePng(anchor, "/assets/skilltree/st_btn_sm.png", ST_BTN_SM, ST_BTN_SM_Y)
            .standalonePng(anchor, "/assets/skilltree/st_btn_cta_idle.png", ST_BTN_CTA_IDLE, ST_INSP_CTA_Y)
            .animatedStrip(ST_BTN_CTA_ANIM, anchor, "/assets/skilltree/st_btn_cta_anim.png", ST_INSP_CTA_W, ST_INSP_CTA_H);

        // Explicit Y binding for /skilltree animated CTA strip
        bindStripAtY(atlas, ST_BTN_CTA_ANIM, ANIM_FRAMES, ST_INSP_CTA_Y);

        // 4. Part B: /skilltree 24x24 Node & Keystone Frames (static + 4-frame animated strips)
        reg.iconSheet(anchor, "/assets/skilltree/st_node_frames.png", 24, 24,
                ST_NODE_LOCKED, ST_NODE_BLOCKED, ST_KEYSTONE_LOCKED, ST_KEYSTONE_BLOCKED)
            .animatedStrip(ST_NODE_AVAIL_ANIM, anchor, "/assets/skilltree/st_node_avail_anim.png", 24, 24)
            .animatedStrip(ST_NODE_UNLOCKED_ANIM, anchor, "/assets/skilltree/st_node_unlocked_anim.png", 24, 24)
            .animatedStrip(ST_NODE_SELECTED_ANIM, anchor, "/assets/skilltree/st_node_selected_anim.png", 24, 24)
            .animatedStrip(ST_KEYSTONE_AVAIL_ANIM, anchor, "/assets/skilltree/st_keystone_avail_anim.png", 24, 24)
            .animatedStrip(ST_KEYSTONE_UNLOCKED_ANIM, anchor, "/assets/skilltree/st_keystone_unlocked_anim.png", 24, 24);

        // 5. Part B: /skilltree 8x8 Micro Icons & Flowing Connector Pulse Bead
        reg.iconSheet(anchor, "/assets/skilltree/st_micro_icons.png", 8, 8,
                ST_MICRO_ICONS.toArray(String[]::new))
            .animatedStrip(ST_LINK_ACTIVE_ANIM, anchor, "/assets/skilltree/st_link_active_anim.png", 8, 8);

        // 6. Part B: 36 Hand-Crafted 16x16 Class Skill Icons (6 classes x 6 icons)
        reg.iconSheet(anchor, "/assets/skilltree/st_skills.png", 16, 16,
            ALL_SKILL_ICONS.toArray(String[]::new));

        // 7. Legacy /class outline hitboxes (idempotent with oathbound.yml) + dedicated namespaced hitboxes
        reg.hitbox("hit_close", 18, 18, 4)
            .hitbox("hit_card", CLASS_CARD_W, CLASS_CARD_H, CLASS_CARD_Y)
            .hitbox("hit_tab", 118, 18, 124)
            .hitbox("hit_cta", CLASS_CTA_W, CLASS_CTA_H, CLASS_CTA_Y)
            .hitbox("ob_hit_skilltree", CLASS_SKILLTREE_BTN_W, CLASS_SKILLTREE_BTN_H, CLASS_SKILLTREE_BTN_Y)
            .hitbox("st_hit_class", ST_BTN_SM_W, ST_BTN_SM_H, ST_BTN_SM_Y)
            .hitbox("st_hit_respec", ST_BTN_SM_W, ST_BTN_SM_H, ST_BTN_SM_Y)
            .hitbox("st_hit_close", ST_BTN_CLOSE_SIZE, ST_BTN_CLOSE_SIZE, ST_BTN_CLOSE_Y)
            .hitbox("st_hit_branch_0", ST_BRANCH_BAY_W, ST_BRANCH_BAY_H, ST_BRANCH_BAY_Y)
            .hitbox("st_hit_branch_1", ST_BRANCH_BAY_W, ST_BRANCH_BAY_H, ST_BRANCH_BAY_Y)
            .hitbox("st_hit_branch_2", ST_BRANCH_BAY_W, ST_BRANCH_BAY_H, ST_BRANCH_BAY_Y)
            .hitbox("st_hit_cta", ST_INSP_CTA_W, ST_INSP_CTA_H, ST_INSP_CTA_Y)
            .bars(152, 167, 182, 197, 212);

        // 24x24 transparent clickable hitbox glyphs for every skill-tree node (packed into the shared 24px sheet,
        // so they add zero standalone PNG files while remaining pre-registered under st_hit_node_<id>).
        BufferedImage nodeHit = new BufferedImage(ST_NODE_SIZE, ST_NODE_SIZE, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < ST_NODE_SIZE; y++) for (int x = 0; x < ST_NODE_SIZE; x++) nodeHit.setRGB(x, y, 0x01FFFFFF);
        SkillTreeRegistry treeRegistry = SkillTreeRegistry.defaultRegistry();
        for (SkillTreeDefinition def : treeRegistry.all()) {
            for (SkillNode node : def.nodes()) reg.icon("st_hit_node_" + node.id(), nodeHit);
        }

        // 8. Icon Y bindings covering /class chrome, /skilltree header, branch pips (57) & full 74..326 viewport
        reg.iconYs(4, 6, 8, 9, 10, 12, 14, 16, 18, 22, 29, 44, 45, 48, 56, 57, 130, 198, 245, 292, 244, 260, 290)
            .iconYRange(ST_ICON_Y_MIN, ST_ICON_Y_MAX);
    }

    private static void bindStripAtY(SpriteAtlas atlas, String prefix, int count, int... ys) {
        for (int i = 0; i < count; i++) {
            String id = prefix + "_" + i;
            for (int y : ys) atlas.bindSpriteY(id, y);
        }
    }
}
