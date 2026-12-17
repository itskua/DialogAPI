package dev.kowa.oathbound.skilltree;

/** One of the three specialization branches of a class skill tree. */
public record SkillBranch(int index, String id, String name, String description, String iconSpriteId) {
    public SkillBranch {
        id = id == null ? "" : id;
        name = name == null ? id : name;
        description = description == null ? "" : description;
        iconSpriteId = iconSpriteId == null ? "" : iconSpriteId;
    }
    public String icon() { return iconSpriteId; }
}
