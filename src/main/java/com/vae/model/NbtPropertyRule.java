package com.vae.model;

public class NbtPropertyRule {
    public String adapterId;
    public String propertyKey;
    /** SET, ADD, or SCALE */
    public String mode = "SET";
    public double numericValue = 0.0;
    public boolean boolValue = false;
    public String stringValue = "";

    public NbtPropertyRule() {
    }

    public static NbtPropertyRule setNumber(String adapterId, String propertyKey, double value) {
        NbtPropertyRule r = new NbtPropertyRule();
        r.adapterId = adapterId;
        r.propertyKey = propertyKey;
        r.mode = "SET";
        r.numericValue = value;
        return r;
    }

    public static NbtPropertyRule scaleNumber(String adapterId, String propertyKey, double multiplier) {
        NbtPropertyRule r = new NbtPropertyRule();
        r.adapterId = adapterId;
        r.propertyKey = propertyKey;
        r.mode = "SCALE";
        r.numericValue = multiplier;
        return r;
    }

    public static NbtPropertyRule setBool(String adapterId, String propertyKey, boolean value) {
        NbtPropertyRule r = new NbtPropertyRule();
        r.adapterId = adapterId;
        r.propertyKey = propertyKey;
        r.mode = "SET";
        r.boolValue = value;
        return r;
    }

    public static NbtPropertyRule setString(String adapterId, String propertyKey, String payload) {
        NbtPropertyRule r = new NbtPropertyRule();
        r.adapterId = adapterId;
        r.propertyKey = propertyKey;
        r.mode = "SET";
        r.stringValue = payload != null ? payload : "";
        return r;
    }

    public NbtPropertyRule copy() {
        NbtPropertyRule c = new NbtPropertyRule();
        c.adapterId = this.adapterId;
        c.propertyKey = this.propertyKey;
        c.mode = this.mode;
        c.numericValue = this.numericValue;
        c.boolValue = this.boolValue;
        c.stringValue = this.stringValue;
        return c;
    }
}
