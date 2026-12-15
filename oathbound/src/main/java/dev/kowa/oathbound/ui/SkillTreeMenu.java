package dev.kowa.oathbound.ui;

import dev.kowa.dialogapi.animation.DialogAnimations;
import dev.kowa.dialogapi.api.DialogEngine;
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
    private static final int PRIMARY = 0xF4F6FA, SECONDARY = 0xB8C0D6, MUTED = 0x7A839E, DIM = 0x4E566E,
        POS = 0x52D17B, NEG = 0xE06C75, WARN = 0xE8A855, BLOCKED_ICON = 0x7A4A52, BLOCKED_LINK = 0x8E3A44;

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
        int accent = def.accentRgb(), secondary = def.secondaryRgb();
        int pulse = DialogAnimations.pulseColor(accent, secondary, tick, PULSE_PERIOD);
        PixelCanvas c = new PixelCanvas(atlas, OathboundAssets.CANVAS_WIDTH, OathboundAssets.CANVAS_HEIGHT);

        // --- Header (y 4..30) ---
        c.drawSprite(OathboundAssets.ST_HEADER, OathboundAssets.ST_HEADER_X, OathboundAssets.ST_HEADER_Y, 0xFFFFFF);
        c.drawSprite(def.crestSpriteId(), OathboundAssets.ST_HEADER_CREST_X, OathboundAssets.ST_HEADER_CREST_Y, 0xFFFFFF);
        c.drawText(def.displayName().toUpperCase(Locale.ROOT) + " SKILL TREE", OathboundAssets.ST_HEADER_TITLE_X, OathboundAssets.ST_HEADER_TITLE_Y, PRIMARY, true, true, Align.LEFT);
        c.drawSprite(OathboundAssets.ST_PILL_POINTS, OathboundAssets.ST_POINTS_X, OathboundAssets.ST_POINTS_Y, 0xFFFFFF);
        c.drawSprite(OathboundAssets.frame(OathboundAssets.ANIM_SPARK, tick), OathboundAssets.ST_POINTS_X + 6, 14,
            DialogAnimations.pulseColor(accent, 0xFFFFFF, tick, PULSE_PERIOD));
        c.drawMicro("POINTS: " + avail + "/" + earned, OathboundAssets.ST_POINTS_X + 18, 14, pulse, true, Align.LEFT);
        c.drawSprite(OathboundAssets.ST_BTN_SM, OathboundAssets.ST_BTN_CLASS_X, OathboundAssets.ST_BTN_SM_Y, 0xFFFFFF);
        c.drawMicro("CLASS", OathboundAssets.ST_BTN_CLASS_X + OathboundAssets.ST_BTN_SM_W / 2, 14, PRIMARY, true, Align.CENTER);
        c.drawSprite(OathboundAssets.ST_BTN_SM, OathboundAssets.ST_BTN_RESPEC_X, OathboundAssets.ST_BTN_SM_Y, 0xFFFFFF);
        c.drawSprite(OathboundAssets.ST_ICO_RESPEC, OathboundAssets.ST_BTN_RESPEC_X + 6, 14, s.respecArmed ? WARN : NEG);
        c.drawMicro("RESPEC", OathboundAssets.ST_BTN_RESPEC_X + 40, 14, s.respecArmed ? WARN : PRIMARY, true, Align.CENTER);
        fillRect(c, 649, 10, 16, 16, 0x181D29, 0x2B3246);
        c.drawSprite("ico_close", 653, 14, 0xF4F6FA);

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
            boolean blocked = SkillTreeEngine.isBranchBlocked(def, eff, i) || (primary >= 0 && primary != i);
            if (isPrimary || isActive) {
                int tint = isPrimary ? pulse : DialogAnimations.lerpColor(accent, 0x5A6078, 0.35);
                c.drawSprite(OathboundAssets.ST_BRANCH_ACTIVE, bx, OathboundAssets.ST_BRANCH_BAY_Y, tint);
            }
            String status = isPrimary ? "PRIMARY" : (isActive ? "ACTIVE" : (blocked ? "LOCKED" : "OPEN"));
            int statusCol = isPrimary ? pulse : (isActive ? accent : (blocked ? NEG : MUTED));
            int iconTint = blocked ? MUTED : (isActive ? 0xFFFFFF : SECONDARY);
            c.drawSprite(branch.iconSpriteId(), bx + OathboundAssets.ST_BRANCH_ICON_OFFSET_X, 44, iconTint);
            c.drawMicro(branch.name().toUpperCase(Locale.ROOT), bx + 31, 42, isPrimary || isActive ? PRIMARY : SECONDARY, true, Align.LEFT);
            c.drawMicro(status, bx + 205, 42, statusCol, true, Align.RIGHT);
            List<SkillNode> bNodes = def.branchNodes(i);
            for (int j = 0; j < 6; j++) {
                int pipX = bx + OathboundAssets.ST_BRANCH_PIP_OFFSET_X + j * OathboundAssets.ST_BRANCH_PIP_STEP;
                boolean unl = j < bNodes.size() && SkillTreeEngine.isUnlocked(def, eff, bNodes.get(j).id());
                int pipCol;
                if (unl) pipCol = DialogAnimations.pulseColor(accent, secondary, tick + j * 2L, PULSE_PERIOD);
                else if (blocked) pipCol = 0x3A2228;
                else pipCol = 0x2B3246;
                int[] row = {pipCol, pipCol, pipCol, pipCol};
                c.drawTileGrid(pipX, OathboundAssets.ST_BRANCH_PIP_Y, 4, 1, 4, row);
            }
        }

        // --- Constellation Graph Panel (448x252 at x=8, y=74) ---
        c.drawSprite(OathboundAssets.ST_GRAPH_PANEL, OathboundAssets.ST_GRAPH_X, OathboundAssets.ST_GRAPH_Y, 0xFFFFFF);
        String[] tierLabels = {"ROOT", "TIER I", "TIER II", "TIER III", "KEYSTONE"};
        for (int i = 0; i < 5; i++) {
            c.drawMicro(tierLabels[i], OathboundAssets.tierCenterX(i), OathboundAssets.ST_TIER_HEADER_Y, MUTED, false, Align.CENTER);
        }

        // Animated flowing connector beads
        for (SkillTreeDefinition.Edge edge : def.edges()) {
            SkillNode parent = def.getNode(edge.parentId()), child = def.getNode(edge.childId());
            if (parent == null || child == null) continue;
            boolean parentUnlocked = SkillTreeEngine.isUnlocked(def, eff, parent.id());
            boolean childUnlocked = SkillTreeEngine.isUnlocked(def, eff, child.id());
            NodeState childState = SkillTreeEngine.state(def, eff, earned, child.id());
            double dx = child.cx() - parent.cx(), dy = child.cy() - parent.cy();
            double dist = Math.hypot(dx, dy);
            int segments = Math.max(1, (int) Math.round(dist / 22.0));
            if (segments < 2) segments = 2;
            for (int step = 1; step < segments; step++) {
                double t = (double) step / (double) segments;
                int px = (int) Math.round(parent.cx() + dx * t);
                int py = (int) Math.round(parent.cy() + dy * t);
                if (parentUnlocked && childUnlocked) {
                    String sprite = OathboundAssets.frame(OathboundAssets.ST_LINK_ACTIVE_ANIM, tick + step);
                    int tint = DialogAnimations.pulseColor(accent, secondary, tick + step, PULSE_PERIOD);
                    c.drawMarker(sprite, px, py, tint);
                } else if (parentUnlocked && childState == NodeState.AVAILABLE) {
                    c.drawMarker(OathboundAssets.ST_LINK_AVAIL, px, py, pulse);
                } else if (childState == NodeState.BLOCKED) {
                    c.drawMarker(OathboundAssets.ST_LINK_BLOCKED, px, py, BLOCKED_LINK);
                } else {
                    c.drawMarker(OathboundAssets.ST_LINK_LOCKED, px, py, DIM);
                }
            }
        }

        // 21 interactive nodes
        for (SkillNode node : def.nodes()) {
            NodeState state = SkillTreeEngine.state(def, eff, earned, node.id());
            int nx = node.cx() - 12, ny = node.cy() - 12;
            boolean key = node.isRoot() || node.keystone() || node.tier() == 4;
            int sway = (Math.max(0, node.branchIndex()) + 1) * 2;
            String frameId;
            int frameTint;
            switch (state) {
                case UNLOCKED -> {
                    frameId = OathboundAssets.frame(key ? OathboundAssets.ST_KEYSTONE_UNLOCKED_ANIM : OathboundAssets.ST_NODE_UNLOCKED_ANIM, tick + sway);
                    frameTint = DialogAnimations.pulseColor(accent, secondary, tick + sway, PULSE_PERIOD);
                }
                case AVAILABLE -> {
                    frameId = OathboundAssets.frame(key ? OathboundAssets.ST_KEYSTONE_AVAIL_ANIM : OathboundAssets.ST_NODE_AVAIL_ANIM, tick + sway);
                    frameTint = DialogAnimations.pulseColor(accent, secondary, tick + sway, PULSE_PERIOD);
                }
                case BLOCKED -> { frameId = key ? OathboundAssets.ST_KEYSTONE_BLOCKED : OathboundAssets.ST_NODE_BLOCKED; frameTint = 0xFFFFFF; }
                default -> { frameId = key ? OathboundAssets.ST_KEYSTONE_LOCKED : OathboundAssets.ST_NODE_LOCKED; frameTint = 0xFFFFFF; }
            }
            c.drawSprite(frameId, nx, ny, frameTint);
            int iconTint = switch (state) {
                case UNLOCKED -> 0xFFFFFF;
                case AVAILABLE -> pulse;
                case BLOCKED -> BLOCKED_ICON;
                default -> MUTED;
            };
            c.drawSprite(node.iconSpriteId(), node.cx() - 8, node.cy() - 8, iconTint);
            if (node.id().equals(s.selectedNodeId)) {
                c.drawSprite(OathboundAssets.frame(OathboundAssets.ST_NODE_SELECTED_ANIM, tick), nx, ny,
                    DialogAnimations.pulseColor(accent, 0xFFFFFF, tick, PULSE_PERIOD));
            }
        }

        // --- Right Inspector Panel (208x252 at x=464, y=74) ---
        c.drawSprite(OathboundAssets.ST_INSPECTOR_PANEL, OathboundAssets.ST_INSPECTOR_X, OathboundAssets.ST_INSPECTOR_Y, 0xFFFFFF);
        SkillNode selNode = def.getNode(s.selectedNodeId);
        if (selNode == null) selNode = def.root() != null ? def.root() : def.nodes().getFirst();
        NodeState selState = SkillTreeEngine.state(def, eff, earned, selNode.id());
        boolean selKey = selNode.isRoot() || selNode.keystone() || selNode.tier() == 4;
        String selFrameId;
        int selFrameTint;
        switch (selState) {
            case UNLOCKED -> { selFrameId = OathboundAssets.frame(selKey ? OathboundAssets.ST_KEYSTONE_UNLOCKED_ANIM : OathboundAssets.ST_NODE_UNLOCKED_ANIM, tick); selFrameTint = pulse; }
            case AVAILABLE -> { selFrameId = OathboundAssets.frame(selKey ? OathboundAssets.ST_KEYSTONE_AVAIL_ANIM : OathboundAssets.ST_NODE_AVAIL_ANIM, tick); selFrameTint = pulse; }
            case BLOCKED -> { selFrameId = selKey ? OathboundAssets.ST_KEYSTONE_BLOCKED : OathboundAssets.ST_NODE_BLOCKED; selFrameTint = 0xFFFFFF; }
            default -> { selFrameId = selKey ? OathboundAssets.ST_KEYSTONE_LOCKED : OathboundAssets.ST_NODE_LOCKED; selFrameTint = 0xFFFFFF; }
        }
        c.drawSprite(selFrameId, OathboundAssets.ST_INSP_NODE_FRAME_X, OathboundAssets.ST_INSP_NODE_FRAME_Y, selFrameTint);
        int selIconTint = switch (selState) {
            case UNLOCKED -> 0xFFFFFF;
            case AVAILABLE -> pulse;
            case BLOCKED -> BLOCKED_ICON;
            default -> MUTED;
        };
        c.drawSprite(selNode.iconSpriteId(), OathboundAssets.ST_INSP_NODE_ICON_X, OathboundAssets.ST_INSP_NODE_ICON_Y, selIconTint);
        c.drawText(DialogFonts.truncate(selNode.name(), 144, true), OathboundAssets.ST_INSP_TITLE_X, OathboundAssets.ST_INSP_TITLE_Y, PRIMARY, true, true, Align.LEFT);
        String branchName = selNode.branchIndex() >= 0 && def.branch(selNode.branchIndex()) != null
            ? def.branch(selNode.branchIndex()).name().toUpperCase(Locale.ROOT)
            : (selNode.isSynergyBridge() ? "SYNERGY" : "ORIGIN");
        c.drawMicro(tierLabel(selNode) + " · " + branchName, OathboundAssets.ST_INSP_TITLE_X, OathboundAssets.ST_INSP_SUBTITLE_Y, MUTED, true, Align.LEFT);

        String badgeText;
        int badgeCol;
        switch (selState) {
            case UNLOCKED -> { badgeText = "UNLOCKED"; badgeCol = POS; }
            case AVAILABLE -> { badgeText = "AVAILABLE (" + selNode.cost() + " PT)"; badgeCol = pulse; }
            case INSUFFICIENT_POINTS -> { badgeText = "NEED POINTS"; badgeCol = WARN; }
            case BLOCKED -> { badgeText = "PATH LOCKED"; badgeCol = NEG; }
            default -> { badgeText = "REQUIRES PREREQ"; badgeCol = SECONDARY; }
        }
        fillRect(c, 476, 128, 184, 16, 0x141822, 0x252C3E);
        fillRect(c, 476, 128, 4, 16, badgeCol, badgeCol);
        c.drawMicro(badgeText, 486, 133, badgeCol, false, Align.LEFT);

        List<String> effectLines = DialogFonts.wrap(selNode.description(), 176, false);
        for (int i = 0; i < effectLines.size() && i < 8; i++) {
            int y = OathboundAssets.ST_INSP_EFFECT_Y + i * 9;
            if (y > 230) break;
            c.drawText(effectLines.get(i), 476, y, SECONDARY, false, true, Align.LEFT);
        }

        List<String> prereqLines = new ArrayList<>();
        prereqLines.addAll(DialogFonts.wrap(prereqSummary(def, selNode), 176, false));
        prereqLines.addAll(DialogFonts.wrap(pathRuleSummary(def, eff, selNode, selState), 176, false));
        for (int i = 0; i < prereqLines.size() && i < 4; i++) {
            int y = 239 + i * 9;
            if (y > 278) break;
            c.drawText(prereqLines.get(i), 476, y, MUTED, false, true, Align.LEFT);
        }

        // Bottom CTA button (184x24 at 476, 286)
        if (selState == NodeState.AVAILABLE) {
            c.drawSprite(OathboundAssets.frame(OathboundAssets.ST_BTN_CTA_ANIM, tick), OathboundAssets.ST_INSP_CTA_X, OathboundAssets.ST_INSP_CTA_Y, pulse);
            c.drawText("UNLOCK (" + selNode.cost() + " PT)", 568, 294, 0x0B0D12, true, false, Align.CENTER);
        } else {
            c.drawSprite(OathboundAssets.ST_BTN_CTA_IDLE, OathboundAssets.ST_INSP_CTA_X, OathboundAssets.ST_INSP_CTA_Y, 0xFFFFFF);
            String label;
            int col;
            switch (selState) {
                case UNLOCKED -> { label = "UNLOCKED"; col = POS; }
                case BLOCKED -> { label = "PATH LOCKED"; col = NEG; }
                case INSUFFICIENT_POINTS -> { label = "NEED POINTS"; col = WARN; }
                default -> { label = "LOCKED"; col = MUTED; }
            }
            c.drawText(label, 568, 294, col, true, true, Align.CENTER);
        }
        if (s.feedback != null && !s.feedback.isBlank()) {
            c.drawMicro(s.feedback, OathboundAssets.ST_INSP_FEEDBACK_X, OathboundAssets.ST_INSP_FEEDBACK_Y, s.feedbackRgb, false, Align.CENTER);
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

    private static void fillRect(PixelCanvas c, int x, int y, int w, int h, int fill, int border) {
        int cols = Math.max(1, (w + 3) / 4), rows = Math.max(1, (h + 3) / 4);
        int[] outer = new int[cols]; Arrays.fill(outer, border & 0xFFFFFF);
        for (int r = 0; r < rows; r++) c.drawTileGrid(x, y + r * 4, cols, 1, 4, outer);
        if (cols > 2 && rows > 2) {
            int[] inner = new int[cols - 2]; Arrays.fill(inner, fill & 0xFFFFFF);
            for (int r = 1; r < rows - 1; r++) c.drawTileGrid(x + 4, y + r * 4, cols - 2, 1, 4, inner);
        }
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
