package dev.kowa.oathbound.skilltree;

import java.util.*;

/** Complete immutable definition of one class's 21-node branching skill tree. */
public final class SkillTreeDefinition {

    public record Edge(String parentId, String childId) {}

    private final String classId, displayName, crestSpriteId, rootId;
    private final int accentRgb, secondaryRgb;
    private final List<SkillBranch> branches;
    private final List<SkillNode> nodes;
    private final Map<String, SkillNode> byId;
    private final List<Edge> edges;

    public SkillTreeDefinition(String classId, String displayName, int accentRgb, int secondaryRgb,
                               String crestSpriteId, String rootId, List<SkillBranch> branches, List<SkillNode> nodes) {
        this.classId = classId;
        this.displayName = displayName == null ? classId : displayName;
        this.accentRgb = accentRgb & 0xFFFFFF;
        this.secondaryRgb = secondaryRgb & 0xFFFFFF;
        this.crestSpriteId = crestSpriteId == null ? "" : crestSpriteId;
        this.rootId = rootId == null ? "" : rootId;
        this.branches = List.copyOf(branches == null ? List.of() : branches);
        this.nodes = List.copyOf(nodes == null ? List.of() : nodes);
        Map<String, SkillNode> map = new LinkedHashMap<>();
        for (SkillNode n : this.nodes) map.put(n.id(), n);
        this.byId = Collections.unmodifiableMap(map);
        List<Edge> e = new ArrayList<>();
        for (SkillNode n : this.nodes) {
            for (String p : n.allParentIds()) if (map.containsKey(p)) e.add(new Edge(p, n.id()));
        }
        this.edges = List.copyOf(e);
    }

    public String classId() { return classId; }
    public String displayName() { return displayName; }
    public int accentRgb() { return accentRgb; }
    public int secondaryRgb() { return secondaryRgb; }
    public String crestSpriteId() { return crestSpriteId; }
    public String rootId() { return rootId; }
    public List<SkillBranch> branches() { return branches; }
    public List<SkillNode> nodes() { return nodes; }
    public List<Edge> edges() { return edges; }
    public SkillNode root() { return byId.get(rootId); }
    public SkillNode rootNode() { return root(); }
    public SkillNode getNode(String id) { return id == null ? null : byId.get(id); }
    public SkillNode node(String id) { return getNode(id); }
    public boolean hasNode(String id) { return id != null && byId.containsKey(id); }
    public Map<String, SkillNode> nodeMap() { return byId; }

    public SkillBranch branch(int index) {
        for (SkillBranch b : branches) if (b.index() == index) return b;
        return null;
    }

    public List<SkillNode> branchNodes(int branchIndex) {
        List<SkillNode> out = new ArrayList<>(6);
        for (SkillNode n : nodes) if (n.branchIndex() == branchIndex) out.add(n);
        return List.copyOf(out);
    }

    public List<SkillNode> keystoneNodes() {
        List<SkillNode> out = new ArrayList<>();
        for (SkillNode n : nodes) if (n.keystone() && n.tier() == 4) out.add(n);
        return List.copyOf(out);
    }

    public List<SkillNode> synergyBridgeNodes() {
        List<SkillNode> out = new ArrayList<>();
        for (SkillNode n : nodes) if (n.isSynergyBridge()) out.add(n);
        return List.copyOf(out);
    }

    public int totalCostOfAllNodes() {
        int sum = 0;
        for (SkillNode n : nodes) sum += n.cost();
        return sum;
    }
}
