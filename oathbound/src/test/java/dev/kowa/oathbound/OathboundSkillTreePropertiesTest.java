package dev.kowa.oathbound;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.kowa.dialogapi.api.DialogEngine;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.menu.YamlMenu;
import dev.kowa.dialogapi.pack.DialogFonts;
import dev.kowa.dialogapi.pack.ResourcePackBuilder;
import dev.kowa.dialogapi.pack.SpriteAtlas;
import dev.kowa.oathbound.classes.ClassDefinition;
import dev.kowa.oathbound.classes.ClassGameplayManager;
import dev.kowa.oathbound.classes.ClassRegistry;
import dev.kowa.oathbound.skilltree.*;
import dev.kowa.oathbound.skilltree.SkillTreeEngine.NodeState;
import dev.kowa.oathbound.skilltree.SkillTreeEngine.UnlockResult;
import dev.kowa.oathbound.ui.OathboundAssets;
import dev.kowa.oathbound.ui.OathboundMenu;
import dev.kowa.oathbound.ui.SkillTreeMenu;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import team.unnamed.creative.ResourcePack;
import team.unnamed.creative.overlay.Overlay;
import team.unnamed.creative.serialize.minecraft.MinecraftResourcePackReader;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Exhaustive property verification for Oathbound's live animated /class UI and the 6-class 126-node
 * branching /skilltree system (DAG invariants, path exclusivity, point conservation, gameplay aggregation,
 * PDC persistence, font-simulator cursor conservation, Nexo round-trip, and hitbox namespacing).
 */
class OathboundSkillTreePropertiesTest {

    private static YamlMenu yaml;
    private static ResourcePackBuilder.BuiltPack built;
    private static Map<String, Map<Character, Integer>> fontAdvances;

    @BeforeAll
    static void buildPack() throws Exception {
        yaml = YamlMenu.load(new InputStreamReader(
            OathboundSkillTreePropertiesTest.class.getResourceAsStream("/menus/oathbound.yml"), StandardCharsets.UTF_8), "oathbound");
        built = ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), null,
            List.of(
                atlas -> OathboundMenu.registerAssets(new DialogEngine.AssetRegistrar(atlas, new HashMap<>())),
                yaml::contributeToAtlas
            ),
            Map.of()
        );
        fontAdvances = loadFontAdvances(built.zipBytes());
    }

    @Test
    void allSixClassesExpose21UniqueNodesEachWithRegisteredIconsAndLayoutCoordinates() {
        SkillTreeRegistry registry = new SkillTreeRegistry();
        assertEquals(List.of("builder", "miner", "farmer", "armorer", "trapper", "normal"), registry.ids());
        assertEquals(6 * 21, registry.all().stream().mapToInt(d -> d.nodes().size()).sum());

        Set<String> allNodeIds = new HashSet<>();
        Set<String> allNames = new HashSet<>();
        Set<String> allIcons = new HashSet<>(OathboundAssets.ALL_SKILL_ICONS);
        for (String cls : List.of("builder", "miner", "farmer", "armorer", "trapper", "normal")) {
            SkillTreeDefinition def = registry.get(cls);
            assertNotNull(def, "Missing skill tree class " + cls);
            assertEquals(cls, def.classId());
            assertEquals(21, def.nodes().size(), cls + " must have exactly 21 nodes");
            assertEquals(3, def.branches().size(), cls + " must have 3 specialization branches");
            assertEquals(1, def.nodes().stream().filter(SkillNode::isRoot).count());
            SkillNode root = def.root();
            assertNotNull(root);
            assertEquals(0, root.tier());
            assertEquals(0, root.cost());
            assertEquals(OathboundAssets.ST_TIER_0_CENTER_X, root.cx());
            assertEquals(56, root.cx());
            assertEquals(207, root.cy());
            assertEquals(0.0, root.bonus().toStatBonuses().maxHealthDelta() + root.bonus().toStatBonuses().attackDamageDelta()
                + root.bonus().toStatBonuses().speedScalar() + root.bonus().toStatBonuses().armorDelta()
                + root.bonus().toStatBonuses().armorToughness() + root.bonus().toStatBonuses().miningEfficiency()
                + root.bonus().toStatBonuses().blockReachDelta() + root.bonus().toStatBonuses().safeFallDelta()
                + root.bonus().toStatBonuses().sneakingSpeed() + root.bonus().toStatBonuses().luckDelta(), 1e-9,
                cls + " root must not alter base class stats");
            assertEquals(2, def.synergyBridgeNodes().size());
            assertEquals(3, def.keystoneNodes().size());
            for (int b = 0; b < 3; b++) {
                SkillBranch branch = def.branch(b);
                assertNotNull(branch);
                assertEquals(b, branch.index());
                assertTrue(allIcons.contains(branch.iconSpriteId()), "Unregistered branch icon " + branch.iconSpriteId());
                List<SkillNode> bn = def.branchNodes(b);
                assertEquals(6, bn.size(), cls + " branch " + b + " must have 6 nodes");
                assertEquals(1, bn.stream().filter(n -> n.tier() == 1).count());
                assertEquals(2, bn.stream().filter(n -> n.tier() == 2).count());
                assertEquals(2, bn.stream().filter(n -> n.tier() == 3).count());
                assertEquals(1, bn.stream().filter(n -> n.tier() == 4 && n.keystone()).count());
                SkillNode keystone = bn.stream().filter(n -> n.tier() == 4).findFirst().orElseThrow();
                assertEquals(2, keystone.cost());
                assertEquals(OathboundAssets.ST_TIER_4_CENTER_X, keystone.cx());
                assertEquals(408, keystone.cx());
                assertEquals(OathboundAssets.laneCenterY(b), keystone.cy());
            }
            for (SkillNode n : def.nodes()) {
                assertTrue(allNodeIds.add(n.id()), "Duplicate node id across registry: " + n.id());
                assertTrue(allNames.add(n.name()), "Duplicate skill name across registry: " + n.name());
                assertTrue(allIcons.contains(n.iconSpriteId()), "Unregistered skill icon: " + n.iconSpriteId());
                assertTrue(OathboundAssets.skillIconsForClass(cls).contains(n.iconSpriteId()),
                    "Icon " + n.iconSpriteId() + " does not belong to class " + cls);
                assertNotNull(built.atlas().getOrNull("st_hit_node_" + n.id()), "Missing st_hit_node hitbox sprite for " + n.id());
            }
        }
        assertEquals(126, allNodeIds.size());
        assertEquals(126, allNames.size());

        // Branch bar pips fill each bay flush: 6 x 24px tiles spaced 30px at canvas y=56
        assertEquals(56, OathboundAssets.ST_BRANCH_PIP_Y);
        assertEquals(30, OathboundAssets.ST_BRANCH_PIP_STEP);
        assertEquals(24, OathboundAssets.ST_BRANCH_PIP_W);
        assertEquals(31, OathboundAssets.ST_BRANCH_PIP_OFFSET_X);
        assertEquals(82, OathboundAssets.ST_TIER_HEADER_Y);
        SpriteAtlas.Sprite px4 = built.atlas().get("px_4");
        assertTrue(built.atlas().isBoundAtY(px4, OathboundAssets.ST_BRANCH_PIP_Y), "px_4 must be bound at branch pip y=56");
        for (int i = 0; i < 3; i++) {
            int bayRightEdge = OathboundAssets.branchBayX(i) + OathboundAssets.ST_BRANCH_PIP_OFFSET_X
                + OathboundAssets.ST_BRANCH_PIP_STEP * 5 + OathboundAssets.ST_BRANCH_PIP_W;
            assertEquals(OathboundAssets.branchBayX(i) + 205, bayRightEdge, "Last branch pip must end flush with status badge right edge");
        }
    }

    @Test
    void formalDagInvariantsAndZeroOverlapAcrossAllSixClasses() {
        SkillTreeRegistry registry = new SkillTreeRegistry();
        for (SkillTreeDefinition def : registry.all()) {
            String cls = def.classId();
            Map<String, List<String>> adj = new HashMap<>();
            Map<String, Integer> indegree = new HashMap<>();
            for (SkillNode n : def.nodes()) { adj.put(n.id(), new ArrayList<>()); indegree.put(n.id(), 0); }
            for (SkillTreeDefinition.Edge e : def.edges()) {
                assertNotNull(def.getNode(e.parentId()));
                assertNotNull(def.getNode(e.childId()));
                assertNotEquals(def.rootId(), e.childId(), "Root must have no parents");
                adj.get(e.parentId()).add(e.childId());
                indegree.merge(e.childId(), 1, Integer::sum);
            }
            // Kahn topological sort must visit all 21 nodes (strictly acyclic)
            Deque<String> q = new ArrayDeque<>();
            for (var en : indegree.entrySet()) if (en.getValue() == 0) q.add(en.getKey());
            int visited = 0;
            while (!q.isEmpty()) {
                String cur = q.removeFirst(); visited++;
                for (String nxt : adj.get(cur)) {
                    int d = indegree.merge(nxt, -1, Integer::sum);
                    if (d == 0) q.addLast(nxt);
                }
            }
            assertEquals(21, visited, cls + " skill graph contains a cycle");

            // Every node reachable from root
            Set<String> reachable = new HashSet<>();
            Deque<String> bfs = new ArrayDeque<>();
            bfs.add(def.rootId()); reachable.add(def.rootId());
            while (!bfs.isEmpty()) {
                for (String nxt : adj.get(bfs.removeFirst())) if (reachable.add(nxt)) bfs.add(nxt);
            }
            assertEquals(21, reachable.size(), cls + " has nodes unreachable from root");

            // Coordinate layout strictly inside st_graph_panel and zero 24x24 bounding-box overlaps
            List<SkillNode> nodes = def.nodes();
            for (int i = 0; i < nodes.size(); i++) {
                SkillNode n = nodes.get(i);
                assertTrue(n.cx() - 12 >= OathboundAssets.ST_GRAPH_X && n.cx() + 12 <= OathboundAssets.ST_GRAPH_X + OathboundAssets.ST_GRAPH_W,
                    cls + " node out of graph X bounds: " + n.id());
                assertTrue(n.cy() - 12 >= OathboundAssets.ST_GRAPH_Y && n.cy() + 12 <= OathboundAssets.ST_GRAPH_Y + OathboundAssets.ST_GRAPH_H,
                    cls + " node out of graph Y bounds: " + n.id());
                for (int j = i + 1; j < nodes.size(); j++) {
                    SkillNode m = nodes.get(j);
                    boolean overlap = Math.abs(n.cx() - m.cx()) < 24 && Math.abs(n.cy() - m.cy()) < 24;
                    assertFalse(overlap, cls + " nodes overlap 24x24: " + n.id() + " @ " + n.cx() + "," + n.cy()
                        + " vs " + m.id() + " @ " + m.cx() + "," + m.cy());
                }
            }
            // Exact layout slots
            for (SkillNode n : nodes) {
                switch (n.slot()) {
                    case "root" -> { assertEquals(56, n.cx()); assertEquals(207, n.cy()); }
                    case "t1" -> { assertEquals(OathboundAssets.tierCenterX(1), n.cx()); assertEquals(144, n.cx()); assertEquals(OathboundAssets.laneCenterY(n.branchIndex()), n.cy()); }
                    case "t2a" -> { assertEquals(OathboundAssets.tierCenterX(2), n.cx()); assertEquals(232, n.cx()); assertEquals(OathboundAssets.laneCenterY(n.branchIndex()) - 18, n.cy()); }
                    case "t2b" -> { assertEquals(OathboundAssets.tierCenterX(2), n.cx()); assertEquals(232, n.cx()); assertEquals(OathboundAssets.laneCenterY(n.branchIndex()) + 18, n.cy()); }
                    case "t3a" -> { assertEquals(OathboundAssets.tierCenterX(3), n.cx()); assertEquals(320, n.cx()); assertEquals(OathboundAssets.laneCenterY(n.branchIndex()) - 18, n.cy()); }
                    case "t3b" -> { assertEquals(OathboundAssets.tierCenterX(3), n.cx()); assertEquals(320, n.cx()); assertEquals(OathboundAssets.laneCenterY(n.branchIndex()) + 18, n.cy()); }
                    case "t4" -> { assertEquals(OathboundAssets.tierCenterX(4), n.cx()); assertEquals(408, n.cx()); assertEquals(OathboundAssets.laneCenterY(n.branchIndex()), n.cy()); }
                    case "bridge_ab" -> { assertEquals(188, n.cx()); assertEquals(170, n.cy()); assertEquals(-1, n.branchIndex()); }
                    case "bridge_bc" -> { assertEquals(188, n.cx()); assertEquals(244, n.cy()); assertEquals(-1, n.branchIndex()); }
                    default -> fail("Unknown node slot: " + n.slot());
                }
            }
            // Connector beads on every edge stay strictly clear of every 24x24 node box (Chebyshev >= 16px)
            for (SkillTreeDefinition.Edge e : def.edges()) {
                SkillNode parent = def.getNode(e.parentId()), child = def.getNode(e.childId());
                int[][] pts = SkillTreeMenu.connectorBeadPoints(parent.cx(), parent.cy(), child.cx(), child.cy());
                assertTrue(pts.length >= 1, cls + " edge has no beads: " + e);
                for (int[] pt : pts) {
                    assertTrue(pt[1] >= OathboundAssets.ST_ICON_Y_MIN && pt[1] <= OathboundAssets.ST_ICON_Y_MAX,
                        cls + " bead out of iconYRange: " + pt[0] + "," + pt[1]);
                    for (SkillNode n : nodes) {
                        int cheb = Math.max(Math.abs(pt[0] - n.cx()), Math.abs(pt[1] - n.cy()));
                        assertTrue(cheb >= 16, cls + " bead (" + pt[0] + "," + pt[1] + ") clips node " + n.id()
                            + " @ (" + n.cx() + "," + n.cy() + ") on edge " + e.parentId() + "->" + e.childId());
                    }
                }
            }
        }
    }

    @Test
    void pathExclusivityPointConservationAndRespecInvariantsRandomized() {
        SkillTreeRegistry registry = new SkillTreeRegistry();
        for (SkillTreeDefinition def : registry.all()) {
            String cls = def.classId();
            SkillNode b0t1 = def.getNode(nodeId(def, 0, "t1"));
            SkillNode b1t1 = def.getNode(nodeId(def, 1, "t1"));
            SkillNode b2t1 = def.getNode(nodeId(def, 2, "t1"));
            SkillNode b0t2a = def.getNode(nodeId(def, 0, "t2a"));
            SkillNode b0t3a = def.getNode(nodeId(def, 0, "t3a"));
            SkillNode b0ks = def.getNode(nodeId(def, 0, "keystone"));
            SkillNode b1t3a = def.getNode(nodeId(def, 1, "t3a"));
            SkillNode b1ks = def.getNode(nodeId(def, 1, "keystone"));

            // Explicit branch-limit + primary-specialization + respec scenario
            Set<String> unlocked = new LinkedHashSet<>();
            unlocked.add(def.rootId());
            int earned = 12;
            assertEquals(UnlockResult.UNLOCKED, SkillTreeEngine.unlock(def, unlocked, earned, b0t1.id()));
            assertEquals(UnlockResult.UNLOCKED, SkillTreeEngine.unlock(def, unlocked, earned, b1t1.id()));
            assertEquals(NodeState.BLOCKED, SkillTreeEngine.state(def, unlocked, earned, b2t1.id()),
                cls + ": 3rd rival branch must be PATH LOCKED once 2 branches are active");
            assertEquals(UnlockResult.BLOCKED, SkillTreeEngine.unlock(def, unlocked, earned, b2t1.id()));
            assertEquals(Set.of(0, 1), SkillTreeEngine.activeBranches(def, unlocked));

            assertEquals(UnlockResult.UNLOCKED, SkillTreeEngine.unlock(def, unlocked, earned, b0t2a.id()));
            assertEquals(UnlockResult.UNLOCKED, SkillTreeEngine.unlock(def, unlocked, earned, b0t3a.id()));
            assertEquals(0, SkillTreeEngine.primaryBranch(def, unlocked));
            assertEquals(NodeState.BLOCKED, SkillTreeEngine.state(def, unlocked, earned, b1t3a.id()),
                cls + ": non-primary branches must have Tier 3 locked out");
            assertEquals(NodeState.BLOCKED, SkillTreeEngine.state(def, unlocked, earned, b1ks.id()),
                cls + ": only one Capstone Keystone may be reachable");
            // Secondary branch T1-T2 remain permitted
            SkillNode b1t2a = def.getNode(nodeId(def, 1, "t2a"));
            assertEquals(NodeState.AVAILABLE, SkillTreeEngine.state(def, unlocked, earned, b1t2a.id()));
            assertEquals(UnlockResult.UNLOCKED, SkillTreeEngine.unlock(def, unlocked, earned, b1t2a.id()));
            // Synergy bridge AB permitted and unlocked
            SkillNode bridgeAb = def.synergyBridgeNodes().stream().filter(n -> "bridge_ab".equals(n.slot())).findFirst().orElseThrow();
            assertEquals(UnlockResult.UNLOCKED, SkillTreeEngine.unlock(def, unlocked, earned, bridgeAb.id()));
            assertEquals(UnlockResult.UNLOCKED, SkillTreeEngine.unlock(def, unlocked, earned, b0ks.id()));
            assertEquals(4 + 1 + 1 + 2, SkillTreeEngine.spentPoints(def, unlocked));
            assertEquals(12 - 8, SkillTreeEngine.availablePoints(def, unlocked, earned));
            assertEquals(1, unlocked.stream().filter(id -> {
                SkillNode n = def.getNode(id);
                return n != null && n.tier() == 4;
            }).count(), cls + ": at most one T4 capstone may be unlocked");
            int refunded = SkillTreeEngine.respec(def, unlocked);
            assertEquals(8, refunded, cls + ": respec must refund 100% of spent points");
            assertEquals(0, SkillTreeEngine.spentPoints(def, unlocked));
            assertEquals(12, SkillTreeEngine.availablePoints(def, unlocked, earned));
            assertEquals(Set.of(def.rootId()), unlocked, cls + ": respec must keep only the root");
            for (SkillNode n : def.nodes()) assertNotEquals(NodeState.BLOCKED, SkillTreeEngine.state(def, unlocked, earned, n.id()),
                cls + ": respec must clear all path locks");

            // Randomized seeded unlock/respec property test
            SplittableRandom rng = new SplittableRandom(0x5C11_7000L ^ cls.hashCode());
            List<SkillNode> nodes = new ArrayList<>(def.nodes());
            for (int trial = 0; trial < 35; trial++) {
                Set<String> cur = new LinkedHashSet<>();
                cur.add(def.rootId());
                int pts = 12;
                for (int step = 0; step < 55; step++) {
                    if (rng.nextInt(13) == 0) {
                        int spentBefore = SkillTreeEngine.spentPoints(def, cur);
                        int got = SkillTreeEngine.respec(def, cur);
                        assertEquals(spentBefore, got);
                        assertEquals(0, SkillTreeEngine.spentPoints(def, cur));
                        assertEquals(Set.of(def.rootId()), cur);
                        for (SkillNode n : def.nodes()) {
                            NodeState st = SkillTreeEngine.state(def, cur, pts, n.id());
                            assertNotEquals(NodeState.BLOCKED, st);
                        }
                    } else {
                        SkillNode pick = nodes.get(rng.nextInt(nodes.size()));
                        NodeState before = SkillTreeEngine.state(def, cur, pts, pick.id());
                        int spentBefore = SkillTreeEngine.spentPoints(def, cur);
                        int availBefore = pts - spentBefore;
                        assertTrue(availBefore >= 0);
                        UnlockResult res = SkillTreeEngine.unlock(def, cur, pts, pick.id());
                        String ctx = cls + " node=" + pick.id() + " state=" + before;
                        switch (before) {
                            case AVAILABLE -> {
                                assertEquals(UnlockResult.UNLOCKED, res, ctx);
                                assertEquals(spentBefore + pick.cost(), SkillTreeEngine.spentPoints(def, cur), ctx);
                            }
                            case UNLOCKED -> assertEquals(UnlockResult.ALREADY_UNLOCKED, res, ctx);
                            case BLOCKED -> assertEquals(UnlockResult.BLOCKED, res, ctx);
                            case LOCKED -> assertEquals(UnlockResult.LOCKED, res, ctx);
                            case INSUFFICIENT_POINTS -> assertEquals(UnlockResult.INSUFFICIENT_POINTS, res, ctx);
                        }
                        if (res != UnlockResult.UNLOCKED) assertEquals(spentBefore, SkillTreeEngine.spentPoints(def, cur), ctx);
                    }
                    assertInvariants(def, cur, pts);
                }
            }
        }
    }

    private static String nodeId(SkillTreeDefinition def, int branch, String suffix) {
        String want = "keystone".equals(suffix) ? "t4" : suffix;
        return def.nodes().stream().filter(n -> n.branchIndex() == branch && n.slot().equals(want)).findFirst().orElseThrow().id();
    }

    private static void assertInvariants(SkillTreeDefinition def, Set<String> unlocked, int earned) {
        int spent = SkillTreeEngine.spentPoints(def, unlocked);
        int avail = SkillTreeEngine.availablePoints(def, unlocked, earned);
        assertTrue(spent >= 0 && spent <= earned, def.classId() + " spent " + spent + " > earned " + earned);
        assertEquals(earned, spent + avail);
        assertTrue(SkillTreeEngine.isUnlocked(def, unlocked, def.rootId()));
        Set<Integer> active = SkillTreeEngine.activeBranches(def, unlocked);
        assertTrue(active.size() <= 2, def.classId() + " active branches > 2: " + active);
        if (active.size() == 2) {
            for (SkillNode n : def.nodes()) {
                if (n.branchIndex() >= 0 && !active.contains(n.branchIndex())) {
                    assertFalse(SkillTreeEngine.isUnlocked(def, unlocked, n.id()));
                    assertEquals(NodeState.BLOCKED, SkillTreeEngine.state(def, unlocked, earned, n.id()),
                        def.classId() + " 3rd branch node must be blocked: " + n.id());
                }
            }
        }
        Set<Integer> deepBranches = new HashSet<>();
        int unlockedKeystones = 0;
        for (SkillNode n : def.nodes()) {
            if (n.branchIndex() >= 0 && n.tier() >= 3 && SkillTreeEngine.isUnlocked(def, unlocked, n.id())) deepBranches.add(n.branchIndex());
            if (n.tier() == 4 && SkillTreeEngine.isUnlocked(def, unlocked, n.id())) unlockedKeystones++;
        }
        assertTrue(deepBranches.size() <= 1, def.classId() + " deep specialization in multiple branches: " + deepBranches);
        assertTrue(unlockedKeystones <= 1, def.classId() + " more than one keystone unlocked");
        int primary = SkillTreeEngine.primaryBranch(def, unlocked);
        if (primary >= 0) {
            for (SkillNode n : def.nodes()) {
                if (n.branchIndex() >= 0 && n.tier() >= 3 && n.branchIndex() != primary && !SkillTreeEngine.isUnlocked(def, unlocked, n.id())) {
                    assertEquals(NodeState.BLOCKED, SkillTreeEngine.state(def, unlocked, earned, n.id()),
                        def.classId() + " non-primary T3/T4 must be blocked: " + n.id());
                }
            }
        }
    }

    @Test
    void gameplayAggregationAndRespecRestoresExactBaseClassBonuses() {
        SkillTreeRegistry treeRegistry = new SkillTreeRegistry();
        ClassRegistry classRegistry = new ClassRegistry();
        for (SkillTreeDefinition def : treeRegistry.all()) {
            ClassDefinition cls = classRegistry.get(def.classId());
            assertNotNull(cls);
            Set<String> unlocked = new LinkedHashSet<>();
            unlocked.add(def.rootId());
            // Unlock T1 + T2a + T3a + T4 + T1 of second branch + bridge if points allow (12 max)
            int earned = 12;
            SkillNode t1 = def.getNode(nodeId(def, 0, "t1"));
            SkillNode t2a = def.getNode(nodeId(def, 0, "t2a"));
            SkillNode t3a = def.getNode(nodeId(def, 0, "t3a"));
            SkillNode t4 = def.getNode(nodeId(def, 0, "keystone"));
            SkillNode otherT1 = def.getNode(nodeId(def, 1, "t1"));
            for (SkillNode n : List.of(t1, t2a, t3a, t4, otherT1)) {
                assertEquals(UnlockResult.UNLOCKED, SkillTreeEngine.unlock(def, unlocked, earned, n.id()), def.classId() + " unlock " + n.id());
            }
            SkillBonus agg = SkillTreeEngine.aggregateBonus(def, unlocked);
            SkillBonus manual = SkillBonus.ZERO;
            for (SkillNode n : def.nodes()) {
                if (SkillTreeEngine.isUnlocked(def, unlocked, n.id())) manual = manual.plus(n.bonus());
            }
            assertEquals(manual, agg, def.classId() + " aggregate bonus must equal sum of unlocked node bonuses");
            ClassDefinition.StatBonuses combined = ClassGameplayManager.combineBonuses(cls.bonuses(), agg);
            ClassDefinition.StatBonuses base = cls.bonuses();
            assertEquals(base.maxHealthDelta() + agg.maxHealth(), combined.maxHealthDelta(), 1e-9);
            assertEquals(base.attackDamageDelta() + agg.attackDamage(), combined.attackDamageDelta(), 1e-9);
            assertEquals(base.speedScalar() + agg.speedScalar(), combined.speedScalar(), 1e-9);
            assertEquals(base.armorDelta() + agg.armor(), combined.armorDelta(), 1e-9);
            assertEquals(base.armorToughness() + agg.armorToughness(), combined.armorToughness(), 1e-9);
            assertEquals(base.miningEfficiency() + agg.miningEfficiency(), combined.miningEfficiency(), 1e-9);
            assertEquals(base.blockReachDelta() + agg.blockReach(), combined.blockReachDelta(), 1e-9);
            assertEquals(base.safeFallDelta() + agg.safeFall(), combined.safeFallDelta(), 1e-9);
            assertEquals(base.sneakingSpeed() + agg.sneakSpeed(), combined.sneakingSpeed(), 1e-9);
            assertEquals(base.luckDelta() + agg.luck(), combined.luckDelta(), 1e-9);
            // Requested theme coverage sanity: maxHealth/attack/speed/armor/mining/reach/safeFall/luck/proc/xp/cooldown/duration/radius/thorns/keystone appear somewhere
            int refunded = SkillTreeEngine.respec(def, unlocked);
            assertTrue(refunded > 0);
            SkillBonus afterRespec = SkillTreeEngine.aggregateBonus(def, unlocked);
            assertEquals(SkillBonus.ZERO, afterRespec, def.classId() + " root-only tree must be zero bonus");
            assertEquals(base, ClassGameplayManager.combineBonuses(base, afterRespec), def.classId() + " respec must restore exact base class bonuses");
        }
    }

    @Test
    void pdcBackedPlayerSkillStorePersistsPerClassTreesPointsAndEviction() {
        Plugin stubPlugin = (Plugin) Proxy.newProxyInstance(Plugin.class.getClassLoader(), new Class<?>[]{Plugin.class}, (p, m, a) -> switch (m.getName()) {
            case "getName" -> "oathbound";
            case "namespace" -> "oathbound";
            default -> null;
        });
        Map<NamespacedKey, Object> pdcMap = new HashMap<>();
        PersistentDataContainer pdc = (PersistentDataContainer) Proxy.newProxyInstance(PersistentDataContainer.class.getClassLoader(),
            new Class<?>[]{PersistentDataContainer.class}, (p, m, a) -> switch (m.getName()) {
                case "get" -> pdcMap.get(a[0]);
                case "getOrDefault" -> pdcMap.getOrDefault(a[0], a[2]);
                case "set" -> { pdcMap.put((NamespacedKey) a[0], a[2]); yield null; }
                case "remove" -> { pdcMap.remove(a[0]); yield null; }
                case "has" -> pdcMap.containsKey(a[0]);
                default -> null;
            });
        UUID id = UUID.randomUUID();
        World world = (World) Proxy.newProxyInstance(World.class.getClassLoader(), new Class<?>[]{World.class}, (p, m, a) -> null);
        Player player = (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class}, (p, m, a) -> switch (m.getName()) {
            case "getUniqueId" -> id;
            case "getPersistentDataContainer" -> pdc;
            case "getWorld" -> world;
            default -> null;
        });
        SkillTreeRegistry registry = new SkillTreeRegistry();
        PlayerSkillStore store = new PlayerSkillStore(stubPlugin, registry);
        store.load(player);
        assertEquals(0, store.getEarnedPoints(player));

        SkillTreeDefinition builder = registry.get("builder");
        store.bindClass(player, "builder", builder.rootId());
        assertEquals(PlayerSkillStore.STARTER_POINTS, store.getEarnedPoints(player));
        assertEquals(5, store.getAvailablePoints(player, "builder"));
        assertTrue(store.getUnlocked(player, "builder").contains(builder.rootId()));

        for (int i = 0; i < 7; i++) assertTrue(store.awardPoint(player));
        assertEquals(12, store.getEarnedPoints(player));
        assertFalse(store.awardPoint(player), "Earned points cap at 12");

        SkillNode skyT1 = builder.getNode(nodeId(builder, 0, "t1"));
        assertTrue(store.unlock(player, "builder", skyT1.id()));
        assertEquals(/*available*/ 12 - skyT1.cost(), store.getAvailablePoints(player, "builder"));
        // Preserve a separate class tree
        SkillTreeDefinition miner = registry.get("miner");
        store.bindClass(player, "miner", miner.rootId());
        store.unlock(player, "miner", miner.getNode(nodeId(miner, 0, "t1")).id());
        assertEquals(1, store.getSpentPoints(player, "miner"));

        // Quit eviction + reload from PDC preserves both class trees and total points
        store.evict(id);
        store.load(player);
        assertEquals(12, store.getEarnedPoints(player));
        assertTrue(store.getUnlocked(player, "builder").contains(skyT1.id()));
        assertTrue(store.getUnlocked(player, "miner").contains(nodeId(miner, 0, "t1")));
        assertFalse(store.getUnlocked(player, "builder").contains(nodeId(builder, 1, "t1")));

        int refunded = store.resetUnlocked(player, "builder");
        assertEquals(skyT1.cost(), refunded);
        assertEquals(12, store.getAvailablePoints(player, "builder"));
        assertTrue(store.getUnlocked(player, "builder").contains(builder.rootId()));
        assertEquals(1, store.getUnlocked(player, "miner").stream().filter(x -> !x.equals(miner.rootId())).count(),
            "Respec of builder must leave miner tree intact");

        store.grantPoints(player, -100);
        assertEquals(0, store.getEarnedPoints(player));
        store.grantPoints(player, 99);
        assertEquals(12, store.getEarnedPoints(player));

        // String codec round-trip
        Map<String, Set<String>> map = new LinkedHashMap<>();
        map.put("builder", new LinkedHashSet<>(List.of("bld_root", "bld_sky_t1")));
        map.put("normal", new LinkedHashSet<>(List.of("nrm_root")));
        assertEquals(map, PlayerSkillStore.decode(PlayerSkillStore.encode(map)));
        assertTrue(PlayerSkillStore.decode("").isEmpty());

        store.resetAll(player);
        assertEquals(0, store.getEarnedPoints(player));
        assertFalse(pdcMap.containsKey(new NamespacedKey(stubPlugin, "skill_unlocked")));
    }

    @Test
    void animatedClassCanvasConservesCursorAndAnimatesAcrossAllTicksTabsAndClasses() {
        SpriteAtlas atlas = built.atlas();
        ClassRegistry classRegistry = new ClassRegistry();
        OathboundMenu classMenu = new OathboundMenu(classRegistry);

        for (ClassDefinition def : classRegistry.all()) {
            Set<String> serializedFrames = new HashSet<>();
            for (long tick = 0; tick < 16; tick++) {
                for (boolean compare : new boolean[]{false, true}) {
                    OathboundMenu.Session s = classMenu.newSession(def.id());
                    s.compare = compare;
                    OathboundMenu.RenderContext ctx = new OathboundMenu.RenderContext(
                        "CHOOSE YOUR CLASS", "SMP SURVIVAL PATHS", null, 0, false, 3, tick % 2 == 0 ? 3 : 0);
                    Map<String, Object> state = classMenu.buildState(s, ctx, tick);
                    assertEquals(OathboundAssets.frame(OathboundAssets.ANIM_SPARK, tick), state.get("sel_spark"));
                    assertEquals(OathboundAssets.frame(OathboundAssets.ANIM_CARD_ACTIVE, tick), state.get("sel_card_anim"));
                    assertEquals(OathboundAssets.frame(OathboundAssets.ANIM_CREST_AURA, tick), state.get("sel_aura_anim"));
                    assertEquals(OathboundAssets.frame(OathboundAssets.ANIM_STRIPE, tick), state.get("sel_stripe_anim"));
                    assertEquals(OathboundAssets.frame(OathboundAssets.ANIM_CTA, tick), state.get("sel_cta_anim"));
                    assertEquals(OathboundAssets.frame(OathboundAssets.ANIM_BTN_SKILLTREE, tick), state.get("skilltree_pill"));
                    if (tick == 0) assertEquals(classMenu.buildState(s, ctx), state, "2-arg buildState must match tick=0 overload");
                    if (tick % 2 == 0) assertEquals("SKILLS (3)", state.get("skilltree_label"));
                    else assertEquals("SKILL TREE", state.get("skilltree_label"));

                    PixelCanvas canvas = classMenu.renderCanvas(atlas, s, ctx, tick);
                    canvas = compareSpritesAnimated(canvas, classMenu, atlas, s, ctx, tick);
                    Component compiled = canvas.compile();
                    verifyCanvas(canvas, compiled, fontAdvances);

                    int selIdx = classRegistry.indexOf(def.id());
                    for (int i = 0; i < 6; i++) assertEquals("select:" + classRegistry.all().get(i).id(), canvas.hitTest(8 + i * 112 + 50, 70));
                    assertEquals("close", canvas.hitTest(670, 12));
                    assertEquals("close", canvas.hitTest(661, 12));
                    assertEquals("open:skilltree", canvas.hitTest(445, 12));
                    assertEquals("right:overview", canvas.hitTest(473, 133));
                    assertEquals("right:compare", canvas.hitTest(599, 133));
                    assertEquals("oath:arm", canvas.hitTest(536, 294));
                    assertNotNull(canvas.hitTest(8 + selIdx * 112 + 50, 70));

                    // Legacy YAML render with ticked state also animates and conserves cursor
                    PixelCanvas yCanvas = yaml.render(atlas, state);
                    verifyCanvas(yCanvas, yCanvas.compile(), fontAdvances);

                    if (!compare && tick < 4) serializedFrames.add(GsonComponentSerializer.gson().serialize(yCanvas.compile()));
                    if (!compare) serializedFrames.add("C:" + GsonComponentSerializer.gson().serialize(compiled));
                }
            }
            assertTrue(serializedFrames.size() > 8, def.id() + " animation frames must visibly change across ticks/tabs");
        }
    }

    private static PixelCanvas compareSpritesAnimated(PixelCanvas live, OathboundMenu menu, SpriteAtlas atlas,
                                                      OathboundMenu.Session s, OathboundMenu.RenderContext ctx, long tick) {
        // Sanity: renderAnimatedCanvas alias matches renderCanvas exactly
        String a = GsonComponentSerializer.gson().serialize(live.compile());
        String b = GsonComponentSerializer.gson().serialize(menu.renderAnimatedCanvas(atlas, s, ctx, tick).compile());
        assertEquals(a, b);
        return live;
    }

    @Test
    void animatedSkillTreeCanvasConservesCursorAnimatesAndUsesNamespacedHitboxes() {
        SpriteAtlas atlas = built.atlas();
        SkillTreeRegistry registry = new SkillTreeRegistry();
        SkillTreeMenu menu = new SkillTreeMenu(registry);

        for (SkillTreeDefinition def : registry.all()) {
            // Fresh state (root only, 5 starter points)
            Set<String> fresh = new LinkedHashSet<>(List.of(def.rootId()));

            // Mid path: 2 active branches + primary specialization -> third branch blocked
            Set<String> mid = new LinkedHashSet<>(fresh);
            int earned = 12;
            SkillNode t1b0 = def.getNode(nodeId(def, 0, "t1"));
            SkillNode t1b1 = def.getNode(nodeId(def, 1, "t1"));
            SkillNode t2ab0 = def.getNode(nodeId(def, 0, "t2a"));
            SkillNode t3ab0 = def.getNode(nodeId(def, 0, "t3a"));
            SkillNode t1b2 = def.getNode(nodeId(def, 2, "t1"));
            assertEquals(UnlockResult.UNLOCKED, SkillTreeEngine.unlock(def, mid, earned, t1b0.id()));
            assertEquals(UnlockResult.UNLOCKED, SkillTreeEngine.unlock(def, mid, earned, t1b1.id()));
            assertEquals(UnlockResult.UNLOCKED, SkillTreeEngine.unlock(def, mid, earned, t2ab0.id()));
            assertEquals(UnlockResult.UNLOCKED, SkillTreeEngine.unlock(def, mid, earned, t3ab0.id()));
            assertEquals(NodeState.BLOCKED, SkillTreeEngine.state(def, mid, earned, t1b2.id()));

            // Keystone state
            Set<String> keystone = new LinkedHashSet<>(fresh);
            SkillNode ks = def.getNode(nodeId(def, 0, "keystone"));
            assertEquals(UnlockResult.UNLOCKED, SkillTreeEngine.unlock(def, keystone, earned, t1b0.id()));
            assertEquals(UnlockResult.UNLOCKED, SkillTreeEngine.unlock(def, keystone, earned, t2ab0.id()));
            assertEquals(UnlockResult.UNLOCKED, SkillTreeEngine.unlock(def, keystone, earned, t3ab0.id()));
            assertEquals(UnlockResult.UNLOCKED, SkillTreeEngine.unlock(def, keystone, earned, ks.id()));

            SkillTreeMenu.Session midSession = menu.newSession(def.classId());
            midSession.selectNode(def, t1b2.id());
            SkillTreeMenu.Session blockedSession = menu.newSession(def.classId());
            blockedSession.selectNode(def, t1b2.id());
            blockedSession.customFeedback("PATH LOCKED", OathboundAssets.RGB_NEGATIVE);
            SkillTreeMenu.Session keystoneSession = menu.newSession(def.classId());
            keystoneSession.selectNode(def, ks.id());
            SkillTreeMenu.Session respecSession = menu.newSession(def.classId());
            respecSession.armRespec();

            record Case(String name, SkillTreeMenu.Session session, Set<String> unlocked, int pts) {}
            List<Case> cases = List.of(
                new Case("fresh", menu.newSession(def.classId()), fresh, 5),
                new Case("mid-blocked", blockedSession, mid, earned),
                new Case("keystone", keystoneSession, keystone, earned),
                new Case("respec-armed", respecSession, fresh, 12)
            );

            for (Case tc : cases) {
                Set<Integer> compiledByTick = new HashSet<>();
                for (long tick = 0; tick < 16; tick++) {
                    PixelCanvas canvas = menu.renderCanvas(atlas, def, tc.session(), tc.unlocked(), tc.pts(), tick);
                    Component compiled = canvas.compile();
                    verifyCanvas(canvas, compiled, fontAdvances);
                    compiledByTick.add(GsonComponentSerializer.gson().serialize(compiled).hashCode());

                    // Every node hitbox clickable at its exact center & returns node:<id>
                    for (SkillNode n : def.nodes()) {
                        assertEquals("node:" + n.id(), canvas.hitTest(n.cx(), n.cy()),
                            def.classId() + " node hitbox mismatch at " + n.id());
                    }
                    assertEquals("open:class", canvas.hitTest(OathboundAssets.ST_BTN_CLASS_X + 30, 18));
                    assertEquals("st:respec", canvas.hitTest(OathboundAssets.ST_BTN_RESPEC_X + 30, 18));
                    assertEquals("close", canvas.hitTest(OathboundAssets.ST_BTN_CLOSE_X + 9, 18));
                    assertEquals("st:unlock", canvas.hitTest(OathboundAssets.ST_INSP_CTA_X + 90, OathboundAssets.ST_INSP_CTA_Y + 12));
                    for (int b = 0; b < 3; b++) {
                        assertEquals("st:branch:" + b, canvas.hitTest(OathboundAssets.branchBayX(b) + 100, OathboundAssets.ST_BRANCH_BAY_Y + 12));
                    }
                }
                assertTrue(compiledByTick.size() > 4, def.classId() + " " + tc.name() + " skilltree frames must animate");
            }
        }

        // Multi-plugin hitbox namespacing & non-collision with legacy hit_close / Wayfinder wf_hit_*
        SpriteAtlas atlas2 = built.atlas();
        assertNotNull(atlas2.getOrNull("ob_hit_skilltree"));
        assertNotNull(atlas2.getOrNull("hit_close"));
        assertEquals(1, atlas2.get("hit_close").glyph().length());
        assertEquals(1, atlas2.get("ob_hit_skilltree").glyph().length());
        List<String> stHitboxes = new ArrayList<>(List.of("st_hit_class", "st_hit_respec", "st_hit_close", "st_hit_cta",
            "st_hit_branch_0", "st_hit_branch_1", "st_hit_branch_2"));
        for (SkillTreeDefinition def : registry.all()) {
            for (SkillNode n : def.nodes()) {
                String hb = "st_hit_node_" + n.id();
                stHitboxes.add(hb);
                SpriteAtlas.Sprite sp = atlas2.getOrNull(hb);
                assertNotNull(sp, "Missing " + hb);
                assertEquals(24, sp.width());
                assertEquals(24, sp.height());
                assertEquals(1, sp.glyph().length(), "Hitbox " + hb + " must be a single glyph");
                assertTrue(atlas2.isBoundAtY(sp, n.cy() - 12), hb + " must be bound at exact node top Y");
            }
        }
        assertEquals(133, stHitboxes.size());
        for (String id : stHitboxes) {
            assertTrue(id.startsWith("st_hit_"), "Non-namespaced skilltree hitbox: " + id);
            assertFalse(id.startsWith("wf_hit_"), "Collides with Wayfinder namespace: " + id);
            assertNotEquals("hit_close", id);
            assertNotNull(atlas2.getOrNull(id));
        }
        for (String id : atlas2.allSprites().keySet()) {
            assertFalse(id.startsWith("wf_hit_"), "Oathbound must not inject into Wayfinder namespace: " + id);
        }
    }

    @Test
    void packObeysMojang256CellRulesNexoRoundTripAndNoHoverEventAnywhere() throws Exception {
        Map<String, byte[]> files = unzip(built.zipBytes());
        Map<String, BufferedImage> textures = new LinkedHashMap<>();
        for (var e : files.entrySet()) {
            if (!e.getKey().endsWith(".png")) continue;
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(e.getValue()));
            assertNotNull(img, "Corrupt PNG: " + e.getKey());
            assertTrue(img.getHeight() <= SpriteAtlas.MAX_GLYPH_CELL, "PNG height > 256: " + e.getKey());
            if (e.getKey().startsWith("assets/dialogapi/textures/")) {
                textures.put("dialogapi:" + e.getKey().substring("assets/dialogapi/textures/".length()), img);
            }
        }
        for (var e : files.entrySet()) {
            if (!e.getKey().startsWith("assets/dialogapi/font/") || !e.getKey().endsWith(".json")) continue;
            JsonArray providers = JsonParser.parseString(new String(e.getValue(), StandardCharsets.UTF_8))
                .getAsJsonObject().getAsJsonArray("providers");
            for (JsonElement pe : providers) {
                JsonObject p = pe.getAsJsonObject();
                if (!"bitmap".equals(p.get("type").getAsString())) continue;
                String file = p.get("file").getAsString();
                if ("minecraft:font/ascii.png".equals(file)) continue;
                BufferedImage sheet = textures.get(file);
                assertNotNull(sheet, "Missing texture " + file);
                JsonArray rows = p.getAsJsonArray("chars");
                int nr = rows.size(), nc = rows.get(0).getAsString().length();
                int cellW = sheet.getWidth() / nc, cellH = sheet.getHeight() / nr;
                assertTrue(cellW <= 256 && cellH <= 256, "Bitmap cell > 256 in " + file);
                assertTrue(sheet.getHeight() <= 256, "Sheet height > 256: " + file);
                int height = p.has("height") ? p.get("height").getAsInt() : 8;
                assertTrue(p.get("ascent").getAsInt() <= height);
            }
        }
        Path tmpZip = Files.createTempFile("oathbound-skilltree-nexo-", ".zip");
        try {
            Files.write(tmpZip, built.zipBytes());
            ResourcePack parsed = MinecraftResourcePackReader.minecraft().readFromZipFile(tmpZip);
            assertNotNull(parsed.packMeta());
            assertEquals(75, parsed.packMeta().formats().min().major());
            assertEquals(104, parsed.packMeta().formats().max().major());
            assertEquals(2, parsed.overlays().size());
            assertTrue(parsed.unknownFiles().isEmpty());
            for (Overlay ov : parsed.overlays()) assertEquals(4, ov.unknownFiles().size());
        } finally {
            Files.deleteIfExists(tmpZip);
        }
    }

    // -------------------------------------------------------------------------
    // FontSimulator / cursor conservation (PT-10)
    // -------------------------------------------------------------------------

    private static void verifyCanvas(PixelCanvas canvas, Component compiled, Map<String, Map<Character, Integer>> fonts) {
        String json = GsonComponentSerializer.gson().serialize(compiled);
        assertFalse(json.contains("hover_event"), "hover_event forbidden");
        String plain = PlainTextComponentSerializer.plainText().serialize(compiled);
        assertFalse(plain.contains(" "), "Zero ASCII spaces allowed in plain_message");
        List<Integer> cursors = new ArrayList<>(); List<Boolean> nonEmpty = new ArrayList<>();
        cursors.add(0); nonEmpty.add(false);
        walk(compiled, null, false, fonts, cursors, nonEmpty);
        assertEquals((canvas.height() - 1) / DialogFonts.LINE_HEIGHT + 1, cursors.size());
        for (int i = 0; i < cursors.size(); i++) if (nonEmpty.get(i)) assertEquals(canvas.width(), cursors.get(i), "Cursor mismatch on line " + i);
    }

    private static void walk(Component c, String inheritedFont, boolean inheritedBold, Map<String, Map<Character, Integer>> fonts,
                             List<Integer> cursors, List<Boolean> nonEmpty) {
        String font = c.style().font() != null ? c.style().font().asString() : inheritedFont;
        TextDecoration.State bs = c.style().decoration(TextDecoration.BOLD);
        boolean bold = bs == TextDecoration.State.TRUE || (bs == TextDecoration.State.NOT_SET && inheritedBold);
        if (c instanceof TextComponent tc && !tc.content().isEmpty()) {
            String s = tc.content();
            for (int i = 0; i < s.length(); i++) {
                char ch = s.charAt(i);
                if (ch == '\n') { cursors.add(0); nonEmpty.add(false); continue; }
                Map<Character, Integer> map = fonts.get(font);
                assertNotNull(map, "Unknown font: " + font);
                Integer adv = map.get(ch);
                assertNotNull(adv, String.format("TOFU! Missing glyph U+%04X in %s", (int) ch, font));
                int delta = adv + (bold && ch != ' ' && (ch < 0xE000 || ch > 0xE03F) ? 1 : 0);
                int idx = cursors.size() - 1;
                cursors.set(idx, cursors.get(idx) + delta);
                nonEmpty.set(idx, true);
            }
        }
        for (Component child : c.children()) walk(child, font, bold, fonts, cursors, nonEmpty);
    }

    private static Map<String, byte[]> unzip(byte[] zipBytes) throws Exception {
        Map<String, byte[]> files = new LinkedHashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            for (ZipEntry e; (e = zis.getNextEntry()) != null; ) files.put(e.getName(), zis.readAllBytes());
        }
        return files;
    }

    private static Map<String, Map<Character, Integer>> loadFontAdvances(byte[] zipBytes) throws Exception {
        Map<String, byte[]> files = unzip(zipBytes);
        Map<String, BufferedImage> textures = new HashMap<>();
        for (var e : files.entrySet()) {
            if (e.getKey().startsWith("assets/dialogapi/textures/") && e.getKey().endsWith(".png")) {
                textures.put("dialogapi:" + e.getKey().substring("assets/dialogapi/textures/".length()),
                    ImageIO.read(new ByteArrayInputStream(e.getValue())));
            }
        }
        Map<String, Map<Character, Integer>> fonts = new HashMap<>();
        for (var e : files.entrySet()) {
            if (!e.getKey().startsWith("assets/dialogapi/font/") || !e.getKey().endsWith(".json")) continue;
            String key = "dialogapi:" + e.getKey().substring("assets/dialogapi/font/".length(), e.getKey().length() - 5);
            Map<Character, Integer> adv = new HashMap<>();
            JsonArray providers = JsonParser.parseString(new String(e.getValue(), StandardCharsets.UTF_8))
                .getAsJsonObject().getAsJsonArray("providers");
            for (JsonElement pe : providers) {
                JsonObject p = pe.getAsJsonObject();
                String type = p.get("type").getAsString();
                if ("space".equals(type)) {
                    for (var ae : p.getAsJsonObject("advances").entrySet()) adv.putIfAbsent(ae.getKey().charAt(0), ae.getValue().getAsInt());
                } else if ("bitmap".equals(type)) {
                    String file = p.get("file").getAsString();
                    JsonArray rows = p.getAsJsonArray("chars");
                    if ("minecraft:font/ascii.png".equals(file)) {
                        for (JsonElement re : rows) {
                            String row = re.getAsString();
                            for (int i = 0; i < row.length(); i++) if (row.charAt(i) != 0) adv.putIfAbsent(row.charAt(i), DialogFonts.charWidth(row.charAt(i), false));
                        }
                    } else {
                        BufferedImage sheet = textures.get(file);
                        assertNotNull(sheet, "Missing texture " + file);
                        int nr = rows.size(), nc = rows.get(0).getAsString().length();
                        int cw = sheet.getWidth() / nc, ch = sheet.getHeight() / nr;
                        for (int r = 0; r < nr; r++) {
                            String row = rows.get(r).getAsString();
                            for (int c = 0; c < nc; c++) {
                                char chChar = row.charAt(c);
                                if (chChar != 0) adv.putIfAbsent(chChar, SpriteAtlas.computeAdvance(sheet.getSubimage(c * cw, r * ch, cw, ch)));
                            }
                        }
                    }
                }
            }
            fonts.put(key, adv);
        }
        return fonts;
    }
}
