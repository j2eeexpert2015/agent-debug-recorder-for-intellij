package org.learningfromexperience.agentdebugrecorder.ui;

import com.intellij.openapi.fileEditor.FileEditor;
import com.intellij.openapi.fileEditor.FileEditorPolicy;
import com.intellij.openapi.util.Disposer;
import com.intellij.testFramework.LightVirtualFile;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;

/** UI-01: the live view's editor tab opens only the recorder's own file, one per project, never a user's file. */
public class RecordingFileEditorProviderTest extends BasePlatformTestCase {

    public void testAcceptsOnlyTheRecordersOwnFile() {
        RecordingFileEditorProvider provider = new RecordingFileEditorProvider();
        RecordingVirtualFile file = LiveView.getInstance(getProject()).file();
        assertTrue(provider.accept(getProject(), file));
        assertFalse(provider.accept(getProject(), new LightVirtualFile("Agent Debug Recorder")));
        assertFalse(provider.accept(getProject(), new LightVirtualFile("Notes.txt", "text")));
        assertEquals(FileEditorPolicy.HIDE_DEFAULT_EDITOR, provider.getPolicy());
        assertSame("the same tab is reused", file, LiveView.getInstance(getProject()).file());
    }

    public void testEditorShowsTheRecordingWithoutStateOfItsOwn() {
        RecordingVirtualFile file = LiveView.getInstance(getProject()).file();
        FileEditor editor = new RecordingFileEditorProvider().createEditor(getProject(), file);
        try {
            assertEquals("Agent Debug Recorder", editor.getName());
            assertSame(file, editor.getFile());
            assertFalse(editor.isModified());
            assertNotNull(editor.getComponent());
        } finally {
            Disposer.dispose(editor);
        }
    }
}
