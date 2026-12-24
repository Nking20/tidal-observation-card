package com.trs.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EditorSaveStateTest {
    @Test
    void failedSaveRetainsDraftAndOriginalRevision() {
        EditorSaveState state = new EditorSaveState("base");
        state.markDirty();
        EditorSaveState.Attempt attempt = state.beginSave();
        assertTrue(state.isDirty());
        assertTrue(state.isPending());
        assertThrows(IllegalStateException.class, state::beginSave);
        assertTrue(state.complete(attempt.id(), false, "other"));
        assertTrue(state.isDirty());
        assertFalse(state.isPending());
        assertEquals("base", state.beginSave().revision());
    }

    @Test
    void onlyMatchingSuccessCanClearDraftAndAdvanceRevision() {
        EditorSaveState state = new EditorSaveState("base");
        state.markDirty();
        EditorSaveState.Attempt first = state.beginSave();
        assertFalse(state.complete(first.id() + 1, true, "stale"));
        assertTrue(state.isPending());
        assertTrue(state.isDirty());
        assertTrue(state.complete(first.id(), true, "saved"));
        assertFalse(state.isDirty());
        assertFalse(state.isPending());
        assertFalse(state.complete(first.id(), true, "duplicate"));
        assertEquals("saved", state.beginSave().revision());
    }

    @Test
    void responseForClosedEditorCannotCompleteNewEditorsSave() {
        EditorSaveState old = new EditorSaveState("old");
        EditorSaveState.Attempt oldAttempt = old.beginSave();
        EditorSaveState current = new EditorSaveState("current");
        current.markDirty();
        EditorSaveState.Attempt currentAttempt = current.beginSave();
        assertNotEquals(oldAttempt.id(), currentAttempt.id());
        assertFalse(current.complete(oldAttempt.id(), true, "old result"));
        assertTrue(current.isDirty());
        assertTrue(current.isPending());
    }
}
