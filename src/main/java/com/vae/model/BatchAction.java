package com.vae.model;

public class BatchAction {
    public enum ActionType {
        SCALE_ATTRIBUTE("倍率缩放属性"),
        ADD_ATTRIBUTE("批量添加属性"),
        OFFSET_ATTRIBUTE("统一增减数值"),
        SET_ATTRIBUTE("统一设为固定值"),
        REMOVE_ATTRIBUTE("批量移除属性"),
        SET_NBT_PROPERTY("设定NBT特殊属性"),
        SCALE_NBT_PROPERTY("倍率缩放NBT特殊属性");

        private final String displayName;

        ActionType(String displayName) {
            this.displayName = displayName;
        }

        public String getDisplayName() {
            return displayName;
        }

        public ActionType next() {
            ActionType[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }
    }

    public ActionType type = ActionType.SCALE_ATTRIBUTE;
    /** "AUTO" applies to each item's natural primary slot, or explicit SlotTarget id */
    public String slotFilter = SlotTarget.AUTO;
    /** Target attribute id, or "*" when scaling all positive numeric attributes */
    public String attributeId = "minecraft:generic.attack_damage";
    public double value = 1.5;
    public AttributeOperationMode operation = AttributeOperationMode.ADDITION;
    public ScaleBasis scaleBasis = ScaleBasis.FINAL_DISPLAY_VALUE;
    public RoundingMode rounding = RoundingMode.ONE_DECIMAL;
    public boolean onlyIfPresent = true;

    // For NBT/Capability batch actions
    public String adapterId = "";
    public String nbtPropertyKey = "";
    public boolean boolValue = false;
    public String stringValue = "";

    public BatchAction() {
    }

    public boolean isNbtAction() {
        return type == ActionType.SET_NBT_PROPERTY || type == ActionType.SCALE_NBT_PROPERTY;
    }

    public BatchAction copy() {
        BatchAction c = new BatchAction();
        c.type = this.type;
        c.slotFilter = this.slotFilter;
        c.attributeId = this.attributeId;
        c.value = this.value;
        c.operation = this.operation;
        c.scaleBasis = this.scaleBasis;
        c.rounding = this.rounding;
        c.onlyIfPresent = this.onlyIfPresent;
        c.adapterId = this.adapterId;
        c.nbtPropertyKey = this.nbtPropertyKey;
        c.boolValue = this.boolValue;
        c.stringValue = this.stringValue;
        return c;
    }
}
