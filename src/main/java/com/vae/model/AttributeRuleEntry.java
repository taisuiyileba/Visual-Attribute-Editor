package com.vae.model;

public class AttributeRuleEntry {
    public String attributeId;
    public AttributeRuleAction action = AttributeRuleAction.SET_FINAL_VALUE;
    public double value = 0.0;
    public AttributeOperationMode operation = AttributeOperationMode.ADDITION;
    public ScaleBasis scaleBasis = ScaleBasis.FINAL_DISPLAY_VALUE;
    public RoundingMode rounding = RoundingMode.ONE_DECIMAL;
    public String customName = "";
    public String customUuid = "";

    public AttributeRuleEntry() {
    }

    public AttributeRuleEntry(String attributeId, AttributeRuleAction action, double value, AttributeOperationMode operation) {
        this.attributeId = attributeId;
        this.action = action;
        this.value = value;
        this.operation = operation;
    }

    public static AttributeRuleEntry setFinal(String attributeId, double finalValue) {
        return new AttributeRuleEntry(attributeId, AttributeRuleAction.SET_FINAL_VALUE, finalValue, AttributeOperationMode.ADDITION);
    }

    public static AttributeRuleEntry add(String attributeId, double amount, AttributeOperationMode op) {
        return new AttributeRuleEntry(attributeId, AttributeRuleAction.ADD, amount, op);
    }

    public static AttributeRuleEntry scale(String attributeId, double multiplier, ScaleBasis basis, RoundingMode rounding) {
        AttributeRuleEntry e = new AttributeRuleEntry(attributeId, AttributeRuleAction.SCALE, multiplier, AttributeOperationMode.ADDITION);
        e.scaleBasis = basis;
        e.rounding = rounding;
        return e;
    }

    public static AttributeRuleEntry remove(String attributeId) {
        return new AttributeRuleEntry(attributeId, AttributeRuleAction.REMOVE, 0.0, AttributeOperationMode.ADDITION);
    }

    public AttributeRuleEntry copy() {
        AttributeRuleEntry c = new AttributeRuleEntry();
        c.attributeId = this.attributeId;
        c.action = this.action;
        c.value = this.value;
        c.operation = this.operation;
        c.scaleBasis = this.scaleBasis;
        c.rounding = this.rounding;
        c.customName = this.customName;
        c.customUuid = this.customUuid;
        return c;
    }
}
