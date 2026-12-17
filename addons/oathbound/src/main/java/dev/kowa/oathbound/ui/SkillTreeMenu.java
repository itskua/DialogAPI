package dev.kowa.oathbound.ui;

import dev.kowa.dialogapi.animation.DialogAnimations;
import dev.kowa.dialogapi.api.DialogEngine;
import dev.kowa.dialogapi.api.DialogTheme;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.canvas.PixelCanvas.Align;
import dev.kowa.dialogapi.pack.DialogFonts;
import dev.kowa.dialogapi.pack.SpriteAtlas;
import dev.kowa.oathbound.skilltree.SkillBranch;
import dev.kowa.oathbound.skilltree.SkillNode;
import dev.kowa.oathbound.skilltree.SkillTreeDefinition;
import dev.kowa.oathbound.skilltree.SkillTreeEngine;
import dev.kowa.oathbound.skilltree.SkillTreeEngine.NodeState;
import dev.kowa.oathbound.skilltree.SkillTreeRegistry;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.*;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.*;

import java.util.*;

/** Animated 680x340 constellation Skill Tree UI for all six Oathbound classes. */
public final class SkillTreeMenu {

    public static final String MENU_ID = "skilltree";
    public static final String DEFAULT_FEEDBACK = "CLICK A NODE TO INSPECT";
    private static final int PULSE_PERIOD = 16;
    private static final int PRIMARY = DialogTheme.TEXT_PRIMARY, SECONDARY = DialogTheme.TEXT_SECONDARY,
        MUTED = DialogTheme.TEXT_MUTED, DIM = DialogTheme.TEXT_DIM, POS = DialogTheme.ACCENT_GREEN,
        NEG = DialogTheme.ACCENT_RED, WARN = DialogTheme.ACCENT_GOLD, CYAN = DialogTheme.ACCENT_CYAN,
        CYAN_SOFT = DialogTheme.ACCENT_CYAN_SOFT, GREEN_SOFT = DialogTheme.ACCENT_GREEN_SOFT,
        GOLD_SOFT = DialogTheme.ACCENT_GOLD_SOFT, BLOCKED_ICON = DialogTheme.ACCENT_RED_MUTED,
        BLOCKED_LINK = DialogTheme.ACCENT_RED, LOCKED_LINK = 0x5A6582;

    public static final class Session {
        public String selectedNodeId;
        public boolean respecArmed;
        public String feedback = DEFAULT_FEEDBACK;
        public int feedbackRgb = MUTED;

        public Session() {}
        public Session(String selectedNodeId) { this.selectedNodeId = selectedNodeId; }

        public void selectNode(SkillTreeDefinition def, String nodeId) {
            SkillNode node = def == null ? null : def.getNode(nodeId);
            if (node == null) return;
            selectedNodeId = node.id();
            respecArmed = false;
            feedback = "INSPECTING " + node.name().toUpperCase(Locale.ROOT);
            feedbackRgb = def.accentRgb();
        }
        public void customFeedback(String msg, int rgb) { feedback = msg == null ? "" : msg; feedbackRgb = rgb & 0xFFFFFF; }
        public void armRespec() { respecArmed = true; }
        public void clearRespecArm() { respecArmed = false; }
    }

    public record RenderContext(String classId, Set<String> unlocked, int earnedPoints, long frameTick) {
        public RenderContext {
            unlocked = unlocked == null ? Set.of() : Set.copyOf(unlocked);
        }
    }

    private final SkillTreeRegistry registry;

    public SkillTreeMenu(SkillTreeRegistry registry) {
        this.registry = registry == null ? new SkillTreeRegistry() : registry;
    }

    public SkillTreeRegistry registry() { return registry; }

    public static void registerAssets(DialogEngine.AssetRegistrar reg) {
        OathboundAssets.registerAll(reg);
    }

    public Session newSession(String classId) {
        SkillTreeDefinition def = registry.get(classId);
        Session s = new Session();
        if (def != null) {
            SkillNode root = def.root();
            String start = root != null ? root.id() : (def.nodes().isEmpty() ? null : def.nodes().getFirst().id());
            s.selectedNodeId = start;
            if (root != null) s.feedback = "INSPECTING " + root.name().toUpperCase(Locale.ROOT);
        }
        return s;
    }

    public void selectBranchNode(SkillTreeDefinition def, Session s, Set<String> unlocked, int earnedPoints, int branchIndex) {
        if (def == null || s == null) return;
        List<SkillNode> nodes = def.branchNodes(branchIndex);
        if (nodes.isEmpty()) return;
        SkillNode pick = null;
        for (SkillNode n : nodes) {
            if (SkillTreeEngine.state(def, unlocked, earnedPoints, n.id()) == NodeState.AVAILABLE) { pick = n; break; }
        }
        if (pick == null) {
            for (SkillNode n : nodes) if (n.tier() == 4 || n.keystone()) { pick = n; break; }
        }
        if (pick == null) pick = nodes.get(nodes.size() - 1);
        s.selectedNodeId = pick.id();
        s.respecArmed = false;
        SkillBranch b = def.branch(branchIndex);
        String bn = b != null ? b.name().toUpperCase(Locale.ROOT) : ("BRANCH " + branchIndex);
        s.feedback = "INSPECTING " + bn + " · " + pick.name().toUpperCase(Locale.ROOT);
        s.feedbackRgb = def.accentRgb();
    }

    public PixelCanvas renderCanvas(SpriteAtlas atlas, String classId, Session s, Set<String> unlocked, int earnedPoints, long frameTick) {
        SkillTreeDefinition def = registry.get(classId);
        if (def == null) throw new IllegalArgumentException("Unknown skill tree class: " + classId);
        return renderCanvas(atlas, def, s, unlocked, earnedPoints, frameTick);
    }

    public PixelCanvas renderCanvas(SpriteAtlas atlas, SkillTreeDefinition def, Session s, Set<String> unlocked, int earnedPoints) {
        return renderCanvas(atlas, def, s, unlocked, earnedPoints, 0L);
    }

    public PixelCanvas renderCanvas(SpriteAtlas atlas, SkillTreeDefinition def, Session s, Set<String> unlocked,
                                    int earnedPoints, long frameTick) {
        long tick = Math.max(0L, frameTick);
        if (s == null) s = new Session(def.rootId());
        Set<String> eff = SkillTreeEngine.effectiveUnlocked(def, unlocked);
        int earned = Math.max(0, earnedPoints);
        int spent = SkillTreeEngine.spentPoints(def, eff);
        int avail = Math.max(0, earned - spent);
        int accent = def.accentRgb();
        PixelCanvas c = new PixelCanvas(atlas, OathboundAssets.CANVAS_WIDTH, OathboundAssets.CANVAS_HEIGHT);

        // --- Header (y 4..30) ---
        c.drawSprite(OathboundAssets.ST_HEADER, OathboundAssets.ST_HEADER_X, OathboundAssets.ST_HEADER_Y, 0xFFFFFF);
        c.drawSprite(def.crestSpriteId(), OathboundAssets.ST_HEADER_CREST_X, OathboundAssets.ST_HEADER_CREST_Y, 0xFFFFFF);
        c.drawText(def.displayName().toUpperCase(Locale.ROOT) + " SKILL TREE", OathboundAssets.ST_HEADER_TITLE_X, OathboundAssets.ST_HEADER_TITLE_Y, PRIMARY, true, true, Align.LEFT);
        c.drawSprite(OathboundAssets.ST_PILL_POINTS, OathboundAssets.ST_POINTS_X, OathboundAssets.ST_POINTS_Y, 0xFFFFFF);
        String ptsText = "POINTS: " + avail + "/" + earned;
        int ptsW = 8 + 4 + DialogFonts.measureMicro(ptsText);
        int ptsStartX = OathboundAssets.ST_POINTS_X + (OathboundAssets.ST_POINTS_W - ptsW) / 2;
        int ptsCol = avail > 0 ? POS : MUTED;
        int ptsSparkCol = avail > 0 ? DialogAnimations.pulseColor(POS, 0xFFFFFF, tick, PULSE_PERIOD) : MUTED;
        c.drawSprite(OathboundAssets.frame(OathboundAssets.ANIM_SPARK, tick), ptsStartX, 14, ptsSparkCol);
        c.drawMicro(ptsText, ptsStartX + 12, 15, ptsCol, true, Align.LEFT);
        c.drawSprite(OathboundAssets.ST_BTN_SM, OathboundAssets.ST_BTN_CLASS_X, OathboundAssets.ST_BTN_SM_Y, 0xFFFFFF);
        c.drawMicro("◀ CLASS", OathboundAssets.ST_BTN_CLASS_X + OathboundAssets.ST_BTN_SM_W / 2, 15, CYAN, true, Align.CENTER);
        c.drawSprite(OathboundAssets.ST_BTN_SM, OathboundAssets.ST_BTN_RESPEC_X, OathboundAssets.ST_BTN_SM_Y, 0xFFFFFF);
        String respecLabel = s.respecArmed ? "CONFIRM!" : "RESPEC";
        int respecW = 8 + 3 + DialogFonts.measureMicro(respecLabel);
        int respecStartX = OathboundAssets.ST_BTN_RESPEC_X + (OathboundAssets.ST_BTN_SM_W - respecW) / 2;
        int respecIconCol = s.respecArmed ? DialogAnimations.pulseColor(WARN, NEG, tick, PULSE_PERIOD) : NEG;
        c.drawSprite(OathboundAssets.ST_ICO_RESPEC, respecStartX, 14, respecIconCol);
        c.drawMicro(respecLabel, respecStartX + 11, 15, s.respecArmed ? WARN : NEG, true, Align.LEFT);
        c.drawSprite("ico_close", 653, 14, PRIMARY);

        // --- 3-Path Branch Bar (y 36..68) ---
        c.drawSprite(OathboundAssets.ST_BRANCH_BAR, OathboundAssets.ST_BRANCH_BAR_X, OathboundAssets.ST_BRANCH_BAR_Y, 0xFFFFFF);
        Set<Integer> active = SkillTreeEngine.activeBranches(def, eff);
        int primary = SkillTreeEngine.primaryBranch(def, eff);
        for (int i = 0; i < 3; i++) {
            SkillBranch branch = def.branch(i);
            if (branch == null) continue;
            int bx = OathboundAssets.branchBayX(i);
            boolean isPrimary = primary == i;
            boolean isActive = active.contains(i);
            boolean branchBlocked = SkillTreeEngine.isBranchBlocked(def, eff, i);
            if (isPrimary || isActive) {
                int tint = isPrimary
                    ? DialogAnimations.pulseColor(WARN, GOLD_SOFT, tick, PULSE_PERIOD)
                    : DialogAnimations.lerpColor(POS, 0x245C42, 0.25);
                c.drawSprite(OathboundAssets.ST_BRANCH_ACTIVE, bx, OathboundAssets.ST_BRANCH_BAY_Y, tint);
            }
            String status = isPrimary ? "★ PRIMARY" : (isActive ? "▶ ACTIVE" : (branchBlocked ? "LOCKED" : "OPEN"));
            int statusCol = isPrimary ? WARN : (isActive ? POS : (branchBlocked ? NEG : MUTED));
            int iconTint = branchBlocked ? MUTED : (isActive ? 0xFFFFFF : SECONDARY);
            c.drawSprite(branch.iconSpriteId(), bx + OathboundAssets.ST_BRANCH_ICON_OFFSET_X, 44, iconTint);
            c.drawMicro(branch.name().toUpperCase(Locale.ROOT), bx + 31, 43, isPrimary || isActive ? PRIMARY : SECONDARY, true, Align.LEFT);
            c.drawMicro(status, bx + 205, 43, statusCol, true, Align.RIGHT);
            List<SkillNode> bNodes = def.branchNodes(i);
            for (int j = 0; j < 6; j++) {
                int pipX = bx + OathboundAssets.ST_BRANCH_PIP_OFFSET_X + j * OathboundAssets.ST_BRANCH_PIP_STEP;
                SkillNode bn = j < bNodes.size() ? bNodes.get(j) : null;
                boolean unl = bn != null && SkillTreeEngine.isUnlocked(def, eff, bn.id());
                boolean pipBlocked = branchBlocked || (bn != null && SkillTreeEngine.isNodeBlocked(def, eff, bn));
                NodeState bnState = bn == null ? null : SkillTreeEngine.state(def, eff, earned, bn.id());
                int pipCol;
                if (unl) pipCol = DialogAnimations.pulseColor(POS, GREEN_SOFT, tick + j * 2L, PULSE_PERIOD);
                else if (bnState == NodeState.AVAILABLE) pipCol = 0x285A70;
                else if (pipBlocked) pipCol = 0x4A252D;
                else pipCol = 0x2D354A;
                int[] row = {pipCol, pipCol, pipCol, pipCol, pipCol, pipCol};
                c.drawTileGrid(pipX, OathboundAssets.ST_BRANCH_PIP_Y, 6, 1, 4, row);
            }
        }

        // --- Constellation Graph Panel (448x252 at x=8, y=74) ---
        c.drawSprite(OathboundAssets.ST_GRAPH_PANEL, OathboundAssets.ST_GRAPH_X, OathboundAssets.ST_GRAPH_Y, 0xFFFFFF);
        String[] tierLabels = {"ROOT", "TIER I", "TIER II", "TIER III", "KEYSTONE"};
        for (int i = 0; i < 5; i++) {
            c.drawMicro(tierLabels[i], OathboundAssets.tierCenterX(i), OathboundAssets.ST_TIER_HEADER_Y,
                i == 4 ? WARN : MUTED, false, Align.CENTER);
        }

        // Animated flowing connector beads (AABB-trimmed so beads never clip any 24x24 node box)
        for (SkillTreeDefinition.Edge edge : def.edges()) {
            SkillNode parent = def.getNode(edge.parentId()), child = def.getNode(edge.childId());
            if (parent == null || child == null) continue;
            boolean parentUnlocked = SkillTreeEngine.isUnlocked(def, eff, parent.id());
            boolean childUnlocked = SkillTreeEngine.isUnlocked(def, eff, child.id());
            NodeState childState = SkillTreeEngine.state(def, eff, earned, child.id());
            int[][] pts = connectorBeadPoints(parent.cx(), parent.cy(), child.cx(), child.cy());
            for (int step = 0; step < pts.length; step++) {
                drawLinkBead(c, parentUnlocked, childUnlocked, childState, pts[step][0], pts[step][1], step, tick);
            }
        }

        // 21 interactive nodes
        for (SkillNode node : def.nodes()) {
            NodeState state = SkillTreeEngine.state(def, eff, earned, node.id());
            int nx = node.cx() - 12, ny = node.cy() - 12;
            boolean key = node.isRoot() || node.keystone() || node.tier() == 4;
            int sway = (Math.max(0, node.branchIndex()) + 1) * 2;
            c.drawSprite(nodeFrameId(key, state, tick + sway), nx, ny, nodeFrameTint(state, tick + sway));
            c.drawSprite(node.iconSpriteId(), node.cx() - 8, node.cy() - 8, nodeIconTint(state));
            if (node.id().equals(s.selectedNodeId)) {
                c.drawSprite(OathboundAssets.frame(OathboundAssets.ST_NODE_SELECTED_ANIM, tick), nx, ny,
                    DialogAnimations.pulseColor(GOLD_SOFT, 0xFFFFFF, tick, PULSE_PERIOD));
            }
        }

        // --- Right Inspector Panel (208x252 at x=464, y=74) ---
        c.drawSprite(OathboundAssets.ST_INSPECTOR_PANEL, OathboundAssets.ST_INSPECTOR_X, OathboundAssets.ST_INSPECTOR_Y, 0xFFFFFF);
        SkillNode selNode = def.getNode(s.selectedNodeId);
        if (selNode == null) selNode = def.root() != null ? def.root() : def.nodes().getFirst();
        NodeState selState = SkillTreeEngine.state(def, eff, earned, selNode.id());
        boolean selKey = selNode.isRoot() || selNode.keystone() || selNode.tier() == 4;
        c.drawSprite(nodeFrameId(selKey, selState, tick), OathboundAssets.ST_INSP_NODE_FRAME_X, OathboundAssets.ST_INSP_NODE_FRAME_Y, nodeFrameTint(selState, tick));
        c.drawSprite(selNode.iconSpriteId(), OathboundAssets.ST_INSP_NODE_ICON_X, OathboundAssets.ST_INSP_NODE_ICON_Y, nodeIconTint(selState));
        c.drawText(DialogFonts.truncate(selNode.name(), 144, true), OathboundAssets.ST_INSP_TITLE_X, OathboundAssets.ST_INSP_TITLE_Y, PRIMARY, true, true, Align.LEFT);
        String branchName = selNode.branchIndex() >= 0 && def.branch(selNode.branchIndex()) != null
            ? def.branch(selNode.branchIndex()).name().toUpperCase(Locale.ROOT)
            : (selNode.isSynergyBridge() ? "SYNERGY" : "ORIGIN");
        c.drawMicro(tierLabel(selNode) + " · " + branchName, OathboundAssets.ST_INSP_TITLE_X, OathboundAssets.ST_INSP_SUBTITLE_Y, MUTED, true, Align.LEFT);

        String badgeText, badgeIcon;
        int badgeCol;
        switch (selState) {
            case UNLOCKED -> { badgeText = "UNLOCKED"; badgeCol = POS; badgeIcon = OathboundAssets.ST_ICO_CHECK; }
            case AVAILABLE -> { badgeText = "AVAILABLE (" + selNode.cost() + " PT)"; badgeCol = CYAN; badgeIcon = OathboundAssets.ST_ICO_STAR; }
            case INSUFFICIENT_POINTS -> { badgeText = "NEED POINTS"; badgeCol = WARN; badgeIcon = OathboundAssets.ST_ICO_LOCK; }
            case BLOCKED -> { badgeText = "PATH LOCKED"; badgeCol = NEG; badgeIcon = OathboundAssets.ST_ICO_BLOCKED; }
            default -> { badgeText = "REQUIRES PREREQ"; badgeCol = MUTED; badgeIcon = OathboundAssets.ST_ICO_LOCK; }
        }
        // Neon's st_inspector_panel already includes the sculpted status badge tray at (476, 128, 184x18).
        int[] badgePip = {badgeCol & 0xFFFFFF, badgeCol & 0xFFFFFF, badgeCol & 0xFFFFFF};
        c.drawTileGrid(480, 131, 1, 3, 4, badgePip);
        c.drawSprite(badgeIcon, 487, 133, badgeCol);
        c.drawMicro(badgeText, 498, 134, badgeCol, false, Align.LEFT);

        // Padded Effect/Lore card inside st_inspector_panel (476..660, 156..232, divider at y=172)
        c.drawMicro("EFFECT & BONUSES", 484, 162, CYAN, false, Align.LEFT);
        List<String> effectLines = DialogFonts.wrap(selNode.description(), 168, false);
        for (int i = 0; i < effectLines.size(); i++) {
            int y = 177 + i * 9;
            if (y > 222) break;
            c.drawText(effectLines.get(i), 484, y, SECONDARY, false, true, Align.LEFT);
        }

        // Padded Prerequisite & Path Rule card inside st_inspector_panel (476..660, 237..281, divider at y=259)
        List<String> reqLines = capMicroLines(wrapMicro(prereqSummary(def, selNode), 168), 2, 168);
        List<String> ruleLines = capMicroLines(wrapMicro(pathRuleSummary(def, eff, selNode, selState), 168), 2, 168);
        if (reqLines.size() <= 1) {
            if (!reqLines.isEmpty()) c.drawMicro(reqLines.getFirst(), 484, 246, SECONDARY, false, Align.LEFT);
        } else {
            c.drawMicro(reqLines.get(0), 484, 242, SECONDARY, false, Align.LEFT);
            c.drawMicro(reqLines.get(1), 484, 250, SECONDARY, false, Align.LEFT);
        }
        int ruleCol = selState == NodeState.BLOCKED ? NEG : MUTED;
        if (ruleLines.size() <= 1) {
            if (!ruleLines.isEmpty()) c.drawMicro(ruleLines.getFirst(), 484, 267, ruleCol, false, Align.LEFT);
        } else {
            c.drawMicro(ruleLines.get(0), 484, 263, ruleCol, false, Align.LEFT);
            c.drawMicro(ruleLines.get(1), 484, 271, ruleCol, false, Align.LEFT);
        }

        // Bottom CTA button (184x24 at 476, 286)
        if (selState == NodeState.AVAILABLE) {
            c.drawSprite(OathboundAssets.frame(OathboundAssets.ST_BTN_CTA_ANIM, tick), OathboundAssets.ST_INSP_CTA_X, OathboundAssets.ST_INSP_CTA_Y,
                DialogAnimations.pulseColor(CYAN, CYAN_SOFT, tick, PULSE_PERIOD));
            c.drawText("UNLOCK (" + selNode.cost() + " PT)", 568, 294, 0x0B0D12, true, false, Align.CENTER);
        } else {
            c.drawSprite(OathboundAssets.ST_BTN_CTA_IDLE, OathboundAssets.ST_INSP_CTA_X, OathboundAssets.ST_INSP_CTA_Y, 0xFFFFFF);
            String label, icon;
            int col;
            switch (selState) {
                case UNLOCKED -> { label = "UNLOCKED"; col = POS; icon = OathboundAssets.ST_ICO_CHECK; }
                case BLOCKED -> { label = "PATH LOCKED"; col = NEG; icon = OathboundAssets.ST_ICO_BLOCKED; }
                case INSUFFICIENT_POINTS -> { label = "NEED POINTS"; col = WARN; icon = OathboundAssets.ST_ICO_LOCK; }
                default -> { label = "LOCKED"; col = MUTED; icon = OathboundAssets.ST_ICO_LOCK; }
            }
            int totalW = 8 + 4 + DialogFonts.measure(label, true);
            int startX = OathboundAssets.ST_INSP_CTA_X + (OathboundAssets.ST_INSP_CTA_W - totalW) / 2;
            c.drawSprite(icon, startX, 294, col);
            c.drawText(label, startX + 12, 294, col, true, true, Align.LEFT);
        }
        if (s.feedback != null && !s.feedback.isBlank()) {
            c.drawMicro(DialogFonts.truncateMicro(s.feedback, OathboundAssets.ST_INSP_FEEDBACK_W),
                OathboundAssets.ST_INSP_FEEDBACK_X, OathboundAssets.ST_INSP_FEEDBACK_Y, s.feedbackRgb, false, Align.CENTER);
        }

        // --- Hitboxes (every skilltree hitbox prefixed st_hit_) ---
        c.addHitbox(atlas.get("st_hit_class"), OathboundAssets.ST_BTN_CLASS_X, OathboundAssets.ST_BTN_SM_Y, "open:class", null);
        c.addHitbox(atlas.get("st_hit_respec"), OathboundAssets.ST_BTN_RESPEC_X, OathboundAssets.ST_BTN_SM_Y, "st:respec", null);
        c.addHitbox(atlas.get("st_hit_close"), OathboundAssets.ST_BTN_CLOSE_X, OathboundAssets.ST_BTN_CLOSE_Y, "close", null);
        for (int i = 0; i < 3; i++) {
            c.addHitbox(atlas.get("st_hit_branch_" + i), OathboundAssets.branchBayX(i), OathboundAssets.ST_BRANCH_BAY_Y, "st:branch:" + i, null);
        }
        for (SkillNode node : def.nodes()) {
            c.addHitbox(atlas.get("st_hit_node_" + node.id()), node.cx() - 12, node.cy() - 12, "node:" + node.id(), null);
        }
        c.addHitbox(atlas.get("st_hit_cta"), OathboundAssets.ST_INSP_CTA_X, OathboundAssets.ST_INSP_CTA_Y, "st:unlock", null);
        return c;
    }

    private static void drawLinkBead(PixelCanvas c, boolean parentUnlocked, boolean childUnlocked,
                                     NodeState childState, int px, int py, int step, long tick) {
        if (parentUnlocked && childUnlocked) {
            String sprite = OathboundAssets.frame(OathboundAssets.ST_LINK_ACTIVE_ANIM, tick + step);
            int tint = DialogAnimations.pulseColor(POS, GREEN_SOFT, tick + step, PULSE_PERIOD);
            c.drawMarker(sprite, px, py, tint);
        } else if (parentUnlocked && childState == NodeState.AVAILABLE) {
            int tint = DialogAnimations.pulseColor(CYAN, CYAN_SOFT, tick + step, PULSE_PERIOD);
            c.drawMarker(OathboundAssets.ST_LINK_AVAIL, px, py, tint);
        } else if (parentUnlocked && childState == NodeState.INSUFFICIENT_POINTS) {
            c.drawMarker(OathboundAssets.ST_LINK_AVAIL, px, py, WARN);
        } else if (childState == NodeState.BLOCKED) {
            c.drawMarker(OathboundAssets.ST_LINK_BLOCKED, px, py, BLOCKED_LINK);
        } else {
            c.drawMarker(OathboundAssets.ST_LINK_LOCKED, px, py, LOCKED_LINK);
        }
    }

    private static String nodeFrameId(boolean key, NodeState state, long tick) {
        return switch (state) {
            case UNLOCKED -> OathboundAssets.frame(key ? OathboundAssets.ST_KEYSTONE_UNLOCKED_ANIM : OathboundAssets.ST_NODE_UNLOCKED_ANIM, tick);
            case AVAILABLE -> OathboundAssets.frame(key ? OathboundAssets.ST_KEYSTONE_AVAIL_ANIM : OathboundAssets.ST_NODE_AVAIL_ANIM, tick);
            case BLOCKED -> key ? OathboundAssets.ST_KEYSTONE_BLOCKED : OathboundAssets.ST_NODE_BLOCKED;
            case INSUFFICIENT_POINTS, LOCKED -> key ? OathboundAssets.ST_KEYSTONE_LOCKED : OathboundAssets.ST_NODE_LOCKED;
        };
    }

    private static int nodeFrameTint(NodeState state, long tick) {
        return switch (state) {
            case UNLOCKED -> DialogAnimations.pulseColor(POS, GREEN_SOFT, tick, PULSE_PERIOD);
            case AVAILABLE -> DialogAnimations.pulseColor(CYAN, CYAN_SOFT, tick, PULSE_PERIOD);
            default -> 0xFFFFFF;
        };
    }

    private static int nodeIconTint(NodeState state) {
        return switch (state) {
            case UNLOCKED, AVAILABLE -> 0xFFFFFF;
            case INSUFFICIENT_POINTS -> WARN;
            case BLOCKED -> BLOCKED_ICON;
            case LOCKED -> MUTED;
        };
    }

    private static List<String> wrapMicro(String text, int maxWidth) {
        List<String> lines = new ArrayList<>();
        if (text == null || text.isEmpty()) return lines;
        int spaceW = DialogFonts.measureMicro(" ");
        for (String raw : text.split("\n", -1)) {
            String p = raw.trim();
            if (p.isEmpty()) continue;
            StringBuilder cur = new StringBuilder();
            int curW = 0;
            for (String word : p.split(" +")) {
                if (word.isEmpty()) continue;
                int ww = DialogFonts.measureMicro(word);
                if (!cur.isEmpty() && curW + spaceW + ww <= maxWidth) {
                    cur.append(' ').append(word);
                    curW += spaceW + ww;
                    continue;
                }
                if (!cur.isEmpty()) {
                    lines.add(cur.toString());
                    cur.setLength(0);
                    curW = 0;
                }
                if (ww <= maxWidth) {
                    cur.append(word);
                    curW = ww;
                    continue;
                }
                for (int i = 0; i < word.length(); i++) {
                    char ch = word.charAt(i);
                    int cw = DialogFonts.microCharAdvance(ch);
                    if (!cur.isEmpty() && curW + cw > maxWidth) {
                        lines.add(cur.toString());
                        cur.setLength(0);
                        curW = 0;
                    }
                    cur.append(ch);
                    curW += cw;
                }
            }
            if (!cur.isEmpty()) lines.add(cur.toString());
        }
        return lines;
    }

    private static List<String> capMicroLines(List<String> lines, int maxLines, int maxWidth) {
        if (lines == null || lines.size() <= maxLines) return lines == null ? List.of() : lines;
        List<String> out = new ArrayList<>(lines.subList(0, maxLines));
        String last = out.get(maxLines - 1);
        String suffix = "..";
        while (!last.isEmpty() && DialogFonts.measureMicro(last + suffix) > maxWidth) {
            last = last.substring(0, last.length() - 1).trim();
        }
        out.set(maxLines - 1, last + suffix);
        return out;
    }

    /**
     * Computes AABB-cleared connector bead center points between two 24x24 node centers.
     * Uses Chebyshev clearance {@code 17px} (12px node half-size + 3px max visible bead radius + 2px breathing room)
     * projected along the edge direction so steep diagonal beads never clip node frames.
     */
    public static int[][] connectorBeadPoints(int x1, int y1, int x2, int y2) {
        double dx = x2 - x1, dy = y2 - y1;
        double dist = Math.hypot(dx, dy);
        if (dist < 1e-6) return new int[][]{{x1, y1}};
        double ux = dx / dist, uy = dy / dist;
        double trim = 17.0 / Math.max(Math.abs(ux), Math.abs(uy));
        double usable = dist - 2.0 * trim;
        if (usable <= 1.0) {
            return new int[][]{{(int) Math.round((x1 + x2) / 2.0), (int) Math.round((y1 + y2) / 2.0)}};
        }
        int count = Math.max(2, (int) Math.round(usable / 14.0) + 1);
        int[][] pts = new int[count][2];
        for (int step = 0; step < count; step++) {
            double frac = (double) step / (double) (count - 1);
            double d = trim + usable * frac;
            pts[step][0] = (int) Math.round(x1 + ux * d);
            pts[step][1] = (int) Math.round(y1 + uy * d);
        }
        return pts;
    }

    private static String tierLabel(SkillNode node) {
        if (node.isRoot()) return "ROOT";
        return switch (node.tier()) {
            case 1 -> "TIER I";
            case 2 -> "TIER II";
            case 3 -> "TIER III";
            case 4 -> "KEYSTONE";
            default -> "TIER " + node.tier();
        };
    }

    private static String prereqSummary(SkillTreeDefinition def, SkillNode node) {
        if (node.isRoot()) return "ROOT ORIGIN: AUTO-UNLOCKED ON CLASS BIND";
        List<String> names = new ArrayList<>();
        for (String id : node.prerequisiteIds()) {
            SkillNode p = def.getNode(id);
            names.add(p != null ? p.name() : id);
        }
        StringBuilder sb = new StringBuilder();
        if (!names.isEmpty()) sb.append("REQUIRES: ").append(String.join(" + ", names));
        if (!node.anyOfPrerequisiteIds().isEmpty()) {
            List<String> any = new ArrayList<>();
            for (String id : node.anyOfPrerequisiteIds()) {
                SkillNode p = def.getNode(id);
                any.add(p != null ? p.name() : id);
            }
            if (!sb.isEmpty()) sb.append(". ");
            sb.append("REQUIRES ANY: ").append(String.join(" / ", any));
        }
        return sb.toString();
    }

    private static String pathRuleSummary(SkillTreeDefinition def, Set<String> unlocked, SkillNode node, NodeState state) {
        if (state == NodeState.BLOCKED) {
            if (node.branchIndex() >= 0 && SkillTreeEngine.isBranchBlocked(def, unlocked, node.branchIndex()))
                return "PATH RULE: MAX 2 ACTIVE BRANCHES";
            return "PATH RULE: PRIMARY PATH LOCKS OTHER T3/T4";
        }
        return "PATH RULE: 2 BRANCHES, 1 CAPSTONE KEYSTONE";
    }

    public Dialog buildNativeFallback(SkillTreeDefinition def, Session s, Set<String> unlocked, int earnedPoints) {
        Set<String> eff = SkillTreeEngine.effectiveUnlocked(def, unlocked);
        int avail = Math.max(0, earnedPoints - SkillTreeEngine.spentPoints(def, eff));
        SkillNode node = def.getNode(s == null ? null : s.selectedNodeId);
        if (node == null) node = def.root() != null ? def.root() : def.nodes().getFirst();
        NodeState state = SkillTreeEngine.state(def, eff, earnedPoints, node.id());
        Component title = Component.text(def.displayName() + " Skill Tree", TextColor.color(def.accentRgb()), TextDecoration.BOLD);
        Component body = Component.text("Points: " + avail + "/" + earnedPoints, NamedTextColor.GRAY)
            .appendNewline().append(Component.text(node.name() + " - " + tierLabel(node) + " [" + stateLabel(state) + "]",
                TextColor.color(def.accentRgb()), TextDecoration.BOLD))
            .appendNewline().append(Component.text(node.description(), NamedTextColor.GRAY))
            .appendNewline().append(Component.text(prereqSummary(def, node), NamedTextColor.DARK_GRAY));
        List<ActionButton> btns = new ArrayList<>();
        btns.add(fallbackButton(Component.text(state == NodeState.AVAILABLE ? "UNLOCK (" + node.cost() + " PT)" : stateLabel(state),
            state == NodeState.AVAILABLE ? NamedTextColor.GREEN : NamedTextColor.GRAY, TextDecoration.BOLD), "st:unlock"));
        btns.add(fallbackButton(Component.text("RESPEC", NamedTextColor.RED, TextDecoration.BOLD), "st:respec"));
        btns.add(fallbackButton(Component.text("CLASS", NamedTextColor.AQUA, TextDecoration.BOLD), "open:class"));
        for (SkillNode n : def.nodes()) {
            if (n.branchIndex() >= 0 && n.tier() == 1) {
                btns.add(fallbackButton(Component.text(n.name(), TextColor.color(def.accentRgb())), "node:" + n.id()));
            }
        }
        DialogBase base = DialogBase.builder(title).canCloseWithEscape(true).pause(false)
            .afterAction(DialogBase.DialogAfterAction.NONE).body(List.of(DialogBody.plainMessage(body, 320))).build();
        return Dialog.create(f -> f.empty().base(base).type(DialogType.multiAction(btns).columns(2)
            .exitAction(fallbackButton(Component.text("Close"), "close")).build()));
    }

    private static String stateLabel(NodeState state) {
        return switch (state) {
            case UNLOCKED -> "UNLOCKED";
            case AVAILABLE -> "AVAILABLE";
            case INSUFFICIENT_POINTS -> "NEED POINTS";
            case BLOCKED -> "PATH LOCKED";
            default -> "LOCKED";
        };
    }

    private static ActionButton fallbackButton(Component label, String action) {
        return ActionButton.builder(label).width(140)
            .action(DialogAction.customClick(PixelCanvas.CLICK_ACTION_KEY, PixelCanvas.actionTag(action))).build();
    }
}
