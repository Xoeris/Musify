package com.xoeris.android.app.musify.fragment;

/**
 * A screen that can be in the middle of a multi selection.
 *
 * <p>The back button leaves the selection first and the screen after that,
 * so the host activity asks the screen it is showing before it does anything
 * of its own.
 */
public interface SelectionBackHandler {

    /**
     * Leaves the multi selection.
     *
     * @return true when there was a selection to leave, so the caller knows
     *         it should not go on to leave the screen.
     */
    boolean onBackForSelection();
}
