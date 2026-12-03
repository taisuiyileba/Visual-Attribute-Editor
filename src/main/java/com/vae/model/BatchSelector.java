package com.vae.model;

import java.util.ArrayList;
import java.util.List;

public class BatchSelector {
    public List<String> categories = new ArrayList<>();
    public List<String> modIds = new ArrayList<>();
    public List<String> tags = new ArrayList<>();
    public String requiredAttributeId = "";
    public Double minAttributeValue = null;
    public Double maxAttributeValue = null;
    public List<String> whitelistItems = new ArrayList<>();
    public List<String> blacklistItems = new ArrayList<>();
    public boolean matchAllItems = false;

    public BatchSelector() {
    }

    public BatchSelector copy() {
        BatchSelector c = new BatchSelector();
        c.categories = new ArrayList<>(this.categories);
        c.modIds = new ArrayList<>(this.modIds);
        c.tags = new ArrayList<>(this.tags);
        c.requiredAttributeId = this.requiredAttributeId;
        c.minAttributeValue = this.minAttributeValue;
        c.maxAttributeValue = this.maxAttributeValue;
        c.whitelistItems = new ArrayList<>(this.whitelistItems);
        c.blacklistItems = new ArrayList<>(this.blacklistItems);
        c.matchAllItems = this.matchAllItems;
        return c;
    }
}
