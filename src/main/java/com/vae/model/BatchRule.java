package com.vae.model;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class BatchRule {
    public String id = UUID.randomUUID().toString();
    public String name = "未命名批量规则";
    public boolean enabled = true;
    public int priority = 10;
    public BatchSelector selector = new BatchSelector();
    public List<BatchAction> actions = new ArrayList<>();
    public long createdAt = System.currentTimeMillis();

    public BatchRule() {
    }

    public BatchRule copy() {
        BatchRule c = new BatchRule();
        c.id = this.id;
        c.name = this.name;
        c.enabled = this.enabled;
        c.priority = this.priority;
        c.selector = this.selector != null ? this.selector.copy() : new BatchSelector();
        c.actions = new ArrayList<>();
        if (this.actions != null) {
            for (BatchAction a : this.actions) {
                c.actions.add(a.copy());
            }
        }
        c.createdAt = this.createdAt;
        return c;
    }
}
