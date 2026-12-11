package com.vae.client.ui;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ApotheosisSocketDraftTest {
    @Test void explicitZeroIsNotAbsenceAndUndoCanRestoreAbsence() {
        var draft = new MainWorkbenchScreen.EditableApothDraft();
        var undo = draft.copy();
        String initial = draft.signature(false);
        assertFalse(draft.hasExplicitSet(0));
        assertFalse(draft.shouldEmitSocketsRule(false));
        draft.setSocketTarget(0, false);
        assertTrue(draft.hasExplicitSet(0));
        assertTrue(draft.shouldEmitSocketsRule(false));
        assertEquals("SET", draft.toSocketsRule(false).mode);
        assertEquals(0.0, draft.toSocketsRule(false).numericValue);
        assertNotEquals(initial, draft.signature(false));
        assertFalse(undo.shouldEmitSocketsRule(false));
        assertEquals(initial, undo.signature(false));
        draft.setSocketTarget(1, false);
        draft.setSocketTarget(0, false);
        assertTrue(draft.shouldEmitSocketsRule(false));
    }
    @Test void instanceReturningToBaselineIsNotAnEdit() {
        var draft = new MainWorkbenchScreen.EditableApothDraft();
        draft.setSocketTarget(1, true);
        assertTrue(draft.shouldEmitSocketsRule(true));
        draft.setSocketTarget(0, true);
        assertFalse(draft.shouldEmitSocketsRule(true));
    }
}
