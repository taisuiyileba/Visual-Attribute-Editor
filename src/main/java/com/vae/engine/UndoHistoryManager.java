package com.vae.engine;

import com.vae.model.VaeRuleSet;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Session Undo/Redo stack (30 steps) for instant mistake recovery.
 */
public final class UndoHistoryManager {
    private static final int MAX_HISTORY = 30;
    private static final UndoHistoryManager INSTANCE = new UndoHistoryManager();

    private final Deque<VaeRuleSet> undoStack = new ArrayDeque<>();
    private final Deque<VaeRuleSet> redoStack = new ArrayDeque<>();

    private UndoHistoryManager() {
    }

    public static UndoHistoryManager getInstance() {
        return INSTANCE;
    }

    public synchronized void recordBeforeMutation(VaeRuleSet currentBeforeChange) {
        if (currentBeforeChange == null) return;
        undoStack.push(currentBeforeChange.deepCopy());
        while (undoStack.size() > MAX_HISTORY) {
            undoStack.removeLast();
        }
        redoStack.clear();
    }

    public synchronized boolean canUndo() {
        return !undoStack.isEmpty();
    }

    public synchronized boolean canRedo() {
        return !redoStack.isEmpty();
    }

    @Nullable
    public synchronized VaeRuleSet undo(VaeRuleSet current) {
        if (undoStack.isEmpty()) return null;
        if (current != null) {
            redoStack.push(current.deepCopy());
        }
        return undoStack.pop();
    }

    @Nullable
    public synchronized VaeRuleSet redo(VaeRuleSet current) {
        if (redoStack.isEmpty()) return null;
        if (current != null) {
            undoStack.push(current.deepCopy());
        }
        return redoStack.pop();
    }

    public synchronized void clear() {
        undoStack.clear();
        redoStack.clear();
    }
}
